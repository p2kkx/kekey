// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.glide.glideScore
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.voice.VoiceModel
import helium314.keyboard.settings.preferences.backupFilePatterns
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class KekeyRegressionTest {
    // AppUpgrade would run HeliBoard's old settings migrations on the first update otherwise
    @Test fun versionCodeIsAboveAllUpstreamMigrations() = assertTrue(BuildConfig.VERSION_CODE >= 4202)

    // Suggest treats scores within 7% of the best one as nearly equal
    @Test fun glideScoreRatiosAreMeaningful() {
        for (best in listOf(10f, 0f, -20f)) {
            assertTrue(glideScore(best - 2f) < glideScore(best) * 0.93)
            assertTrue(glideScore(best - 0.5f) > glideScore(best) * 0.93)
        }
        assertTrue(glideScore(-60f) > glideScore(-61f))
    }

    @Test fun voiceModelIsNotInTheBackedUpFiles() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(VoiceModel.directory(context).path.startsWith(context.noBackupFilesDir.path))
    }

    @Test fun germanDefaultIsPlainQwertzWithoutUmlautKeys() {
        val subtype = Defaults.PREF_SELECTED_SUBTYPE.toSettingsSubtype()
        assertEquals("qwertz", subtype.mainLayoutName())
        assertEquals(Defaults.PREF_SELECTED_SUBTYPE, Defaults.PREF_ENABLED_SUBTYPES)
    }

    @Test fun learnedCorrectionsArePartOfSettingsBackups() =
        assertTrue(backupFilePatterns.any { "glide_corrections.txt".matches(it) })
}
