package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IrisDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.LectureDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationContent
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.toListContent
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPlainTextRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rows show and open what the iOS app shows and opens.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationContentTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val renderer = NotificationPlainTextRenderer(context)
    private val courseId = CourseNotificationFixtures.COURSE_ID

    private fun content(type: String, category: String, parameters: String): CourseNotificationContent? =
        CourseNotificationFixtures.notification(
            notificationId = 1,
            type = type,
            category = category,
            parameters = parameters
        ).toListContent(context, renderer::toPlainText)

    @Test
    fun `a new message shows the author and opens the conversation`() {
        val post = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[0]

        val content = post.toListContent(context, renderer::toPlainText)

        assertEquals("New message", content?.title)
        assertEquals("Ada Lovelace", content?.subtitle)
        assertEquals("Is the deadline tomorrow?", content?.body)
        assertEquals(CourseNotificationContent.Author(44L, "Ada Lovelace", null), content?.author)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, 12), content?.deeplink)
    }

    @Test
    fun `an announcement shows title and text and opens the conversation`() {
        val content = content(
            "newAnnouncementNotification",
            "COMMUNICATION",
            """{"postId":5,"postTitle":"Exam","postMarkdownContent":"Room **A**","channelId":3,"authorName":"Ada","authorId":4}"""
        )

        assertEquals("New announcement", content?.title)
        assertEquals("Exam\nRoom A", content?.body)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, 3), content?.deeplink)
    }

    @Test
    fun `an answer of Iris shows its chat and opens it`() {
        val content = content(
            "irisResponseNotification",
            "GENERAL",
            """{"sessionId":12,"messagePreview":"Lorem ipsum","chatTitle":"Dolor"}"""
        )

        assertEquals("Iris", content?.title)
        assertEquals("Dolor", content?.subtitle)
        assertEquals("Lorem ipsum", content?.body)
        assertEquals(IrisDeeplinks.ToIris.inAppLink(courseId, 12), content?.deeplink)
    }

    @Test
    fun `a reply shows the reply author and opens the thread`() {
        val answer = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis9Page).single()

        val content = answer.toListContent(context, renderer::toPlainText)

        assertEquals("New Reply", content?.title)
        assertEquals("Alan Turing", content?.subtitle)
        assertEquals("Answer with code", content?.body)
        assertEquals(CommunicationDeeplinks.ToPostById.inAppLink(courseId, 12, 90037), content?.deeplink)
    }

    @Test
    fun `a reply without post opens the conversation`() {
        val content = content("newAnswerNotification", "COMMUNICATION", """{"channelId":12,"replyId":4}""")

        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, 12), content?.deeplink)
    }

    @Test
    fun `a post with the id zero still opens its thread`() {
        val content = content("newAnswerNotification", "COMMUNICATION", """{"channelId":12,"postId":0}""")

        assertEquals(CommunicationDeeplinks.ToPostById.inAppLink(courseId, 12, 0), content?.deeplink)
    }

    @Test
    fun `a mention in an answer opens the thread`() {
        val content = content(
            "newMentionNotification",
            "COMMUNICATION",
            """{"postId":9,"replyId":10,"replyMarkdownContent":"Hi","replyAuthorName":"Alan Turing","replyAuthorId":45,"channelId":12}"""
        )

        assertEquals("You were mentioned", content?.title)
        assertEquals(CommunicationDeeplinks.ToPostById.inAppLink(courseId, 12, 9), content?.deeplink)
        assertEquals(CourseNotificationContent.Author(45L, "Alan Turing", null), content?.author)
    }

    @Test
    fun `a mention in a message opens the conversation and shows no icon without author id`() {
        val content = content(
            "newMentionNotification",
            "COMMUNICATION",
            """{"postId":9,"postMarkdownContent":"Hi @Ada","postAuthorName":"Alan Turing","channelId":12}"""
        )

        assertEquals("Hi @Ada", content?.body)
        assertNull(content?.author)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, 12), content?.deeplink)
    }

    @Test
    fun `a message without conversation has no target`() {
        assertNull(content("newPostNotification", "COMMUNICATION", """{"postId":9}""")?.deeplink)
    }

    @Test
    fun `an author with only a picture is shown`() {
        val content = content("newPostNotification", "COMMUNICATION", """{"authorImageUrl":"/a.png","channelId":1}""")

        assertEquals(CourseNotificationContent.Author(null, null, "/a.png"), content?.author)
    }

    @Test
    fun `membership notifications name the channel and the actor`() {
        val added = content(
            "addedToChannelNotification",
            "COMMUNICATION",
            """{"channelName":"random","channelModerator":"Grace Hopper","channelId":3}"""
        )
        assertEquals("You have been added to a channel", added?.title)
        assertEquals("You have been added to channel random by Grace Hopper.", added?.body)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, 3), added?.deeplink)
        assertNull(added?.author)

        val removed = content("removedFromChannelNotification", "COMMUNICATION", """{"channelName":"random"}""")
        assertEquals("You have been removed from a channel", removed?.title)
        assertEquals("You have been removed from channel random.", removed?.body)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId), removed?.deeplink)

        val deleted = content(
            "channelDeletedNotification",
            "COMMUNICATION",
            """{"channelName":"random","deletingUser":"Grace Hopper"}"""
        )
        assertEquals("Channel deleted", deleted?.title)
        assertEquals("random channel has been deleted by Grace Hopper.", deleted?.body)
    }

    @Test
    fun `membership notifications of group chats say group chat`() {
        val added = content(
            "addedToChannelNotification",
            "COMMUNICATION",
            """{"channelName":"Group Chat","channelModerator":"Grace Hopper","channelId":3}"""
        )
        assertEquals("You have been added to a group chat", added?.title)
        assertEquals("You have been added to a group chat by Grace Hopper in course Patterns in SE.", added?.body)

        val deleted = content("channelDeletedNotification", "COMMUNICATION", """{"channelName":" "}""")
        assertEquals("Group chat deleted", deleted?.title)
        assertEquals("A group chat you were part of has been deleted.", deleted?.body)
    }

    @Test
    fun `a general notification shows the iOS text and opens the exercise`() {
        val exercise = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[1]

        val content = exercise.toListContent(context, renderer::toPlainText)

        assertEquals("Exercise released", content?.title)
        assertEquals("A new exercise Strategy Pattern got released.", content?.body)
        assertEquals(ExerciseDeeplinks.ToExercise.inAppLink(courseId, 3301), content?.deeplink)
    }

    @Test
    fun `a started quiz opens the exercise`() {
        val content = content("quizExerciseStartedNotification", "GENERAL", """{"exerciseId":8,"exerciseTitle":"Q"}""")

        assertEquals("The quiz Q just started.", content?.body)
        assertEquals(ExerciseDeeplinks.ToExercise.inAppLink(courseId, 8), content?.deeplink)
    }

    @Test
    fun `an exercise notification without exercise opens the exercises of the course`() {
        val content = content("exerciseUpdatedNotification", "GENERAL", """{"exerciseTitle":"E"}""")

        assertEquals(ExerciseDeeplinks.ToExerciseOverview.inAppLink(courseId), content?.deeplink)
    }

    @Test
    fun `an exam exercise opens the course`() {
        val content = content(
            "newPlagiarismCaseNotification",
            "GENERAL",
            """{"exerciseId":8,"examId":2,"exerciseTitle":"E","exerciseType":"text"}"""
        )

        assertEquals("New plagiarism case concerning the text exercise \"E\".", content?.body)
        assertEquals(CourseDeeplinks.ToCourse.inAppLink(courseId), content?.deeplink)
    }

    @Test
    fun `assessment, update and feedback request notifications of an exam exercise open the course`() {
        listOf(
            "exerciseAssessedNotification",
            "exerciseUpdatedNotification",
            "newManualFeedbackRequestNotification"
        ).forEach { type ->
            val ofExam = content(type, "GENERAL", """{"exerciseId":8,"examId":2,"exerciseTitle":"E","exerciseType":"text"}""")
            assertEquals(type, CourseDeeplinks.ToCourse.inAppLink(courseId), ofExam?.deeplink)

            val ofCourse = content(type, "GENERAL", """{"exerciseId":8,"exerciseTitle":"E","exerciseType":"text"}""")
            assertEquals(type, ExerciseDeeplinks.ToExercise.inAppLink(courseId, 8), ofCourse?.deeplink)
        }
    }

    @Test
    fun `an attachment opens the exercise, else the lecture, else the course`() {
        val ofLecture = content(
            "attachmentChangedNotification",
            "GENERAL",
            """{"lectureId":6,"attachmentName":"Slides","exerciseOrLectureName":"Patterns"}"""
        )
        assertEquals("Attachment updated", ofLecture?.title)
        assertEquals("Patterns", ofLecture?.subtitle)
        assertEquals("The attachment Slides was updated.", ofLecture?.body)
        assertEquals(LectureDeeplinks.ToLecture.inAppLink(courseId, 6), ofLecture?.deeplink)

        val withoutName = content("attachmentChangedNotification", "GENERAL", """{"exerciseId":8}""")
        assertEquals("The attachment attachment was updated.", withoutName?.body)
        assertEquals(ExerciseDeeplinks.ToExercise.inAppLink(courseId, 8), withoutName?.deeplink)

        val ofNothing = content("attachmentChangedNotification", "GENERAL", "{}")
        assertEquals(CourseDeeplinks.ToCourse.inAppLink(courseId), ofNothing?.deeplink)
    }

    @Test
    fun `a tutorial group notification opens the course and falls back to user`() {
        val content = content("registeredToTutorialGroupNotification", "GENERAL", """{"groupTitle":"T1"}""")

        assertEquals("You have been registered to a tutorial group", content?.title)
        assertEquals("You have been registered to the tutorial group T1 by user.", content?.body)
        assertEquals(CourseDeeplinks.ToCourse.inAppLink(courseId), content?.deeplink)
    }

    @Test
    fun `a cancelled tutorial session shows its dates and the reason if there is one`() {
        val type = "tutorialGroupSessionCancelledNotification"
        val withoutReason = content(type, "GENERAL", """{"groupTitle":"T1","groupId":5,"sessionDates":"24.12.2027 10:00 CET"}""")
        val withReason = content(
            type,
            "GENERAL",
            """{"groupTitle":"T1","groupId":5,"sessionDates":"24.12.2027 10:00 CET, 31.12.2027 10:00 CET","notificationText":"The tutor is ill"}"""
        )

        assertEquals("Tutorial session cancelled", withoutReason?.title)
        assertEquals("Tutorial group T1 does not take place on 24.12.2027 10:00 CET.", withoutReason?.body)
        assertEquals(
            "Tutorial group T1 does not take place on 24.12.2027 10:00 CET, 31.12.2027 10:00 CET: The tutor is ill",
            withReason?.body
        )
        assertEquals(CourseDeeplinks.ToCourse.inAppLink(courseId), withReason?.deeplink)
    }

    @Test
    fun `a reactivated tutorial session shows its dates`() {
        val content = content(
            "tutorialGroupSessionReactivatedNotification",
            "GENERAL",
            """{"groupTitle":"T1","groupId":5,"sessionDates":"24.12.2027 10:00 CET"}"""
        )

        assertEquals("Tutorial session takes place", content?.title)
        assertEquals("Tutorial group T1 takes place after all on 24.12.2027 10:00 CET.", content?.body)
        assertEquals(CourseDeeplinks.ToCourse.inAppLink(courseId), content?.deeplink)
    }

    @Test
    @Config(qualifiers = "de")
    fun `tutorial session notifications are translated to German`() {
        val parameters = """{"groupTitle":"T1","sessionDates":"24.12.2027 10:00 CET"}"""
        val cancelled = content("tutorialGroupSessionCancelledNotification", "GENERAL", parameters)
        val reactivated = content("tutorialGroupSessionReactivatedNotification", "GENERAL", parameters)

        assertEquals("Übungstermin abgesagt", cancelled?.title)
        assertEquals("Die Übungsgruppe T1 findet am 24.12.2027 10:00 CET nicht statt.", cancelled?.body)
        assertEquals("Übungstermin findet statt", reactivated?.title)
        assertEquals("Die Übungsgruppe T1 findet am 24.12.2027 10:00 CET doch statt.", reactivated?.body)
    }

    @Test
    fun `a type this version does not know is not displayed`() {
        val iris = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[2]

        assertNull(iris.toListContent(context, renderer::toPlainText))
    }
}
