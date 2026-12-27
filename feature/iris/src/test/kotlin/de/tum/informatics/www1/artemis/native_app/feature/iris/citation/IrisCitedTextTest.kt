package de.tum.informatics.www1.artemis.native_app.feature.iris.citation

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class IrisCitedTextTest {

    private val marker = "[cite:L:42:3:::Project:Intro]"
    private val source = IrisCitationSource(entityId = 42, lectureId = 7, courseId = 1)

    @Test
    fun `the page of a source is only used for the same version of the slides`() {
        val text = IrisCitedText.parse("Read [cite:L:42:2:::Project:Plan: choose a goal.:va5] for details.")
        val citation = text.groups.single().single()

        assertEquals("Read [Project](0) for details.", text.markdown())
        assertEquals(IrisCitation.Kind.Slide, citation.kind)
        assertEquals("Plan: choose a goal.", citation.summary)
        assertEquals(2, citation.destination(source, currentVersion = 5).page)
        assertNull(citation.destination(source, currentVersion = 6).page)
        assertNull(citation.destination(source, currentVersion = null).page)
    }

    @Test
    fun `a source after an exclamation mark is a link and not an image`() {
        assertEquals("Remember this\\![Project](0)", IrisCitedText.parse("Remember this![cite:L:42:3:::Project:Intro]").markdown())
        assertEquals("Remember this\\![Project](0)", IrisCitedText.parse("Remember this\\![cite:L:42:3:::Project:Intro]").markdown())
    }

    @Test
    fun `characters that look like the internal placeholder are harmless`() {
        val text = "`\uE00099999999999\uE001` [cite:L:42:3:::Project:Intro]"

        assertEquals("`\uE00099999999999\uE001` [Project](0)", IrisCitedText.parse(text).markdown())
    }

    @Test
    fun `a marker without a version keeps its page`() {
        assertEquals(3, IrisCitedText.parse(marker).groups.single().single().destination(source, null).page)
    }

    @Test
    fun `a marker missing a field is read like in the web client`() {
        val citation = IrisCitedText.parse("[cite:L:42:1::Project:Choose a goal.:va5]").groups.single().single()

        assertEquals(IrisCitation.Kind.Video, citation.kind)
        assertEquals("Choose a goal.", citation.title)
        assertEquals("va5", citation.summary)
        assertFalse(citation.isPinned)
    }

    @Test
    fun `any id is a source but too few fields stay text`() {
        val text = IrisCitedText.parse("[cite:L:unit-a:1:::Project:Intro] and [cite:L:42:1::Project]")

        assertEquals("unit-a", text.groups.single().single().entityId)
        assertNull(text.groups.single().single().lectureUnit(mapOf(42L to source)))
        assertEquals("[Project](0) and [cite:L:42:1::Project]", text.markdown())
    }

    @Test
    fun `only a page or a start time can be opened`() {
        val (page, end, start) = IrisCitedText.parse(
            "[cite:L:42::::Project:Intro] text [cite:L:43:::20:Video:Intro] text [cite:L:44::5::Video:Intro]"
        ).groups.map { it.single() }

        assertEquals(IrisCitation.Kind.Other, page.kind)
        assertFalse(page.hasPosition)
        assertEquals(IrisCitation.Kind.Video, end.kind)
        assertFalse(end.hasPosition)
        assertTrue(start.hasPosition)
    }

    @Test
    fun `an FAQ is not mistaken for the lecture unit with the same id`() {
        val (faq, slide) = IrisCitedText.parse("[cite:F:42:1::::Answer] text [cite:L:42:1:::Project:Intro]").groups.map { it.single() }

        assertEquals(IrisCitation.Kind.Faq, faq.kind)
        assertNull(faq.lectureUnit(mapOf(42L to source)))
        assertEquals(source, slide.lectureUnit(mapOf(42L to source)))
    }

    @Test
    fun `sources in a row are one group and a video comes before its slide`() {
        val text = IrisCitedText.parse("[cite:L:42:2:0:20:Video:Intro:vt5] [cite:F:18:::::Answer]")
        val group = text.groups.single()

        assertEquals(listOf("42", "18"), group.map { it.entityId })
        assertEquals(IrisCitation.Kind.Video, group.first().kind)
        assertNull(group.first().destination(source, null).page)
        assertEquals("[Video](0)", text.markdown())
    }

    @Test
    fun `groups do not cross text or line breaks`() {
        val text = IrisCitedText.parse("$marker $marker and $marker\n$marker\n\n$marker")

        assertEquals(listOf(2, 1, 1, 1), text.groups.map { it.size })
        assertEquals("[Project](0) and [Project](1)\n[Project](2)\n\n[Project](3)", text.markdown())
    }

    @Test
    fun `punctuation of a title is no markdown`() {
        assertEquals("[Week 1 – \\*Intro\\*](0)", IrisCitedText.parse("[cite:L:42:1:::Week 1 – *Intro*:Summary]").markdown())
    }

    @Test
    fun `markers in code and links and escaped markers stay text`() {
        val literal = "Read `$marker`, [a $marker](https://artemis.example) and \\$marker.\n\n```\n$marker\n```\n\n    $marker\n"
        val text = IrisCitedText.parse("$literal\nThen $marker")

        assertEquals("$literal\nThen [Project](0)", text.markdown())
    }

    @Test
    fun `copied text has no markers`() {
        fun copied(text: String) = IrisCitedText.parse(text).withoutSources()

        assertEquals("Read this.", copied("Read this.[cite:L:42:1:::Project:Intro:va5] [cite:F:18:::::Answer]\n"))
        assertEquals("Alpha beta", copied("Alpha[cite:L:1:1:::A:S] [cite:L:2:1:::B:S]beta"))
        assertEquals("First.\nSecond.", copied("First.[cite:L:1:1:::A:S]\n[cite:L:2:1:::B:S]Second."))
    }

    private fun IrisCitedText.markdown() = toMarkdown { index, group -> group.first().title to "$index" }
}
