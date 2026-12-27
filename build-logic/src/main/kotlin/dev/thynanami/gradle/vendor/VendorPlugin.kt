package dev.thynanami.gradle.vendor

import org.gradle.api.Action
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.newInstance
import org.gradle.kotlin.dsl.register
import javax.inject.Inject

@Suppress("unused") // Instantiated by Gradle
class VendorPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.extensions.create<VendorExtension>("vendor", project)
    }
}

open class VendorExtension(private val project: Project) {
    private val syncAll = project.tasks.register("vendorSync") {
        group = "vendor"
        description = "Export all locked Git sources."
    }
    private val updateAll = project.tasks.register("vendorUpdate") {
        group = "vendor"
        description = "Refresh all Git source locks."
    }

    fun git(name: String, configure: Action<GitSource>): DirectoryProperty {
        require(name.matches(Regex("[a-z][a-zA-Z0-9_-]*"))) { "Invalid vendor source name: $name" }
        val source = project.objects.newInstance<GitSource>().also(configure::execute)
        val revision = requireNotNull(source.revision) { "Specify a tag, branch, commit or ref for $name" }
        if (source.mappings.isEmpty()) source.from(".")

        val suffix = name.replaceFirstChar(Char::uppercaseChar)
        val lock = project.layout.projectDirectory.file("gradle/vendor/$name.lock")
        val build = project.layout.buildDirectory
        val offline = project.gradle.startParameter.isOffline
        val providers = project.providers
        val frozen = providers.environmentVariable("CI").orElse("false")
            .zip(providers.gradleProperty("vendor.frozen").orElse("false")) { ci, strict ->
                (ci.isNotBlank() && !ci.equals("false", ignoreCase = true) && ci != "0") || strict.toBoolean()
            }

        fun lockTask(taskName: String, refresh: Boolean) = project.tasks.register<VendorLockTask>(taskName) {
            group = "vendor"
            description = if (refresh) "Refresh the Git lock for $name." else "Check or initialize the Git lock for $name."
            url.set(source.url)
            ref.set(revision)
            lockFile.set(lock)
            update.set(refresh)
            this.frozen.set(frozen)
            this.offline.set(offline)
        }

        val update = lockTask("vendorUpdate$suffix", true)
        val resolve = lockTask("resolveVendor$suffix", false)
        resolve.configure {
            mustRunAfter(update)
            resolvedCommit.set(build.file("vendor-locks/$name.commit"))
        }
        val sync = project.tasks.register<VendorSyncTask>("vendorSync$suffix") {
            group = "vendor"
            description = "Export the locked Git source for $name."
            url.set(source.url)
            commitFile.set(resolve.flatMap { it.resolvedCommit })
            mappings.set(source.mappings)
            this.offline.set(offline)
            outputDirectory.set(build.dir("vendor/$name"))
        }
        updateAll.configure { dependsOn(update) }
        syncAll.configure { dependsOn(sync) }
        return project.objects.directoryProperty().apply {
            set(sync.flatMap { it.outputDirectory })
            disallowChanges()
        }
    }
}

abstract class GitSource @Inject constructor(private val objects: ObjectFactory) {
    abstract val url: Property<String>
    internal val mappings = mutableListOf<VendorMapping>()
    internal var revision: String? = null
        private set

    fun tag(name: String) = ref("refs/tags/$name")

    @Suppress("unused")
    fun branch(name: String) = ref("refs/heads/$name")

    fun ref(value: String) {
        require(value.startsWith("refs/") || value == "HEAD") { "Use a fully qualified Git ref: $value" }
        select(value)
    }

    @Suppress("unused")
    fun commit(value: String) {
        require(value.matches(commitId)) { "Expected a full Git commit ID: $value" }
        select(value)
    }

    private fun select(value: String) {
        require(revision == null) { "Specify only one tag, branch, commit or ref" }
        revision = value
    }

    fun include(vararg patterns: String) = from(".") { include(*patterns) }

    fun from(path: String, configure: Action<VendorMapping> = Action {}) {
        val mapping = objects.newInstance<VendorMapping>()
        mapping.source.set(relativePath(path))
        mapping.destination.convention(".")
        configure.execute(mapping)
        mappings.add(mapping)
    }
}

abstract class VendorMapping {
    @get:Input abstract val source: Property<String>
    @get:Input abstract val destination: Property<String>
    @get:Input abstract val includes: ListProperty<String>
    @get:Input abstract val excludes: ListProperty<String>

    @Suppress("unused")
    fun into(path: String) = destination.set(relativePath(path))

    fun include(vararg patterns: String) = includes.addAll(checkedPatterns(patterns.asList()))

    @Suppress("unused")
    fun include(patterns: Provider<out Iterable<String>>) = includes.addAll(patterns.map { checkedPatterns(it) })

    fun exclude(vararg patterns: String) = excludes.addAll(*patterns)

    @Suppress("unused")
    fun exclude(patterns: Provider<out Iterable<String>>) = excludes.addAll(patterns)
}

// Gradle treats an empty include list as "include everything".
private fun checkedPatterns(patterns: Iterable<String>): Iterable<String> {
    require(patterns.any()) { "An explicit vendor include list cannot be empty" }
    return patterns
}

internal fun relativePath(path: String): String {
    require(path == "." || (path.isNotBlank() && ':' !in path && '\\' !in path &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." })) {
        "Expected a relative vendor path: $path"
    }
    return path
}
