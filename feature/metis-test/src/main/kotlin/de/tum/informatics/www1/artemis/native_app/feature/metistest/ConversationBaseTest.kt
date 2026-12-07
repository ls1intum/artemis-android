package de.tum.informatics.www1.artemis.native_app.feature.metistest

import de.tum.informatics.www1.artemis.native_app.feature.login.test.user1Username
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.test.coreTestModules
import de.tum.informatics.www1.artemis.native_app.core.test.initializeTestWorkManager
import de.tum.informatics.www1.artemis.native_app.core.test.testWebsocketModule
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.course_creation.addInstructorToCourse
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.course_creation.createCourse
import de.tum.informatics.www1.artemis.native_app.core.common.test.testServerUrl
import de.tum.informatics.www1.artemis.native_app.feature.login.loginModule
import de.tum.informatics.www1.artemis.native_app.feature.login.test.getAdminAccessToken
import de.tum.informatics.www1.artemis.native_app.feature.login.test.performTestLogin
import de.tum.informatics.www1.artemis.native_app.feature.login.test.testLoginModule
import de.tum.informatics.www1.artemis.native_app.feature.login.test.user2Username
import de.tum.informatics.www1.artemis.native_app.feature.login.test.user3Username
import de.tum.informatics.www1.artemis.native_app.feature.metis.communicationModule
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.MetisDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import org.junit.Before
import org.junit.Rule
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.koin.test.get
import org.robolectric.shadows.ShadowLog

abstract class ConversationBaseTest : BaseComposeTest() {

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(context)
        initializeTestWorkManager(context)

        modules(coreTestModules)
        modules(loginModule, communicationModule, testLoginModule, module {
            single<MetisDatabaseProvider> {
                MetisDatabaseProviderMock(
                    context
                )
            }
        }, testWebsocketModule)
    }

    protected lateinit var accessToken: String

    protected lateinit var course: Course
    protected lateinit var exercise: TextExercise

    protected val conversationService: ConversationService get() = get()

    @Before
    open fun setup() {
        ShadowLog.stream = System.out

        runBlockingWithTestTimeout {
            accessToken = performTestLogin()

            course = createCourse(getAdminAccessToken())
            // All three, not just the one that logs in: the conversation tests search for members,
            // start chats with them and list them.
            //
            // As instructors, because that is what these tests used to get. The course carried one
            // group name for every role and the users were all in it, so each of them was an
            // instructor of every test course. Artemis 10 decides membership from per-course roles,
            // where the equivalent has to be asked for: as plain students they cannot create a
            // channel, moderate one, or manage its members.
            listOf(user1Username, user2Username, user3Username).forEach { login ->
                addInstructorToCourse(getAdminAccessToken(), course.id!!, login)
            }
        }
    }

    protected suspend fun createPersonalConversation(): OneToOneChat =
        conversationService.createOneToOneConversation(
            course.id!!,
            user2Username,
            accessToken,
            testServerUrl
        ).orThrow("Could not create one to one conversation")
}