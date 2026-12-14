// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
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
 *
 * Every button can be moved, resized and faded in the controls editor (see ControlsLayoutStore).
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

	// The controls editor: touches select, move and resize buttons instead of pressing them
	var editMode = false
		set(value)
		{
			field = value
			if(value)
				menuOpen = true
			invalidate()
		}

	// Called with the key of the selected button (null when nothing is selected)
	var onSelectionChanged: ((String?) -> Unit)? = null

	var selectedKey: String? = null
		private set

	val isVehicle: Boolean get() = inVehicle

	private enum class Role { BUTTON, L2, R2, MOVE, MENU, STEER }

	// Circle centre and radius, in the picture's own pixel space (both pictures are 1672 x 941).
	// key: the name used to save this button's placement. menu = true: only hit while the arc is open.
	// steer: for Role.STEER, the left stick X value while held (-1 = full left, 1 = full right).
	// movable = false: the button cannot be moved in the editor.
	private class Spot(
		val key: String,
		val cx: Float,
		val cy: Float,
		val r: Float,
		val role: Role,
		val mask: UInt = 0U,
		val toggle: Boolean = false,
		val hw: Float = r,
		val hh: Float = r,
		val menu: Boolean = false,
		val steer: Float = 0f,
		val movable: Boolean = true
	)

	private class Pt(val x: Float, val y: Float)

	private val onFootSpots = listOf(
		Spot("menu", 80.8f, 80.9f, 47.0f, Role.MENU),  // three dots: opens / closes the arc
		Spot("pause", 1589.9f, 79.7f, 46.0f, Role.BUTTON, ControllerState.BUTTON_OPTIONS),
		Spot("aim", 1339.8f, 438.1f, 57.2f, Role.L2),
		Spot("gun", 1190.6f, 546.4f, 47.3f, Role.BUTTON, ControllerState.BUTTON_R1),
		Spot("fire", 1525.2f, 563.9f, 84.6f, Role.R2),
		Spot("switch", 1293.8f, 674.6f, 47.3f, Role.BUTTON, ControllerState.BUTTON_PYRAMID, toggle = true),
		Spot("fist", 1446.8f, 714.5f, 51.0f, Role.BUTTON, ControllerState.BUTTON_BOX),
		Spot("sprint", 1322.4f, 820.3f, 51.0f, Role.BUTTON, ControllerState.BUTTON_L3),
		Spot("jump", 1578.7f, 847.6f, 57.2f, Role.BUTTON, ControllerState.BUTTON_CROSS),
		Spot("crouch", 435.4f, 656.0f, 49.8f, Role.BUTTON, ControllerState.BUTTON_MOON),
		Spot("l1", 439.1f, 789.1f, 57.2f, Role.BUTTON, ControllerState.BUTTON_L1),
		Spot("r3", 1023.9f, 875.0f, 36.1f, Role.BUTTON, ControllerState.BUTTON_R3),
		Spot("pad", 217.7f, 756.8f, 136.8f, Role.MOVE, hw = 136.8f, hh = 136.9f, movable = false),
	)

	// Arc menu arrows on foot (hit only while the arc is open)
	private val onFootMenuSpots = listOf(
		Spot("menu", 270.5f, 73.0f, 37.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_UP, menu = true),
		Spot("menu", 237.0f, 168.5f, 36.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_RIGHT, menu = true),
		Spot("menu", 166.0f, 238.0f, 36.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_DOWN, menu = true),
		Spot("menu", 71.0f, 270.5f, 36.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_LEFT, menu = true)
	)

	private val vehicleSpots = listOf(
		Spot("menu", 90.5f, 91.7f, 54.0f, Role.MENU),  // three dots: opens / closes the arc
		Spot("camera", 1413.2f, 88.4f, 46.0f, Role.BUTTON, ControllerState.BUTTON_R3),
		Spot("pause", 1566.3f, 88.4f, 48.5f, Role.BUTTON, ControllerState.BUTTON_OPTIONS),
		Spot("switch", 1566.3f, 525.3f, 51.0f, Role.BUTTON, ControllerState.BUTTON_PYRAMID, toggle = true),
		Spot("horn", 68.4f, 603.7f, 52.2f, Role.BUTTON, ControllerState.BUTTON_L3),
		Spot("steer_left", 108.2f, 787.9f, 82.1f, Role.STEER, steer = -1f),
		Spot("steer_right", 338.4f, 787.9f, 82.1f, Role.STEER, steer = 1f),
		Spot("l1", 1175.6f, 669.7f, 48.5f, Role.BUTTON, ControllerState.BUTTON_L1),
		Spot("r1", 1327.4f, 669.7f, 48.5f, Role.BUTTON, ControllerState.BUTTON_R1),
		Spot("siren", 1074.9f, 825.2f, 62.2f, Role.BUTTON, ControllerState.BUTTON_BOX),
		Spot("brake", 1321.2f, 822.8f, 74.6f, Role.L2, hw = 93.3f, hh = 77.2f),
		Spot("gas", 1560.0f, 785.4f, 99.5f, Role.R2, hw = 99.5f, hh = 130.7f),
	)

	// Arc menu arrows in the vehicle (hit only while the arc is open)
	private val vehicleMenuSpots = listOf(
		Spot("menu", 340.0f, 88.0f, 48.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_UP, menu = true),
		Spot("menu", 306.5f, 212.0f, 49.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_RIGHT, menu = true),
		Spot("menu", 214.0f, 305.0f, 48.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_LEFT, menu = true),
		Spot("menu", 97.0f, 351.0f, 50.0f, Role.BUTTON, ControllerState.BUTTON_DPAD_DOWN, menu = true)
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

	// Editor drag state
	private var editDragging = false
	private var editLastX = 0f
	private var editLastY = 0f

	// Placements read from the store, cached per picture and key ("onfoot.pause", "vehicle.gas", ...)
	private val store = ControlsLayoutStore(context)
	private val placements = HashMap<String, ButtonPlacement>()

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
	// Draws the pictures with the opacity chosen in the editor
	private val spotPaint = Paint(Paint.FILTER_BITMAP_FLAG)
	// Draws the pictures the user chose from the gallery: they keep their own colours (no tint)
	private val customPaint = Paint(Paint.FILTER_BITMAP_FLAG)
	// Decoded gallery pictures, by "layout.key"
	private val customBitmaps = HashMap<String, Bitmap>()

	init
	{
		setWillNotDraw(false)
		// The colour chosen in the controls editor
		applyTint(store.getTint())
	}

	private fun layoutName(): String = if(inVehicle) ControlsLayoutStore.VEHICLE else ControlsLayoutStore.ON_FOOT

	private fun placementOf(key: String): ButtonPlacement
	{
		val cacheKey = layoutName() + "." + key
		return placements.getOrPut(cacheKey) { store.get(layoutName(), key) }
	}

	private fun alphaOf(placement: ButtonPlacement): Int = (placement.opacity * 255f).toInt().coerceIn(0, 255)

	// The three dots and the arc move and resize together, around the three dots
	private fun menuPivot(): Pt
	{
		val toggle = spots.first { it.role == Role.MENU }
		return Pt(toggle.cx, toggle.cy)
	}

	// Where a button's centre is drawn now, in picture pixels
	private fun centreOf(spot: Spot): Pt
	{
		val placement = placementOf(spot.key)
		val pivot = if(spot.menu || spot.role == Role.MENU) menuPivot() else Pt(spot.cx, spot.cy)
		return Pt(
			pivot.x + placement.dx + placement.scale * (spot.cx - pivot.x),
			pivot.y + placement.dy + placement.scale * (spot.cy - pivot.y)
		)
	}

	// The gallery picture of a button, or null when the button still has its original picture
	private fun customBitmapOf(key: String): Bitmap?
	{
		val cacheKey = layoutName() + "." + key
		customBitmaps[cacheKey]?.let { return it }
		val path = store.getImagePath(layoutName(), key) ?: return null
		val bitmap = decodeSampled(path)
		if(bitmap == null)
		{
			// The file is gone or is not a picture any more: go back to the original picture
			store.removeImage(layoutName(), key)
			return null
		}
		customBitmaps[cacheKey] = bitmap
		return bitmap
	}

	// Decodes a gallery picture, scaled down so that its longest side is at most CUSTOM_MAX_SIDE pixels
	private fun decodeSampled(path: String): Bitmap?
	{
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		BitmapFactory.decodeFile(path, bounds)
		if(bounds.outWidth <= 0 || bounds.outHeight <= 0)
			return null
		var sample = 1
		while(max(bounds.outWidth, bounds.outHeight) / sample > CUSTOM_MAX_SIDE)
			sample *= 2
		return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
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
			val placement = placementOf(spot.key)
			val centre = centreOf(spot)
			val cx = centre.x / REF_W * width
			val cy = centre.y / REF_H * height
			val hw = spot.hw * DRAW_SCALE
			val hh = spot.hh * DRAW_SCALE
			val dw = hw * placement.scale / REF_H * height
			val dh = hh * placement.scale / REF_H * height
			srcRect.set(
				((spot.cx - hw) * sx).toInt(),
				((spot.cy - hh) * sy).toInt(),
				((spot.cx + hw) * sx).toInt(),
				((spot.cy + hh) * sy).toInt()
			)
			dstRect.set(cx - dw, cy - dh, cx + dw, cy + dh)
			val hidden = isHidden(spot.key)
			// A hidden button is not drawn while playing; in the editor it stays visible but faint, to pick it again
			if(hidden && !editMode)
				continue
			val alpha = if(hidden) HIDDEN_EDIT_ALPHA else alphaOf(placement)
			val custom = customBitmapOf(spot.key)
			if(custom != null)
			{
				// The gallery picture takes the place of the original one, at the same spot and size.
				// Touch areas and what the button sends to the game stay exactly the same.
				customPaint.alpha = alpha
				canvas.drawBitmap(custom, null, dstRect, customPaint)
				continue
			}
			spotPaint.alpha = alpha
			canvas.drawBitmap(bmp, srcRect, dstRect, spotPaint)
		}

		// The arc menu (four arrows) is drawn only while it is open
		if(menuOpen)
		{
			val pivot = menuPivot()
			val placement = placementOf("menu")
			val left = pivot.x + placement.dx + placement.scale * (0f - pivot.x)
			val top = pivot.y + placement.dy + placement.scale * (0f - pivot.y)
			val size = MENU_SIZE * placement.scale
			dstRect.set(
				left / REF_W * width,
				top / REF_H * height,
				(left + size) / REF_W * width,
				(top + size) / REF_H * height
			)
			spotPaint.alpha = alphaOf(placement)
			canvas.drawBitmap(menuPicture, null, dstRect, spotPaint)
			drawGlows(canvas, menuPart = true)
		}

		// The walking figure follows the left stick (drawn on top of the pad). Only on foot.
		if(!inVehicle)
		{
			val wcx = (WALK_CX + stickX * WALK_TRAVEL) / REF_W * width
			val wcy = (WALK_CY + stickY * WALK_TRAVEL) / REF_H * height
			val wdw = walkerBitmap.width / 2f / REF_H * height
			val wdh = walkerBitmap.height / 2f / REF_H * height
			srcRect.set(0, 0, walkerBitmap.width, walkerBitmap.height)
			dstRect.set(wcx - wdw, wcy - wdh, wcx + wdw, wcy + wdh)
			canvas.drawBitmap(walkerBitmap, srcRect, dstRect, null)
		}

		// Light highlight over the pressed button
		for(spot in pressed)
		{
			if(spot.role == Role.MOVE)
				continue
			val centre = centreOf(spot)
			val cx = centre.x / REF_W * width
			val cy = centre.y / REF_H * height
			val r = spot.r / REF_H * height * DRAW_SCALE * placementOf(spot.key).scale
			canvas.drawCircle(cx, cy, r * 0.92f, highlightPaint)
		}
	}

	// Draws the glow behind the pressed buttons: the arc arrows (menuPart) or the others
	private fun drawGlows(canvas: Canvas, menuPart: Boolean)
	{
		for(spot in pressed)
		{
			if(spot.role == Role.MOVE || spot.menu != menuPart)
				continue
			val centre = centreOf(spot)
			val cx = centre.x / REF_W * width
			val cy = centre.y / REF_H * height
			val scale = placementOf(spot.key).scale
			val glowR = max(spot.hw, spot.hh) / REF_H * height * DRAW_SCALE * GLOW_SCALE * scale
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
		if(editMode)
			return onEditTouch(event)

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

	// Editor: a touch selects the button under it and dragging moves it (nothing is sent to the game)
	private fun onEditTouch(event: MotionEvent): Boolean
	{
		when(event.actionMasked)
		{
			MotionEvent.ACTION_DOWN ->
			{
				val spot = hitTest(event.x, event.y)
				selectedKey = if(spot != null && spot.movable) spot.key else null
				editDragging = selectedKey != null
				editLastX = event.x
				editLastY = event.y
				onSelectionChanged?.invoke(selectedKey)
				invalidate()
			}
			MotionEvent.ACTION_MOVE ->
			{
				val key = selectedKey
				if(editDragging && key != null)
				{
					val placement = placementOf(key)
					val moved = placement.copy(
						dx = placement.dx + (event.x - editLastX) / width * REF_W,
						dy = placement.dy + (event.y - editLastY) / height * REF_H
					)
					placements[layoutName() + "." + key] = moved
					editLastX = event.x
					editLastY = event.y
					invalidate()
				}
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
			{
				val key = selectedKey
				if(editDragging && key != null)
					store.set(layoutName(), key, placementOf(key))
				editDragging = false
				invalidate()
			}
		}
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
			?: spots.firstOrNull { isInside(it, x, y) && (editMode || !isHidden(it.key)) }

	private fun isInside(spot: Spot, x: Float, y: Float): Boolean
	{
		val centre = centreOf(spot)
		val cx = centre.x / REF_W * width
		val cy = centre.y / REF_H * height
		val r = spot.r / REF_H * height * HIT_SCALE * placementOf(spot.key).scale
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
					val centre = centreOf(spot)
					val cx = centre.x / REF_W * width
					val cy = centre.y / REF_H * height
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

	// ---- Used by the controls editor ----

	fun setVehicle(vehicle: Boolean)
	{
		inVehicle = vehicle
		menuOpen = editMode || menuOpen
		selectedKey = null
		onSelectionChanged?.invoke(null)
		invalidate()
	}

	fun placementFor(key: String): ButtonPlacement = placementOf(key)

	fun updatePlacement(key: String, placement: ButtonPlacement)
	{
		placements[layoutName() + "." + key] = placement
		store.set(layoutName(), key, placement)
		invalidate()
	}

	fun nudgeSelected(dx: Float, dy: Float)
	{
		val key = selectedKey ?: return
		val placement = placementOf(key)
		updatePlacement(key, placement.copy(dx = placement.dx + dx, dy = placement.dy + dy))
	}

	fun resetSelected()
	{
		val key = selectedKey ?: return
		store.reset(layoutName(), key)
		store.setHidden(layoutName(), key, false)
		placements.remove(layoutName() + "." + key)
		invalidate()
	}

	fun resetEverything()
	{
		store.resetAll()
		placements.clear()
		customBitmaps.clear()
		applyTint(Color.WHITE)
		invalidate()
	}

	// The colour the controls are drawn in
	fun currentTint(): Int = store.getTint()

	fun setTint(color: Int)
	{
		store.setTint(color)
		applyTint(color)
		invalidate()
	}

	// Whether the button is hidden (see the drawing and touch code above)
	fun isHidden(key: String): Boolean = store.isHidden(layoutName(), key)

	fun setHidden(key: String, hidden: Boolean)
	{
		store.setHidden(layoutName(), key, hidden)
		invalidate()
	}

	// Whether the button has its own gallery picture
	fun hasCustomImage(key: String): Boolean = store.getImagePath(layoutName(), key) != null

	// Uses a picture (already copied into the app's storage at path) for this button
	fun setCustomImage(key: String, path: String)
	{
		store.setImagePath(layoutName(), key, path)
		customBitmaps.remove(layoutName() + "." + key)
		invalidate()
	}

	// Puts back the original picture of this button
	fun resetImage(key: String)
	{
		store.removeImage(layoutName(), key)
		customBitmaps.remove(layoutName() + "." + key)
		invalidate()
	}

	// Multiplying by white keeps the original colours; any other colour tints the original pictures
	private fun applyTint(color: Int)
	{
		spotPaint.colorFilter =
			if(color == Color.WHITE) null
			else PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY)
	}

	companion object
	{
		private const val REF_W = 1672f
		private const val REF_H = 941f
		private const val DRAW_SCALE = 1.08f
		private const val HIT_SCALE = 1.1f
		private const val LOOK_START_X = 0.2f
		private const val LOOK_RANGE = 0.12f
		private const val GLOW_SCALE = 1.6f
		// Longest side (pixels) of a gallery picture kept in memory
		private const val CUSTOM_MAX_SIDE = 1024
		// How visible a hidden button is in the editor (0 = invisible, 255 = normal)
		private const val HIDDEN_EDIT_ALPHA = 80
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
