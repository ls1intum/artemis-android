package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import java.io.File

/**
 * Renders the first page of a pdf of the server as the preview of a notification.
 */
internal interface NotificationPdfPreviews {

    /**
     * @param token the session the notification belongs to.
     * @param path a path or address of the pdf as the server sends it.
     * @param output the partial file to write the preview to, a jpeg.
     * @return true if [output] holds the complete preview, false if the session has ended, it is no pdf of the server
     * or it could not be rendered.
     */
    suspend fun render(token: SessionToken, path: String, output: File): Boolean

    /**
     * Ends all renders, which then give no preview, and deletes the downloaded pdfs, when the session ends.
     */
    fun deleteAll()
}
