// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context

/** Offsets are fractions of the screen size, so a layout carries over to other sizes */
data class ControlPlacement(val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f, val opacity: Float = 1f, val hidden: Boolean = false, val rotation: Float = 0f, val sensitivity: Float = 1f)

class ControlLayoutStore(context: Context)
{
    private val preferences = context.getSharedPreferences("touch_control_layout", Context.MODE_PRIVATE)

    // Kept separate because save() clears the layout preferences.
    private val options = context.getSharedPreferences("touch_control_options", Context.MODE_PRIVATE)

    fun load(key: String) = ControlPlacement(
        preferences.getFloat("$key.dx", 0f),
        preferences.getFloat("$key.dy", 0f),
        preferences.getFloat("$key.scale", 1f),
        preferences.getFloat("$key.opacity", 1f),
        preferences.getBoolean("$key.hidden", false),
        preferences.getFloat("$key.rotation", 0f),
        preferences.getFloat("$key.sensitivity", 1f))

    fun save(placements: Map<String, ControlPlacement>)
    {
        val editor = preferences.edit().clear()
        placements.forEach { (key, p) ->
            editor.putFloat("$key.dx", p.dx).putFloat("$key.dy", p.dy).putFloat("$key.scale", p.scale)
            editor.putFloat("$key.opacity", p.opacity).putBoolean("$key.hidden", p.hidden)
            editor.putFloat("$key.rotation", p.rotation)
            editor.putFloat("$key.sensitivity", p.sensitivity)
        }
        editor.apply()
    }

    fun loadFixedSticks(): Boolean =
        options.getBoolean("fixed_analog_sticks", false)

    fun saveFixedSticks(enabled: Boolean)
    {
        options.edit().putBoolean("fixed_analog_sticks", enabled).apply()
    }

    fun loadCenteredSticks(): Boolean =
        options.getBoolean("centered_analog_sticks", false)

    fun saveCenteredSticks(enabled: Boolean)
    {
        options.edit().putBoolean("centered_analog_sticks", enabled).apply()
    }
}
