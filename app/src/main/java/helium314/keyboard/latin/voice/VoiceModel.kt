// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** The speech recognition model (NVIDIA Parakeet TDT 0.6b v3, CC BY 4.0), downloaded by the user. */
object VoiceModel {
    const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" +
            "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2"
    private const val SHA256 = "a2bc508667e1016024d4a335627c1f3d866a0b9e70a2279fed299b18e756e3d1"
    private const val SIZE = 488_251_891L
    private const val REQUIRED_SPACE = 900_000_000L
    val FILES = listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")

    // not backed up, and settings restore replaces filesDir
    fun directory(context: Context) = File(context.noBackupFilesDir, "voice_model")

    fun isInstalled(context: Context) = directory(context).let { dir -> FILES.all { File(dir, it).isFile } }

    @Volatile var progressPercent = 0
        private set
    @Volatile var isImporting = false
        private set
    @Volatile var lastError: String? = null
        private set

    /** Imports in the background, survives closing the activity. */
    @Synchronized fun startImport(context: Context, open: () -> InputStream) {
        if (isImporting) return
        isImporting = true
        lastError = null
        progressPercent = 0
        val target = directory(context.applicationContext)
        Thread {
            try {
                target.parentFile!!.mkdirs()
                if (target.parentFile!!.usableSpace < REQUIRED_SPACE)
                    throw IOException("Not enough free storage, about 900 MB are needed")
                open().use { extract(it, target, SHA256) { read -> progressPercent = (read * 100 / SIZE).toInt().coerceAtMost(100) } }
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            } finally {
                isImporting = false
            }
        }.start()
    }

    /**
     * Unpacks the model files of the tar.bz2 in [input] into [target].
     * [target] only appears if the archive is complete and has the expected checksum.
     */
    fun extract(input: InputStream, target: File, sha256: String, onProgress: (Long) -> Unit = {}) {
        val temp = File(target.path + ".partial")
        temp.deleteRecursively() // left over from an interrupted import
        if (!temp.mkdirs()) throw IOException("Cannot create ${temp.name}")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val counting = object : FilterInputStream(input) {
                var count = 0L
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { if (it > 0) { count += it; onProgress(count) } }
                override fun read(): Int = super.read().also { if (it >= 0) count++ }
            }
            val hashed = DigestInputStream(counting, digest)
            val tar = TarArchiveInputStream(BZip2CompressorInputStream(hashed.buffered()))
            while (true) {
                val entry = tar.nextEntry ?: break
                // only known file names, so entries can't escape the target directory
                val name = entry.name.substringAfterLast('/')
                if (entry.isFile && name in FILES) File(temp, name).outputStream().use { tar.copyTo(it, 1 shl 16) }
            }
            val rest = ByteArray(1 shl 16)
            while (hashed.read(rest) >= 0) Unit
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != sha256) throw IOException("Checksum mismatch, this is not the expected model file")
            if (FILES.any { !File(temp, it).isFile }) throw IOException("The archive does not contain all model files")
            target.deleteRecursively()
            if (!temp.renameTo(target)) throw IOException("Cannot move the model into place")
        } finally {
            temp.deleteRecursively()
        }
    }
}
