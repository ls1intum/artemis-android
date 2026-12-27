package de.tum.informatics.www1.artemis.native_app.feature.iris.citation

import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource

/**
 * A source Iris names in an answer, written as `[cite:TYPE:ID:PAGE:START:END:KEYWORD:SUMMARY]` with an optional version.
 * Read in the same way as in the web client, so that all clients show the same sources for the same answer.
 */
data class IrisCitation(
    val kind: Kind,
    val entityId: String,
    val title: String,
    val summary: String,
    val page: Int?,
    /** Whether the source was tied to a version of the material. */
    val isPinned: Boolean,
    val attachmentVersion: Int?,
    /** Only a page or a start time can be opened. */
    val hasPosition: Boolean
) {
    enum class Kind {
        Slide,
        Video,
        Faq,
        Other
    }

    /**
     * The lecture unit, null for an FAQ: its id can be the same as that of a lecture unit.
     */
    fun lectureUnit(sources: Map<Long, IrisCitationSource>): IrisCitationSource? =
        if (kind == Kind.Faq) null else entityId.toLongOrNull()?.let { sources[it] }

    /**
     * @param currentVersion the version of the slides on the server, null if unknown. The page of another version may
     * show something else, so only the unit is opened then.
     */
    fun destination(source: IrisCitationSource, currentVersion: Int?): IrisDestination.LectureUnit {
        val isPageValid = !isPinned || (attachmentVersion != null && attachmentVersion == currentVersion)
        return IrisDestination.LectureUnit(
            courseId = source.courseId,
            lectureId = source.lectureId,
            lectureUnitId = source.entityId,
            page = page.takeIf { kind == Kind.Slide && isPageValid }
        )
    }

    internal companion object {
        // The same as CITATION_REGEX in iris-citation-text.model.ts of the web client.
        val MARKER = Regex("""\[cite:([LF]):([^:\[\]]+):((?:[^:\[\]]*:){4}[^\[\]]*)]""")
        private val VERSION = Regex("""v([at])([0-9]+)""")

        fun of(marker: MatchResult): IrisCitation {
            val (type, id, body) = marker.destructured
            val allFields = body.split(':')
            // Only a sixth field can be a version. Without that, a summary that ends like one would be cut.
            val version = if (allFields.size >= 6) VERSION.matchEntire(allFields.last()) else null
            val fields = if (version == null) allFields else allFields.dropLast(1)
            val (page, start, end) = fields
            return IrisCitation(
                kind = when {
                    type == "F" -> Kind.Faq
                    start.isNotEmpty() || end.isNotEmpty() -> Kind.Video
                    page.isNotEmpty() -> Kind.Slide
                    else -> Kind.Other
                },
                entityId = id,
                title = fields[3].trim(),
                summary = fields.drop(4).joinToString(":").trim(),
                page = page.toIntOrNull()?.takeIf { it > 0 },
                isPinned = version != null,
                attachmentVersion = version?.takeIf { it.groupValues[1] == "a" }?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it > 0 },
                hasPosition = page.isNotEmpty() || start.isNotEmpty()
            )
        }
    }
}
