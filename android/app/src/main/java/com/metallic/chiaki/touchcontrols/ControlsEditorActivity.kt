// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.metallic.chiaki.R
import com.metallic.chiaki.databinding.ActivityControlsEditorBinding
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Lets the user move, resize and fade each on-screen button, for the on-foot and the vehicle picture.
 * Tap a button to select it, then drag it or use the arrows. The size and opacity sliders apply to it too.
 * "Change picture" puts a picture from the gallery in place of the selected button's picture.
 * "Controls color" tints all the original pictures.
 */
class ControlsEditorActivity : AppCompatActivity()
{
	private lateinit var binding: ActivityControlsEditorBinding

	private val pickPicture = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if(uri != null)
			importPicture(uri)
	}

	override fun onCreate(savedInstanceState: Bundle?)
	{
		super.onCreate(savedInstanceState)
		binding = ActivityControlsEditorBinding.inflate(layoutInflater)
		setContentView(binding.root)

		val view = binding.controlsView
		view.editMode = true
		view.onSelectionChanged = { refreshPanel() }

		binding.layoutToggle.setOnClickListener {
			view.setVehicle(!view.isVehicle)
			refreshPanel()
		}

		binding.resetSelectedButton.setOnClickListener {
			view.resetSelected()
			refreshPanel()
		}

		binding.changePictureButton.setOnClickListener {
			pickPicture.launch("image/*")
		}

		binding.resetPictureButton.setOnClickListener {
			val key = view.selectedKey ?: return@setOnClickListener
			view.resetImage(key)
			refreshPanel()
		}

		binding.controlsColorButton.setOnClickListener {
			MaterialAlertDialogBuilder(this)
				.setTitle(R.string.controls_editor_color_title)
				.setItems(colorChoices.map { getString(it.first) }.toTypedArray()) { _, which ->
					view.setTint(colorChoices[which].second)
					refreshPanel()
				}
				.show()
		}

		binding.hideButton.setOnClickListener {
			val key = view.selectedKey ?: return@setOnClickListener
			view.setHidden(key, !view.isHidden(key))
			refreshPanel()
		}

		binding.resetAllButton.setOnClickListener {
			MaterialAlertDialogBuilder(this)
				.setMessage(R.string.controls_editor_reset_all_confirm)
				.setPositiveButton(R.string.controls_editor_reset_all) { _, _ ->
					view.resetEverything()
					refreshPanel()
				}
				.setNegativeButton(android.R.string.cancel, null)
				.show()
		}

		binding.doneButton.setOnClickListener { finish() }

		binding.nudgeLeft.setOnClickListener {
			view.nudgeSelected(-NUDGE_STEP, 0f)
			refreshPanel()
		}
		binding.nudgeRight.setOnClickListener {
			view.nudgeSelected(NUDGE_STEP, 0f)
			refreshPanel()
		}
		binding.nudgeUp.setOnClickListener {
			view.nudgeSelected(0f, -NUDGE_STEP)
			refreshPanel()
		}
		binding.nudgeDown.setOnClickListener {
			view.nudgeSelected(0f, NUDGE_STEP)
			refreshPanel()
		}

		binding.sizeSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener
		{
			override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean)
			{
				if(!fromUser)
					return
				val key = view.selectedKey ?: return
				val placement = view.placementFor(key)
				view.updatePlacement(key, placement.copy(scale = SIZE_MIN + progress * SIZE_STEP))
			}

			override fun onStartTrackingTouch(seekBar: SeekBar?) {}
			override fun onStopTrackingTouch(seekBar: SeekBar?) {}
		})

		binding.opacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener
		{
			override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean)
			{
				if(!fromUser)
					return
				val key = view.selectedKey ?: return
				val placement = view.placementFor(key)
				view.updatePlacement(key, placement.copy(opacity = OPACITY_MIN + progress * OPACITY_STEP))
			}

			override fun onStartTrackingTouch(seekBar: SeekBar?) {}
			override fun onStopTrackingTouch(seekBar: SeekBar?) {}
		})

		refreshPanel()
	}

	// Copies the picture the user picked into the app's own storage and uses it for the selected button.
	// The button keeps its position, size, opacity and touch area: only the picture changes.
	private fun importPicture(uri: Uri)
	{
		val view = binding.controlsView
		val key = view.selectedKey ?: return
		val target = ControlsLayoutStore(this).newImageFile(key)

		val readable = try
		{
			contentResolver.openInputStream(uri)?.use { input ->
				target.outputStream().use { input.copyTo(it) }
			}
			val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
			BitmapFactory.decodeFile(target.absolutePath, bounds)
			bounds.outWidth > 0 && bounds.outHeight > 0
		}
		catch(e: IOException)
		{
			false
		}

		if(!readable)
		{
			target.delete()
			Toast.makeText(this, R.string.controls_editor_picture_failed, Toast.LENGTH_SHORT).show()
			return
		}
		view.setCustomImage(key, target.absolutePath)
		refreshPanel()
	}

	// Shows the picture name, the selected button and its current size and opacity
	private fun refreshPanel()
	{
		val view = binding.controlsView
		val key = view.selectedKey

		binding.layoutToggle.setText(
			if(view.isVehicle) R.string.controls_editor_layout_vehicle else R.string.controls_editor_layout_on_foot
		)
		binding.selectedLabel.text =
			if(key == null) getString(R.string.controls_editor_tap_a_button)
			else getString(R.string.controls_editor_selected, key)

		val hasSelection = key != null
		binding.resetSelectedButton.isEnabled = hasSelection
		binding.changePictureButton.isEnabled = hasSelection
		binding.resetPictureButton.isEnabled = key != null && view.hasCustomImage(key)
		binding.sizeSeek.isEnabled = hasSelection
		binding.opacitySeek.isEnabled = hasSelection
		binding.nudgeLeft.isEnabled = hasSelection
		binding.nudgeRight.isEnabled = hasSelection
		binding.nudgeUp.isEnabled = hasSelection
		binding.nudgeDown.isEnabled = hasSelection

		// The three-dot button opens the arc menu, so it cannot be hidden
		binding.hideButton.isEnabled = key != null && key != "menu"
		binding.hideButton.text = getString(
			if(key != null && view.isHidden(key)) R.string.controls_editor_show_button
			else R.string.controls_editor_hide_button
		)

		val tintName = colorChoices.firstOrNull { it.second == view.currentTint() }?.first
			?: R.string.controls_color_white
		binding.controlsColorButton.text = getString(R.string.controls_editor_color_button, getString(tintName))

		if(key != null)
		{
			val placement = view.placementFor(key)
			binding.sizeSeek.progress = ((placement.scale - SIZE_MIN) / SIZE_STEP).roundToInt()
			binding.opacitySeek.progress = ((placement.opacity - OPACITY_MIN) / OPACITY_STEP).roundToInt()
		}
	}

	companion object
	{
		// Size slider 0..100 means 50%..150% of the normal size
		private const val SIZE_MIN = 0.5f
		private const val SIZE_STEP = 0.01f
		// Opacity slider 0..100 means 20%..100%
		private const val OPACITY_MIN = 0.2f
		private const val OPACITY_STEP = 0.008f
		// Picture pixels moved per tap of an arrow button
		private const val NUDGE_STEP = 4f

		// Colours the controls can be tinted in: name, and the colour multiplied into the pictures
		private val colorChoices: List<Pair<Int, Int>> = listOf(
			R.string.controls_color_white to Color.WHITE,
			R.string.controls_color_red to Color.RED,
			R.string.controls_color_orange to Color.rgb(255, 150, 0),
			R.string.controls_color_yellow to Color.YELLOW,
			R.string.controls_color_green to Color.GREEN,
			R.string.controls_color_cyan to Color.CYAN,
			R.string.controls_color_blue to Color.rgb(60, 120, 255),
			R.string.controls_color_pink to Color.rgb(255, 80, 200)
		)
	}
}
