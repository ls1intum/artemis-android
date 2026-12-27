package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent.ContextSwitch.Transition
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class IrisReferencesTest {

    @Test
    fun `a context switch opens what it names`() {
        fun destination(mode: IrisChatMode, transition: Transition = Transition.Added) =
            IrisContent.ContextSwitch(mode = mode, entityId = 11, name = "Lorem", transition = transition).destination(courseId = 3)

        assertEquals(IrisDestination.Lecture(3, 11), destination(IrisChatMode.Lecture))
        assertEquals(IrisDestination.Exercise(11), destination(IrisChatMode.TextExercise))
        assertEquals(IrisDestination.Exercise(11), destination(IrisChatMode.ProgrammingExercise))
        assertNull(destination(IrisChatMode.Course))
        assertNull(destination(IrisChatMode.Lecture, Transition.Removed))
    }

    @Test
    fun `a link finds the sources of its message`() {
        val messages = listOf(
            IrisMessage(
                id = 5,
                sender = IrisSender.Iris,
                content = listOf(
                    IrisContent.Text("Lorem"),
                    IrisContent.Text("[cite:L:1:1:::A:S] ipsum [cite:L:2:1:::B:S]")
                )
            )
        )

        assertEquals("2", messages.findCitations("iris-source://5/1/1")?.single()?.entityId)
        listOf("iris-source://5/1/2", "iris-source://5/0/0", "iris-source://6/1/0", "iris-source://5", "iris-source://5/a/0")
            .forEach { assertNull(messages.findCitations(it), it) }
    }
}
