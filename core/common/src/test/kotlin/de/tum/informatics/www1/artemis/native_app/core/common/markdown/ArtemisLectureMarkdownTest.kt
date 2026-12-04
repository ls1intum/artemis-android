package de.tum.informatics.www1.artemis.native_app.core.common.markdown
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
@Category(UnitTest::class)
class ArtemisLectureMarkdownTest {
    private val transformer = object : ArtemisMarkdownTransformer() {
        override fun transformLectureContentMarkdown(type: String, fileName: String, url: String): String = "$type|$url"
    }
    @Test fun modernSlideIdIsRecognized() {
        assertEquals("slide|#42", transformer.transformMarkdown("[slide]Page 3(#42)[/slide]"))
    }
    @Test fun unitVersionAndParenthesesArePreserved() {
        assertEquals("lecture-unit|attachment-unit/8/student/intro(draft).pdf?version=3", transformer.transformMarkdown("[lecture-unit]Slides(attachment-unit/8/student/intro(draft).pdf?version=3)[/lecture-unit]"))
    }
    private val labelAndUrl = object : ArtemisMarkdownTransformer() {
        override fun transformLectureContentMarkdown(type: String, fileName: String, url: String): String = "$type|$fileName|$url"
    }
    @Test fun parenthesisedLabelWithStableSlideId() {
        assertEquals("slide|Intro (Part 1) Slide 3|#123", labelAndUrl.transformMarkdown("[slide]Intro (Part 1) Slide 3(#123)[/slide]"))
    }
    @Test fun parenthesisedLabelWithLegacyPath() {
        assertEquals("attachment|Notes (v2)|lecture/7/notes.pdf", labelAndUrl.transformMarkdown("[attachment]Notes (v2)(lecture/7/notes.pdf)[/attachment]"))
    }
    @Test fun parenthesisedLabelAndParenthesisedPath() {
        assertEquals(
            "lecture-unit|Intro (draft) (final)|attachment-unit/8/student/intro(draft).pdf?version=3",
            labelAndUrl.transformMarkdown("[lecture-unit]Intro (draft) (final)(attachment-unit/8/student/intro(draft).pdf?version=3)[/lecture-unit]")
        )
    }
    @Test fun legacyReferencesWithPlainLabelsStillWork() {
        assertEquals("slide|Page 3|attachment-unit/8/slide/3", labelAndUrl.transformMarkdown("[slide]Page 3(attachment-unit/8/slide/3)[/slide]"))
        assertEquals("attachment|a.pdf|lecture/7/a b.pdf", labelAndUrl.transformMarkdown("[attachment]a.pdf(lecture/7/a b.pdf)[/attachment]"))
    }
    @Test fun multipleReferencesInOneTextAreTransformedIndependently() {
        assertEquals(
            "slide|A (1)|#1 and slide|B|#2",
            labelAndUrl.transformMarkdown("[slide]A (1)(#1)[/slide] and [slide]B(#2)[/slide]")
        )
    }
    @Test fun spanWithoutTrailingReferenceIsLeftUntouched() {
        val text = "[slide]No reference here[/slide]"
        assertEquals(text, labelAndUrl.transformMarkdown(text))
        val unbalanced = "[slide]Broken)(#1[/slide]"
        assertEquals(unbalanced, labelAndUrl.transformMarkdown(unbalanced))
    }
}
