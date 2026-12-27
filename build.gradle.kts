import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("dev.thynanami.gradle.cargo-version")
    id("dev.thynanami.gradle.vendor")
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
    id("org.jetbrains.intellij.platform.grammarkit") version "2.20.1"
    id("org.jetbrains.changelog") version "2.5.0"
}

repositories {
    mavenCentral()

    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    intellijPlatform {
        intellijIdea("2026.3.2")
        compatiblePlugin("PsiViewer")
        testFramework(TestFrameworkType.Platform)
    }
}

val typstSuite = vendor.git("typst") {
    url = "https://github.com/typst/typst.git"
    tag("v0.15.1")
    from("tests/suite") {
        exclude("playground.typ")
    }
    include("LICENSE")
}

val generateTypstFixtures = tasks.register<Exec>("generateTypstFixtures") {
    description = "Generate parser and highlighting fixtures with typst-syntax"
    val suite = typstSuite.asFile
    val output = layout.buildDirectory.dir("generated/typst-fixtures").get().asFile

    inputs.files("Cargo.toml", "Cargo.lock", "crates/typst-fixtures/Cargo.toml")
    inputs.dir("crates/typst-fixtures/src")
    inputs.dir(suite).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(output)

    doFirst {
        output.deleteRecursively()
        commandLine("cargo", "run", "--locked", "-p", "typst-fixtures", "--", suite.get(), output)
    }
}

tasks {
    processTestResources {
        into("typst") { from(typstSuite) }
        from(generateTypstFixtures)
    }

    generateParser {
        sourceFile = file("src/main/grammar/Typst.bnf")
    }
}

sourceSets {
    main {
        java {
            srcDir(tasks.generateParser)
            // Grammar-Kit generates the PSI model. Kotlin parses the document.
            exclude("**/PsiStructure.java")
        }
    }
}
