package dev.thynanami.gradle.vendor

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties

class VendorPluginTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var repo: File
    private lateinit var project: File
    private lateinit var initial: String
    private val lock get() = project.resolve("gradle/vendor/typst.lock")

    @Before
    fun setup() {
        repo = temp.newFolder("upstream")
        git("init", "-b", "main")
        git("config", "user.name", "Test")
        git("config", "user.email", "test@example.org")
        repo.resolve("suite").mkdir()
        repo.resolve("suite/keep.typ").writeText("first")
        repo.resolve("suite/ignore.typ").writeText("ignored")
        repo.resolve("suite/notes.txt").writeText("ignored")
        repo.resolve("LICENSE").writeText("license")
        git("add", ".")
        git("commit", "-m", "initial")
        initial = git("rev-parse", "HEAD")
        git("tag", "v1")
        project = temp.newFolder("project")
        project.resolve("settings.gradle.kts").writeText(
            """
            rootProject.name = "consumer"
            buildCache { local { directory = file("../cache") } }
            """.trimIndent()
        )
    }

    @Test
    fun `consuming a mapped source is lazy and the cache works across checkouts`() {
        script(
            """
            val suite = vendor.git("typst") {
                url = upstream
                branch("main")
                from("suite") {
                    include(providers.gradleProperty("pattern").orElse("*.typ").map { listOf(it) })
                    exclude("ignore.typ")
                    into("cases")
                }
                include("LICENSE")
            }
            tasks.register<Sync>("consume") {
                from(suite.file("LICENSE"))
                from(suite.dir("cases")) { into("cases") }
                into(layout.buildDirectory.dir("copy"))
            }
            """
        )
        runner("help").build()
        assertFalse(lock.exists())
        runner("consume").build()
        assertEquals(initial, locked("typst"))
        val copy = project.resolve("build/copy")
        val paths = copy.walk().filter { it.isFile }.map { it.relativeTo(copy).invariantSeparatorsPath }
        assertEquals(setOf("cases/keep.typ", "LICENSE"), paths.toSet())

        val second = runner("consume").build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":vendorSyncTypst")?.outcome)
        assertTrue(second.output.contains("Reusing configuration cache"))

        val checkout = temp.newFolder("checkout")
        for (file in listOf("settings.gradle.kts", "build.gradle.kts", "gradle/vendor/typst.lock")) {
            project.resolve(file).copyTo(checkout.resolve(file))
        }
        project = checkout
        val restored = runner("consume", "--offline").build()
        assertEquals(TaskOutcome.FROM_CACHE, restored.task(":vendorSyncTypst")?.outcome)
        assertEquals("first", project.resolve("build/copy/cases/keep.typ").readText())

        runner("consume", "-Ppattern=notes.txt", "--offline").buildAndFail()
        runner("consume", "-Ppattern=notes.txt").build()
        assertEquals("ignored", project.resolve("build/copy/cases/notes.txt").readText())
        assertFalse(project.resolve("build/vendor/typst/cases/keep.typ").exists())
    }

    @Test
    fun `all refs pin commits and updating a moved branch only refreshes its output`() {
        git("tag", "-a", "annotated", "-m", "release")
        git("update-ref", "refs/pull/42/head", initial)
        script(
            """
            vendor.git("typst") { url = upstream; branch("main") }
            vendor.git("release") { url = upstream; tag("v1") }
            vendor.git("annotated") { url = upstream; tag("annotated") }
            vendor.git("pull") { url = upstream; ref("refs/pull/42/head") }
            vendor.git("fixed") { url = upstream; commit("$initial") }
            """
        )
        runner("vendorSync").build()
        for (source in listOf("typst", "release", "annotated", "pull", "fixed")) {
            assertEquals(initial, locked(source))
        }
        git("mv", "suite/keep.typ", "suite/new.typ")
        git("commit", "-m", "move")
        runner("vendorSyncTypst", "--rerun-tasks").build()
        val suite = project.resolve("build/vendor/typst/suite")
        assertEquals("first", suite.resolve("keep.typ").readText())

        val updated = runner("vendorUpdateTypst", "vendorSync").build()
        assertEquals(git("rev-parse", "HEAD"), locked("typst"))
        assertFalse(suite.resolve("keep.typ").exists())
        assertTrue(suite.resolve("new.typ").exists())
        assertEquals(TaskOutcome.UP_TO_DATE, updated.task(":vendorSyncRelease")?.outcome)
    }

    @Test
    fun `frozen and offline builds never repair locks even with a warm cache`() {
        script("""vendor.git("typst") { url = upstream; tag("v1") }""")
        runner("vendorSync").build()
        val original = lock.readText()
        assertTrue(lock.delete())
        runner("vendorSync", ci = true).buildAndFail()
        runner("vendorSync", "--offline").buildAndFail()
        runner("vendorUpdate", "-Pvendor.frozen=true").buildAndFail()
        assertFalse(lock.exists())

        val stale = original.replace("refs/tags/v1", "refs/heads/main")
        lock.writeText(stale)
        runner("vendorSync").buildAndFail()
        assertEquals(stale, lock.readText())
        runner("vendorUpdate").build()
        assertEquals(original, lock.readText())
    }

    private fun locked(source: String) = Properties().apply {
        project.resolve("gradle/vendor/$source.lock").reader().use { load(it) }
    }.getProperty("commit")

    private fun script(body: String) {
        project.resolve("build.gradle.kts").writeText(
            """
            plugins { id("dev.thynanami.gradle.vendor") }
            val upstream = file("../upstream").toPath().toUri().toString()
            $body
            """.trimIndent()
        )
    }

    private fun runner(vararg args: String, ci: Boolean = false) = GradleRunner.create()
        .withProjectDir(project)
        .withPluginClasspath()
        .withEnvironment(if (ci) System.getenv() + ("CI" to "true") else System.getenv() - "CI")
        .withArguments("--build-cache", "--configuration-cache", *args)

    private fun git(vararg args: String): String {
        val builder = ProcessBuilder("git", *args).directory(repo).redirectErrorStream(true)
        builder.environment()["GIT_CONFIG_GLOBAL"] = repo.resolve("missing.gitconfig").path
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText().trim()
        check(process.waitFor() == 0) { output }
        return output
    }
}
