package com.cactuslauncher.game

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals

class InstalledModSecurityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun replacingAnInstalledJarSignalsTheScreenAndRevalidatesItsContents() = runBlocking {
        val store = BuildStore(temp.newFolder().toPath().resolve("builds.properties"))
        val id = store.create("VM test", "1.21.1", "Fabric").single().id()
        val jar = store.modsFolder(id).resolve("mod.jar")
        val bytes = Runnable::class.java.getResourceAsStream("Runnable.class")!!.use { it.readBytes() }
        Files.write(jar, archive("Sample.class", bytes))
        val modified = Files.getLastModifiedTime(jar)
        val length = Files.size(jar)
        val game = GameServiceImpl(buildStore = store)
        val changes = Channel<Unit>(Channel.CONFLATED)
        val watch = launch { game.watchModFiles(id).collect { changes.send(it) } }
        try {
            withTimeout(5000) { changes.receive() }
            assertEquals("clear", game.scanInstalledMod(id, "mod.jar").level)
            val replacement = jar.resolveSibling("replacement.tmp")
            Files.write(replacement, archive("sample.asset", bytes))
            Files.setLastModifiedTime(replacement, modified)
            Files.move(replacement, jar, StandardCopyOption.REPLACE_EXISTING)
            withTimeout(5000) { changes.receive() }
            assertEquals(length, Files.size(jar))
            assertEquals(modified, Files.getLastModifiedTime(jar))
            assertEquals("notice", game.scanInstalledMod(id, "mod.jar").level)
        } finally {
            watch.cancel()
        }
    }

    private fun archive(name: String, data: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            val entry = ZipEntry(name).apply {
                method = ZipEntry.STORED
                size = data.size.toLong()
                crc = CRC32().apply { update(data) }.value
            }
            zip.putNextEntry(entry)
            zip.write(data)
            zip.closeEntry()
        }
        return bytes.toByteArray()
    }
}
