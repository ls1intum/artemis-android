package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.app.Notification
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * The images of messages shown in notifications, as files in the cache that the system reads through the file provider
 * of the app. Every build of a notification writes its own file, named after the notification, in the folder of its
 * account, so that the files of an account can be removed with it. A file is only deleted by the one who wrote it or
 * once it is no longer shown, never while another build still uses it.
 */
internal class NotificationImageFiles(private val root: File) {

    /**
     * @return the file, null if it could not be written.
     */
    fun write(accountScope: String, notificationId: Int, bitmap: Bitmap): File? {
        val folder = folderOf(accountScope)
        val file = File(folder, "$notificationId-${UUID.randomUUID()}.jpg")
        val partial = File(folder, "${file.name}.tmp")
        return try {
            if (!folder.isDirectory && !folder.mkdirs()) return null
            partial.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
            // Renamed once it is complete, so that the system never reads half a file.
            if (partial.renameTo(file)) file else null
        } catch (_: IOException) {
            null
        } finally {
            partial.delete()
        }
    }

    /**
     * A file for another writer, e.g. the worker that renders a pdf: the partial file is written there and only then
     * published, see [publish].
     * @return the partial file in the folder of the account, null if the folder could not be created.
     */
    fun newPartial(accountScope: String, notificationId: Int): File? {
        val folder = folderOf(accountScope)
        if (!folder.isDirectory && !folder.mkdirs()) return null
        return File(folder, "$notificationId-${UUID.randomUUID()}.jpg$PARTIAL_SUFFIX")
    }

    /**
     * Renames a complete partial file of [newPartial] to the name the system reads.
     * @return the file, null if it could not be renamed.
     */
    fun publish(partial: File): File? {
        if (!partial.name.endsWith(PARTIAL_SUFFIX)) return null
        val file = File(partial.parentFile, partial.name.removeSuffix(PARTIAL_SUFFIX))
        return if (partial.length() > 0L && partial.renameTo(file)) file else null
    }

    fun deleteAccount(accountScope: String) {
        folderOf(accountScope).deleteRecursively()
    }

    /**
     * Deletes files that are older than a week and no longer in use, e.g. left over when the process ended or replaced
     * after a restart. Files in [inUse] and the files that the [shown] notifications show are kept, a build in
     * progress has a newer file.
     */
    fun prune(now: Long, inUse: Collection<File>, shown: List<Notification>) {
        val keptNames = inUse.map { file -> file.name }.toSet() + shown.flatMap(::shownFileNames)
        root.listFiles()?.forEach { folder ->
            folder.listFiles()?.forEach { file ->
                val isOld = now - file.lastModified() > MAX_AGE_MILLIS
                if (isOld && file.name !in keptNames) file.delete()
            }
        }
    }

    /**
     * The names of the files whose content uris the messages of the notification show.
     */
    private fun shownFileNames(notification: Notification): List<String> =
        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
            ?.messages
            .orEmpty()
            .mapNotNull { message -> message.dataUri?.lastPathSegment }

    private fun folderOf(accountScope: String): File = File(root, folderName(accountScope))

    companion object {
        const val FOLDER = "notification_images"

        /**
         * The name of the folder of an account, which does not reveal the account.
         */
        fun folderName(accountScope: String): String = MessageDigest.getInstance("SHA-256")
            .digest(accountScope.toByteArray())
            .joinToString("") { byte -> "%02x".format(byte) }

        private const val JPEG_QUALITY = 85

        private const val PARTIAL_SUFFIX = ".tmp"

        private const val MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
