import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.Serializable
import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.aboutlibraries)
}

private object Versioning {
    const val MODULE_VERSION_CODE_OFFSET = 1000
    val MODULE_RUNTIME_PATHS = arrayOf("ctl", "module", "tailscaled", "scripts/build_ctl.py", "scripts/build_tailscale.py")
    val APP_RUNTIME_PATHS = arrayOf("app", *MODULE_RUNTIME_PATHS)
}

data class AppVersion(
    val count: Int,
    private val tag: String,
    private val dirtyRuntime: Boolean,
    private val moduleCount: Int,
    private val dirtyModule: Boolean,
    private val moduleTag: String = tag,
) : Serializable {
    val appVersionName: String get() = if (dirtyRuntime) "$tag-dirty" else tag
    val moduleVersionCode: Int get() = Versioning.MODULE_VERSION_CODE_OFFSET + moduleCount
    val moduleVersionName: String get() = if (dirtyModule) "$moduleTag-dirty" else moduleTag
}

interface VersionParameters : ValueSourceParameters {
    val repository: DirectoryProperty
}

abstract class AppVersionSource : ValueSource<AppVersion, VersionParameters> {
    @get:Inject
    abstract val exec: ExecOperations

    override fun obtain(): AppVersion {
        val shallow = git("rev-parse", "--is-shallow-repository") == "true"
        if (shallow) return AppVersion(1, "0.1.0", false, 1, false)
        return AppVersion(
            count = git("rev-list", "--count", "HEAD")?.toIntOrNull() ?: 1,
            tag = git("describe", "--tags", "--match", "v[0-9]*", "--abbrev=0")?.removePrefix("v") ?: "0.1.0",
            dirtyRuntime = isDirty(*Versioning.APP_RUNTIME_PATHS),
            moduleCount = git("rev-list", "--count", "HEAD", "--", *Versioning.MODULE_RUNTIME_PATHS)?.toIntOrNull() ?: 1,
            dirtyModule = isDirty(*Versioning.MODULE_RUNTIME_PATHS),
        )
    }

    private fun isDirty(vararg paths: String): Boolean = git("status", "--porcelain", "--untracked-files=normal", "--", *paths) != null

    private fun git(vararg args: String): String? {
        val output = ByteArrayOutputStream()
        val result =
            exec.exec {
                workingDir(parameters.repository.get().asFile)
                commandLine("git", *args)
                standardOutput = output
                errorOutput = OutputStream.nullOutputStream()
                isIgnoreExitValue = true
            }
        return output.toString(Charsets.UTF_8).trim().takeIf { result.exitValue == 0 && it.isNotEmpty() }
    }
}

val appVersion =
    providers
        .environmentVariable("TAILDROID_RELEASE_VERSION")
        .map { record ->
            val (name, code, moduleName, moduleCode) = record.split(' ').also { require(it.size == 4) }
            AppVersion(
                count = code.toInt().also { require(it in 1..2_100_000_000) },
                tag = name,
                dirtyRuntime = false,
                moduleCount = moduleCode.toInt().also { require(it > 0) } - Versioning.MODULE_VERSION_CODE_OFFSET,
                dirtyModule = false,
                moduleTag = moduleName,
            )
        }.orElse(
            providers.of(AppVersionSource::class) {
                parameters.repository.set(rootProject.layout.projectDirectory)
            },
        )

android {
    namespace = "moe.kmou424.taildroid"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "36.1.0"

    defaultConfig {
        val v = appVersion.get()
        applicationId = namespace
        minSdk = 31
        targetSdk = 37
        versionName = v.appVersionName
        versionCode = v.count
        buildConfigField("boolean", "ALLOW_SELF_MODULE_INSTALL", "true")
        buildConfigField("int", "MODULE_VERSION_CODE", v.moduleVersionCode.toString())
        buildConfigField("String", "MODULE_VERSION_NAME", "\"${v.moduleVersionName}\"")
        manifestPlaceholders["taildroidModuleVersionCode"] = v.moduleVersionCode.toString()
        manifestPlaceholders["taildroidModuleVersionName"] = v.moduleVersionName
        ndk { abiFilters += listOf("arm64-v8a", "x86_64", "armeabi-v7a") }
    }

    signingConfigs {
        create("release") {
            val config = rootProject.file("app/keystore.properties")
            if (config.isFile) {
                val properties = Properties().apply { config.reader(Charsets.UTF_8).use { load(it) } }
                val path =
                    requireNotNull(properties.getProperty("keystore.path")?.takeIf { it.isNotBlank() }) {
                        "keystore.path is required for release signing."
                    }
                storeFile = config.parentFile.resolve(path)
                storePassword = properties.getProperty("keystore.password")
                keyAlias = properties.getProperty("key.alias")
                keyPassword = properties.getProperty("key.password")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        localeFilters += listOf("en", "b+zh+Hans", "b+zh+Hant")
    }
    packaging.resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/DEPENDENCIES", "DebugProbesKt.bin")
}

abstract class CollectNotices : Sync() {
    @get:OutputDirectory
    val output: DirectoryProperty = project.objects.directoryProperty()
}

val collectNotices by tasks.registering(CollectNotices::class) {
    from(rootProject.files("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.md"))
    output.set(layout.buildDirectory.dir("generated/taildroidNotices"))
    into(output)
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(collectNotices, CollectNotices::output)
    }
    onVariants(selector().withBuildType("release")) { variant ->
        registerRuntimeAudit(variant.runtimeConfiguration)
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.material3)
    implementation(libs.material.icons)
    implementation(libs.material.color.utilities)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.datastore)
    implementation(libs.serialization)
    implementation(libs.libsu)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.icons)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.nav)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}

fun Project.registerRuntimeAudit(configuration: Configuration) {
    tasks.register("verifyRuntimeDependencies") {
        group = "verification"
        description = "Checks the resolved Companion release runtime for build-time or unwanted libraries."
        val coordinates =
            configuration.incoming.resolutionResult.rootComponent.map { root ->
                val visited = mutableSetOf<org.gradle.api.artifacts.component.ComponentIdentifier>()
                val artifacts = sortedSetOf<String>()

                fun walk(component: org.gradle.api.artifacts.result.ResolvedComponentResult) {
                    if (!visited.add(component.id)) return
                    (component.id as? ModuleComponentIdentifier)?.let { artifacts += "${it.group}:${it.module}" }
                    component.dependencies.forEach { dependency ->
                        when (dependency) {
                            is org.gradle.api.artifacts.result.ResolvedDependencyResult -> walk(dependency.selected)
                            is org.gradle.api.artifacts.result.UnresolvedDependencyResult -> throw dependency.failure
                        }
                    }
                }
                walk(root)
                artifacts.toList()
            }
        inputs.property("coordinates", coordinates)
        doLast {
            val forbidden =
                listOf(
                    "com.fasterxml.jackson",
                    "com.mikepenz:aboutlibraries",
                    "io.github.libxposed:",
                    "org.jetbrains.kotlin:kotlin-reflect",
                    "com.pinterest.ktlint:",
                )
            val unwanted = coordinates.get().filter { artifact -> forbidden.any(artifact::startsWith) }
            check(unwanted.isEmpty()) { "Forbidden release runtime dependencies: ${unwanted.joinToString()}" }
            logger.lifecycle("Verified ${coordinates.get().size} release runtime coordinates.")
        }
    }
}
