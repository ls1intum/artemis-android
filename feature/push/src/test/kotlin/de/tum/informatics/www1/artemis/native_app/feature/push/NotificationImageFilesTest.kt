package de.tum.informatics.www1.artemis.native_app.feature.push

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import kotlin.test.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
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
        val replaced = assertNotNull(files.write(7, bitmap()))
        val shownFile = assertNotNull(files.write(7, bitmap()))
        val weekAgo = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000
        replaced.setLastModified(weekAgo)
        shownFile.setLastModified(weekAgo)

        files.prune(now = System.currentTimeMillis(), inUse = emptyList(), shown = listOf(notificationShowing(shownFile)))

        assertFalse(replaced.exists())
        assertTrue(shownFile.exists())
    }

    @Test
    fun `a recent file is kept`() {
        val recent = assertNotNull(files.write(7, bitmap()))

        files.prune(now = System.currentTimeMillis(), inUse = emptyList(), shown = emptyList())

        assertTrue(recent.exists())
    }

    @Test
    fun `the end of the session deletes all files, the next session writes again`() {
        val file = assertNotNull(files.write(7, bitmap()))
        val partial = assertNotNull(files.newPartial(8)).apply { writeText("half a preview") }

        files.deleteAll()

        assertFalse(file.exists())
        assertFalse(partial.exists())
        assertNull(files.publish(partial))
        assertTrue(assertNotNull(files.write(9, bitmap())).isFile)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `transparent parts of an image become white`() {
        val transparent = createBitmap(16, 16).apply { eraseColor(Color.TRANSPARENT) }

        val written = assertNotNull(files.write(7, transparent))

        assertEquals(Color.WHITE, BitmapFactory.decodeFile(written.path).getPixel(8, 8))
    }

    private fun notificationShowing(file: File) = NotificationCompat.Builder(context, "channel")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setStyle(
            NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build()).addMessage(
                NotificationCompat.MessagingStyle.Message("text", 0L, Person.Builder().setName("Other").build())
                    .setData("image/jpeg", "content://provider/cache/notification_images/${file.name}".toUri())
            )
        )
        .build()

    private fun bitmap(): Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
}
