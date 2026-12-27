package dev.thynanami.gradle.cargo

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.tomlj.Toml

@Suppress("unused") // Instantiated by Gradle
class CargoVersionPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val manifest = project.layout.projectDirectory.file("Cargo.toml")
        val cargo = Toml.parse(project.providers.fileContents(manifest).asText.get())
        check(!cargo.hasErrors()) { cargo.errors().joinToString("\n", prefix = "Invalid Cargo.toml:\n") }
        project.version = cargo.getString("workspace.package.version")
            ?: error("Missing [workspace.package] version in Cargo.toml")
    }
}
