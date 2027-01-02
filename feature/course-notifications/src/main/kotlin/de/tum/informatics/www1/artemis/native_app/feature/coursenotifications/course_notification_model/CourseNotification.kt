package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.R
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder


@Serializable
enum class CourseNotificationType {
    // Communication
    @SerialName("addedToChannelNotification")
    ADDED_TO_CHANNEL_NOTIFICATION,

    @SerialName("channelDeletedNotification")
    CHANNEL_DELETED_NOTIFICATION,

    @SerialName("newAnnouncementNotification")
    NEW_ANNOUNCEMENT_NOTIFICATION,

    @SerialName("newAnswerNotification")
    NEW_ANSWER_NOTIFICATION,

    @SerialName("newMentionNotification")
    NEW_MENTION_NOTIFICATION,

    @SerialName("newPostNotification")
    NEW_POST_NOTIFICATION,

    @SerialName("removedFromChannelNotification")
    REMOVED_FROM_CHANNEL_NOTIFICATION,

    // General
    @SerialName("attachmentChangedNotification")
    ATTACHMENT_CHANGED_NOTIFICATION,

    @SerialName("deregisteredFromTutorialGroupNotification")
    DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION,

    @SerialName("duplicateTestCaseNotification")
    DUPLICATE_TEST_CASE_NOTIFICATION,

    @SerialName("exerciseAssessedNotification")
    EXERCISE_ASSESSED_NOTIFICATION,

    @SerialName("exerciseOpenForPracticeNotification")
    EXERCISE_OPEN_FOR_PRACTICE_NOTIFICATION,

    @SerialName("exerciseUpdatedNotification")
    EXERCISE_UPDATED_NOTIFICATION,

    @SerialName("newCpcPlagiarismCaseNotification")
    NEW_CPC_PLAGIARISM_CASE_NOTIFICATION,

    @SerialName("newExerciseNotification")
    NEW_EXERCISE_NOTIFICATION,

    @SerialName("newManualFeedbackRequestNotification")
    NEW_MANUAL_FEEDBACK_REQUEST_NOTIFICATION,

    @SerialName("newPlagiarismCaseNotification")
    NEW_PLAGIARISM_CASE_NOTIFICATION,

    @SerialName("plagiarismCaseVerdictNotification")
    PLAGIARISM_CASE_VERDICT_NOTIFICATION,

    @SerialName("programmingBuildRunUpdateNotification")
    PROGRAMMING_BUILD_RUN_UPDATE_NOTIFICATION,

    @SerialName("programmingTestCasesChangedNotification")
    PROGRAMMING_TEST_CASES_CHANGED_NOTIFICATION,

    @SerialName("quizExerciseStartedNotification")
    QUIZ_EXERCISE_STARTED_NOTIFICATION,

    @SerialName("registeredToTutorialGroupNotification")
    REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION,

    @SerialName("irisResponseNeedsReviewNotification")
    IRIS_RESPONSE_NEEDS_REVIEW_NOTIFICATION,

    @SerialName("irisResponseNotification")
    IRIS_RESPONSE_NOTIFICATION,

    @SerialName("tutorialGroupAssignedNotification")
    TUTORIAL_GROUP_ASSIGNED_NOTIFICATION,

    @SerialName("tutorialGroupDeletedNotification")
    TUTORIAL_GROUP_DELETED_NOTIFICATION,

    @SerialName("tutorialGroupSessionCancelledNotification")
    TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION,

    @SerialName("tutorialGroupSessionReactivatedNotification")
    TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION,

    @SerialName("tutorialGroupUnassignedNotification")
    TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION,

    /**
     * Anything the server sends that this version does not know. Notification types are added to the
     * server regularly, and they arrive as the values of a map, where an unrecognised name would
     * otherwise abort the whole response rather than just that entry.
     */
    UNKNOWN;

    companion object {
        fun fromString(value: String): CourseNotificationType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: UNKNOWN
    }
}

