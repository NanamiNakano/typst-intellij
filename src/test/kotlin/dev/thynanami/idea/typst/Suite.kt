package dev.thynanami.idea.typst

import java.io.File

internal object Suite {
    private val root = File(checkNotNull(javaClass.getResource("/typst")) {
        "Missing Typst test resources. Run ./gradlew processTestResources."
    }.toURI())
    val path: String = root.path

    private val header = Regex("(?m)^--- ")
    private val note = Regex("(?m)^ *// (Error|Warning|Hint):[^\n]*\n")

    data class Case(val file: File, val name: String, val source: String, val expected: String)

    private val casesByDirectory by lazy {
        root.walkTopDown()
            .filter { it.isFile && it.extension == "typ" }
            .sortedBy { it.invariantSeparatorsPath }
            .flatMap(::readCases)
            .groupBy { it.file.parentFile.relativeTo(root).invariantSeparatorsPath.ifEmpty { "." } }
            .also { check(it.isNotEmpty()) { "No Typst test cases in $root" } }
    }

    val directories get() = casesByDirectory.keys

    fun cases(directory: String) = casesByDirectory.getValue(directory)

    private fun readCases(file: File): List<Case> {
        val sections = file.readText().split(header).drop(1)
        val expected = file.resolveSibling("${file.nameWithoutExtension}.txt").readLines()
        check(sections.size == expected.size) {
            "$file has ${sections.size} cases and ${expected.size} expectations"
        }
        return sections.zip(expected) { section, tree ->
            val name = section.substringBefore(' ')
            val source = section.substringAfter('\n').replace(note, "")
            Case(file, name, source, tree)
        }
    }
}
