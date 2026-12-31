package de.tum.informatics.www1.artemis.native_app.feature.push

import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.service.NotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationHandler
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationHandlerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.NotificationManagerImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
internal class PushNotificationReceiveTest {

    private val token = SessionToken("https://artemis.example", "user", 1)

    private val notificationManagerMock: NotificationManager = mockk<NotificationManagerImpl>()

    private val pushNotificationHandler: PushNotificationHandler = PushNotificationHandlerImpl(
        InstrumentationRegistry.getInstrumentation().context,
        notificationManagerMock
    )

    @Before
    fun setup() {
        coEvery { notificationManagerMock.popNotification(any(), any(), any()) } returns Unit
    }

    /**
     * A server on the version that still writes the flat map. Every deployed Artemis does this today, so this is the
     * case that must not regress while the typed shape is rolled out.
     */
    @Test
    fun `should forward notification of the flat version`() {
        val notification = GeneralArtemisNotification(
            courseNotificationDTO = CourseNotificationDTO(
                notificationType = GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION,
                notificationId = 1L,
                courseId = 1L,
                creationDate = Clock.System.now(),
                category = NotificationCategory.GENERAL,
                flatParameters = CourseNotificationParameters(
                    courseTitle = "Test Course",
                    attachmentName = "test.pdf"
                ),
                status = NotificationStatus.UNSEEN
            ),
            version = 1
        )

        pushNotificationHandler.handleServerPushNotification(token, Json.encodeToString(notification))
        coVerify(exactly = 1) { notificationManagerMock.popNotification(any(), any(), any()) }
    }

    /**
     * The version the server raises to once it drops the flat map from the push body. Accepting it here is what lets
     * the server make that move without a lockstep app release.
     */
    @Test
    fun `should forward notification of the typed version`() {
        val notification = GeneralArtemisNotification(
            courseNotificationDTO = CourseNotificationDTO(
                notificationType = GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION,
                notificationId = 1L,
                courseId = 1L,
                creationDate = Clock.System.now(),
                category = NotificationCategory.GENERAL,
                payload = CourseNotificationParameters(attachmentName = "test.pdf"),
                courseTitle = "Test Course",
                status = NotificationStatus.UNSEEN
            ),
            version = 2
        )

        pushNotificationHandler.handleServerPushNotification(token, Json.encodeToString(notification))
        coVerify(exactly = 1) {
            notificationManagerMock.popNotification(any(), any(), match {
                it.courseNotificationDTO.parameters == CourseNotificationParameters(
                    courseTitle = "Test Course",
                    attachmentName = "test.pdf"
                )
            })
        }
    }

    @Test
    fun `should discard notification with non-existing version`() {
        val notification = GeneralArtemisNotification(
            courseNotificationDTO = CourseNotificationDTO(
                notificationType = GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION,
                notificationId = 1L,
                courseId = 1L,
                creationDate = Clock.System.now(),
                category = NotificationCategory.GENERAL,
                flatParameters = CourseNotificationParameters(),
                status = NotificationStatus.UNSEEN
            ),
            version = 1
        )

        // Remove the version field by parsing and reconstructing the JSON
        val jsonElement = Json.parseToJsonElement(Json.encodeToString(notification))
        val jsonObject = jsonElement.jsonObject.toMutableMap()
        jsonObject.remove("version")
        val payload = Json.encodeToString(jsonObject)

        pushNotificationHandler.handleServerPushNotification(token, payload)
        coVerify(exactly = 0) { notificationManagerMock.popNotification(any(), any(), any()) }
    }

    @Test
    fun `should discard notification with non-matching version`() {
        val notification = GeneralArtemisNotification(
            courseNotificationDTO = CourseNotificationDTO(
                notificationType = GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION,
                notificationId = 1L,
                courseId = 1L,
                creationDate = Clock.System.now(),
                category = NotificationCategory.GENERAL,
                flatParameters = CourseNotificationParameters(),
                status = NotificationStatus.UNSEEN
            ),
            // A shape this app has never seen. Discarding is right here; what would not be is discarding a version we
            // do know how to read, which is why the gate is a set rather than the latest value.
            version = 3
        )

        pushNotificationHandler.handleServerPushNotification(token, Json.encodeToString(notification))
        coVerify(exactly = 0) { notificationManagerMock.popNotification(any(), any(), any()) }
    }

    @Test
    fun `should discard gibberish notification`() {
        pushNotificationHandler.handleServerPushNotification(token, "{\"foo\": 143, \"version\": 1}")
        coVerify(exactly = 0) { notificationManagerMock.popNotification(any(), any(), any()) }
    }
}