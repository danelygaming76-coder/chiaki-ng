// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context

/** Where one on-screen button sits, compared with its default place (dx, dy in picture pixels). */
data class ButtonPlacement(
	val dx: Float = 0f,
	val dy: Float = 0f,
	val scale: Float = 1f,
	val opacity: Float = 1f
)

/** Keeps the button placements made in the controls editor, separately for each picture. */
class ControlsLayoutStore(context: Context)
{
	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	fun get(layout: String, key: String): ButtonPlacement
	{
		val text = prefs.getString(prefKey(layout, key), null) ?: return ButtonPlacement()
		val parts = text.split(",")
		if(parts.size != 4)
			return ButtonPlacement()
		return try
		{
			ButtonPlacement(parts[0].toFloat(), parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat())
		}
		catch(e: NumberFormatException)
		{
			ButtonPlacement()
		}
	}

	fun set(layout: String, key: String, placement: ButtonPlacement)
	{
		val text = "${placement.dx},${placement.dy},${placement.scale},${placement.opacity}"
		prefs.edit().putString(prefKey(layout, key), text).apply()
	}

	fun reset(layout: String, key: String)
	{
		prefs.edit().remove(prefKey(layout, key)).apply()
	}

	fun resetAll()
	{
		prefs.edit().clear().apply()
	}

	private fun prefKey(layout: String, key: String): String = "$layout.$key"

	companion object
	{
		const val ON_FOOT = "onfoot"
		const val VEHICLE = "vehicle"
		private const val PREFS_NAME = "picture_controls_layout"
	}
}
