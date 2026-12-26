import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

abstract class GenerateRuntimeConfigsTask : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Optional
    @get:InputFile
    abstract val localPropertiesFile: RegularFileProperty

    @get:Input
    abstract val appVersionName: Property<String>

    @get:Input
    abstract val appVersionCode: Property<Int>

    @get:Input
    abstract val supabaseUrl: Property<String>

    @get:Input
    abstract val supabaseAnonKey: Property<String>

    @get:Input
    abstract val supabaseFallbackUrl: Property<String>

    @get:Input
    abstract val sentryDesktopDsn: Property<String>

    @get:Input
    abstract val sentryEnvironment: Property<String>

    @get:Input
    abstract val tmdbApiKey: Property<String>

    @TaskAction
    fun generate() {
        val props = Properties()
        localPropertiesFile.asFile.orNull?.takeIf { it.exists() }?.inputStream()?.use { props.load(it) }

        val outDir = outputDir.get().asFile
        outDir.resolve("com/nuvio/app/core/network").apply {
            mkdirs()
            resolve("SupabaseConfig.kt").writeText(
                """
                |package com.nuvio.app.core.network
                |
                |object SupabaseConfig {
                |    const val URL = "${supabaseUrl.get()}"
                |    const val ANON_KEY = "${supabaseAnonKey.get()}"
                |    const val FALLBACK_URL = "${supabaseFallbackUrl.get()}"
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/core/diagnostics").apply {
            mkdirs()
            resolve("SentryConfig.kt").writeText(
                """
                |package com.nuvio.app.core.diagnostics
                |
                |object SentryConfig {
                |    const val DESKTOP_DSN = "${sentryDesktopDsn.get()}"
                |    const val ENVIRONMENT = "${sentryEnvironment.get()}"
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/tmdb").apply {
            mkdirs()
            resolve("TmdbConfig.kt").writeText(
                """
                |package com.nuvio.app.features.tmdb
                |
                |object TmdbConfig {
                |    const val API_KEY = "${tmdbApiKey.get()}"
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/trakt").apply {
            mkdirs()
            resolve("TraktConfig.kt").writeText(
                """
                |package com.nuvio.app.features.trakt
                |
                |object TraktConfig {
                |    const val CLIENT_ID = "${props.getProperty("TRAKT_CLIENT_ID", "")}" 
                |    const val CLIENT_SECRET = "${props.getProperty("TRAKT_CLIENT_SECRET", "")}" 
                |    const val REDIRECT_URI = "${props.getProperty("TRAKT_REDIRECT_URI", "nuvio://auth/trakt")}" 
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/simkl").apply {
            mkdirs()
            resolve("SimklConfig.kt").writeText(
                """
                |package com.nuvio.app.features.simkl
                |
                |object SimklConfig {
                |    const val CLIENT_ID = "${props.getProperty("SIMKL_CLIENT_ID", "")}"
                |    const val APP_NAME = "${props.getProperty("SIMKL_APP_NAME", "nuvio")}"
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/discordrpc").apply {
            mkdirs()
            resolve("DiscordConfig.kt").writeText(
                """
                |package com.nuvio.app.features.discordrpc
                |
                |object DiscordConfig {
                |    const val CLIENT_ID = "${props.getProperty("NUVIO_DISCORD_CLIENT_ID", "1538974392376369212")}" 
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/mdblist").apply {
            mkdirs()
            resolve("MdbListConfig.kt").writeText(
                """
                |package com.nuvio.app.features.mdblist
                |
                |object MdbListConfig {
                |    const val CLIENT_ID = "${props.getProperty("MDBLIST_CLIENT_ID", "")}" 
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/player/skip").apply {
            mkdirs()
            resolve("IntroDbConfig.kt").writeText(
                """
                |package com.nuvio.app.features.player.skip
                |
                |object IntroDbConfig {
                |    const val URL = "${props.getProperty("INTRODB_API_URL", "")}" 
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/details").apply {
            mkdirs()
            resolve("ImdbEpisodeRatingsConfig.kt").writeText(
                """
                |package com.nuvio.app.features.details
                |
                |object ImdbEpisodeRatingsConfig {
                |    const val IMDB_RATINGS_API_BASE_URL = "${props.getProperty("IMDB_RATINGS_API_BASE_URL", "")}" 
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/debrid").apply {
            mkdirs()
            resolve("PremiumizeConfig.kt").writeText(
                """
                |package com.nuvio.app.features.debrid
                |
                |object PremiumizeConfig {
                |    const val CLIENT_ID = "${props.getProperty("PREMIUMIZE_CLIENT_ID", "")}"
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/core/build").apply {
            mkdirs()
            resolve("AppVersionConfig.kt").writeText(
                """
                |package com.nuvio.app.core.build
                |
                |object AppVersionConfig {
                |    const val VERSION_NAME = "${appVersionName.get()}"
                |    const val VERSION_CODE = ${appVersionCode.get()}
                |}
                """.trimMargin()
            )
        }

        outDir.resolve("com/nuvio/app/features/settings").apply {
            mkdirs()
            resolve("CommunityConfig.kt").writeText(
                """
                |package com.nuvio.app.features.settings
                |
                |object CommunityConfig {
                |    const val CONTRIBUTIONS_URL = "${props.getProperty("CONTRIBUTIONS_URL", "")}" 
                |    const val SUPPORTERS_WALL_URL = "${props.getProperty("SUPPORTERS_WALL_URL", "https://nuvio.tv/api/supporters/wall")}"
                |    const val DONATIONS_BASE_URL = "${props.getProperty("DONATIONS_BASE_URL", "")}" 
                |    const val DONATIONS_DONATE_URL = "${props.getProperty("DONATIONS_DONATE_URL", "")}" 
                |}
                """.trimMargin()
            )
        }
    }
}

fun cmdQuote(value: String): String = "\"${value.replace("\"", "\"\"")}\""

fun psSingleQuote(value: String): String = "'${value.replace("'", "''")}'"

fun semanticVersionSortKey(value: String): String =
    value.split('.', '-', '_')
        .joinToString(".") { part ->
            part.toIntOrNull()?.toString()?.padStart(8, '0') ?: part
        }

fun newestDirectory(root: File): File? =
    root.takeIf(File::exists)
        ?.listFiles(File::isDirectory)
        ?.maxByOrNull { semanticVersionSortKey(it.name) }

fun jpackageCompatibleVersion(version: String): String {
    val versionCore = version.substringBefore('-').substringBefore('+').trim()
    val parts = versionCore.split('.').filter { it.isNotBlank() }
    require(parts.isNotEmpty() && parts.size <= 3) {
        "Desktop package version must use one to three numeric components: $version"
    }
    val numbers = parts.map { part ->
        part.toIntOrNull() ?: error("Desktop package version component is not numeric: $version")
    }.toMutableList()
    require(numbers.all { it >= 0 }) {
        "Desktop package version components must not be negative: $version"
    }
    while (numbers.size < 3) {
        numbers += 0
    }
    numbers[0] = numbers[0].coerceAtLeast(1)
    return numbers.joinToString(".")
}

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxSerialization)
}

val localProperties = Properties().apply {
    val propsFile = rootProject.file("local.properties")
    if (propsFile.exists()) propsFile.inputStream().use { load(it) }
}

fun localOrEnvProperty(name: String): String? =
    (
        providers.gradleProperty(name).orNull
            ?: System.getenv(name)
            ?: localProperties.getProperty(name)
        )
        ?.trim()
        ?.takeIf { it.isNotBlank() }

val desktopVersionConfigFile = rootProject.file("composeApp/Configuration/DesktopVersion.properties")
val desktopVersionProps = Properties().apply {
    if (desktopVersionConfigFile.exists()) {
        desktopVersionConfigFile.inputStream().use { load(it) }
    }
}
val desktopReleaseVersionName = (
    providers.gradleProperty("nuvio.desktop.versionName").orNull
        ?: System.getenv("NUVIO_DESKTOP_VERSION_NAME")
        ?: localProperties.getProperty("NUVIO_DESKTOP_VERSION_NAME")
        ?: desktopVersionProps.getProperty("VERSION_NAME")
        ?: "0.1.0"
    ).trim()
require(desktopReleaseVersionName.isNotBlank()) {
    "Desktop version name must not be blank."
}
val desktopReleaseVersionCode = (
    providers.gradleProperty("nuvio.desktop.versionCode").orNull
        ?: System.getenv("NUVIO_DESKTOP_VERSION_CODE")
        ?: localProperties.getProperty("NUVIO_DESKTOP_VERSION_CODE")
        ?: desktopVersionProps.getProperty("VERSION_CODE")
    )?.trim()
    ?.takeIf { it.isNotBlank() }
    ?.toIntOrNull()
    ?: 1
val desktopReleasePackageVersion = jpackageCompatibleVersion(desktopReleaseVersionName)
val windowsMsiUpgradeUuid = "395990ee-9b8a-3548-922c-e7a23a495b8d"
val generatedRuntimeConfigDir = layout.buildDirectory.dir("generated/runtime-config/kotlin")
val desktopSentryResourceDir = rootProject.layout.projectDirectory.dir("desktopSentry/build/generated/sentry")
val requestedGradleTasks = gradle.startParameter.taskNames.map { taskName ->
    taskName.substringAfterLast(':').lowercase()
}

fun runtimeConfigValue(key: String, fallback: String = ""): String =
    localProperties.getProperty(key)?.trim()?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(key).orNull?.trim()?.takeIf { it.isNotBlank() }
        ?: fallback

val generateRuntimeConfigs = tasks.register<GenerateRuntimeConfigsTask>("generateRuntimeConfigs") {
    outputDir.set(generatedRuntimeConfigDir)
    val localProps = rootProject.layout.projectDirectory.file("local.properties")
    if (localProps.asFile.exists()) {
        localPropertiesFile.set(localProps)
    }
    appVersionName.set(desktopReleaseVersionName)
    appVersionCode.set(desktopReleaseVersionCode)
    supabaseUrl.set(runtimeConfigValue("NUVIO_SUPABASE_URL"))
    supabaseAnonKey.set(runtimeConfigValue("NUVIO_SUPABASE_ANON_KEY"))
    supabaseFallbackUrl.set(runtimeConfigValue("NUVIO_SUPABASE_FALLBACK_URL"))
    sentryDesktopDsn.set(runtimeConfigValue("SENTRY_DESKTOP_DSN"))
    tmdbApiKey.set(runtimeConfigValue("TMDB_API_KEY"))
    sentryEnvironment.set(
        when {
            requestedGradleTasks.any { "debug" in it } -> "debug"
            else -> "production"
        }
    )
}

val windowsPlayerBridgeArch = when (System.getProperty("os.arch").lowercase()) {
    "aarch64", "arm64" -> "arm64"
    "x86" -> "x86"
    else -> "x64"
}
val windowsPlayerBridgeSource = layout.projectDirectory.file("src/desktopMain/native/windows/player_bridge.cpp")
val windowsPlayerBridgeOutput = layout.buildDirectory.file("native/windows/player_bridge.dll")
val windowsPlayerBridgeImportLib = layout.buildDirectory.file("native/windows/player_bridge.lib")
val windowsPlayerBridgePdb = layout.buildDirectory.file("native/windows/player_bridge.pdb")
val windowsPlayerBridgeObj = layout.buildDirectory.file("native/windows/player_bridge.obj")
val windowsPlayerBridgeScript = layout.buildDirectory.file("native/windows/build-player-bridge.bat")
val windowsPlayerRuntimeOutput = layout.buildDirectory.dir("native/windows-runtime")
windowsPlayerBridgeOutput.get().asFile.parentFile.mkdirs()
val windowsWebView2Root = providers.gradleProperty("nuvio.webview2.dir").orNull
    ?.takeIf { it.isNotBlank() }
    ?.let(::File)
    ?: newestDirectory(File(System.getProperty("user.home"), ".nuget/packages/microsoft.web.webview2"))
    ?: File("__missing_webview2__")
val windowsWebView2IncludeDir = File(windowsWebView2Root, "build/native/include")
val windowsWebView2NativeDir = File(windowsWebView2Root, "build/native/$windowsPlayerBridgeArch")
val windowsWebView2LoaderLib = File(windowsWebView2NativeDir, "WebView2Loader.dll.lib")
val windowsWebView2LoaderDll = File(windowsWebView2NativeDir, "WebView2Loader.dll")
val bundledWindowsLibmpvRuntimeDir = layout.projectDirectory.dir("src/desktopMain/native/windows/runtime").asFile
val windowsLibmpvRuntimeDirOverride = providers.gradleProperty("nuvio.windows.libmpv.runtimeDir").orNull
    ?.takeIf { it.isNotBlank() }
    ?.let(::File)
val windowsLibmpvRuntimeDir = windowsLibmpvRuntimeDirOverride
    ?: bundledWindowsLibmpvRuntimeDir.takeIf { File(it, "libmpv-2.dll").exists() }
val windowsLibmpvDllOverride = providers.gradleProperty("nuvio.windows.libmpv.dll").orNull
    ?.takeIf { it.isNotBlank() }
    ?.let(::File)
val windowsLibmpvDll = windowsLibmpvDllOverride
    ?: windowsLibmpvRuntimeDir?.resolve("libmpv-2.dll")
    ?: listOf(
        File("C:/msys64/ucrt64/bin/libmpv-2.dll"),
        File("C:/msys64/mingw64/bin/libmpv-2.dll"),
    ).firstOrNull(File::exists)
val windowsCppRuntimeDllNames = listOf(
    "vcruntime140.dll",
    "vcruntime140_1.dll",
    "msvcp140.dll",
    "msvcp140_1.dll",
    "msvcp140_2.dll",
    "msvcp140_atomic_wait.dll",
    "msvcp140_codecvt_ids.dll",
    "concrt140.dll",
)
val windowsCppRuntimeDlls = windowsCppRuntimeDllNames
    .map { File("C:/Windows/System32", it) }
    .filter(File::exists)
val windowsVsWhere = File("C:/Program Files (x86)/Microsoft Visual Studio/Installer/vswhere.exe")
val windowsVcvarsRelativePath = when (windowsPlayerBridgeArch) {
    "x86" -> "VC\\Auxiliary\\Build\\vcvars32.bat"
    "arm64" -> "VC\\Auxiliary\\Build\\vcvarsarm64.bat"
    else -> "VC\\Auxiliary\\Build\\vcvars64.bat"
}
val windowsVcvarsPath = providers.gradleProperty("nuvio.windows.vcvars.path").orNull
    ?.takeIf { it.isNotBlank() }
val windowsPlayerBridgeJavaHome = providers.systemProperty("java.home").get()
val missingWindowsPlayerBridgeInputs = listOfNotNull(
    "WebView2.h".takeUnless { windowsWebView2IncludeDir.resolve("WebView2.h").exists() },
    "WebView2Loader.dll.lib".takeUnless { windowsWebView2LoaderLib.exists() },
)
val missingWindowsPlayerBridgeMessage = """
    Windows desktop player bridge inputs are missing: ${missingWindowsPlayerBridgeInputs.joinToString()}.
    Install the Microsoft.Web.WebView2 NuGet package or pass -Pnuvio.webview2.dir=C:/path/to/microsoft.web.webview2/version.
    libmpv is loaded at runtime; pass -Pnuvio.windows.libmpv.runtimeDir=C:/path/to/mpv-dlls to bundle it.
""".trimIndent()
val windowsPlayerBridgeCommand = if (missingWindowsPlayerBridgeInputs.isNotEmpty()) {
    listOf(
        "cmd",
        "/c",
        "echo ${missingWindowsPlayerBridgeMessage.replace("\n", " ")} 1>&2 && exit /b 1",
    )
} else {
    val sourceFile = windowsPlayerBridgeSource.asFile
    val outputFile = windowsPlayerBridgeOutput.get().asFile
    val importLibFile = windowsPlayerBridgeImportLib.get().asFile
    val pdbFile = windowsPlayerBridgePdb.get().asFile
    val objFile = windowsPlayerBridgeObj.get().asFile
    val javaIncludeDir = File(windowsPlayerBridgeJavaHome, "include")
    val javaWin32IncludeDir = File(javaIncludeDir, "win32")
    val compileCommand = listOf(
        "cl",
        "/nologo",
        "/EHsc",
        "/std:c++17",
        "/LD",
        "/DUNICODE",
        "/D_UNICODE",
        "/DNOMINMAX",
        "/DWIN32_LEAN_AND_MEAN",
        "/permissive-",
        cmdQuote(sourceFile.absolutePath),
        "/I${cmdQuote(javaIncludeDir.absolutePath)}",
        "/I${cmdQuote(javaWin32IncludeDir.absolutePath)}",
        "/I${cmdQuote(windowsWebView2IncludeDir.absolutePath)}",
        "/Fo${cmdQuote(objFile.absolutePath)}",
        "/Fd${cmdQuote(pdbFile.absolutePath)}",
        "/Fe${cmdQuote(outputFile.absolutePath)}",
        "/link",
        "/NOLOGO",
        "/INCREMENTAL:NO",
        "/IMPLIB:${cmdQuote(importLibFile.absolutePath)}",
        cmdQuote(windowsWebView2LoaderLib.absolutePath),
        "Ole32.lib",
        "User32.lib",
        "Gdi32.lib",
        "Dwmapi.lib",
        "Shell32.lib",
        "D3d11.lib",
    ).joinToString(" ")
    val powershellCompileCommand = compileCommand.replace("\"", "__DQ__")
    val powershellCommand = """
        ${'$'}ErrorActionPreference = 'Stop'
        ${'$'}dq = [char]34
        ${'$'}vcvars = ${psSingleQuote(windowsVcvarsPath.orEmpty())}
        if ([string]::IsNullOrWhiteSpace(${'$'}vcvars)) {
          ${'$'}vswhere = ${psSingleQuote(windowsVsWhere.absolutePath)}
          if (Test-Path -LiteralPath ${'$'}vswhere) {
            ${'$'}vcvars = & ${'$'}vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -find ${psSingleQuote(windowsVcvarsRelativePath)} | Select-Object -First 1
          }
        }
        if ([string]::IsNullOrWhiteSpace(${'$'}vcvars) -or -not (Test-Path -LiteralPath ${'$'}vcvars)) {
          Write-Error 'Visual Studio C++ toolchain was not found. Install MSVC or pass -Pnuvio.windows.vcvars.path=C:\path\to\vcvars64.bat.'
          exit 1
        }
        ${'$'}vcvars = ([string]${'$'}vcvars).Trim()
        ${'$'}bat = ${psSingleQuote(windowsPlayerBridgeScript.get().asFile.absolutePath)}
        ${'$'}compile = ${psSingleQuote(powershellCompileCommand)}.Replace('__DQ__', ${'$'}dq)
        ${'$'}lines = @(
          '@echo off',
          ('set {0}VCVARS={1}{0}' -f ${'$'}dq, ${'$'}vcvars),
          ('call {0}%VCVARS%{0} >nul' -f ${'$'}dq),
          'if errorlevel 1 exit /b %errorlevel%',
          ${'$'}compile,
          'exit /b %ERRORLEVEL%'
        )
        Set-Content -LiteralPath ${'$'}bat -Value ${'$'}lines -Encoding ASCII
        & cmd.exe /d /c ${'$'}bat
        ${'$'}code = ${'$'}LASTEXITCODE
        if (${'$'}code -ne 0) { exit ${'$'}code }
    """.trimIndent()
    listOf(
        "powershell",
        "-NoProfile",
        "-ExecutionPolicy",
        "Bypass",
        "-Command",
        powershellCommand,
    )
}
val buildWindowsPlayerBridge = tasks.register<Exec>("buildWindowsPlayerBridge") {
    val bridge = windowsPlayerBridgeOutput
    val hasBridgeInputs = missingWindowsPlayerBridgeInputs.isEmpty()
    inputs.file(windowsPlayerBridgeSource)
    if (windowsWebView2IncludeDir.exists()) {
        inputs.dir(windowsWebView2IncludeDir)
    }
    if (windowsWebView2LoaderLib.exists()) {
        inputs.file(windowsWebView2LoaderLib)
    }
    outputs.file(bridge)
    outputs.file(windowsPlayerBridgeImportLib)
    outputs.file(windowsPlayerBridgePdb)
    // Let Gradle track source changes. Keep a prebuilt bridge usable without the WebView2 SDK.
    onlyIf { hasBridgeInputs || !bridge.get().asFile.exists() }
    commandLine(windowsPlayerBridgeCommand)
}

val prepareWindowsPlayerRuntime = tasks.register<Sync>("prepareWindowsPlayerRuntime") {
    into(windowsPlayerRuntimeOutput)
    if (windowsWebView2LoaderDll.exists()) {
        from(windowsWebView2LoaderDll)
    }
    windowsCppRuntimeDlls.forEach { dllFile ->
        from(dllFile)
    }
    when {
        windowsLibmpvRuntimeDir?.exists() == true -> {
            from(windowsLibmpvRuntimeDir) {
                include("*.dll")
            }
        }
        windowsLibmpvDll?.exists() == true -> {
            from(windowsLibmpvDll)
        }
    }
}

val generateWindowsPlayerRuntimeIndex = tasks.register<GenerateNativeRuntimeIndexTask>("generateWindowsPlayerRuntimeIndex") {
    dependsOn(prepareWindowsPlayerRuntime)
    runtimeDir.set(windowsPlayerRuntimeOutput)
    indexFile.set(windowsPlayerRuntimeOutput.map { it.file("runtime-files.txt") })
}

abstract class GenerateNativeRuntimeIndexTask : DefaultTask() {
    @get:InputDirectory
    abstract val runtimeDir: DirectoryProperty

    @get:OutputFile
    abstract val indexFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val dir = runtimeDir.get().asFile
        val files = dir
            .listFiles { file -> file.isFile && file.name != indexFile.get().asFile.name }
            .orEmpty()
            .map { it.name }
            .sorted()
        indexFile.get().asFile.writeText(files.joinToString(separator = "\n", postfix = "\n"))
    }
}

// Built-in Usenet starts the engine executable that NuvioMedia/nuvio-usenet-engine built, tested
// and published for its source. It is downloaded during a build, never at configuration time, and
// verified against its checksum before it is packaged.
val usenetEngineRelease = "usenet-desktop-7aa1cabcf859a259"
val usenetEngineSha256 = "5e475c328efb57213430f89d19da590d105f40e0a8ad0f45dd4abb2c2c19a1f6"
val isX64Host = System.getProperty("os.arch").lowercase() in setOf("amd64", "x86_64", "x64")
val downloadUsenetEngine = tasks.register<DownloadUsenetEngineTask>("downloadUsenetEngine") {
    enabled = isX64Host
    val asset = "nuvio-usenet-windows-x64.exe"
    url.set("https://github.com/NuvioMedia/nuvio-usenet-engine/releases/download/$usenetEngineRelease/$asset")
    sha256.set(usenetEngineSha256)
    outputFile.set(layout.buildDirectory.file("usenet-engine/$usenetEngineRelease/windows-x64/nuvio-usenet.exe"))
}
val usenetEngineLicenses = rootProject.layout.projectDirectory.dir("native/usenet/licenses")

abstract class DownloadUsenetEngineTask : DefaultTask() {
    @get:Input
    abstract val url: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun download() {
        val binary = outputFile.get().asFile
        binary.parentFile.mkdirs()
        val partial = File(binary.path + ".part")
        val source = URI(url.get())
        try {
            source.toURL().openConnection().apply {
                connectTimeout = 30_000
                readTimeout = 60_000
            }.getInputStream().use { input -> partial.outputStream().use { input.copyTo(it) } }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(partial.readBytes()).joinToString("") { "%02x".format(it) }
            check(digest == sha256.get()) { "Checksum mismatch for $source" }
            partial.setExecutable(true, false)
            Files.move(partial.toPath(), binary.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            partial.delete()
        }
    }
}

tasks.withType<Jar>().matching { it.name == "desktopJar" }.configureEach {
    dependsOn(buildWindowsPlayerBridge, prepareWindowsPlayerRuntime, generateWindowsPlayerRuntimeIndex)
    from(windowsPlayerBridgeOutput) {
        into("native/windows")
    }
    from(windowsPlayerRuntimeOutput) {
        into("native/windows")
    }
    from(layout.projectDirectory.file("src/desktopMain/native/windows/engine/nuvio_engine.dll")) {
        into("native/windows")
    }
    if (isX64Host) {
        from(downloadUsenetEngine) {
            into("native/windows")
        }
    }
    from(usenetEngineLicenses) {
        into("licenses/usenet-engine")
    }
}

val desktopNativePlayerTasks = setOf(
    "run",
    "runRelease",
    "desktopRun",
    "runDistributable",
    "runReleaseDistributable",
    "desktopRunHot",
    "hotRunDesktop",
    "hotRunDesktopAsync",
    "hotDevDesktop",
    "hotDevDesktopAsync",
    "createDistributable",
    "createReleaseDistributable",
    "createRuntimeImage",
    "package",
    "packageDistributionForCurrentOS",
    "packageMsi",
    "packageUberJarForCurrentOS",
    "packageReleaseDistributionForCurrentOS",
    "packageReleaseMsi",
    "packageReleaseUberJarForCurrentOS",
)
tasks.matching { it.name in desktopNativePlayerTasks }.configureEach {
    dependsOn(buildWindowsPlayerBridge, prepareWindowsPlayerRuntime, generateWindowsPlayerRuntimeIndex)
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    dependsOn(generateRuntimeConfigs, ":checkArchitecture")
}

abstract class DownloadAudioSyncRuntimeTask : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:Input
    abstract val fileName: Property<String>

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun download() {
        val jar = outputFile.get().asFile
        // A running Windows client can hold the runtime JAR open during another build.
        // Reuse it only if its bytes still match the pinned release.
        fun matchesRelease(file: File): Boolean = MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes()).joinToString("") { "%02x".format(it) } == sha256.get()
        if (jar.isFile && matchesRelease(jar)) return
        jar.parentFile.mkdirs()
        val partial = File(jar.path + ".part")
        val url = URI("https://github.com/k2-fsa/sherpa-onnx/releases/download/v${version.get()}/${fileName.get()}")
        try {
            url.toURL().openConnection().apply {
                connectTimeout = 30_000
                readTimeout = 60_000
            }.getInputStream().use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(matchesRelease(partial)) { "Checksum mismatch for $url" }
            Files.move(partial.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            partial.delete()
        }
    }
}

// Same pinned speech runtime as NuvioTV. Download only during a build, never at
// configuration time, and verify the upstream release before adding it to the classpath.
val sherpaOnnxVersion = "1.13.8"
val sherpaOnnxDesktopJars = mapOf(
    "sherpa-onnx-jvm-$sherpaOnnxVersion.jar" to "77b7b047fade4eadada96b568eb92615049aaf1dc317c7244e46c1ea38b9a63b",
    "sherpa-onnx-native-lib-win-x64-$sherpaOnnxVersion.jar" to "33fbdbd5410e9ba9bdda94aa164ec8f7825bb49246420d8ce9bdd88219d97039",
)
val downloadDesktopAudioSyncRuntime = sherpaOnnxDesktopJars.map { (jarName, jarSha256) ->
    tasks.register<DownloadAudioSyncRuntimeTask>("downloadDesktopAudioSyncRuntime-${jarName.removeSuffix(".jar")}") {
        version.set(sherpaOnnxVersion)
        sha256.set(jarSha256)
        fileName.set(jarName)
        outputFile.set(layout.buildDirectory.file("audio-sync/desktop/$jarName"))
    }
}

val desktopLauncher = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<KotlinJvmCompile>().matching { it.name.endsWith("KotlinDesktop") }.configureEach {
    kotlinJavaToolchain.toolchain.use(desktopLauncher)
}

tasks.withType<JavaExec>().matching { it.name == "desktopRun" }.configureEach {
    javaLauncher.set(desktopLauncher)
}

// Never embed a developer's local server in a packaged application.
localOrEnvProperty("NUVIO_DESKTOP_SERVER_URL")?.let { serverUrl ->
    tasks.withType<JavaExec>().matching { it.name == "run" || it.name == "desktopRun" }.configureEach {
        systemProperty("nuvio.desktop.serverUrl", serverUrl)
    }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().matching { it.name == "desktopTest" }.configureEach {
    dependsOn(":domain:desktopTest", ":application:desktopTest")
    javaLauncher.set(desktopLauncher)
    jvmArgs("--add-opens=java.desktop/java.awt.event=ALL-UNNAMED")
    doFirst {
        val profile = Files.createTempDirectory(temporaryDir.toPath(), "profile-").toFile()
        systemProperty("user.home", profile.absolutePath)
        environment("HOME", profile.absolutePath)
        environment("APPDATA", profile.resolve("Roaming").absolutePath)
        environment("LOCALAPPDATA", profile.resolve("Local").absolutePath)
    }
    if (isX64Host) {
        // The engine host test starts the engine this build packages.
        val usenetEngine = downloadUsenetEngine.flatMap { it.outputFile }
        dependsOn(downloadUsenetEngine)
        doFirst { systemProperty("nuvio.usenet.engine", usenetEngine.get().asFile.absolutePath) }
    }
}

kotlin {
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        val commonMain by getting {
            kotlin.srcDir(generatedRuntimeConfigDir)
        }
        val desktopMain by getting {
            resources.srcDir(desktopSentryResourceDir)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.ktor.client.cio)
                implementation("com.google.re2j:re2j:1.8")
                implementation("com.squareup.okhttp3:okhttp:4.12.0")
                implementation(libs.quickjs.kt)
                implementation(libs.ksoup)
                implementation(libs.sentry.jvm)
                implementation(libs.jna)
                implementation("net.java.dev.jna:jna-platform:${libs.versions.jna.get()}")
                implementation(files("libs/nuvio-engine-jvm-0.1.9.jar"))
                implementation(
                    files(downloadDesktopAudioSyncRuntime.map { task -> task.flatMap { it.outputFile } })
                        .builtBy(downloadDesktopAudioSyncRuntime),
                )
            }
        }
        commonMain.dependencies {
            api(projects.application)
            implementation("io.coil-kt.coil3:coil-compose:${libs.versions.coil.get()}") {
                exclude(group = "org.jetbrains.skiko", module = "skiko")
            }
            implementation("io.coil-kt.coil3:coil-network-ktor3:${libs.versions.coil.get()}") {
                exclude(group = "org.jetbrains.skiko", module = "skiko")
            }
            implementation("io.coil-kt.coil3:coil-network-cache-control:${libs.versions.coil.get()}") {
                exclude(group = "org.jetbrains.skiko", module = "skiko")
            }
            implementation("io.coil-kt.coil3:coil-svg:${libs.versions.coil.get()}") {
                exclude(group = "org.jetbrains.skiko", module = "skiko")
            }
            implementation("dev.chrisbanes.haze:haze:1.7.3")
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.materialRipple)
            implementation(compose.materialIconsExtended)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compottie.lite.get().copy()) {
                exclude(group = "org.jetbrains.skiko", module = "skiko")
            }
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.androidx.savedstate)
            implementation(libs.androidx.savedstate.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.atomicfu)
            implementation(libs.kmpalette.core)
            implementation(libs.androidx.navigation3.ui)
            implementation(libs.kermit)
            implementation(libs.supabase.postgrest)
            implementation(libs.supabase.auth)
            implementation(libs.supabase.functions)
            implementation(libs.supabase.storage)
            implementation(libs.supabase.realtime)
            implementation(libs.reorderable)
        }
        val desktopTest by getting {
            dependencies {
                implementation(compose.desktop.uiTestJUnit4)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation("io.ktor:ktor-client-mock:${libs.versions.ktor.get()}")
        }
    }
}

