// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.util.concurrent.Executors

/** Offline dictation: record until the microphone key is tapped again, then transcribe. Audio stays in memory. */
class VoiceInput(
    private val context: Context,
    private val showStatus: (Int) -> Unit, // string resource, 0 to hide
    private val commit: (String) -> Unit,
) {
    private class Session {
        @Volatile var stopped = false
        @Volatile var cancelled = false
        var recognizer: OfflineRecognizer? = null // only used on the worker thread
        var failed = false // only used on the worker thread
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var session: Session? = null // only used on the main thread

    fun toggle() {
        val current = session
        when {
            current == null -> start()
            else -> stop()
        }
    }

    /** Ends recording, what was said so far is still transcribed. */
    fun stop() {
        val current = session ?: return
        if (current.stopped) return
        current.stopped = true
        showStatus(R.string.voice_status_transcribing)
    }

    fun cancel() {
        session?.run {
            cancelled = true
            stopped = true
        }
        session = null
        showStatus(0)
    }

    @SuppressLint("MissingPermission") // checked before
    private fun start() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            || !VoiceModel.isInstalled(context)
        ) {
            context.startActivity(Intent(context, VoiceModelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, SAMPLE_RATE)
            ).also { it.startRecording() }
        } catch (e: Exception) {
            Log.w(TAG, "cannot record", e)
            toast(R.string.voice_failed)
            return
        }
        val newSession = Session()
        session = newSession
        // load the model while the user speaks
        worker.execute { runCatching { newSession.recognizer = createRecognizer() }.onFailure { Log.e(TAG, "cannot load model", it) } }
        Thread { record(recorder, newSession) }.start()
        showStatus(R.string.voice_status_listening)
    }

    private fun record(recorder: AudioRecord, session: Session) {
        val segmenter = SpeechSegmenter(
            SAMPLE_RATE, context.prefs().getInt(Settings.PREF_VOICE_SENSITIVITY, Defaults.PREF_VOICE_SENSITIVITY)
        )
        var total = 0
        try {
            val buffer = ShortArray(SAMPLE_RATE / 10)
            while (!session.stopped && total < MAX_SAMPLES) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) break
                total += read
                segmenter.add(buffer.copyOf(read))?.let { worker.execute { transcribe(it, session) } }
            }
        } finally {
            recorder.release()
        }
        session.stopped = true
        val rest = segmenter.finish()
        if (!session.cancelled) main.post { if (this.session === session) showStatus(R.string.voice_status_transcribing) }
        if (rest != null) worker.execute { transcribe(rest, session) }
        worker.execute { finish(session, total == 0) }
    }

    private fun transcribe(samples: ShortArray, session: Session) {
        if (session.cancelled || session.failed) return
        try {
            val recognizer = session.recognizer ?: throw IllegalStateException("model not loaded")
            val stream = recognizer.createStream()
            val text = try {
                stream.acceptWaveform(FloatArray(samples.size) { samples[it] / 32768f }, SAMPLE_RATE)
                recognizer.decode(stream)
                recognizer.getResult(stream).text.trim()
            } finally {
                stream.release()
            }
            if (text.isNotEmpty()) main.post {
                if (!session.cancelled && this.session === session) commit(text)
            }
        } catch (e: Throwable) { // also native and memory errors, the keyboard must survive
            Log.e(TAG, "transcription failed", e)
            session.failed = true
        }
    }

    private fun finish(session: Session, noAudio: Boolean) {
        session.recognizer?.release() // frees about 1 GB of memory
        session.recognizer = null
        val failed = session.failed || noAudio
        main.post {
            if (session.cancelled || this.session !== session) return@post
            this.session = null
            showStatus(0)
            if (failed) toast(R.string.voice_failed)
        }
    }

    private fun createRecognizer(): OfflineRecognizer {
        val dir = VoiceModel.directory(context)
        fun path(name: String) = File(dir, name).absolutePath
        val model = OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(
                encoder = path("encoder.int8.onnx"),
                decoder = path("decoder.int8.onnx"),
                joiner = path("joiner.int8.onnx"),
            ),
            tokens = path("tokens.txt"),
            modelType = "nemo_transducer",
            numThreads = 4,
        )
        return OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = model))
    }

    private fun toast(message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val TAG = "VoiceInput"
        const val SAMPLE_RATE = 16000
        const val MAX_SAMPLES = SAMPLE_RATE * 60 * 5
    }
}
