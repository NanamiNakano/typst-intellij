package dev.thynanami.idea.typst

import java.io.File

internal object Suite {
    private val root = File(checkNotNull(javaClass.getResource("/typst")) {
        "Missing Typst test resources. Run ./gradlew processTestResources."
    }.toURI())
    val path: String = root.path

    private val header = Regex("(?m)^--- ")
    private val note = Regex("(?m)^ *// (Error|Warning|Hint):[^\n]*\n")

    data class Case(val name: String, val source: String)

    private val filesByDirectory by lazy {
        root.walkTopDown()
            .filter { it.isFile && it.extension == "typ" }
            .map { it.relativeTo(root).invariantSeparatorsPath.removeSuffix(".typ") }
            .sorted()
            .groupBy { it.substringBeforeLast('/', ".") }
            .also { check(it.isNotEmpty()) { "No Typst test files in $root" } }
    }

    val directories get() = filesByDirectory.keys

    fun files(directory: String) = filesByDirectory.getValue(directory)

    fun cases(file: String): List<Case> {
        val sections = root.resolve("$file.typ").readText().split(header).drop(1)
        return sections.map { section ->
            val name = section.substringBefore(' ')
            val source = section.substringAfter('\n').replace(note, "")
            Case(name, source)
        }
    }
}
