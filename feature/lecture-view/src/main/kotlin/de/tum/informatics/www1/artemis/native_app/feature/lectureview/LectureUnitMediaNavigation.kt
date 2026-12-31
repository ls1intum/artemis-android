package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnit
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitAttachmentVideo
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.AttachmentUtil
import de.tum.informatics.www1.artemis.native_app.core.ui.media.*
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments

internal val LectureUnitAttachmentVideo.isPageMedia: Boolean
    get() =
        hasVideo ||
            hasPdf

private val LectureUnitAttachmentVideo.hasPdf: Boolean
    get() =
        attachment?.let {
            (it.studentVersion ?: it.link)
                ?.substringBefore('?')
                ?.substringBefore('#')
                ?.endsWith(".pdf", ignoreCase = true) == true
        } == true

/** Whether the server can merge the PDFs of the units into one. */
internal val List<LectureUnit>.hasCompletePdf: Boolean
    get() =
        filterIsInstance<LectureUnitAttachmentVideo>()
            .any { it.visibleToStudents && it.hasPdf }

internal fun openCompletePdf(
    lecture: Lecture,
    session: ArtemisContext,
    opener: LinkOpener,
) {
    val mergedPdfUrl =
        URLBuilder(session.serverUrl)
            .appendPathSegments(*Api.Core.Files.path)
            .appendPathSegments("attachments", "lectures", lecture.id.toString(), "merge-pdf")
            .buildString()
    opener.openMediaPage(
        MediaPageRequest(
            // Servers before 10.11 ignore the parameter and complete the lecture units when they send the PDF.
            "$mergedPdfUrl?markAsCompleted=false",
            lecture.title,
            "lecture/${lecture.id}/merged",
            mediaPageScope(session),
            MediaPageKind.PDF,
            ShareNotice.COPYRIGHT,
            completionUrl = "$mergedPdfUrl/completion",
        )
    )
}

internal fun openLectureUnitMedia(
    unit: LectureUnitAttachmentVideo,
    lectureId: Long?,
    session: ArtemisContext,
    opener: LinkOpener,
): Boolean {
    val scope = mediaPageScope(session)
    val pdf =
        unit.attachment?.let { attachment ->
            val link = attachment.studentVersion ?: attachment.link.orEmpty()
            val url =
                if (mediaHttpUri(link) != null) link
                else AttachmentUtil.buildOpenAttachmentLink(session.serverUrl, link)
            val source =
                if (attachment.studentVersion != null || !sameMediaOrigin(session.serverUrl, url))
                    url
                else AttachmentUtil.createAttachmentFileUrl(url, attachment.name.orEmpty(), true)
            if (AttachmentUtil.detectAttachmentType(source) == AttachmentUtil.AttachmentType.PDF)
                MediaPageRequest(
                    source,
                    attachment.name.orEmpty(),
                    "lecture/$lectureId/attachment/${attachment.id}",
                    scope,
                    MediaPageKind.PDF,
                    ShareNotice.COPYRIGHT,
                    description = unit.description,
                )
            else null
        }
    if (unit.hasVideo) {
        val url = unit.videoSource.orEmpty()
        val request =
            MediaPageRequest(
                url,
                unit.name.orEmpty(),
                "unit/${unit.id}",
                scope,
                MediaPageKind.VIDEO,
                ShareNotice.COPYRIGHT,
                description = unit.description,
                relatedPdf = pdf,
            )
        return when (classifyMediaSource(url)) {
            MediaSourceKind.INVALID -> false
            MediaSourceKind.WEB -> opener.openLectureProviderPage(request)
            else -> opener.openMediaPage(request)
        }
    }
    return pdf?.let(opener::openMediaPage) ?: false
}
