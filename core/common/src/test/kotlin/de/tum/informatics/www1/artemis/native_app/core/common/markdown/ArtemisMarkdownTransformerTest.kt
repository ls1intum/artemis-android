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

        override fun transformUserMentionMarkdown(text: String, fullName: String, userName: String): String =
            "<user|$fullName|$userName>"

        override fun transformChannelMentionMarkdown(channelName: String, conversationId: Long): String =
            "<channel|$channelName|$conversationId>"

        override fun transformFaqMarkdown(title: String, url: String): String =
            "<faq|$title|$url>"
    }

    @Test(timeout = 5_000)
    fun oversizedChannelIdIsLeftUnchanged() {
        val text = "see [channel]x(99999999999999999999)[/channel] please"
        assertEquals(text, transformer.transformMarkdown(text))
    }

    @Test(timeout = 5_000)
    fun validChannelIdIsTransformed() {
        assertEquals(
            "<channel|general|42>",
            transformer.transformMarkdown("[channel]general(42)[/channel]")
        )
    }

    @Test(timeout = 5_000)
    fun allExerciseTagsAreTransformed() {
        val types = listOf("text", "quiz", "lecture", "modeling", "file-upload", "programming")
        for (type in types) {
            assertEquals(
                "<$type|Exercise 1|/courses/1/exercises/2>",
                transformer.transformMarkdown("[$type]Exercise 1(/courses/1/exercises/2)[/$type]")
            )
        }
    }

    @Test(timeout = 5_000)
    fun userMentionIsTransformed() {
        assertEquals(
            "<user|Max Mustermann|ge12abc>",
            transformer.transformMarkdown("[user]Max Mustermann(ge12abc)[/user]")
        )
    }

    @Test(timeout = 5_000)
    fun userMentionWithParenthesisedDisplayNameUsesLastGroupAsLogin() {
        assertEquals(
            "<user|Max (Tutor)|login>",
            transformer.transformMarkdown("[user]Max (Tutor)(login)[/user]")
        )
    }

    @Test(timeout = 5_000)
    fun faqReferenceIsTransformed() {
        assertEquals(
            "<faq|How to submit|/courses/1/faq?faqId=3>",
            transformer.transformMarkdown("[faq]How to submit(/courses/1/faq?faqId=3)[/faq]")
        )
    }

    @Test(timeout = 5_000)
    fun severalReferencesInOneMessageAreTransformed() {
        val text = "Hi [user]Anna(anna1)[/user], see [programming]Task(/courses/1/exercises/5)[/programming], " +
            "[faq]FAQ A(/courses/1/faq?faqId=7)[/faq] and [channel]random(9)[/channel]. " +
            "Also [user]Ben(ben2)[/user]."
        assertEquals(
            "Hi <user|Anna|anna1>, see <programming|Task|/courses/1/exercises/5>, " +
                "<faq|FAQ A|/courses/1/faq?faqId=7> and <channel|random|9>. " +
                "Also <user|Ben|ben2>.",
            transformer.transformMarkdown(text)
        )
    }

    @Test(timeout = 5_000)
    fun unterminatedExerciseReferenceWithManyDigitsFinishesQuickly() {
        val text = "[programming]a(" + "1".repeat(40)
        assertEquals(text, transformer.transformMarkdown(text))
    }

    @Test(timeout = 5_000)
    fun manyUserTagsFollowedByOpeningParenthesesFinishQuickly() {
        val text = "[user]".repeat(400) + "(".repeat(3000)
        assertEquals(text, transformer.transformMarkdown(text))
    }

    @Test(timeout = 5_000)
    fun manyFaqTagsFollowedByOpeningParenthesesFinishQuickly() {
        val text = "[faq]".repeat(400) + "(".repeat(3000)
        assertEquals(text, transformer.transformMarkdown(text))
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

    @Test
    fun `the label of an uploaded file does not start at an earlier bracket`() {
        val files = object : ArtemisMarkdownTransformer() {
            override fun transformFileUploadMessageMarkdown(isImage: Boolean, fileName: String, filePath: String) =
                "<$isImage|$fileName|$filePath>"
        }
        val expected = mapOf(
            "See [docs](https://a.com) and [x.pdf](/api/core/files/x.pdf)" to
                "See [docs](https://a.com) and <false|x.pdf|/api/core/files/x.pdf>",
            "[1] ![x.png](/api/files/x.png)" to "[1] <true|x.png|/api/files/x.png>",
            "[a](/api/files/a) [b](/api/files/b)" to "<false|a|/api/files/a> <false|b|/api/files/b>",
            "[scan [1].pdf](/api/files/x.pdf)" to "<false|scan [1].pdf|/api/files/x.pdf>",
            "[scan \\[1.pdf](/api/files/x.pdf)" to "<false|scan \\[1.pdf|/api/files/x.pdf>",
            "[](/api/files/x.pdf)" to "<false||/api/files/x.pdf>"
        )
        expected.forEach { (markdown, transformed) -> assertEquals(transformed, files.transformMarkdown(markdown)) }
    }

    @Test(timeout = 5_000)
    fun manyBracketsFinishQuickly() {
        val text = "[".repeat(2_500) + "[a]".repeat(800)
        assertEquals(text, transformer.transformMarkdown(text))
    }

    @Test(timeout = 5_000)
    fun longFileLabelsFinishQuickly() {
        val files = object : ArtemisMarkdownTransformer() {
            override fun transformFileUploadMessageMarkdown(isImage: Boolean, fileName: String, filePath: String) = fileName
        }
        listOf("\\_".repeat(10_000), "[a]".repeat(10_000), "a".repeat(20_000)).forEach { label ->
            assertEquals(label, files.transformMarkdown("[$label](/api/files/x.pdf)"))
            assertEquals("[$label", files.transformMarkdown("[$label"))
        }
    }
}
