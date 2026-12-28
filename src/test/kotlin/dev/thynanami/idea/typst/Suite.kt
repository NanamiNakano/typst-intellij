package dev.thynanami.idea.typst

import org.junit.Assert.assertEquals
import java.io.File

internal object Suite : Iterable<Suite.Case> {
    data class Case(val file: String, val name: String, val source: String)

    private val root = File(checkNotNull(javaClass.getResource("/typst")) {
        "Missing Typst test resources. Run ./gradlew processTestResources."
    }.toURI())
    val path: String = root.path

    private val cases by lazy {
        root.walkTopDown()
            .filter { it.isFile && it.extension == "typ" }
            .sortedBy { it.path }
            .map { input ->
                val file = input.parentFile.relativeTo(root).invariantSeparatorsPath
                Case(file, input.nameWithoutExtension, input.readText())
            }
            .toList()
            .also { check(it.isNotEmpty()) { "No Typst test files in $root" } }
    }

    override fun iterator() = cases.iterator()

    fun compare(resource: String, describe: (name: String, source: String) -> String) {
        for ((file, inputs) in groupBy { it.file }) {
            val expected = expectations("/$resource/$file.txt", inputs.size)
            for ((_, name, source) in inputs) {
                assertEquals("$file/$name", expected.getValue(name), name + describe(name, source))
            }
        }
    }

    private fun expectations(path: String, size: Int): Map<String, String> {
        val stream = checkNotNull(javaClass.getResourceAsStream(path)) { "Missing $path" }
        val lines = stream.bufferedReader().readLines()
        assertEquals(path, size, lines.size)
        return lines.associateBy { line -> line.takeWhile { !it.isWhitespace() } }
    }
}
