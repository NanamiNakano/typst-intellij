package dev.thynanami.gradle.cargo

import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CargoVersionPluginTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `changing the Cargo workspace version invalidates the configuration cache`() {
        val project = temp.newFolder("project")
        project.resolve("settings.gradle.kts").writeText("rootProject.name = \"consumer\"")
        project.resolve("build.gradle.kts").writeText(
            """
            plugins { id("dev.thynanami.gradle.cargo-version") }
            tasks.register("printVersion") {
                val release = project.version.toString()
                doLast { println("release=" + release) }
            }
            """.trimIndent()
        )
        val manifest = project.resolve("Cargo.toml")
        val runner = GradleRunner.create()
            .withProjectDir(project)
            .withPluginClasspath()
            .withArguments("--configuration-cache", "printVersion")

        manifest.writeText("[workspace.package]\nversion = \"1.2.3\"\n")
        assertTrue(runner.build().output.contains("release=1.2.3"))
        assertTrue(runner.build().output.contains("Reusing configuration cache"))

        manifest.writeText("[workspace.package]\nversion = \"1.3.0-rc.1\"\n")
        assertTrue(runner.build().output.contains("release=1.3.0-rc.1"))
    }
}
