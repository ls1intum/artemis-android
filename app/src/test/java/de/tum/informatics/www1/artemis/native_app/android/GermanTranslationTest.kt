package de.tum.informatics.www1.artemis.native_app.android

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Compares the English resources of all modules with their German counterparts. The test lives in the
 * app module, as its test inputs contain the merged resources of every module.
 */
@Category(UnitTest::class)
class GermanTranslationTest {

    private val repositoryRoot = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { it.resolve("settings.gradle.kts").isFile }

    private val englishDirectories = repositoryRoot.walkTopDown()
        .onEnter { it == repositoryRoot || (it.name != "build" && !it.name.startsWith(".")) }
        .filter { it.isDirectory && it.invariantSeparatorsPath.endsWith("src/main/res/values") }
        .toList()

    @Test
    fun `every translatable resource has a German text`() {
        assertTrue("No resources found in $repositoryRoot", englishDirectories.isNotEmpty())

        assertNoProblems { english, german -> english.keys - german.keys }
    }

    @Test
    fun `every German text belongs to a translatable resource`() {
        assertNoProblems { english, german -> german.keys - english.keys }
    }

    @Test
    fun `German texts use the placeholders of the English texts`() {
        assertNoProblems { english, german ->
            english.keys.intersect(german.keys).filter { english[it] != german[it] }
        }
    }

    private fun assertNoProblems(
        findProblems: (english: Map<String, Set<String>>, german: Map<String, Set<String>>) -> Collection<String>
    ) {
        val problems = englishDirectories.flatMap { directory ->
            val german = placeholdersByResource(directory.resolveSibling("values-de"))
            findProblems(placeholdersByResource(directory), german)
                .map { "${directory.relativeTo(repositoryRoot).invariantSeparatorsPath}: $it" }
        }

        assertEquals("", problems.joinToString("\n"))
    }

    /**
     * Maps each translatable resource, for example "string/app_name", to the placeholders of its texts.
     */
    private fun placeholdersByResource(directory: File): Map<String, Set<String>> =
        directory.listFiles { file -> file.extension == "xml" }.orEmpty()
            .flatMap { file ->
                val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
                root.childElements()
            }
            .filter { it.tagName in TRANSLATABLE_TAGS && it.getAttribute("translatable") != "false" }
            .associate { resource ->
                val texts = resource.childElements()
                    .filter { it.tagName == "item" }
                    .ifEmpty { listOf(resource) }
                    .map { it.textContent }
                "${resource.tagName}/${resource.getAttribute("name")}" to texts.flatMap(::placeholders).toSet()
            }

    /**
     * Placeholders without a position get the position they are filled from, so "%s" equals "%1$s".
     */
    private fun placeholders(text: String): List<String> {
        var nextPosition = 1
        return PLACEHOLDER.findAll(text)
            .filter { it.value != "%%" }
            .map { match ->
                val (position, format) = match.destructured
                "${position.ifEmpty { (nextPosition++).toString() }}:$format"
            }
            .toList()
    }

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).map(childNodes::item).filterIsInstance<Element>()

    private companion object {
        val TRANSLATABLE_TAGS = setOf("string", "plurals", "string-array")
        val PLACEHOLDER = Regex("""%%|%(?:(\d+)\$)?([-#+0,(]*\d*(?:\.\d+)?[a-zA-Z])""")
    }
}
