package com.nuvio.app.architecture

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.application.SessionManager
import java.io.File
import java.util.jar.JarFile
import kotlin.test.Test
import kotlin.test.assertTrue

class ModuleClassesTest {
    @Test
    fun modulesDoNotShadowEachOthersClasses() {
        // Same-package Kotlin files with top-level functions generate a shared FooKt name.
        // The compiler can resolve both declarations even though only one loads at runtime.
        val owners = mutableMapOf<String, String>()
        val conflicts = mutableListOf<String>()
        val modules = mapOf(
            "domain" to AuthState::class.java,
            "application" to SessionManager::class.java,
            "composeApp" to AuthRepository::class.java,
        )
        for ((module, anchor) in modules) {
            val root = File(anchor.protectionDomain.codeSource.location.toURI())
            for (name in classNames(root)) {
                val previous = owners.put(name, module) ?: continue
                conflicts += "$name in $previous and $module"
            }
        }
        assertTrue(conflicts.isEmpty(), conflicts.joinToString("\n"))
    }

    private fun classNames(root: File): List<String> {
        fun isAppClass(name: String) = name.startsWith("com/nuvio/app/") && name.endsWith(".class")
        return if (root.isDirectory) {
            root.walkTopDown().filter { it.isFile }
                .map { it.relativeTo(root).invariantSeparatorsPath }
                .filter(::isAppClass)
                .toList()
        } else {
            JarFile(root).use { jar ->
                jar.entries().asSequence().map { it.name }.filter(::isAppClass).toList()
            }
        }
    }
}