/**
 * Reads an unrecognised notification type as [CourseNotificationType.UNKNOWN].
 *
 * The generated enum serializer throws on a name it does not know, so a single type added to the
 * server takes down every screen that reads the notification settings. Encoding is unchanged.
 */
object CourseNotificationTypeSerializer : KSerializer<CourseNotificationType> {

    private val generated = CourseNotificationType.entries
        .associateBy { type ->
            CourseNotificationType.serializer().descriptor.getElementName(type.ordinal)
        }

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("CourseNotificationType", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: CourseNotificationType) {
        encoder.encodeString(
            CourseNotificationType.serializer().descriptor.getElementName(value.ordinal)
        )
    }

    override fun deserialize(decoder: Decoder): CourseNotificationType =
        generated[decoder.decodeString()] ?: CourseNotificationType.UNKNOWN
}

@Composable
fun CourseNotificationType.settingsTitle(): String = when (this) {
    CourseNotificationType.ADDED_TO_CHANNEL_NOTIFICATION -> stringResource(R.string.add_channel_settings_name)
    CourseNotificationType.CHANNEL_DELETED_NOTIFICATION -> stringResource(R.string.delete_channel_settings_name)
    CourseNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION -> stringResource(R.string.new_announcement_settings_name)
    CourseNotificationType.NEW_ANSWER_NOTIFICATION -> stringResource(R.string.new_reply_settings_name)
    CourseNotificationType.NEW_MENTION_NOTIFICATION -> stringResource(R.string.new_mention_settings_name)
    CourseNotificationType.NEW_POST_NOTIFICATION -> stringResource(R.string.new_message_settings_name)
    CourseNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION -> stringResource(R.string.remove_channel_settings_name)
    CourseNotificationType.ATTACHMENT_CHANGED_NOTIFICATION -> stringResource(R.string.attachment_changed_settings_name)
    CourseNotificationType.DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION -> stringResource(R.string.tutorial_deregistered_settings_name)
    CourseNotificationType.DUPLICATE_TEST_CASE_NOTIFICATION -> stringResource(R.string.duplicate_test_settings_name)
    CourseNotificationType.EXERCISE_ASSESSED_NOTIFICATION -> stringResource(R.string.exercise_assessed_settings_name)
    CourseNotificationType.EXERCISE_OPEN_FOR_PRACTICE_NOTIFICATION -> stringResource(R.string.exercise_open_for_practice_settings_name)
    CourseNotificationType.EXERCISE_UPDATED_NOTIFICATION -> stringResource(R.string.exercise_updated_settings_name)
    CourseNotificationType.NEW_CPC_PLAGIARISM_CASE_NOTIFICATION -> stringResource(R.string.new_similarity_settings_name)
    CourseNotificationType.NEW_EXERCISE_NOTIFICATION -> stringResource(R.string.exercise_released_settings_name)
    CourseNotificationType.NEW_MANUAL_FEEDBACK_REQUEST_NOTIFICATION -> stringResource(R.string.feedback_request_settings_name)
    CourseNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION -> stringResource(R.string.new_plagiarism_settings_name)
    CourseNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION -> stringResource(R.string.plagiarism_verdict_settings_name)
    CourseNotificationType.PROGRAMMING_BUILD_RUN_UPDATE_NOTIFICATION -> stringResource(R.string.build_update_settings_name)
    CourseNotificationType.PROGRAMMING_TEST_CASES_CHANGED_NOTIFICATION -> stringResource(R.string.test_case_changed_settings_name)
    CourseNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION -> stringResource(R.string.quiz_started_settings_name)
    CourseNotificationType.REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION -> stringResource(R.string.tutorial_registered_settings_name)
    CourseNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION -> stringResource(R.string.tutorial_assigned_settings_name)
    CourseNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION -> stringResource(R.string.tutorial_deleted_settings_name)
    CourseNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION -> stringResource(R.string.tutorial_session_cancelled_settings_name)
    CourseNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION -> stringResource(R.string.tutorial_session_reactivated_settings_name)
    CourseNotificationType.TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION -> stringResource(R.string.tutorial_unassigned_settings_name)
    CourseNotificationType.IRIS_RESPONSE_NEEDS_REVIEW_NOTIFICATION -> stringResource(R.string.iris_response_needs_review_settings_name)
    CourseNotificationType.IRIS_RESPONSE_NOTIFICATION -> stringResource(R.string.iris_response_settings_name)
    CourseNotificationType.UNKNOWN -> ""
}

