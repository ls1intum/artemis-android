package de.tum.informatics.www1.artemis.native_app.core.common.markdown

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ArtemisMarkdownTransformerTest {

    private val transformer = object : ArtemisMarkdownTransformer() {
        override fun transformExerciseMarkdown(title: String, url: String, type: String): String =
            "<$type|$title|$url>"
    }

    @Test
    fun `two exercise references on one line render as two`() {
        assertEquals(
            "<programming|A|/courses/1/exercises/2> and <programming|B|/courses/1/exercises/3>",
            transformer.transformMarkdown(
                "[programming]A(/courses/1/exercises/2)[/programming] and [programming]B(/courses/1/exercises/3)[/programming]"
            )
        )
    }

    @Test
    fun `an exercise title with parentheses still parses`() {
        assertEquals(
            "<programming|Sort (Part 1)|/courses/1/exercises/2>",
            transformer.transformMarkdown("[programming]Sort (Part 1)(/courses/1/exercises/2)[/programming]")
        )
    }
}
