// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.os.Bundle
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.metallic.chiaki.R
import com.metallic.chiaki.databinding.ActivityControlsEditorBinding
import kotlin.math.roundToInt

/**
 * Lets the user move, resize and fade each on-screen button, for the on-foot and the vehicle picture.
 * Tap a button to select it, then drag it or use the arrows. The size and opacity sliders apply to it too.
 */
class ControlsEditorActivity : AppCompatActivity()
{
	private lateinit var binding: ActivityControlsEditorBinding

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
		binding.sizeSeek.isEnabled = hasSelection
		binding.opacitySeek.isEnabled = hasSelection
		binding.nudgeLeft.isEnabled = hasSelection
		binding.nudgeRight.isEnabled = hasSelection
		binding.nudgeUp.isEnabled = hasSelection
		binding.nudgeDown.isEnabled = hasSelection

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
	}
}
