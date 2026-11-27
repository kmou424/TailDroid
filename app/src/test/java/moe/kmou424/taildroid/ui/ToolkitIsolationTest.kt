package moe.kmou424.taildroid.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ToolkitIsolationTest {
    @Test
    fun toolkitReferencesStayWithinTheirOwnRenderers() {
        val packagePath = "src/main/java/moe/kmou424/taildroid"
        val root =
            generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
                .flatMap { sequenceOf(File(it, packagePath), File(it, "app/$packagePath")) }
                .firstOrNull { it.isDirectory } ?: error("Companion source directory not found")
        val material = "androidx.compose.material3."
        val miuix = "top.yukonga.miuix."
        val violations = mutableListOf<String>()
        for (file in root.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            val path = file.relativeTo(root).invariantSeparatorsPath
            val isMaterial = "Material" in file.name || path.startsWith("ui/component/material/")
            val isMiuix = "Miuix" in file.name || path.startsWith("ui/component/miuix/")
            val forbidden =
                buildList {
                    if (!isMaterial || isMiuix) add(material)
                    if (!isMiuix || isMaterial) add(miuix)
                }
            file.useLines { lines ->
                lines.forEachIndexed { index, line ->
                    if (forbidden.any { it in line }) violations += "$path:${index + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }
}
