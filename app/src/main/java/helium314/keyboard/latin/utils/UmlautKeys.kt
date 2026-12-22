// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype

/** Switches the enabled German layouts between plain QWERTZ and QWERTZ with own umlaut keys. */
object UmlautKeys {
    private const val WITHOUT = "qwertz"
    private const val WITH = "qwertz+"

    private fun germanSubtypes(context: Context) = SubtypeSettings.createSettingsSubtypes(
        context.prefs().getString(Settings.PREF_ENABLED_SUBTYPES, Defaults.PREF_ENABLED_SUBTYPES)!!
    ).filter { it.locale.language == "de" && it.mainLayoutName() in listOf(WITHOUT, WITH) }

    fun isEnabled(context: Context) = germanSubtypes(context).any { it.mainLayoutName() == WITH }

    fun set(context: Context, enabled: Boolean) {
        val layout = if (enabled) WITH else WITHOUT
        germanSubtypes(context).filter { it.mainLayoutName() != layout }.forEach {
            SubtypeUtilsAdditional.changeAdditionalSubtype(it, it.withLayout(LayoutType.MAIN, layout), context)
        }
    }
}
