package de.tum.informatics.www1.artemis.native_app.android.ui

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
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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

    private val scope = notificationAccountScope("ge12abc", serverUrl)

    private val shortcutId = "conversation-$scope-3-11"

    private val authentication = MutableStateFlow<AccountService.AuthenticationData>(
        AccountService.AuthenticationData.LoggedIn("token", "ge12abc")
    )

    private val shares = PendingConversationShares()

    private val intake = ShareToConversationIntake(
        accountService = object : AccountService {
            override val authenticationData: Flow<AccountService.AuthenticationData> = authentication
            override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = Unit
            override suspend fun logout() = Unit
        },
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

    private fun entry(text: String, image: Uri? = null) =
        PendingConversationShares.Entry(text, image, serverUrl, "ge12abc")

    private fun sanitise(intent: Intent, isRecreated: Boolean = false) = intake.sanitise(context, intent, isRecreated)

    @Test
    fun `a share to a conversation opens it and hands over the text`() {
        val result = sanitise(share(text = "  Shared text \n"))

        assertConversationLink(result)
        assertEquals(mapOf(key to listOf(entry("Shared text"))), shares.entries.value)
    }

    @Test
    fun `a second share while the app runs waits behind the first`() {
        sanitise(share(text = "First"))
        // onNewIntent of the running activity.
        val result = sanitise(share(text = "Second"), isRecreated = false)

        assertConversationLink(result)
        assertEquals(listOf(entry("First"), entry("Second")), shares.entries.value[key])
    }

    @Test
    fun `an invalid share only opens the app`() {
        val invalid = mapOf(
            "other type" to share(type = "text/html"),
            "no type" to share(type = null),
            "no text" to share(text = null),
            "blank text" to share(text = " \n\t "),
            "no shortcut" to share(id = null),
            "shortcut id no string" to share(id = null).putExtra(Intent.EXTRA_SHORTCUT_ID, 5),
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
            "other account" to share(id = "conversation-${notificationAccountScope("other", serverUrl)}-3-11"),
            "other server" to share(id = "conversation-${notificationAccountScope("ge12abc", "https://other.example.com")}-3-11")
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertEquals(case, emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
        }
    }

    @Test
    fun `a share while logged out only opens the app`() {
        authentication.value = AccountService.AuthenticationData.NotLoggedIn

        assertAppOpened(sanitise(share()), "logged out")
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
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
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
    }

    @Test
    fun `a long text is cut without splitting a character`() {
        val emoji = "\uD83D\uDE00"

        sanitise(share(text = "a".repeat(4999) + emoji))

        assertEquals("a".repeat(4999), shares.entries.value[key]?.single()?.text)
    }

    @Test
    fun `a recreated activity replaces the share without handing over its text again`() {
        assertConversationLink(sanitise(share(), isRecreated = true))
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
    }

    @Test
    fun `a launch from the recents replaces the share without handing over its text again`() {
        val relaunched = share().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertConversationLink(sanitise(relaunched))
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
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

        val (valid, invalid) = hostile.map { sanitise(it) }
        assertConversationLink(valid)
        assertAppOpened(invalid, "hostile without shortcut")
        listOf(valid, invalid).forEach { result ->
            assertNull(CommunicationNotificationTap.consume(result))
            assertEquals(0, result.flags)
        }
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
            assertEquals(type, entry("", imageUri), shares.take(key))
        }
    }

    @Test
    fun `text that comes along with an image is handed over with it`() {
        assertConversationLink(sanitise(shareImage(text = " Caption ")))
        assertEquals(mapOf(key to listOf(entry("Caption", imageUri))), shares.entries.value)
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
            "own files encoded" to shareImage(stream = "content://0%40own.files/secret.png".toUri()),
            "no shortcut" to shareImage(id = null)
        )
        invalid.forEach { (case, intent) ->
            assertAppOpened(sanitise(intent), case)
            assertEquals(case, emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
        }
    }

    @Test
    fun `an image is not handed over again by a recreated activity or the recents`() {
        assertConversationLink(sanitise(shareImage(), isRecreated = true))
        assertConversationLink(sanitise(shareImage().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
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
            assertEquals(type, entry("Notes", pdfUri), shares.take(key))
        }
    }

    @Test
    fun `a pdf shared with a wildcard type is handed over`() {
        val pdfUri = "content://com.android.providers.downloads.documents/document/7".toUri()
        // The type is only a hint for the routing, the conversation decides by the content.
        listOf("*/*", "application/*", "image/*").forEach { type ->
            assertConversationLink(sanitise(shareImage(stream = pdfUri, type = type)))
            assertEquals(type, entry("", pdfUri), shares.take(key))
        }
    }

    @Test
    fun `a text share without text only opens the app`() {
        assertAppOpened(sanitise(share(text = null).putExtra(Intent.EXTRA_STREAM, imageUri)), "stream without text")
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.entries.value)
    }

    @Test
    fun `the manifest and the share target advertise the same explicit types`() {
        assertEquals(ShareToConversationIntake.SHARE_MIME_TYPES, sendFilter().typesIterator().asSequence().toSet())
        assertEquals(ShareToConversationIntake.SHARE_MIME_TYPES, shareTargetTypes())
    }

    @Test
    fun `the manifest filter matches single, wildcard and mixed shares`() {
        val filter = sendFilter()
        val matching = listOf(
            "text/plain", "image/png", "image/jpeg", "image/gif", "application/pdf", "image/*", "application/*", "*/*"
        )
        matching.forEach { type ->
            assertTrue(type, filter.match(Intent.ACTION_SEND, type, null, null, setOf(Intent.CATEGORY_DEFAULT), "test") >= 0)
        }
        listOf("video/mp4", "audio/*", "application/zip", "image/svg+xml").forEach { type ->
            assertTrue(type, filter.match(Intent.ACTION_SEND, type, null, null, setOf(Intent.CATEGORY_DEFAULT), "test") < 0)
        }
    }

    private fun sendFilter(): IntentFilter =
        shadowOf(context.packageManager)
            .getIntentFiltersForActivity(ComponentName(context, MainActivity::class.java))
            .single { it.hasAction(Intent.ACTION_SEND) }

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
        assertEquals(mapOf(key to listOf(entry("Shared"))), shares.entries.value)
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
