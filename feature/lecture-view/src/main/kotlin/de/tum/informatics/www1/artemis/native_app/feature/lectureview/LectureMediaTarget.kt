package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Attachment
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitAttachmentVideo
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnit
import de.tum.informatics.www1.artemis.native_app.core.ui.media.mediaHttpUri
import de.tum.informatics.www1.artemis.native_app.core.ui.media.sameMediaOrigin

internal sealed interface LectureMediaDestination {
    data class Unit(val unit: LectureUnit): LectureMediaDestination
    data class Slides(val attachment: Attachment, val page: Int?): LectureMediaDestination
    data object Missing: LectureMediaDestination
}
internal fun resolveLectureMediaTarget(
    lecture: Lecture,
    visibleUnits: List<LectureUnit>,
    unitId: Long?,
    attachmentId: Int?,
    page: Int?
): LectureMediaDestination {
    if (unitId != null) {
        val unit = visibleUnits.firstOrNull { it.id == unitId } ?: return LectureMediaDestination.Missing
        if (page == null) return LectureMediaDestination.Unit(unit)
        val attachment = (unit as? LectureUnitAttachmentVideo)?.attachment ?: return LectureMediaDestination.Missing
        if (attachment.link.isNullOrBlank() && attachment.studentVersion.isNullOrBlank()) return LectureMediaDestination.Missing
        return LectureMediaDestination.Slides(attachment, page)
    }
    val attachment = (lecture.attachments + visibleUnits.filterIsInstance<LectureUnitAttachmentVideo>().mapNotNull { it.attachment })
        .firstOrNull { it.id == attachmentId } ?: return LectureMediaDestination.Missing
    if (attachment.link.isNullOrBlank() && attachment.studentVersion.isNullOrBlank()) return LectureMediaDestination.Missing
    return LectureMediaDestination.Slides(attachment, page)
}

/**
 * @return the address to open in the browser, or null if this attachment is a file that the app opens or downloads.
 */
internal fun Attachment.externalLink(serverUrl: String): String? {
    val target = studentVersion ?: link.orEmpty()
    val path = mediaHttpUri(target)?.path ?: return null
    if (attachmentType == Attachment.AttachmentType.URL) return target

    val isFile = '.' in path.substringAfterLast('/')
    return target.takeIf { !isFile && !sameMediaOrigin(serverUrl, target) }
}
