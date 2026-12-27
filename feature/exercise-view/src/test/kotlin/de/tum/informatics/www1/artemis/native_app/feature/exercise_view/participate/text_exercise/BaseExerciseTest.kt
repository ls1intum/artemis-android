package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.participate.text_exercise

import de.tum.informatics.www1.artemis.native_app.feature.login.test.user1Username
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.test.coreTestModules
import de.tum.informatics.www1.artemis.native_app.core.test.initializeTestWorkManager
import de.tum.informatics.www1.artemis.native_app.core.test.testWebsocketModule
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.course_creation.addStudentToCourse
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.course_creation.createCourse
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.course_creation.createExercise
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.course_creation.createTextExercise
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.exerciseModule
import de.tum.informatics.www1.artemis.native_app.feature.login.loginModule
import de.tum.informatics.www1.artemis.native_app.feature.login.test.getAdminAccessToken
import de.tum.informatics.www1.artemis.native_app.feature.login.test.performTestLogin
import de.tum.informatics.www1.artemis.native_app.feature.login.test.testLoginModule
import de.tum.informatics.www1.artemis.native_app.feature.metis.communicationModule
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.MetisDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.metistest.MetisDatabaseProviderMock
import org.junit.Before
import org.junit.Rule
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.shadows.ShadowLog

abstract class BaseExerciseTest : BaseComposeTest() {

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(InstrumentationRegistry.getInstrumentation().context)
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().context)

        modules(coreTestModules)
        modules(loginModule, exerciseModule, communicationModule, testLoginModule, testWebsocketModule)
        modules(module {
            single<MetisDatabaseProvider> { MetisDatabaseProviderMock(androidContext()) }
        })
    }

    protected lateinit var accessToken: String

    protected lateinit var course: Course
    protected lateinit var exercise: TextExercise

    @Before
    open fun setup() {
        ShadowLog.stream = System.out

        runBlockingWithTestTimeout {
            accessToken = performTestLogin()

            course = createCourse(getAdminAccessToken())
            addStudentToCourse(getAdminAccessToken(), course.id!!, user1Username)
            exercise = createExercise(
                getAdminAccessToken(),
                course.id!!,
                pathSegments = Api.Text.TextExercises.path,
                creator = ::createTextExercise
            ) as TextExercise
        }
    }
}