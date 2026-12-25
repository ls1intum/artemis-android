package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.account

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.FileNotFoundException

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfilePictureFailureTest {

    // The image is read in the background. As in the app, the result has to be handled on the main thread.
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(effectContext = StandardTestDispatcher())

    private val pickedImage = Uri.parse("content://images/1")

    @Test
    fun `a file that is not an image is reported`() {
        shadowOf(compose.activity.contentResolver)
            .registerInputStreamSupplier(pickedImage) { "not an image".byteInputStream() }

        pickImage()

        compose.waitUntil { ShadowToast.getTextOfLatestToast() == "This image could not be read" }
    }

    @Test
    fun `an image that cannot be opened is reported`() {
        shadowOf(compose.activity.contentResolver)
            .registerInputStreamSupplier(pickedImage) { throw FileNotFoundException() }

        pickImage()

        compose.waitUntil { ShadowToast.getTextOfLatestToast() == "This image could not be read" }
    }

    @Test
    fun `an image without access is reported`() {
        shadowOf(compose.activity.contentResolver)
            .registerInputStreamSupplier(pickedImage) { throw SecurityException("no access") }

        pickImage()

        compose.waitUntil { ShadowToast.getTextOfLatestToast() == "This image could not be read" }
    }

    @Test
    fun `a refused deletion is reported`() {
        deletePicture(wasSuccessful = false)

        assertEquals("The photo could not be deleted", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `a successful deletion shows no error`() {
        deletePicture(wasSuccessful = true)

        assertNull(ShadowToast.getTextOfLatestToast())
    }

    private fun pickImage() {
        setContent(Account(username = "ada"), wasDeletionSuccessful = true)
        compose.onNodeWithText("Upload").performClick()
    }

    private fun deletePicture(wasSuccessful: Boolean) {
        setContent(Account(username = "ada", imageUrl = "picture.jpg"), wasSuccessful)
        compose.onNodeWithText("Change").performClick()
        compose.onNodeWithText("Delete photo").performClick()
        compose.waitForIdle()
    }

    private fun setContent(account: Account, wasDeletionSuccessful: Boolean) {
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?
                ) {
                    dispatchResult(requestCode, pickedImage)
                }
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                MaterialTheme {
                    AccountSettingsScreen(
                        accountDataState = DataState.Success(account),
                        passkeys = null,
                        onDeleteProfilePicture = { CompletableDeferred(wasDeletionSuccessful) },
                        onUploadProfilePicture = { CompletableDeferred() },
                        onCreatePasskey = { CompletableDeferred() },
                        onDeletePasskey = { CompletableDeferred() },
                        onLogout = {},
                        onRequestReload = {}
                    )
                }
            }
        }
    }
}
