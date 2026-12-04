package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfFile

class HorizontalPdfReaderState(
    pdfFile: PdfFile,
    isZoomEnabled: Boolean = false
) : PdfReaderState(pdfFile, isZoomEnabled) {

    companion object {
        val Saver: Saver<HorizontalPdfReaderState, *> = listSaver(
            save = { state ->
                listOf(
                    state.pdfFile.url,
                    state.pdfFile.authToken,
                    state.pdfFile.filename,
                    state.pdfFile.serverUrl,
                    state.isZoomEnabled
                )
            },
            restore = { restoredList ->
                val pdfFile = PdfFile(
                    url = restoredList[0] as String,
                    authToken = restoredList[1] as String,
                    filename = restoredList[2] as String,
                    serverUrl = restoredList[3] as String,
                )
                val isZoomEnabled = restoredList[4] as Boolean

                HorizontalPdfReaderState(
                    pdfFile = pdfFile,
                    isZoomEnabled = isZoomEnabled
                )
            }
        )
    }
}

@Composable
fun rememberHorizontalPdfReaderState(
    pdfFile: PdfFile,
    isZoomEnabled: Boolean = true,
): HorizontalPdfReaderState {
    return rememberSaveable(saver = HorizontalPdfReaderState.Saver) {
        HorizontalPdfReaderState(pdfFile, isZoomEnabled)
    }
}

