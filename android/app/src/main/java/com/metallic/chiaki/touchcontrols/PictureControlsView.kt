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
 * The three-dot button (top left of both pictures) opens and closes an arc of four arrow buttons
 * (up, right, down, left). The arc is hidden until that button is tapped.
 *
 * The switch button (hand icon on foot, car-with-arrows icon in the vehicle) changes between the
 * two layouts and sends Triangle (enter / exit vehicle in the game) while it is held.
 * Other touches: buttons, left stick (move / steer / walk), L2/R2, and the right stick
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

	private enum class Role { BUTTON, L2, R2, MOVE, MENU, STEER }

	// Circle centre and radius, in the picture's own pixel space (both pictures are 1672 x 941).
	// menu = true: only hit-tested while the arc menu is open.
	// steer: for Role.STEER, the left stick X value while held (-1 = full left, 1 = full right).
	private class Spot(
		val cx: Float,
		val cy: Float,
		val r: Float,
		val role: Role,
		val mask: UInt = 0U,
		val toggle: Boolean = false,
		val hw: Float = r,
		val hh: Float = r,
		val menu: Boolean = false,
		val steer: Float = 0f
	)

	private val onFootSpots = listOf(
		Spot(80.8f, 80.9f, 47.0f, Role.MENU),  // MENU (three dots): opens / closes the arc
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

	// Arc menu arrows on foot (only while the arc is open)
	private val onFootMenuSpots = listOf(
		Spot(270.5f, 73.0f, 37.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_UP, menu = true),
		Spot(237.0f, 168.5f, 36.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_RIGHT, menu = true),
		Spot(166.0f, 238.0f, 36.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_DOWN, menu = true),
		Spot(71.0f, 270.5f, 36.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_LEFT, menu = true)
	)

	private val vehicleSpots = listOf(
		Spot(90.5f, 91.7f, 54.0f, Role.MENU),  // MENU (three dots): opens / closes the arc
		Spot(1413.2f, 88.4f, 46.0f, Role.BUTTON, ControllerState.BUTTON_R3),  // CAMERA
		Spot(1566.3f, 88.4f, 48.5f, Role.BUTTON, ControllerState.BUTTON_OPTIONS),  // PAUSE
		Spot(1566.3f, 263.9f, 51.0f, Role.BUTTON),  // tow-none
		Spot(1566.3f, 397.1f, 51.0f, Role.BUTTON),  // lights-none
		Spot(1566.3f, 525.3f, 51.0f, Role.BUTTON, ControllerState.BUTTON_PYRAMID, toggle = true),  // EXIT/SWITCH
		Spot(68.4f, 603.7f, 52.2f, Role.BUTTON, ControllerState.BUTTON_L3),  // HORN
		Spot(253.8f, 603.7f, 48.5f, Role.BUTTON),  // indicator-none
		Spot(108.2f, 787.9f, 82.1f, Role.STEER, steer = -1f),  // STEER-L (steers left)
		Spot(338.4f, 787.9f, 82.1f, Role.STEER, steer = 1f),  // STEER-R (steers right)
		Spot(762.6f, 871.3f, 49.8f, Role.BUTTON),  // car-none
		Spot(911.9f, 871.3f, 42.3f, Role.BUTTON),  // gear-none
		Spot(1175.6f, 669.7f, 48.5f, Role.BUTTON, ControllerState.BUTTON_L1),  // L1
		Spot(1327.4f, 669.7f, 48.5f, Role.BUTTON, ControllerState.BUTTON_R1),  // R1
		Spot(1074.9f, 825.2f, 62.2f, Role.BUTTON, ControllerState.BUTTON_BOX),  // SIREN
		Spot(1321.2f, 822.8f, 74.6f, Role.L2, hw = 93.3f, hh = 77.2f),  // BRAKE
		Spot(1560.0f, 785.4f, 99.5f, Role.R2, hw = 99.5f, hh = 130.7f),  // GAS
	)

	// Arc menu arrows in the vehicle (only while the arc is open)
	private val vehicleMenuSpots = listOf(
		Spot(340.0f, 88.0f, 48.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_UP, menu = true),
		Spot(306.5f, 212.0f, 49.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_RIGHT, menu = true),
		Spot(214.0f, 305.0f, 48.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_LEFT, menu = true),
		Spot(97.0f, 351.0f, 50.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_DOWN, menu = true)
	)

	private var inVehicle = false
	private var menuOpen = false
	private val spots: List<Spot> get() = if(inVehicle) vehicleSpots else onFootSpots
	private val menuSpots: List<Spot> get() = if(inVehicle) vehicleMenuSpots else onFootMenuSpots

	// A touch that started on a button/pad (spot set) or in the look area (spot null, origin set).
	private class Held(val spot: Spot?, val originX: Float, val originY: Float)

	private val pointers = HashMap<Int, Held>()
	private val pressed = HashSet<Spot>()
	private var lastResult: Result? = null
	private var stickX = 0f
	private var stickY = 0f

	private fun decode(id: Int): Bitmap =
		BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })

	private val onFootPicture: Bitmap = decode(R.drawable.controls)
	private val vehiclePicture: Bitmap = decode(R.drawable.controls_vehicle)
	private val onFootMenu: Bitmap = decode(R.drawable.menu_onfoot)
	private val vehicleMenu: Bitmap = decode(R.drawable.menu_vehicle)
	private val picture: Bitmap get() = if(inVehicle) vehiclePicture else onFootPicture
	private val menuPicture: Bitmap get() = if(inVehicle) vehicleMenu else onFootMenu
	// The walking figure in the middle of the on-foot joystick; it moves with the left stick
	private val walkerBitmap: Bitmap = decode(R.drawable.walker)

	private val srcRect = Rect()
	private val dstRect = RectF()
	// Glow behind a pressed button (its shader is set for each button) and a light highlight over it
	private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 255, 255, 255) }

	init
	{
		setWillNotDraw(false)
	}

	override fun onDraw(canvas: Canvas)
	{
		super.onDraw(canvas)
		// Soft glow behind each pressed button (it shows around the transparent parts of the picture)
		drawGlows(canvas, menuPart = false)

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

		// The arc menu (four arrows) is drawn only while it is open
		if(menuOpen)
		{
			dstRect.set(
				0f,
				0f,
				MENU_SIZE / REF_W * width,
				MENU_SIZE / REF_H * height
			)
			canvas.drawBitmap(menuPicture, null, dstRect, null)
			drawGlows(canvas, menuPart = true)
		}

		// The walking figure follows the left stick (drawn on top of the pad)
		val wcx = (WALK_CX + stickX * WALK_TRAVEL) / REF_W * width
		val wcy = (WALK_CY + stickY * WALK_TRAVEL) / REF_H * height
		val wdw = walkerBitmap.width / 2f / REF_H * height
		val wdh = walkerBitmap.height / 2f / REF_H * height
		srcRect.set(0, 0, walkerBitmap.width, walkerBitmap.height)
		dstRect.set(wcx - wdw, wcy - wdh, wcx + wdw, wcy + wdh)
		canvas.drawBitmap(walkerBitmap, srcRect, dstRect, null)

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

	// Draws the glow behind the pressed buttons: menu-part ones (the arc arrows) or the others
	private fun drawGlows(canvas: Canvas, menuPart: Boolean)
	{
		for(spot in pressed)
		{
			if(spot.role == Role.MOVE || spot.menu != menuPart)
				continue
			val cx = spot.cx / REF_W * width
			val cy = spot.cy / REF_H * height
			val glowR = max(spot.hw, spot.hh) / REF_H * height * DRAW_SCALE * GLOW_SCALE
			glowPaint.shader = RadialGradient(
				cx, cy, glowR,
				intArrayOf(GLOW_CENTER, GLOW_MIDDLE, Color.TRANSPARENT),
				floatArrayOf(0f, 0.5f, 1f),
				Shader.TileMode.CLAMP
			)
			canvas.drawCircle(cx, cy, glowR, glowPaint)
		}
	}

	override fun onTouchEvent(event: MotionEvent): Boolean
	{
		// Forget every touch that is no longer on the screen, so a missed "finger up"
		// can never leave a button (steer, gas, horn...) stuck as pressed
		val onScreen = HashSet<Int>()
		for(i in 0 until event.pointerCount)
			onScreen.add(event.getPointerId(i))
		pointers.keys.retainAll(onScreen)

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
						menuOpen = false
						dropMenuTouches()
						invalidate()
					}
					if(spot.role == Role.MENU)
					{
						menuOpen = !menuOpen
						if(!menuOpen)
							dropMenuTouches()
						invalidate()
					}
					pointers[id] = Held(spot, x, y)
				}
				else if(x > width * LOOK_START_X && !(menuOpen && inMenuArea(x, y)))
					pointers[id] = Held(null, x, y)
			}
			MotionEvent.ACTION_POINTER_UP ->
				pointers.remove(event.getPointerId(event.actionIndex))
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
				pointers.clear() // the last finger is up: nothing is held any more
			MotionEvent.ACTION_MOVE -> {}
			else -> return super.onTouchEvent(event)
		}
		publish(event)
		return true
	}

	// Stop any touch that is on an arc arrow (used when the arc closes or the layout changes)
	private fun dropMenuTouches()
	{
		pointers.entries.removeAll { it.value.spot?.menu == true }
	}

	private fun inMenuArea(x: Float, y: Float): Boolean =
		x < MENU_SIZE / REF_W * width && y < MENU_SIZE / REF_H * height

	private fun hitTest(x: Float, y: Float): Spot? =
		(if(menuOpen) menuSpots.firstOrNull { isInside(it, x, y) } else null)
			?: spots.firstOrNull { isInside(it, x, y) }

	private fun isInside(spot: Spot, x: Float, y: Float): Boolean
	{
		val cx = spot.cx / REF_W * width
		val cy = spot.cy / REF_H * height
		val r = spot.r / REF_H * height * HIT_SCALE
		val dx = x - cx
		val dy = y - cy
		return dx * dx + dy * dy <= r * r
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
		var steer = 0f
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
				Role.MENU -> {}
				Role.STEER -> steer += spot.steer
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

		// Steering buttons drive the left stick X, the same as the stick does in the game
		if(steer != 0f)
			leftX = steer.coerceIn(-1f, 1f)

		stickX = leftX
		stickY = leftY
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
		private const val GLOW_SCALE = 1.6f
		// Size (picture pixels) of the arc menu image, which sits in the top left corner
		private const val MENU_SIZE = 440f
		// Rest position of the walking figure and how far it moves at full stick (picture pixels)
		private const val WALK_CX = 219f
		private const val WALK_CY = 758.5f
		private const val WALK_TRAVEL = 50f
		private val GLOW_CENTER = Color.argb(245, 255, 255, 255)
		private val GLOW_MIDDLE = Color.argb(160, 255, 255, 255)
	}
}