tasks.matching {
    it.name == "desktopProcessResources" || it.name == "processDesktopMainResources"
}.configureEach {
    dependsOn(":desktopSentry:generateSentryDebugMetaPropertiesjava")
}

tasks.withType<ProcessResources>().configureEach {
    if (name == "desktopProcessResources" || name == "processDesktopMainResources") {
        val rustCoreDll = listOf(
            rootProject.file("../nuvio-core/target/release/nuvio_core_ffi.dll"),
            rootProject.file("../nuvio-core/target/debug/nuvio_core_ffi.dll"),
        ).firstOrNull(File::isFile)
        if (rustCoreDll != null) {
            from(rustCoreDll) {
                into("native/windows")
            }
        }
    }
}

compose.desktop {
    application {
        javaHome = desktopLauncher.get().metadata.installationPath.asFile.absolutePath
        mainClass = "com.nuvio.app.MainKt"
        val smokePlayerUrl = providers.gradleProperty("nuvio.desktop.smokePlayerUrl").orNull
            ?: System.getenv("NUVIO_DESKTOP_SMOKE_PLAYER_URL")
        jvmArgs += listOfNotNull(
            "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
            "--add-opens=java.desktop/java.awt.event=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED",
            // The player bridge, JNA and Skiko load native libraries with System.load. JDK 25
            // warns about it at startup and later JDKs will block it unless this is set.
            "--enable-native-access=ALL-UNNAMED",
            // Without these the JVM sizes the heap from the machine's RAM (about
            // 1 GB initial and a quarter of RAM as maximum) and G1 keeps hundreds
            // of MB committed for a live set of roughly 100 MB.
            "-Xms256m",
            "-Xmx2g",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxHeapFreeRatio=50",
            // Lets an idle app hand unused heap back to the system.
            "-XX:G1PeriodicGCInterval=15000",
            // Skiko's FrameWatcher calls System.gc() every 30 s while frames are
            // being rendered; as a full collection that is a 40-50 ms pause.
            "-XX:+ExplicitGCInvokesConcurrent",
            smokePlayerUrl?.takeIf { it.isNotBlank() }?.let { "-Dnuvio.desktop.smokePlayerUrl=$it" },
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Nuvio"
            packageVersion = desktopReleasePackageVersion
            vendor = "Nuvio Media"
            modules(
                "java.instrument",
                "java.management",
                "java.net.http",
                "jdk.accessibility",
                "jdk.httpserver",
                "jdk.management",
                "jdk.net",
                "jdk.security.auth",
                "jdk.unsupported",
            )
            windows {
                iconFile.set(project.file("src/desktopMain/resources/icons/app-icon-original-transparent.ico"))
                upgradeUuid = windowsMsiUpgradeUuid
                shortcut = true
                menu = true
                menuGroup = "Nuvio"
            }
        }

        buildTypes.release.proguard {
            isEnabled.set(false)
        }
    }
}

