package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

object LectureDeeplinks {

    object ToLectureOverview : ArtemisDeeplink() {
        override val path = "courses/{courseId}/lectures"
        override val type = Type.IN_APP_AND_WEB
    }

    object ToLecture : ArtemisDeeplink() {
        override val path = "courses/{courseId}/lectures/{lectureId}?lectureUnitId={lectureUnitId}&attachmentId={attachmentId}&page={page}"
        override val type = Type.IN_APP_AND_WEB

        fun markdownLink(courseId: Long, lectureId: Long): String {
            return "/courses/$courseId/lectures/$lectureId"
        }

        fun inAppLink(courseId: Long, lectureId: Long): String {
            return "$IN_APP_HOST/courses/$courseId/lectures/$lectureId"
        }
    }

    /**
     * The web client names the lecture unit "unit" in the query.
     */
    object ToLectureWithUnit : ArtemisDeeplink() {
        override val path = "courses/{courseId}/lectures/{lectureId}?unit={lectureUnitId}&page={page}"
        override val type = Type.IN_APP_AND_WEB
    }

    object ToLectureWithUnitCourseAgnostic : ArtemisDeeplink() {
        override val path = "lectures/{lectureId}?unit={lectureUnitId}&page={page}"
        override val type = Type.ONLY_IN_APP
    }

    object ToLectureUnit : ArtemisDeeplink() {
        override val path = "courses/{courseId}/lectures/{lectureId}/lecture-units/{lectureUnitId}?page={page}"
        override val type = Type.IN_APP_AND_WEB
    }

    object ToLectureMediaReference : ArtemisDeeplink() {
        override val path = "courses/{courseId}/lecture-media?referenceType={referenceType}&reference={reference}"
        override val type = Type.ONLY_IN_APP
    }

    object ToLectureCourseAgnostic : ArtemisDeeplink() {
        override val path = "lectures/{lectureId}?lectureUnitId={lectureUnitId}&attachmentId={attachmentId}&page={page}"
        override val type = Type.ONLY_IN_APP
    }
}