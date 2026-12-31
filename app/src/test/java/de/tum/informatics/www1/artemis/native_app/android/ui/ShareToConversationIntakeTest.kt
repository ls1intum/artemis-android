package de.tum.informatics.www1.artemis.native_app.android.ui

import org.robolectric.shadows.ShadowToast
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.BadParcelableException
import android.os.Parcelable
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.R
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.accountScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * Text, images and PDFs shared from another app to the shortcut of conversation 11 of course 3.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class ShareToConversationIntakeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val serverUrl = "https://artemis.example.com/"

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default), serverUrl)

    private val token: SessionToken = runBlocking { sessions.loginRenewable("ge12abc") }.token

    private val scope = accountScope(token)

    private val shortcutId = "conversation-$scope-3-11"

    private val shares = PendingConversationShares()

    private val intake = ShareToConversationIntake(
        sessionGate = sessions.gate,
        serverConfigurationService = object : ServerConfigurationService {
            override val serverUrl: Flow<String> = flowOf(this@ShareToConversationIntakeTest.serverUrl)
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        },
        pendingConversationShares = shares
    )

    private val key = PendingConversationShares.Key("artemis.example.com", 3, 11)

    private companion object {
        const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
    }

    @After
    fun stopTestServices() {
        stopKoin()
    }

    private fun share(text: CharSequence? = "Shared", id: String? = shortcutId, type: String? = "text/plain"): Intent =
        Intent(Intent.ACTION_SEND).apply {
            if (type != null) setType(type)
            if (text != null) putExtra(Intent.EXTRA_TEXT, text)
            if (id != null) putExtra(Intent.EXTRA_SHORTCUT_ID, id)
        }

    private val imageUri = "content://media/external/images/media/5".toUri()

    private fun shareImage(
        stream: Parcelable? = imageUri,
        text: CharSequence? = null,
        type: String? = "image/png",
        id: String? = shortcutId
    ): Intent = share(text, id, type).apply {
        if (stream != null) putExtra(Intent.EXTRA_STREAM, stream)
    }

    private fun entry(text: String, image: Uri? = null) = entry(text, listOfNotNull(image))

    private fun entry(text: String, files: List<Uri>, isCut: Boolean = false) =
        PendingConversationShares.Entry(text, files, isCut, token, 0)

    private fun files(count: Int): List<Uri> = (1..count).map { "content://media/external/images/media/$it".toUri() }

    private fun shareFiles(
        streams: List<Parcelable?> = files(3),
        text: CharSequence? = null,
        type: String? = "image/*",
        id: String? = shortcutId
    ): Intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        if (type != null) setType(type)
        if (text != null) putExtra(Intent.EXTRA_TEXT, text)
        if (id != null) putExtra(Intent.EXTRA_SHORTCUT_ID, id)
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(streams))
    }

    private fun assertNothingHandedOver(case: String) {
        assertEquals(case, emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    private fun sanitise(intent: Intent, isRecreated: Boolean = false) = intake.sanitise(context, intent, isRecreated)

    @Test
    fun `a share to a conversation opens it and hands over the text`() {
        val result = sanitise(share(text = "  Shared text \n"))

        assertConversationLink(result)
        assertEquals(mapOf(key to listOf(entry("Shared text"))), shares.state.value.entries)
    }

    @Test
    fun `a second share while the app runs waits behind the first`() {
        sanitise(share(text = "First"))
        // onNewIntent of the running activity.
        val result = sanitise(share(text = "Second"), isRecreated = false)

        assertConversationLink(result)
        assertEquals(listOf(entry("First"), entry("Second")), shares.state.value.entries[key])
    }

    @Test
    fun `an invalid share only opens the app`() {
        val invalid = mapOf(
            "other type" to share(type = "text/html"),
            "no type" to share(type = null),
            "no text" to share(text = null),
            "blank text" to share(text = " \n\t "),
            "shortcut id no string" to share(id = null).putExtra(Intent.EXTRA_SHORTCUT_ID, 5),
            "null shortcut id" to share(id = null).putExtra(Intent.EXTRA_SHORTCUT_ID, null as String?),
            "empty shortcut id" to share(id = ""),
            "oversize shortcut id" to share(id = shortcutId + "1".repeat(120)),
            "other shortcut" to share(id = "launcher-shortcut"),
            "zero course" to share(id = "conversation-$scope-0-11"),
            "leading zero" to share(id = "conversation-$scope-03-11"),
            "negative conversation" to share(id = "conversation-$scope-3--11"),
            "trailing text" to share(id = "$shortcutId-1"),
            "trailing line break" to share(id = "$shortcutId\n"),
            "upper case scope" to share(id = "conversation-${scope.uppercase()}-3-11"),
            "short scope" to share(id = "conversation-${scope.drop(1)}-3-11"),
            "id beyond long" to share(id = "conversation-$scope-3-9999999999999999999"),
            "other account" to share(id = "conversation-${accountScope(token.copy(loginName = "other"))}-3-11"),
            "other server" to share(id = "conversation-${accountScope(token.copy(serverUrl = "https://other.example.com"))}-3-11")
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertEquals(case, emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
        }
    }

    @Test
    fun `a share while logged out only opens the app`() {
        runBlocking { sessions.logout() }

        assertAppOpened(sanitise(share()), "logged out")
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `the user is told once why a share was not taken`() {
        val streamOnly = share(text = null).putExtra(Intent.EXTRA_STREAM, "content://files/notes.txt".toUri())
        sanitise(streamOnly)
        assertEquals(context.getString(R.string.share_unsupported), ShadowToast.getTextOfLatestToast())

        ShadowToast.reset()
        sanitise(streamOnly, isRecreated = true)
        sanitise(share())
        assertNull(ShadowToast.getLatestToast())

        runBlocking { sessions.logout() }
        sanitise(share())
        assertEquals(context.getString(R.string.share_login_required), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `a share whose extras cannot be read only opens the app`() {
        // Reading the extras of an intent from another app fails like this for a parcelable that the app does not know.
        val unreadable = listOf(
            object : Intent(share()) {
                override fun getCharSequenceExtra(name: String?): CharSequence = throw BadParcelableException("unknown class")
            },
            object : Intent(share()) {
                override fun getStringExtra(name: String?): String = throw BadParcelableException("unknown class")
            }
        )
        unreadable.forEach { intent ->
            assertAppOpened(sanitise(intent), "bad parcel")
        }
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `a long text is cut without splitting a character`() {
        val emoji = "\uD83D\uDE00"

        sanitise(share(text = "a".repeat(4999) + emoji))

        assertEquals("a".repeat(4999), shares.state.value.entries[key]?.single()?.text)
    }

    @Test
    fun `a recreated activity replaces the share without handing over its text again`() {
        assertConversationLink(sanitise(share(), isRecreated = true))
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `a launch from the recents replaces the share without handing over its text again`() {
        val relaunched = share().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertConversationLink(sanitise(relaunched))
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `nothing but the app-built intent is left of a share`() {
        val hostile = listOf(share(), share(id = null)).map { intent ->
            intent
                // setData alone would clear the type.
                .setDataAndType("de.tum.cit.ase.artemis://oauth2callback?code=attacker".toUri(), "text/plain")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("push_communication_tap_kind", "CONVERSATION")
                .putExtra("push_communication_tap_id", 11L)
                .putExtra("push_communication_tap_notification_id", 7)
                .putExtra("push_communication_tap_course_id", 3L)
                .apply { clipData = ClipData.newRawUri("file", "content://other.app/secret".toUri()) }
        }

        val (valid, withoutShortcut) = hostile.map { sanitise(it) }
        assertConversationLink(valid)
        assertPickerLink(withoutShortcut)
        listOf(valid, withoutShortcut).forEach { result ->
            assertNull(CommunicationNotificationTap.consume(result))
            assertEquals(0, result.flags)
        }
    }

    @Test
    fun `a share without a shortcut waits for its conversation to be picked`() {
        val cases = mapOf(
            "text" to share(text = " Shared ", id = null) to entry("Shared"),
            "image" to shareImage(id = null) to entry("", imageUri),
            "files" to shareFiles(id = null) to entry("", files(3))
        )
        cases.forEach { (caseAndIntent, expected) ->
            val (case, intent) = caseAndIntent
            assertPickerLink(sanitise(intent))
            assertEquals(case, expected, shares.state.value.requests.last().entry)
        }
        assertNothingHandedOver("no shortcut")
    }

    @Test
    fun `the picker link names the request by an id that is not the shortcut`() {
        val result = sanitise(share(id = null))

        val requestId = shares.state.value.requests.single().id
        assertEquals("share-picker", result.data?.host)
        assertEquals(requestId, result.data?.getQueryParameter("request"))
        assertTrue(requestId.matches(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")))
    }

    @Test
    fun `the same share twice waits as two requests`() {
        sanitise(share(id = null))
        sanitise(share(id = null))

        val requests = shares.state.value.requests
        assertEquals(2, requests.size)
        assertEquals(requests[0].entry, requests[1].entry)
        assertTrue(requests[0].id != requests[1].id)
    }

    @Test
    fun `a share without a shortcut is not added again by a recreated activity or the recents`() {
        assertAppOpened(sanitise(share(id = null), isRecreated = true), "recreated")
        assertAppOpened(sanitise(shareFiles(id = null).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)), "recents")

        assertEquals(emptyList<PendingConversationShares.PendingRequest>(), shares.state.value.requests)
    }

    @Test
    fun `an invalid share without a shortcut only opens the app`() {
        registerOwnProvider("own.files")
        val invalid = mapOf(
            "blank text" to share(text = " ", id = null),
            "svg" to shareImage(type = "image/svg+xml", id = null),
            "own files" to shareImage(stream = "content://own.files/secret.png".toUri(), id = null),
            "null element" to shareFiles(streams = files(2) + null, id = null)
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertEquals(case, emptyList<PendingConversationShares.PendingRequest>(), shares.state.value.requests)
        }
    }

    @Test
    fun `a share without a shortcut while logged out only opens the app`() {
        runBlocking { sessions.logout() }

        assertAppOpened(sanitise(share(id = null)), "logged out")
        assertEquals(emptyList<PendingConversationShares.PendingRequest>(), shares.state.value.requests)
    }

    @Test
    fun `a request is stamped with the current session, which a renewal of the login keeps`() {
        sanitise(share(text = "First", id = null))
        runBlocking { sessions.renew() }
        sanitise(share(text = "Second", id = null))
        val next = signInAgain()
        sanitise(share(text = "Third", id = null))

        assertEquals(listOf(token, token, next), shares.state.value.requests.map { it.entry.token })
    }

    /**
     * @return the new session of the same account.
     */
    private fun signInAgain(): SessionToken = runBlocking {
        sessions.logout()
        sessions.login("ge12abc").token
    }

    @Test
    fun `an intent that is no share stays as it is`() {
        val view = Intent(Intent.ACTION_VIEW, "artemis://courses/3".toUri()).putExtra("extra", 1)

        assertSame(view, sanitise(view))
    }

    @Test
    fun `a shared image opens the conversation and is handed over`() {
        val types = listOf("image/png", "image/jpeg", "image/gif", "image/*", "IMAGE/PNG")
        types.forEach { type ->
            assertConversationLink(sanitise(shareImage(type = type)))
            assertEquals(type, entry("", imageUri), shares.take(key, token))
        }
    }

    @Test
    fun `text that comes along with an image is handed over with it`() {
        assertConversationLink(sanitise(shareImage(text = " Caption ")))
        assertEquals(mapOf(key to listOf(entry("Caption", imageUri))), shares.state.value.entries)
    }

    @Test
    fun `an invalid image only opens the app`() {
        registerOwnProvider("own.files")
        val invalid = mapOf(
            "svg" to shareImage(type = "image/svg+xml"),
            "zip" to shareImage(type = "application/zip"),
            "video" to shareImage(type = "video/mp4"),
            "no stream" to shareImage(stream = null, text = "Caption"),
            "stream no uri" to shareImage(stream = Intent()),
            "file" to shareImage(stream = "file:///data/data/${context.packageName}/files/secret.png".toUri()),
            "web address" to shareImage(stream = "https://artemis.example.com/image.png".toUri()),
            "no authority" to shareImage(stream = "content:///image.png".toUri()),
            "only a user" to shareImage(stream = "content://10@/image.png".toUri()),
            "own files" to shareImage(stream = "content://own.files/secret.png".toUri()),
            "own files of a user" to shareImage(stream = "content://0@own.files/secret.png".toUri()),
            "own files encoded" to shareImage(stream = "content://0%40own.files/secret.png".toUri())
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertEquals(case, emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
        }
    }

    @Test
    fun `an image is not handed over again by a recreated activity or the recents`() {
        assertConversationLink(sanitise(shareImage(), isRecreated = true))
        assertConversationLink(sanitise(shareImage().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `an image that cannot be read from the share only opens the app`() {
        @Suppress("DEPRECATION")
        val unreadable = object : Intent(shareImage()) {
            @Deprecated("Deprecated in Java")
            override fun <T : Parcelable?> getParcelableExtra(name: String?): T = throw BadParcelableException("unknown class")
            override fun <T : Any?> getParcelableExtra(name: String?, clazz: Class<T>): T = throw BadParcelableException("unknown class")
        }

        assertAppOpened(sanitise(unreadable), "bad parcel")
    }

    @Test
    fun `a shared pdf opens the conversation and is handed over`() {
        val pdfUri = "content://com.android.providers.downloads.documents/document/7".toUri()
        listOf("application/pdf", "APPLICATION/PDF").forEach { type ->
            assertConversationLink(sanitise(shareImage(stream = pdfUri, text = " Notes ", type = type)))
            assertEquals(type, entry("Notes", pdfUri), shares.take(key, token))
        }
    }

    @Test
    fun `a pdf shared with a wildcard type is handed over`() {
        val pdfUri = "content://com.android.providers.downloads.documents/document/7".toUri()
        // The type is only a hint for the routing, the conversation decides by the content.
        listOf("*/*", "application/*", "image/*").forEach { type ->
            assertConversationLink(sanitise(shareImage(stream = pdfUri, type = type)))
            assertEquals(type, entry("", pdfUri), shares.take(key, token))
        }
    }

    @Test
    fun `a text share without text only opens the app`() {
        assertAppOpened(sanitise(share(text = null).putExtra(Intent.EXTRA_STREAM, imageUri)), "stream without text")
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `the manifest and the share target advertise the same explicit types`() {
        assertEquals(ShareToConversationIntake.SHARE_MIME_TYPES, sendFilter().typesIterator().asSequence().toSet())
        assertEquals(ShareToConversationIntake.SHARE_MIME_TYPES, shareTargetTypes())
    }

    @Test
    fun `the manifest filter matches single, multiple, wildcard and mixed shares`() {
        val filter = sendFilter()
        val matching = listOf(
            "text/plain", "image/png", "image/jpeg", "image/gif", "application/pdf", "image/*", "application/*", "*/*"
        )
        listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE).forEach { action ->
            matching.forEach { type ->
                assertTrue("$action $type", filter.match(action, type, null, null, setOf(Intent.CATEGORY_DEFAULT), "test") >= 0)
            }
            listOf("video/mp4", "audio/*", "application/zip", "image/svg+xml").forEach { type ->
                assertTrue("$action $type", filter.match(action, type, null, null, setOf(Intent.CATEGORY_DEFAULT), "test") < 0)
            }
        }
    }

    @Test
    fun `several shared files are handed over in their order`() {
        val files = files(3) + "content://com.android.providers.downloads.documents/document/7".toUri()
        listOf("image/*", "*/*", "application/*", "image/png", "application/pdf").forEach { type ->
            assertConversationLink(sanitise(shareFiles(streams = files, type = type)))
            assertEquals(type, entry("", files), shares.take(key, token))
        }
    }

    @Test
    fun `text that comes along with several files is handed over with them`() {
        assertConversationLink(sanitise(shareFiles(text = " Caption ")))
        assertEquals(entry("Caption", files(3)), shares.take(key, token))

        // Some apps share one text per file.
        val texts = shareFiles().putCharSequenceArrayListExtra(Intent.EXTRA_TEXT, arrayListOf<CharSequence>(" First ", " ", "Second"))
        assertConversationLink(sanitise(texts))
        assertEquals(entry("First\n\nSecond", files(3)), shares.take(key, token))
    }

    @Test
    fun `all files of a long multi-share are handed over to the queue`() {
        assertConversationLink(sanitise(shareFiles(streams = files(12))))

        // The queue keeps the first ten and knows that there were more.
        assertEquals(entry("", files(10), isCut = true), shares.take(key, token))
    }

    @Test
    fun `a multi-share with one own or file uri only opens the app`() {
        registerOwnProvider("own.files")
        val invalid = mapOf(
            "own files" to "content://own.files/secret.png".toUri(),
            "own files of a user" to "content://0@own.files/secret.png".toUri(),
            "file" to "file:///data/data/${context.packageName}/files/secret.png".toUri(),
            "web address" to "https://artemis.example.com/image.png".toUri(),
            "no authority" to "content:///image.png".toUri()
        )
        invalid.forEach { (case, uri) ->
            assertAppOpened(sanitise(shareFiles(streams = files(2) + uri + files(1))), case)
            assertNothingHandedOver(case)
        }
    }

    @Test
    fun `an own uri beyond the tenth file also rejects the share`() {
        registerOwnProvider("own.files")

        assertAppOpened(sanitise(shareFiles(streams = files(10) + "content://own.files/secret.png".toUri())), "eleventh")
        assertNothingHandedOver("eleventh")
    }

    @Test
    @Config(sdk = [30, 33, 34])
    fun `a stream list with a null, a non-uri element or another type only opens the app`() {
        val invalid = mapOf(
            "null element" to shareFiles(streams = files(2) + null),
            "non-uri element" to shareFiles(streams = files(2) + Intent()),
            "empty list" to shareFiles(streams = emptyList()),
            "single uri" to shareFiles(streams = emptyList()).putExtra(Intent.EXTRA_STREAM, imageUri),
            "string list" to shareFiles(streams = emptyList())
                .putStringArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(imageUri.toString())),
            "no stream" to shareFiles(text = "Caption").apply { removeExtra(Intent.EXTRA_STREAM) },
            "other type" to shareFiles(type = "video/mp4")
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertNothingHandedOver(case)
        }
    }

    @Test
    fun `a text list with a non-text element only opens the app`() {
        val invalid = mapOf(
            "null element" to shareFiles().putCharSequenceArrayListExtra(Intent.EXTRA_TEXT, arrayListOf<CharSequence?>("a", null)),
            "number element" to shareFiles().putExtra(Intent.EXTRA_TEXT, arrayListOf<Any>("a", 5))
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertNothingHandedOver(case)
        }
    }

    @Test
    fun `a multi-share whose stream list cannot be unparcelled only opens the app`() {
        @Suppress("DEPRECATION")
        val unreadable = object : Intent(shareFiles()) {
            @Deprecated("Deprecated in Java")
            override fun <T : Parcelable?> getParcelableArrayListExtra(name: String?): ArrayList<T> =
                throw BadParcelableException("unknown class")
            override fun <T : Any?> getParcelableArrayListExtra(name: String?, clazz: Class<out T>): ArrayList<T> =
                throw BadParcelableException("unknown class")
        }

        assertAppOpened(sanitise(unreadable), "bad parcel")
        assertNothingHandedOver("bad parcel")
    }

    @Test
    fun `a share is stamped with the current session`() {
        val next = signInAgain()
        sanitise(share())
        sanitise(shareFiles())

        assertEquals(listOf(next, next), shares.state.value.entries[key]?.map { it.token })
    }

    @Test
    fun `a multi-share is not handed over again by a recreated activity or the recents`() {
        assertConversationLink(sanitise(shareFiles(), isRecreated = true))
        assertConversationLink(sanitise(shareFiles().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        assertNothingHandedOver("redelivered")
    }

    @Test
    fun `nothing but the app-built intent is left of a multi-share`() {
        val hostile = listOf(shareFiles(), shareFiles(id = null)).map { intent ->
            intent
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("push_communication_tap_kind", "CONVERSATION")
                .putExtra("push_communication_tap_id", 11L)
                .putExtra("push_communication_tap_notification_id", 7)
                .putExtra("push_communication_tap_course_id", 3L)
                .apply { clipData = ClipData.newRawUri("file", "content://other.app/secret".toUri()) }
        }

        val (valid, withoutShortcut) = hostile.map { sanitise(it) }
        assertConversationLink(valid)
        assertPickerLink(withoutShortcut)
        listOf(valid, withoutShortcut).forEach { result ->
            assertNull(CommunicationNotificationTap.consume(result))
            assertEquals(0, result.flags)
        }
    }

    private fun sendFilter(): IntentFilter =
        shadowOf(context.packageManager)
            .getIntentFiltersForActivity(ComponentName(context, MainActivity::class.java))
            .single { it.hasAction(Intent.ACTION_SEND) }
            .also { assertTrue(it.hasAction(Intent.ACTION_SEND_MULTIPLE)) }

    private fun shareTargetTypes(): Set<String> {
        val types = mutableSetOf<String>()
        context.resources.getXml(R.xml.shortcuts).use { parser ->
            var isInShareTarget = false
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "share-target") isInShareTarget = true
                if (parser.eventType == XmlPullParser.END_TAG && parser.name == "share-target") isInShareTarget = false
                if (isInShareTarget && parser.eventType == XmlPullParser.START_TAG && parser.name == "data") {
                    types += parser.getAttributeValue(ANDROID_NAMESPACE, "mimeType")
                }
            }
        }
        return types
    }

    @Test
    fun `a stream that comes along with text is ignored`() {
        assertConversationLink(sanitise(share().putExtra(Intent.EXTRA_STREAM, imageUri)))
        assertEquals(mapOf(key to listOf(entry("Shared"))), shares.state.value.entries)
    }

    private fun registerOwnProvider(authority: String) {
        shadowOf(context.packageManager).addOrUpdateProvider(ProviderInfo().apply {
            this.authority = authority
            packageName = context.packageName
            name = "OwnProvider"
            applicationInfo = context.applicationInfo
        })
    }

    private fun assertConversationLink(intent: Intent) {
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(3, 11), intent.data.toString())
        assertMainActivityOnly(intent, "conversation link")
    }

    /**
     * The link to the picker of the only waiting request.
     */
    private fun assertPickerLink(intent: Intent) {
        val request = shares.state.value.requests.last()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(CommunicationDeeplinks.ToSharePicker.inAppLink(request.id), intent.data.toString())
        assertMainActivityOnly(intent, "picker link")
    }

    private fun assertAppOpened(intent: Intent, case: String) {
        assertNull(case, intent.action)
        assertNull(case, intent.data)
        assertMainActivityOnly(intent, case)
    }

    private fun assertMainActivityOnly(intent: Intent, case: String) {
        assertEquals(case, MainActivity::class.java.name, intent.component?.className)
        assertEquals(case, context.packageName, intent.component?.packageName)
        assertNull(case, intent.extras)
        assertNull(case, intent.clipData)
        assertNull(case, intent.type)
        assertEquals(case, 0, intent.flags)
    }
}