tasks.withType<AbstractJPackageTask>()
    .matching { it.name.endsWith("Msi") || it.name.endsWith("Exe") }
    .configureEach {
        freeArgs.add("--win-shortcut-prompt")
    }

fun publishWindowsMsiOutput(release: Boolean) {
    val distributionName = if (release) "main-release" else "main"
    val outputDir = layout.buildDirectory.dir("compose/binaries/$distributionName/msi").get().asFile
    val finalMsi = outputDir.resolve("Nuvio-Windows-$windowsPlayerBridgeArch-$desktopReleaseVersionName.msi")
    val defaultMsi = outputDir.resolve("Nuvio-$desktopReleasePackageVersion.msi")
    val sourceMsi = defaultMsi.takeIf { it.exists() }
        ?: finalMsi.takeIf { it.exists() }
        ?: error("Expected Windows MSI output in ${outputDir.absolutePath}")

    if (sourceMsi.canonicalFile != finalMsi.canonicalFile) {
        sourceMsi.copyTo(finalMsi, overwrite = true)
    }

    logger.lifecycle("Windows MSI artifact: ${finalMsi.absolutePath}")
    publishWindowsMsiArtifact(finalMsi)
}

fun publishWindowsMsiArtifact(msi: File) {
    val publishedDir = layout.buildDirectory.dir("compose/release-msis").get().asFile
    publishedDir.mkdirs()
    val publishedMsi = publishedDir.resolve(msi.name)
    if (msi.canonicalFile != publishedMsi.canonicalFile) {
        msi.copyTo(publishedMsi, overwrite = true)
    }
    logger.lifecycle("Published Windows MSI artifact: ${publishedMsi.absolutePath}")
}

tasks.matching { it.name == "packageMsi" }.configureEach {
    notCompatibleWithConfigurationCache("Windows MSI artifact publication uses script file operations.")
    doLast {
        publishWindowsMsiOutput(release = false)
    }
}

tasks.matching { it.name == "packageReleaseMsi" }.configureEach {
    notCompatibleWithConfigurationCache("Windows MSI artifact publication uses script file operations.")
    doLast {
        publishWindowsMsiOutput(release = true)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose_stability_config.conf"))
    if (providers.gradleProperty("composeCompilerReports").orNull == "true") {
        metricsDestination = layout.buildDirectory.dir("compose_metrics")
        reportsDestination = layout.buildDirectory.dir("compose_reports")
    }
}
