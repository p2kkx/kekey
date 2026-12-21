// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceModelTest {
    private val root = createTempDirectory("voice").toFile()
    private val target = File(root, "model")

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun archive(vararg names: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(bytes)).use { tar ->
            names.forEach { name ->
                val content = name.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(name).apply { size = content.size.toLong() })
                tar.write(content)
                tar.closeArchiveEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private val complete = VoiceModel.FILES.map { "model-dir/$it" }.toTypedArray()

    @Test fun extractsTheModelFiles() {
        val bytes = archive(*complete, "model-dir/test_wavs/a.wav")
        VoiceModel.extract(bytes.inputStream(), target, sha(bytes))
        assertEquals(VoiceModel.FILES.toSet(), target.list()!!.toSet())
    }

    @Test fun rejectsWrongChecksumAndLeavesNothing() {
        assertFailsWith<IOException> { VoiceModel.extract(archive(*complete).inputStream(), target, "0".repeat(64)) }
        assertEquals(emptyList(), root.list()!!.toList())
    }

    @Test fun rejectsIncompleteArchive() {
        val bytes = archive("model-dir/tokens.txt")
        assertFailsWith<IOException> { VoiceModel.extract(bytes.inputStream(), target, sha(bytes)) }
        assertFalse(target.exists())
    }

    @Test fun neverWritesOutsideTheTarget() {
        val bytes = archive(*complete, "../../evil.txt", "/tmp/evil.txt")
        VoiceModel.extract(bytes.inputStream(), target, sha(bytes))
        assertTrue(root.walk().none { it.name == "evil.txt" })
        assertFalse(File(root.parentFile, "evil.txt").exists())
    }
}
