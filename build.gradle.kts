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

// Gradle enforces the project graph. Check imports as well so a new library
// cannot quietly bring framework APIs into the inner layers.
tasks.register("checkArchitecture") {
    group = "verification"
    description = "Check dependency boundaries in shared logic and UI entry points."
    val domain = fileTree("domain/src/commonMain/kotlin") { include("**/*.kt") }
    val application = fileTree("application/src/commonMain/kotlin") { include("**/*.kt") }
    val screens = fileTree("composeApp/src") {
        include(
            "**/*Screen*.kt", "**/*Dialog*.kt", "**/*Content*.kt",
            "**/*Banner*.kt", "**/*Page*.kt", "**/*ViewModel*.kt",
        )
    }
    inputs.files(domain, application, screens)
    doLast {
        val violations = mutableListOf<String>()
        fun checkImports(files: FileTree, allowed: (String) -> Boolean) {
            for (file in files) {
                file.forEachLine { line ->
                    val statement = line.trim()
                    if (statement.startsWith("import ") && !allowed(statement.removePrefix("import "))) {
                        violations += "${file.path} — $statement"
                    }
                }
            }
        }
        fun shared(name: String) = name.startsWith("kotlin.") || name.startsWith("com.nuvio.app.")
        checkImports(domain, ::shared)
        checkImports(application) { shared(it) || it.startsWith("kotlinx.coroutines.") }
        val infrastructure = listOf(
            "io.ktor.client.", "io.github.jan.supabase.", "java.sql.", "androidx.room.",
            "com.nuvio.app.core.network.NuvioApi", "com.nuvio.app.core.network.SupabaseProvider",
        )
        checkImports(screens) { name -> infrastructure.none { name.startsWith(it) } }
        check(violations.isEmpty()) {
            "Move infrastructure dependencies to an adapter. See ARCHITECTURE.md\n" + violations.sorted().joinToString("\n")
        }
    }
}
