// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs

/** Sets up dictation: microphone permission and model file. The download happens in the browser. */
class VoiceModelActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var permissionButton: Button
    private lateinit var importButton: Button

    private val refresh = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.voice_setup_title)
        val padding = (16 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        fun button(text: Int, action: () -> Unit) = Button(this).apply {
            setText(text)
            setOnClickListener { action() }
            layout.addView(this)
        }
        layout.addView(TextView(this).apply { setText(R.string.voice_setup_explanation) })
        status = TextView(this).apply { setPadding(0, padding, 0, padding) }
        layout.addView(status)
        permissionButton = button(R.string.voice_allow_microphone) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        button(R.string.voice_download_model) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(VoiceModel.URL)))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, VoiceModel.URL, Toast.LENGTH_LONG).show()
            }
        }
        importButton = button(R.string.voice_import_model) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2)
        }
        val sensitivityLabel = TextView(this).apply { setPadding(0, padding, 0, 0) }
        fun showSensitivity(value: Int) {
            sensitivityLabel.text = getString(R.string.voice_sensitivity, value, SpeechSegmenter.MAX_SENSITIVITY)
        }
        layout.addView(sensitivityLabel)
        layout.addView(SeekBar(this).apply {
            id = View.generateViewId()
            sensitivityLabel.labelFor = id
            max = SpeechSegmenter.MAX_SENSITIVITY
            progress = prefs().getInt(Settings.PREF_VOICE_SENSITIVITY, Defaults.PREF_VOICE_SENSITIVITY)
            showSensitivity(progress)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, value: Int, fromUser: Boolean) {
                    showSensitivity(value)
                    if (fromUser) prefs().edit { putInt(Settings.PREF_VOICE_SENSITIVITY, value) }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        })
        layout.addView(TextView(this).apply { setText(R.string.voice_sensitivity_explanation) })
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(layout)
        })
    }

    override fun onResume() {
        super.onResume()
        refresh.run()
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    @Deprecated("plain activity without androidx result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (requestCode != 2 || resultCode != RESULT_OK) return
        val resolver = applicationContext.contentResolver
        VoiceModel.startImport(this) { resolver.openInputStream(uri)!! }
        update()
    }

    private fun update() {
        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        permissionButton.visibility = if (granted) View.GONE else View.VISIBLE
        importButton.isEnabled = !VoiceModel.isImporting
        status.text = when {
            VoiceModel.isImporting -> getString(R.string.voice_importing, VoiceModel.progressPercent)
            VoiceModel.lastError != null -> getString(R.string.voice_import_failed, VoiceModel.lastError)
            !VoiceModel.isInstalled(this) -> getString(R.string.voice_model_missing)
            !granted -> getString(R.string.voice_permission_missing)
            else -> getString(R.string.voice_ready)
        }
    }
}
