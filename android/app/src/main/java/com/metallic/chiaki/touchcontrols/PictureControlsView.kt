// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.metallic.chiaki.R
import com.metallic.chiaki.lib.ControllerState
import kotlin.math.sqrt

/**
 * On-screen controls drawn from one picture (res/drawable/controls.png).
 *
 * Every button is a circle at a fixed place in that picture. Touches are mapped to:
 *  - camera icon     -> R3 (change camera view)
 *  - crosshair       -> L2 (aim)
 *  - purple pad      -> left stick (move)
 *  - pause           -> Options
 *  - ammo            -> Square (reload)
 *  - small jump icon -> Cross (jump)
 *  - big bullet      -> R2 (fire)
 *  - sprint icon     -> L3
 *  - standing shooter-> R1
 *  - crouch shooter  -> Circle
 *  - chat and eye    -> no PS5 button, shown but do nothing
 * Touching the empty part of the screen (right of the left edge) drags the right stick (camera look).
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

	// Circle centre and radius, in the picture's own pixel space (the picture is 1672 x 941).
	private class Spot(val cx: Float, val cy: Float, val r: Float, val role: Role, val mask: UInt = 0U)

	private val spots = listOf(
		Spot(74f, 243f, 53f, Role.BUTTON, ControllerState.BUTTON_R3),
		Spot(250f, 413f, 59f, Role.L2),
		Spot(176f, 692f, 130f, Role.MOVE),
		Spot(1614f, 104f, 44f, Role.BUTTON, ControllerState.BUTTON_OPTIONS),
		Spot(1614f, 216f, 45f, Role.BUTTON, ControllerState.BUTTON_BOX),
		Spot(1614f, 331f, 46f, Role.BUTTON),
		Spot(1614f, 442f, 44f, Role.BUTTON),
		Spot(1356f, 556f, 48f, Role.BUTTON, ControllerState.BUTTON_CROSS),
		Spot(1560f, 600f, 82f, Role.R2),
		Spot(1292f, 683f, 62f, Role.BUTTON, ControllerState.BUTTON_L3),
		Spot(1566f, 810f, 78f, Role.BUTTON, ControllerState.BUTTON_R1),
		Spot(1358f, 812f, 68f, Role.BUTTON, ControllerState.BUTTON_MOON)
	)

	// A touch that started on a button/pad (spot set) or in the look area (spot null, origin set).
	private class Held(val spot: Spot?, val originX: Float, val originY: Float)

	private val pointers = HashMap<Int, Held>()
	private val pressed = HashSet<Spot>()
	private var lastResult: Result? = null

	private val picture: Bitmap = BitmapFactory.decodeResource(
		resources,
		R.drawable.controls,
		BitmapFactory.Options().apply { inScaled = false }
	)
	private val srcRect = Rect()
	private val dstRect = RectF()
	private val pressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 255, 255, 255) }

	init
	{
		setWillNotDraw(false)
	}

	override fun onDraw(canvas: Canvas)
	{
		super.onDraw(canvas)
		val sx = picture.width / REF_W
		val sy = picture.height / REF_H
		for(spot in spots)
		{
			val cx = spot.cx / REF_W * width
			val cy = spot.cy / REF_H * height
			val r = spot.r / REF_H * height * DRAW_SCALE
			val rPic = spot.r * DRAW_SCALE
			srcRect.set(
				((spot.cx - rPic) * sx).toInt(),
				((spot.cy - rPic) * sy).toInt(),
				((spot.cx + rPic) * sx).toInt(),
				((spot.cy + rPic) * sy).toInt()
			)
			dstRect.set(cx - r, cy - r, cx + r, cy + r)
			canvas.drawBitmap(picture, srcRect, dstRect, null)
			if(spot in pressed)
				canvas.drawCircle(cx, cy, r * 0.92f, pressedPaint)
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
					pointers[id] = Held(spot, x, y)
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
	}
}