@Composable
fun CourseNotificationType.settingsDescription(): String = when (this) {
    CourseNotificationType.ADDED_TO_CHANNEL_NOTIFICATION -> stringResource(R.string.add_channel_settings_description)
    CourseNotificationType.CHANNEL_DELETED_NOTIFICATION -> stringResource(R.string.delete_channel_settings_description)
    CourseNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION -> stringResource(R.string.new_announcement_settings_description)
    CourseNotificationType.NEW_ANSWER_NOTIFICATION -> stringResource(R.string.new_reply_settings_description)
    CourseNotificationType.NEW_MENTION_NOTIFICATION -> stringResource(R.string.new_mention_settings_description)
    CourseNotificationType.NEW_POST_NOTIFICATION -> stringResource(R.string.new_message_settings_description)
    CourseNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION -> stringResource(R.string.remove_channel_settings_description)
    CourseNotificationType.ATTACHMENT_CHANGED_NOTIFICATION -> stringResource(R.string.attachment_changed_settings_description)
    CourseNotificationType.DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION -> stringResource(R.string.tutorial_deregistered_settings_description)
    CourseNotificationType.DUPLICATE_TEST_CASE_NOTIFICATION -> stringResource(R.string.duplicate_test_settings_description)
    CourseNotificationType.EXERCISE_ASSESSED_NOTIFICATION -> stringResource(R.string.exercise_assessed_settings_description)
    CourseNotificationType.EXERCISE_OPEN_FOR_PRACTICE_NOTIFICATION -> stringResource(R.string.exercise_open_for_practice_settings_description)
    CourseNotificationType.EXERCISE_UPDATED_NOTIFICATION -> stringResource(R.string.exercise_updated_settings_description)
    CourseNotificationType.NEW_CPC_PLAGIARISM_CASE_NOTIFICATION -> stringResource(R.string.new_similarity_settings_description)
    CourseNotificationType.NEW_EXERCISE_NOTIFICATION -> stringResource(R.string.exercise_released_settings_description)
    CourseNotificationType.NEW_MANUAL_FEEDBACK_REQUEST_NOTIFICATION -> stringResource(R.string.feedback_request_settings_description)
    CourseNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION -> stringResource(R.string.new_plagiarism_settings_description)
    CourseNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION -> stringResource(R.string.plagiarism_verdict_settings_description)
    CourseNotificationType.PROGRAMMING_BUILD_RUN_UPDATE_NOTIFICATION -> stringResource(R.string.build_update_settings_description)
    CourseNotificationType.PROGRAMMING_TEST_CASES_CHANGED_NOTIFICATION -> stringResource(R.string.test_case_changed_settings_description)
    CourseNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION -> stringResource(R.string.quiz_started_settings_description)
    CourseNotificationType.REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION -> stringResource(R.string.tutorial_registered_settings_description)
    CourseNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION -> stringResource(R.string.tutorial_assigned_settings_description)
    CourseNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION -> stringResource(R.string.tutorial_deleted_settings_description)
    CourseNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION -> stringResource(R.string.tutorial_session_cancelled_settings_description)
    CourseNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION -> stringResource(R.string.tutorial_session_reactivated_settings_description)
    CourseNotificationType.TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION -> stringResource(R.string.tutorial_unassigned_settings_description)
    CourseNotificationType.IRIS_RESPONSE_NEEDS_REVIEW_NOTIFICATION -> stringResource(R.string.iris_response_needs_review_settings_description)
    CourseNotificationType.IRIS_RESPONSE_NOTIFICATION -> stringResource(R.string.iris_response_settings_description)
    CourseNotificationType.UNKNOWN -> ""
}
