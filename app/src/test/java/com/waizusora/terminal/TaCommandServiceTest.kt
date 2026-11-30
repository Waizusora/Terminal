package com.waizusora.terminal

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TaCommandServiceTest {
    @Test fun exposesListInfoAndRemoveThroughCommandRouter() {
        val root = Files.createTempDirectory("terminal-ta-commands").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.install("demo", ByteArrayInputStream(zip("bin/demo" to "binary")), version = "1.2.3")
            val router = TerminalCommandRouter(
                requestPermission = {},
                taCommands = TaCommandService(manager, "aarch64")
            )

            val list = router.execute("ta list").orEmpty()
            assertTrue(list.contains("demo"))
            assertTrue(list.contains("1.2.3"))

            val info = router.execute("ta info \"demo\"").orEmpty()
            assertTrue(info.contains("Package: demo"))
            assertTrue(info.contains("Version: 1.2.3"))

            assertTrue(router.execute("ta activate demo").orEmpty().contains("Activated demo"))
            assertTrue(Files.isSymbolicLink(File(root, "bin/demo").toPath()))
            assertTrue(router.execute("ta deactivate demo").orEmpty().contains("Deactivated demo"))
            assertTrue(!Files.exists(File(root, "bin/demo").toPath()))

            assertTrue(router.execute("ta remove demo").orEmpty().contains("Removed demo"))
            assertTrue(manager.listInstalled().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun reportsUnavailablePackageManagerAndIgnoresUnknownCommands() {
        val router = TerminalCommandRouter(requestPermission = {})
        assertTrue(router.execute("ta list").orEmpty().contains("unavailable"))
        assertTrue(router.execute("not-a-command") == null)
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output ->
            entries.forEach { (name, value) ->
                output.putNextEntry(ZipEntry(name))
                output.write(value.toByteArray())
                output.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
