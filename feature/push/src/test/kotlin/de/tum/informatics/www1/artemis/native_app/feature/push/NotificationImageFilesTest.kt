package de.tum.informatics.www1.artemis.native_app.feature.push

import android.content.Context
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NotificationImageFilesTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val files = NotificationImageFiles(File(context.cacheDir, NotificationImageFiles.FOLDER))

    @Test
    fun `an old file replaced after a restart is pruned, the shown one is kept`() {
        // After a restart the app does not know which file it posted, the notification is built again with a new one.
        val replaced = assertNotNull(files.write("scope", 7, bitmap()))
        val shownFile = assertNotNull(files.write("scope", 7, bitmap()))
        val weekAgo = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000
        replaced.setLastModified(weekAgo)
        shownFile.setLastModified(weekAgo)

        files.prune(now = System.currentTimeMillis(), inUse = emptyList(), shown = listOf(notificationShowing(shownFile)))

        assertFalse(replaced.exists())
        assertTrue(shownFile.exists())
    }

    @Test
    fun `a recent file is kept`() {
        val recent = assertNotNull(files.write("scope", 7, bitmap()))

        files.prune(now = System.currentTimeMillis(), inUse = emptyList(), shown = emptyList())

        assertTrue(recent.exists())
    }

    private fun notificationShowing(file: File) = NotificationCompat.Builder(context, "channel")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setStyle(
            NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build()).addMessage(
                NotificationCompat.MessagingStyle.Message("text", 0L, Person.Builder().setName("Other").build())
                    .setData("image/jpeg", "content://provider/cache/notification_images/x/${file.name}".toUri())
            )
        )
        .build()

    private fun bitmap(): Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
}
