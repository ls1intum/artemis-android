package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ShareTextArtemisMarkdownTransformerTest {

    private val transformer = ShareTextArtemisMarkdownTransformer(serverUrl = "https://artemis.tum.de/", courseId = 3)

    private fun share(markdown: String): String = transformer.toShareText(markdown)

    @Test
    fun `exercise reference becomes its title and web link`() {
        assertEquals(
            "Sort (https://artemis.tum.de/courses/3/exercises/12)",
            share("[programming]Sort(/courses/3/exercises/12)[/programming]")
        )
    }

    @Test
    fun `every exercise type becomes its title and web link`() {
        for (type in listOf("text", "quiz", "modeling", "file-upload", "programming")) {
            assertEquals(
                type,
                "Task (https://artemis.tum.de/courses/3/exercises/12)",
                ShareTextArtemisMarkdownTransformer("https://artemis.tum.de/", 3)
                    .toShareText("[$type]Task(/courses/3/exercises/12)[/$type]")
            )
        }
    }

    @Test
    fun `lecture reference becomes its title and web link`() {
        assertEquals(
            "Intro (https://artemis.tum.de/courses/3/lectures/7)",
            share("[lecture]Intro(/courses/3/lectures/7)[/lecture]")
        )
    }

    @Test
    fun `faq reference becomes its title and web link`() {
        assertEquals(
            "Deadlines (https://artemis.tum.de/courses/3/faq?faqId=5)",
            share("[faq]Deadlines(/courses/3/faq?faqId=5)[/faq]")
        )
    }

    @Test
    fun `channel reference becomes its name and web link`() {
        assertEquals(
            "#general (https://artemis.tum.de/courses/3/communication?conversationId=275)",
            share("[channel]general(275)[/channel]")
        )
    }

    @Test
    fun `user mention becomes the full name`() {
        assertEquals("Hi @Ada Lovelace!", share("Hi [user]Ada Lovelace(ada)[/user]!"))
    }

    @Test
    fun `uploaded file becomes its name and web link`() {
        assertEquals(
            "notes.pdf (https://artemis.tum.de/api/core/files/attachments/x/notes.pdf)",
            share("[notes.pdf](/api/core/files/attachments/x/notes.pdf)")
        )
    }

    @Test
    fun `uploaded image becomes its name and web link`() {
        assertEquals(
            "photo.png (https://artemis.tum.de/api/core/files/courses/3/conversations/275/photo.png)",
            share("![photo.png](/api/core/files/courses/3/conversations/275/photo.png)")
        )
    }

    @Test
    fun `lecture attachment, unit and slide references become their file name only`() {
        assertEquals("Slides.pdf", share("[attachment]Slides.pdf(lecture/7/slides.pdf)[/attachment]"))
        assertEquals("Unit 1", share("[lecture-unit]Unit 1(attachment-unit/8/unit.pdf)[/lecture-unit]"))
        assertEquals("Page 3", share("[slide]Page 3(#42)[/slide]"))
    }

    @Test
    fun `markdown link becomes its label and url`() {
        assertEquals("See docs (https://example.org/a)", share("See [docs](https://example.org/a)"))
    }

    @Test
    fun `markdown link whose label is the url becomes the url`() {
        assertEquals("See https://example.org/a", share("See [https://example.org/a](https://example.org/a)"))
    }

    @Test
    fun `markdown link with an empty label becomes the url`() {
        assertEquals("https://example.org/a", share("[](https://example.org/a)"))
    }

    @Test
    fun `markdown link with parentheses in the url keeps the whole url`() {
        assertEquals(
            "Foo (https://en.wikipedia.org/wiki/Foo_(bar))",
            share("[Foo](https://en.wikipedia.org/wiki/Foo_(bar))")
        )
    }

    @Test
    fun `external image becomes its description and url`() {
        assertEquals("Logo (https://example.org/logo.png)", share("![Logo](https://example.org/logo.png)"))
    }

    @Test
    fun `emphasis, code and lists stay unchanged`() {
        val markdown = "**bold** _italic_ `code`\n- item\n```\nval x = 1\n```"
        assertEquals(markdown, share(markdown))
    }

    @Test
    fun `markdown links inside a code span and a fenced code block stay unchanged`() {
        val markdown = "Use `[a](https://example.org/a)` here\n```\n[b](https://example.org/b)\n```\n" +
            "~~~kotlin\nval c = \"[c](https://example.org/c)\"\n~~~\nbut [d](https://example.org/d)"

        assertEquals(
            "Use `[a](https://example.org/a)` here\n```\n[b](https://example.org/b)\n```\n" +
                "~~~kotlin\nval c = \"[c](https://example.org/c)\"\n~~~\nbut d (https://example.org/d)",
            share(markdown)
        )
    }

    @Test
    fun `markdown link inside a code span of two backticks stays unchanged`() {
        assertEquals("``a ` [b](https://example.org/b)``", share("``a ` [b](https://example.org/b)``"))
    }

    @Test
    fun `markdown link after an unclosed code span is still rewritten`() {
        assertEquals("``a b (https://example.org/b)`", share("``a [b](https://example.org/b)`"))
    }

    @Test
    fun `uploaded file with spaces in its path gets an encoded web link`() {
        assertEquals(
            "my notes.pdf (https://artemis.tum.de/api/core/files/a/my%20notes.pdf)",
            share("[my notes.pdf](/api/core/files/a/my notes.pdf)")
        )
    }

    @Test
    fun `without a server url references, channels and uploads have no link`() {
        val instance = ShareTextArtemisMarkdownTransformer(serverUrl = "", courseId = 3)

        assertEquals("notes.pdf", instance.toShareText("[notes.pdf](/api/core/files/a/notes.pdf)"))
        assertEquals(
            "Sort, #general and Deadlines",
            instance.toShareText(
                "[programming]Sort(/courses/3/exercises/12)[/programming], [channel]general(275)[/channel] " +
                    "and [faq]Deadlines(/courses/3/faq?faqId=5)[/faq]"
            )
        )
        assertEquals(emptyList<String>(), instance.referenceWebUrls)
    }

    @Test
    fun `several references of the same type on one line stay apart`() {
        assertEquals(
            "A (https://artemis.tum.de/courses/3/exercises/1) and B (https://artemis.tum.de/courses/3/exercises/2)",
            share("[programming]A(/courses/3/exercises/1)[/programming] and [programming]B(/courses/3/exercises/2)[/programming]")
        )
        assertEquals(
            "#a (https://artemis.tum.de/courses/3/communication?conversationId=1) " +
                "#b (https://artemis.tum.de/courses/3/communication?conversationId=2)",
            share("[channel]a(1)[/channel] [channel]b(2)[/channel]")
        )
    }

    @Test
    fun `reference web urls are collected in order of appearance`() {
        val instance = ShareTextArtemisMarkdownTransformer(serverUrl = "https://artemis.tum.de", courseId = 3)
        instance.toShareText(
            "[channel]general(275)[/channel] [faq]F(/courses/3/faq?faqId=5)[/faq] " +
                "[programming]P(/courses/3/exercises/12)[/programming] [lecture]L(/courses/3/lectures/7)[/lecture] " +
                "[user]Ada(ada)[/user] [slide]Page 3(#42)[/slide] [docs](https://example.org)\n[a.pdf](/api/core/files/a.pdf)"
        )

        assertEquals(
            listOf(
                "https://artemis.tum.de/courses/3/communication?conversationId=275",
                "https://artemis.tum.de/courses/3/faq?faqId=5",
                "https://artemis.tum.de/courses/3/exercises/12",
                "https://artemis.tum.de/courses/3/lectures/7"
            ),
            instance.referenceWebUrls
        )
    }

    @Test
    fun `a reference used twice is collected once`() {
        val instance = ShareTextArtemisMarkdownTransformer(serverUrl = "https://artemis.tum.de", courseId = 3)
        instance.toShareText(
            "[programming]P(/courses/3/exercises/12)[/programming] [programming]P(/courses/3/exercises/1)[/programming] " +
                "[programming]P(/courses/3/exercises/12)[/programming]"
        )

        assertEquals(
            listOf("https://artemis.tum.de/courses/3/exercises/12", "https://artemis.tum.de/courses/3/exercises/1"),
            instance.referenceWebUrls
        )
    }
}
