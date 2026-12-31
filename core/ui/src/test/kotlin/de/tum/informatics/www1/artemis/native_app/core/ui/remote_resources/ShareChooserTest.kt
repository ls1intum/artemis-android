package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@Category(UnitTest::class)
class ShareChooserTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun registerShareTarget(target: ComponentName) {
        val packageManager = shadowOf(context.packageManager)
        packageManager.addActivityIfNotPresent(target)
        packageManager.addIntentFilterForActivity(
            target,
            IntentFilter(Intent.ACTION_SEND).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataType("image/png")
                addDataType("application/pdf")
            }
        )
    }

    @Test
    fun `the chooser of a file does not offer the app itself`() {
        val own = ComponentName(context.packageName, "example.OwnShareActivity")
        registerShareTarget(own)
        registerShareTarget(ComponentName("other.app", "other.app.ShareActivity"))

        for (type in listOf("image/*", "application/pdf")) {
            val uri: Uri = "content://${context.packageName}.fileprovider/cache/file".toUri()
            val share = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)

            val chooser = createFileShareChooser(context, share, "Share")

            val excluded = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ComponentName::class.java)
            assertEquals(listOf(own), excluded?.toList(), type)
            assertEquals(type, chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.type)
        }
    }
}
