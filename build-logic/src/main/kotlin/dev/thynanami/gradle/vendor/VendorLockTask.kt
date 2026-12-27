package dev.thynanami.gradle.vendor

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties
import javax.inject.Inject

internal val commitId = Regex("[0-9a-f]{40}([0-9a-f]{24})?")

internal fun ExecOperations.git(vararg args: String, directory: File? = null): String {
    val stdout = ByteArrayOutputStream()
    exec {
        if (directory != null) workingDir(directory)
        environment("GIT_TERMINAL_PROMPT", "0")
        commandLine("git", *args)
        standardOutput = stdout
    }
    return stdout.toString(Charsets.UTF_8).trim()
}

@UntrackedTask(because = "Check the version-controlled lock even when the export is cached")
abstract class VendorLockTask : DefaultTask() {
    @get:Inject abstract val exec: ExecOperations
    @get:Input abstract val url: Property<String>
    @get:Input abstract val ref: Property<String>
    @get:Input abstract val update: Property<Boolean>
    @get:Internal abstract val offline: Property<Boolean>
    @get:Internal abstract val frozen: Property<Boolean>
    @get:Internal abstract val lockFile: RegularFileProperty
    @get:Optional @get:OutputFile abstract val resolvedCommit: RegularFileProperty

    @TaskAction
    fun resolve() {
        val file = lockFile.get().asFile
        val remote = url.get()
        val revision = ref.get()
        val refresh = "vendorUpdate" + file.nameWithoutExtension.replaceFirstChar(Char::uppercaseChar)
        require(remote.isNotBlank() && remote.none { it.isISOControl() }) { "Invalid Git URL" }

        val commit = if (update.get() || !file.exists()) {
            if (frozen.get() || offline.get()) {
                throw GradleException("Cannot write $file in frozen or offline mode. Run $refresh locally and commit the lock.")
            }
            val sha = lookup(remote, revision)
            writeLock(file, "url=${remote.replace("\\", "\\\\")}\nref=$revision\ncommit=$sha\n")
            sha
        } else {
            val lock = Properties().apply { file.reader().use { load(it) } }
            val sha = lock.getProperty("commit", "")
            if (lock["url"] != remote || lock["ref"] != revision || !commitId.matches(sha) ||
                (commitId.matches(revision) && revision != sha)) {
                throw GradleException("Invalid or stale vendor lock $file. Run $refresh to update it.")
            }
            sha
        }
        resolvedCommit.orNull?.asFile?.writeText("$commit\n")
    }

    private fun lookup(remote: String, revision: String): String {
        if (revision.matches(commitId)) return revision
        if (revision != "HEAD") exec.git("check-ref-format", revision)
        val refs = exec.git("ls-remote", "--", remote, revision, "$revision^{}")
            .lineSequence().associate { it.substringAfter('\t') to it.substringBefore('\t') }
        // An annotated tag points at a tag object. Lock its peeled target instead.
        return (refs["$revision^{}"] ?: refs[revision])?.takeIf { it.matches(commitId) }
            ?: throw GradleException("Could not resolve $revision in $remote")
    }

    private fun writeLock(file: File, content: String) {
        val parent = Files.createDirectories(file.parentFile.toPath())
        val temp = Files.createTempFile(parent, file.name, ".tmp")
        try {
            Files.writeString(temp, content)
            Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
