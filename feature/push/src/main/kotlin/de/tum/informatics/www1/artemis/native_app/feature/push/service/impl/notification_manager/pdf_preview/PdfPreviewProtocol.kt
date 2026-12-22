package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview

/**
 * The messages between the app and [PdfPreviewService]. A request carries the id of its operation, the pdf to read and
 * the file to write the preview to, a reply the id of the operation and whether the preview was written.
 */
internal object PdfPreviewProtocol {

    const val MSG_RENDER = 1

    const val MSG_RESULT = 2

    const val KEY_OPERATION = "operation"

    const val KEY_PDF = "pdf"

    const val KEY_OUTPUT = "output"

    const val RESULT_FAILED = 0

    const val RESULT_OK = 1

    /**
     * The time a render may take, the worker ends itself and the app gives up after it.
     */
    const val DEADLINE_MILLIS = 8_000L
}
