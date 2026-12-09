package com.mobixournal.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Holds the two settings **stores** to the registry: a declaration is not a decision until the shell it
 * names actually keeps the key.
 *
 * `SharedSettings` says which key each shell stores a setting under, and which settings belong to one
 * shell only. Nothing checked that the stores agreed: a renamed key, a key that never landed, or a
 * "shared" setting the window quietly dropped would all read as correct in the registry and as a missing
 * row to the user. This test reads the two store sources — the tablet's `AppSettings.kt` and the
 * window's `DesktopSettings.kt` — and pins every declaration to the key its shell must carry.
 *
 * The stores are source text, not instances, because the two live in modules this one does not depend on;
 * a key is present when the file names it exactly once as a string, which is how both stores hold it
 * (a `KEY_` constant on the tablet, a literal in the window).
 */
class SharedSettingsKeyParityTest {

    @Test
    fun `every shared setting is stored under both shells' keys`() {
        val tablet = store("app/src/main/java/com/mobixournal/ui/AppSettings.kt")
        val window = store("desktop/src/main/java/com/mobixournal/desktop/settings/DesktopSettings.kt")

        val missing = SharedSettings.shared.filter { declaration ->
            val androidKey = declaration.androidKey
            val desktopKey = declaration.desktopKey
            androidKey == null || desktopKey == null ||
                !tablet.contains(androidKey) || !window.contains(desktopKey)
        }

        assertTrue(
            "a shared setting names a key its shell's store does not keep: " +
                missing.joinToString { "${it.id} (tablet ${it.androidKey}, window ${it.desktopKey})" },
            missing.isEmpty(),
        )
    }

    @Test
    fun `a platform-only setting keeps its key on its own shell and nowhere else`() {
        val tablet = store("app/src/main/java/com/mobixournal/ui/AppSettings.kt")
        val window = store("desktop/src/main/java/com/mobixournal/desktop/settings/DesktopSettings.kt")

        val wrongScope = SharedSettings.platformOnly.filter { declaration ->
            when (declaration.scope) {
                SettingScope.ANDROID_ONLY ->
                    declaration.desktopKey != null || declaration.androidKey == null ||
                        !tablet.contains(declaration.androidKey)
                SettingScope.DESKTOP_ONLY ->
                    declaration.androidKey != null || declaration.desktopKey == null ||
                        !window.contains(declaration.desktopKey)
                SettingScope.BOTH -> false
            }
        }

        assertTrue(
            "a platform-only setting is declared for the shell it does not have, or misses its own: " +
                wrongScope.joinToString { it.id },
            wrongScope.isEmpty(),
        )
    }

    /** The store's source; a missing file is a moved store, not a passing test. */
    private fun store(path: String): String {
        val file = File(root(), path)
        assertTrue("the store is not where the parity rule expects it: $path", file.isFile)
        return file.readText()
    }

    private fun root(): File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "AGENTS.md").isFile && File(it, "docs").isDirectory }
}
