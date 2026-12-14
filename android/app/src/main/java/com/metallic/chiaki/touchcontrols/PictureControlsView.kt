// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.metallic.chiaki.R
import com.metallic.chiaki.lib.ControllerState
import kotlin.math.max
import kotlin.math.sqrt

/**
 * On-screen controls drawn from two pictures:
 *  - on foot: res/drawable/controls.png
 *  - vehicle: res/drawable/controls_vehicle.png
 *
 * The switch button (hand icon on foot, car-with-arrows icon in the vehicle) changes between the
 * two layouts and sends Triangle (enter / exit vehicle in the game) while it is held.
 * Other touches: buttons, left stick (move / steer), L2/R2, and the right stick
 * (drag on the empty part of the screen to look around).
 */
class PictureControlsView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null
) : View(context, attrs)
{
	data class Result(
		val buttons: UInt,
		val l2: Boolean,
		val r2: Boolean,
		val leftX: Short,
		val leftY: Short,
		val rightX: Short,
		val rightY: Short
	)

	var onChanged: ((Result) -> Unit)? = null

	private enum class Role { BUTTON, L2, R2, MOVE }

	// Circle centre and radius, in the picture's own pixel space (both pictures are 1672 x 941).
	private class Spot(
		val cx: Float,
		val cy: Float,
		val r: Float,
		val role: Role,
		val mask: UInt = 0U,
		val toggle: Boolean = false,
		val hw: Float = r,
		val hh: Float = r
	)

	private val onFootSpots = listOf(
		Spot(1589.9f, 79.7f, 46.0f, Role.BUTTON, ControllerState.BUTTON_OPTIONS),  // PAUSE
		Spot(1339.8f, 438.1f, 57.2f, Role.L2),  // AIM
		Spot(1190.6f, 546.4f, 47.3f, Role.BUTTON, ControllerState.BUTTON_R1),  // GUN
		Spot(1525.2f, 563.9f, 84.6f, Role.R2),  // FIRE
		Spot(1293.8f, 674.6f, 47.3f, Role.BUTTON, ControllerState.BUTTON_PYRAMID, toggle = true),  // HAND/SWITCH
		Spot(1446.8f, 714.5f, 51.0f, Role.BUTTON, ControllerState.BUTTON_BOX),  // FIST
		Spot(1322.4f, 820.3f, 51.0f, Role.BUTTON, ControllerState.BUTTON_L3),  // SPRINT
		Spot(1578.7f, 847.6f, 57.2f, Role.BUTTON, ControllerState.BUTTON_CROSS),  // JUMP
		Spot(435.4f, 656.0f, 49.8f, Role.BUTTON, ControllerState.BUTTON_MOON),  // CROUCH
		Spot(439.1f, 789.1f, 57.2f, Role.BUTTON, ControllerState.BUTTON_L1),  // L1
		Spot(1023.9f, 875.0f, 36.1f, Role.BUTTON, ControllerState.BUTTON_R3),  // R3
		Spot(1591.1f, 199.2f, 43.5f, Role.BUTTON),  // phone-none
		Spot(1591.1f, 316.2f, 43.5f, Role.BUTTON),  // menu-none
		Spot(767.6f, 875.0f, 46.0f, Role.BUTTON),  // walk-none
		Spot(900.7f, 875.0f, 39.8f, Role.BUTTON),  // hand2-none
		Spot(221.4f, 529.0f, 38.6f, Role.BUTTON),  // down-none
		Spot(217.7f, 756.8f, 136.8f, Role.MOVE, hw = 136.8f, hh = 136.9f),  // PAD
	)

	private val vehicleSpots = listOf(
		Spot(1413.2f, 88.4f, 46.0f, Role.BUTTON, ControllerState.BUTTON_R3),  // CAMERA
		Spot(1566.3f, 88.4f, 48.5f, Role.BUTTON, ControllerState.BUTTON_OPTIONS),  // PAUSE
		Spot(1566.3f, 263.9f, 51.0f, Role.BUTTON),  // tow-none
		Spot(1566.3f, 397.1f, 51.0f, Role.BUTTON),  // lights-none
		Spot(1566.3f, 525.3f, 51.0f, Role.BUTTON, ControllerState.BUTTON_PYRAMID, toggle = true),  // EXIT/SWITCH
		Spot(68.4f, 563.7f, 52.2f, Role.BUTTON, ControllerState.BUTTON_L3),  // HORN
		Spot(253.8f, 563.7f, 48.5f, Role.BUTTON),  // indicator-none
		Spot(108.2f, 747.9f, 82.1f, Role.BUTTON, ControllerState.BUTTON_DPAD_LEFT),  // STEER-L
		Spot(338.4f, 747.9f, 82.1f, Role.BUTTON, ControllerState.BUTTON_DPAD_RIGHT),  // STEER-R
		Spot(762.6f, 871.3f, 49.8f, Role.BUTTON),  // car-none
		Spot(911.9f, 871.3f, 42.3f, Role.BUTTON),  // gear-none
		Spot(1175.6f, 669.7f, 48.5f, Role.BUTTON, ControllerState.BUTTON_L1),  // L1
		Spot(1327.4f, 669.7f, 48.5f, Role.BUTTON, ControllerState.BUTTON_R1),  // R1
		Spot(1074.9f, 825.2f, 62.2f, Role.BUTTON, ControllerState.BUTTON_BOX),  // SIREN
		Spot(1321.2f, 822.8f, 74.6f, Role.L2, hw = 93.3f, hh = 77.2f),  // BRAKE
		Spot(1560.0f, 785.4f, 99.5f, Role.R2, hw = 99.5f, hh = 130.7f),  // GAS
	)

	private var inVehicle = false
	private val spots: List<Spot> get() = if(inVehicle) vehicleSpots else onFootSpots

	// A touch that started on a button/pad (spot set) or in the look area (spot null, origin set).
	private class Held(val spot: Spot?, val originX: Float, val originY: Float)

	private val pointers = HashMap<Int, Held>()
	private val pressed = HashSet<Spot>()
	private var lastResult: Result? = null

	private fun decode(id: Int): Bitmap =
		BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })

	private val onFootPicture: Bitmap = decode(R.drawable.controls)
	private val vehiclePicture: Bitmap = decode(R.drawable.controls_vehicle)
	private val picture: Bitmap get() = if(inVehicle) vehiclePicture else onFootPicture

	private val srcRect = Rect()
	private val dstRect = RectF()
	// Glow behind a pressed button (its shader is set for each button) and a light highlight over it
	private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 255, 255, 255) }

	init
	{
		setWillNotDraw(false)
	}

	override fun onDraw(canvas: Canvas)
	{
		super.onDraw(canvas)
		// Soft glow behind each pressed button (it shows around the transparent parts of the picture)
		for(spot in pressed)
		{
			if(spot.role == Role.MOVE)
				continue
			val cx = spot.cx / REF_W * width
			val cy = spot.cy / REF_H * height
			val glowR = max(spot.hw, spot.hh) / REF_H * height * DRAW_SCALE * GLOW_SCALE
			glowPaint.shader = RadialGradient(
				cx, cy, glowR,
				intArrayOf(GLOW_CENTER, GLOW_MIDDLE, Color.TRANSPARENT),
				floatArrayOf(0f, 0.55f, 1f),
				Shader.TileMode.CLAMP
			)
			canvas.drawCircle(cx, cy, glowR, glowPaint)
		}

		val bmp = picture
		val sx = bmp.width / REF_W
		val sy = bmp.height / REF_H
		for(spot in spots)
		{
			val cx = spot.cx / REF_W * width
			val cy = spot.cy / REF_H * height
			val hw = spot.hw * DRAW_SCALE
			val hh = spot.hh * DRAW_SCALE
			val dw = hw / REF_H * height
			val dh = hh / REF_H * height
			srcRect.set(
				((spot.cx - hw) * sx).toInt(),
				((spot.cy - hh) * sy).toInt(),
				((spot.cx + hw) * sx).toInt(),
				((spot.cy + hh) * sy).toInt()
			)
			dstRect.set(cx - dw, cy - dh, cx + dw, cy + dh)
			canvas.drawBitmap(bmp, srcRect, dstRect, null)
		}
		// Light highlight over the pressed button
		for(spot in pressed)
		{
			if(spot.role == Role.MOVE)
				continue
			val cx = spot.cx / REF_W * width
			val cy = spot.cy / REF_H * height
			val r = spot.r / REF_H * height * DRAW_SCALE
			canvas.drawCircle(cx, cy, r * 0.92f, highlightPaint)
		}
	}

	override fun onTouchEvent(event: MotionEvent): Boolean
	{
		when(event.actionMasked)
		{
			MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
			{
				if(event.actionMasked == MotionEvent.ACTION_DOWN)
					pointers.clear()
				val index = event.actionIndex
				val id = event.getPointerId(index)
				val x = event.getX(index)
				val y = event.getY(index)
				val spot = hitTest(x, y)
				if(spot != null)
				{
					if(spot.toggle)
					{
						inVehicle = !inVehicle
						invalidate()
					}
					pointers[id] = Held(spot, x, y)
				}
				else if(x > width * LOOK_START_X)
					pointers[id] = Held(null, x, y)
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
				pointers.remove(event.getPointerId(event.actionIndex))
			MotionEvent.ACTION_CANCEL ->
				pointers.clear()
			MotionEvent.ACTION_MOVE -> {}
			else -> return super.onTouchEvent(event)
		}
		publish(event)
		return true
	}

	private fun hitTest(x: Float, y: Float): Spot? = spots.firstOrNull { spot ->
		val cx = spot.cx / REF_W * width
		val cy = spot.cy / REF_H * height
		val r = spot.r / REF_H * height * HIT_SCALE
		val dx = x - cx
		val dy = y - cy
		dx * dx + dy * dy <= r * r
	}

	private fun publish(event: MotionEvent)
	{
		var buttons = 0U
		var l2 = false
		var r2 = false
		var leftX = 0f
		var leftY = 0f
		var rightX = 0f
		var rightY = 0f
		val nowPressed = HashSet<Spot>()

		for((id, held) in pointers)
		{
			val index = event.findPointerIndex(id)
			if(index < 0)
				continue
			val x = event.getX(index)
			val y = event.getY(index)

			val spot = held.spot
			if(spot == null)
			{
				// Look area: the right stick follows how far the finger has moved from where it went down.
				val range = height * LOOK_RANGE
				rightX = ((x - held.originX) / range).coerceIn(-1f, 1f)
				rightY = ((y - held.originY) / range).coerceIn(-1f, 1f)
				continue
			}

			nowPressed.add(spot)
			when(spot.role)
			{
				Role.BUTTON -> buttons = buttons or spot.mask
				Role.L2 -> l2 = true
				Role.R2 -> r2 = true
				Role.MOVE ->
				{
					val cx = spot.cx / REF_W * width
					val cy = spot.cy / REF_H * height
					val r = spot.r / REF_H * height
					val dx = (x - cx) / r
					val dy = (y - cy) / r
					val len = sqrt(dx * dx + dy * dy)
					val scale = if(len > 1f) 1f / len else 1f
					leftX = dx * scale
					leftY = dy * scale
				}
			}
		}

		pressed.clear()
		pressed.addAll(nowPressed)
		invalidate()

		val result = Result(
			buttons = buttons,
			l2 = l2,
			r2 = r2,
			leftX = toStick(leftX),
			leftY = toStick(leftY),
			rightX = toStick(rightX),
			rightY = toStick(rightY)
		)
		if(result != lastResult)
		{
			lastResult = result
			onChanged?.invoke(result)
		}
	}

	private fun toStick(f: Float): Short = (Short.MAX_VALUE * f).toInt().toShort()

	companion object
	{
		private const val REF_W = 1672f
		private const val REF_H = 941f
		private const val DRAW_SCALE = 1.08f
		private const val HIT_SCALE = 1.1f
		private const val LOOK_START_X = 0.2f
		private const val LOOK_RANGE = 0.12f
		private const val GLOW_SCALE = 1.3f
		private val GLOW_CENTER = Color.argb(170, 255, 255, 255)
		private val GLOW_MIDDLE = Color.argb(70, 255, 255, 255)
	}
}
