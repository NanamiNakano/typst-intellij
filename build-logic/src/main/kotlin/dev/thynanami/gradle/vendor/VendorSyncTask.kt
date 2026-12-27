package dev.thynanami.gradle.vendor

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject

@CacheableTask
abstract class VendorSyncTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations
    @get:Inject abstract val files: FileSystemOperations
    @get:Inject abstract val archives: ArchiveOperations
    @get:Input abstract val url: Property<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val commitFile: RegularFileProperty
    @get:Nested abstract val mappings: ListProperty<VendorMapping>
    @get:Internal abstract val offline: Property<Boolean>
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun export() {
        if (offline.get()) throw GradleException("No cached export for $name. Run it once without --offline.")
        val commit = commitFile.get().asFile.readText().trim()
        require(commit.matches(commitId))
        val repo = temporaryDir.resolve("repo")
        files.delete { delete(repo) }
        repo.mkdirs()
        try {
            val format = if (commit.length == 64) "sha256" else "sha1"
            exec.git("init", "--quiet", "--bare", "--template=", "--object-format=$format", directory = repo)
            exec.git("fetch", "--quiet", "--no-tags", "--no-recurse-submodules", "--depth=1", "--",
                url.get(), commit, directory = repo)
            check(exec.git("rev-parse", "--verify", "FETCH_HEAD^{commit}", directory = repo) == commit) {
                "Git fetch did not return the locked commit $commit"
            }
            val exports = mappings.get().mapIndexed { index, mapping ->
                mapping to archive(repo, commit, index, mapping)
            }
            files.sync {
                into(outputDirectory)
                duplicatesStrategy = DuplicatesStrategy.FAIL
                includeEmptyDirs = false
                exports.forEach { (mapping, zip) ->
                    from(archives.zipTree(zip)) {
                        into(relativePath(mapping.destination.get()))
                        include(mapping.includes.get())
                        exclude(mapping.excludes.get())
                    }
                }
            }
        } finally {
            files.delete { delete(repo) }
        }
    }

    private fun archive(repo: File, commit: String, index: Int, mapping: VendorMapping): File {
        val path = relativePath(mapping.source.get())
        val tree = if (path == ".") commit else "$commit:$path"
        val zip = repo.resolve("$index.zip")
        // Literal manifests are checked by Git and avoid archiving unrelated files.
        val includes = mapping.includes.get()
        val paths = if (includes.all { '*' !in it && '?' !in it && !it.endsWith('/') }) {
            includes.map(::relativePath)
        } else emptyList()
        // Honor the repository's attributes, without local filters or line-ending preferences.
        val emptyConfig = repo.resolve("empty.config")
        emptyConfig.createNewFile()
        exec.exec {
            workingDir(repo)
            environment("GIT_CONFIG_NOSYSTEM", "1")
            environment("GIT_CONFIG_GLOBAL", emptyConfig.absolutePath)
            environment("GIT_ATTR_NOSYSTEM", "1")
            commandLine("git", "-c", "core.attributesFile=$emptyConfig", "-c", "core.eol=lf",
                "--literal-pathspecs", "archive", "--format=zip", "--output=$zip", tree, "--",
                *paths.toTypedArray())
        }
        return zip
    }
}
