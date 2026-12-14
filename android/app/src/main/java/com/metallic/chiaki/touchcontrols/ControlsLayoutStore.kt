// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Color
import java.io.File

/** Where one on-screen button sits, compared with its default place (dx, dy in picture pixels). */
data class ButtonPlacement(
	val dx: Float = 0f,
	val dy: Float = 0f,
	val scale: Float = 1f,
	val opacity: Float = 1f
)

/**
 * Keeps the button placements made in the controls editor, separately for each picture,
 * plus the colour of the controls and the pictures the user chose for single buttons.
 */
class ControlsLayoutStore(context: Context)
{
	private val appContext = context.applicationContext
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

	// The colour the controls are drawn in (white = the original colours)
	fun getTint(): Int = prefs.getInt(KEY_TINT, Color.WHITE)

	fun setTint(color: Int)
	{
		prefs.edit().putInt(KEY_TINT, color).apply()
	}

	// Whether the button is hidden: it is not drawn and does not react to touches while playing
	fun isHidden(layout: String, key: String): Boolean = prefs.getBoolean(hiddenKey(layout, key), false)

	fun setHidden(layout: String, key: String, hidden: Boolean)
	{
		val edit = prefs.edit()
		if(hidden)
			edit.putBoolean(hiddenKey(layout, key), true)
		else
			edit.remove(hiddenKey(layout, key))
		edit.apply()
	}

	// Path of the gallery picture used for this button, or null when the button has its original picture
	fun getImagePath(layout: String, key: String): String? = prefs.getString(imageKey(layout, key), null)

	// A new file in the app's own storage, to copy a gallery picture into
	fun newImageFile(key: String): File
	{
		val dir = File(appContext.filesDir, IMAGES_DIR).apply { mkdirs() }
		return File(dir, "${key}_${System.currentTimeMillis()}.img")
	}

	fun setImagePath(layout: String, key: String, path: String)
	{
		val old = getImagePath(layout, key)
		prefs.edit().putString(imageKey(layout, key), path).apply()
		if(old != null && old != path)
			File(old).delete()
	}

	fun removeImage(layout: String, key: String)
	{
		val old = getImagePath(layout, key)
		prefs.edit().remove(imageKey(layout, key)).apply()
		if(old != null)
			File(old).delete()
	}

	fun resetAll()
	{
		File(appContext.filesDir, IMAGES_DIR).deleteRecursively()
		prefs.edit().clear().apply()
	}

	private fun prefKey(layout: String, key: String): String = "$layout.$key"

	private fun imageKey(layout: String, key: String): String = "$IMAGE_PREFIX$layout.$key"

	private fun hiddenKey(layout: String, key: String): String = "$HIDDEN_PREFIX$layout.$key"

	companion object
	{
		const val ON_FOOT = "onfoot"
		const val VEHICLE = "vehicle"
		private const val PREFS_NAME = "picture_controls_layout"
		private const val KEY_TINT = "tint"
		private const val IMAGE_PREFIX = "image."
		private const val HIDDEN_PREFIX = "hidden."
		private const val IMAGES_DIR = "controls_images"
	}
}
