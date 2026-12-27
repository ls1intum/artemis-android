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
 * Compares the English resource files of all modules with their German counterparts. It reads the files in the
 * source directories, not the merged resources of the app. The test lives in the app module, as the app depends
 * on every module and Gradle therefore reruns its tests when a resource changes.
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
     * Maps each translatable text to its placeholders. Every plural quantity and every array index is a text
     * of its own, for example "string/app_name", "plurals/post_replies_count[one]" or "string-array/names[0]".
     */
    private fun placeholdersByResource(directory: File): Map<String, Set<String>> =
        directory.listFiles { file -> file.extension == "xml" }.orEmpty()
            .flatMap { file ->
                val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
                root.childElements()
            }
            .filter { it.tagName in TRANSLATABLE_TAGS && it.getAttribute("translatable") != "false" }
            .flatMap(::texts)
            .associate { (key, text) -> key to placeholders(text).toSet() }

    private fun texts(resource: Element): List<Pair<String, String>> {
        val key = "${resource.tagName}/${resource.getAttribute("name")}"
        if (resource.tagName == "string") return listOf(key to resource.textContent)
        return resource.childElements()
            .filter { it.tagName == "item" && it.getAttribute("quantity") !in UNUSED_QUANTITIES }
            .mapIndexed { index, item ->
                val position = item.getAttribute("quantity").ifEmpty { index.toString() }
                "$key[$position]" to item.textContent
            }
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

        /** Android never selects these plural quantities in German, a text for them would never be shown. */
        val UNUSED_QUANTITIES = setOf("zero", "two", "few", "many")
        val PLACEHOLDER = Regex("""%%|%(?:(\d+)\$)?([-#+0,(]*\d*(?:\.\d+)?[a-zA-Z])""")
    }
}
