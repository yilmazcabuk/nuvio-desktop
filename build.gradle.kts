plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidTest) apply false
    alias(libs.plugins.androidxBaselineProfile) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.sentry.android.gradle) apply false
    alias(libs.plugins.sentry.jvm.gradle) apply false
}

// Gradle enforces visibility between modules. Check source boundaries too, including
// platform-specific Kotlin files and composable helpers without a Screen suffix.
tasks.register("checkArchitecture") {
    group = "verification"
    description = "Check dependency boundaries in shared logic and UI entry points."
    fun productionSources(module: String) = fileTree("$module/src") {
        include("*/kotlin/**/*.kt")
        exclude("*Test/**", "test/**")
    }
    val domain = productionSources("domain")
    val application = productionSources("application")
    val app = productionSources("composeApp")
    inputs.files(domain, application, app)

    doLast {
        val violations = mutableListOf<String>()
        val platformDefaults = Regex("""\b(?:Clock\.System|TimeSource\.Monotonic|Random\.Default|Dispatchers\.(?:Main|Default|IO)|GlobalScope)\b""")
        val framework = Regex("""\b(?:androidx|java\.io|java\.net|java\.sql|io\.ktor|io\.github\.jan\.supabase|kotlinx\.(?:serialization|datetime))\.""")
        fun checkShared(files: FileTree, coroutinesAllowed: Boolean) {
            for (file in files) {
                file.readLines().forEachIndexed { index, line ->
                    val statement = line.trim()
                    if (statement.startsWith("//") || statement.startsWith("*")) return@forEachIndexed
                    val name = statement.removePrefix("import ")
                    val invalidImport = name != statement &&
                        !name.startsWith("kotlin.") && !name.startsWith("com.nuvio.app.") &&
                        !(coroutinesAllowed && name.startsWith("kotlinx.coroutines."))
                    if (invalidImport || platformDefaults.containsMatchIn(statement) ||
                        framework.containsMatchIn(statement) ||
                        (!coroutinesAllowed && "kotlinx.coroutines." in statement)
                    ) {
                        violations += "${file.path}:${index + 1} — $statement"
                    }
                }
            }
        }
        checkShared(domain, coroutinesAllowed = false)
        checkShared(application, coroutinesAllowed = true)

        val uiName = Regex("""(?:Screen|Dialog|Content|Banner|Page|ViewModel)""")
        val uiEntry = Regex("""(?:Screen|Dialog|Content|Banner|Page|ViewModel)(?:\.\w+)?\.kt$|ScreenRuntime""")
        val composable = Regex("""@(?:androidx\.compose\.runtime\.)?Composable\b""")
        val clients = Regex("""\b(?:io\.ktor\.client|io\.github\.jan\.supabase|java\.sql|androidx\.room|NuvioApi|SupabaseProvider|httpRequestRaw|fetchAddonResponseText)\b""")
        val persistence = Regex("""\b(?:kotlinx\.serialization|[A-Z]\w*(?:Storage|RemoteDataSource|ProviderApis|Database|Dao))\b""")
        for (file in app) {
            val source = file.readText()
            val presentation = composable.containsMatchIn(source) || uiEntry.containsMatchIn(file.name)
            if (!presentation && !uiName.containsMatchIn(file.name)) continue
            source.lineSequence().forEachIndexed { index, line ->
                val statement = line.trim()
                if (statement.startsWith("//") || statement.startsWith("*")) return@forEachIndexed
                if (clients.containsMatchIn(statement) || (presentation && persistence.containsMatchIn(statement))) {
                    violations += "${file.path}:${index + 1} — $statement"
                }
            }
        }
        check(violations.isEmpty()) {
            "Move infrastructure dependencies to an adapter. See ARCHITECTURE.md\n" + violations.sorted().joinToString("\n")
        }
    }
}
