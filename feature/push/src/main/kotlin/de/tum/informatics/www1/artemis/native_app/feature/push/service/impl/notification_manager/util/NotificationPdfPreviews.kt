package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import java.io.File

/**
 * Renders the first page of a pdf of the server as the preview of a notification.
 */
internal interface NotificationPdfPreviews {

    /**
     * @param accountScope the account the notification belongs to, see [deleteAccount].
     * @param path a path or address of the pdf as the server sends it.
     * @param output the partial file to write the preview to, a jpeg.
     * @return true if [output] holds the complete preview, false if it is no pdf of the server or it could not be
     * rendered.
     */
    suspend fun render(accountScope: String, path: String, output: File): Boolean

    /**
     * Ends the renders of the account, which then give no preview, and deletes its downloaded pdfs.
     */
    fun deleteAccount(accountScope: String)
}
