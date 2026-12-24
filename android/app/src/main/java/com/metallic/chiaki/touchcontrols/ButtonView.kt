// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import com.metallic.chiaki.R

class ButtonView @JvmOverloads constructor(
	context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr)
{
	private val haptics = ButtonHaptics(context)

	var buttonPressed = false
		private set(value)
		{
			val diff = field != value
			field = value
			if(diff)
			{
				if(value)
					haptics.trigger()
				invalidate()
				buttonPressedCallback?.let { it(field) }
			}
		}

	var buttonPressedCallback: ((Boolean) -> Unit)? = null

	private val drawableIdle: Drawable?
	private val drawablePressed: Drawable?

	init
	{
		context.theme.obtainStyledAttributes(attrs, R.styleable.ButtonView, 0, 0).apply {
			drawableIdle = getDrawable(R.styleable.ButtonView_drawableIdle)
			drawablePressed = getDrawable(R.styleable.ButtonView_drawablePressed)
			recycle()
		}

		isClickable = true
	}

	override fun onDraw(canvas: Canvas)
	{
		super.onDraw(canvas)
		val drawable = if(buttonPressed) drawablePressed else drawableIdle
		drawable?.setBounds(paddingLeft, paddingTop, width - paddingRight, height - paddingBottom)
		drawable?.draw(canvas)
	}

	/**
	 * If this button overlaps with others in the same layout,
	 * let the one whose center is closest to the touch handle it.
	 */
	private fun bestFittingTouchView(x: Float, y: Float): View
	{
		// Compare in the parent's coordinates, which account for buttons having been moved or resized
		val point = floatArrayOf(x, y)
		matrix.mapPoints(point)
		val touch = Vector(point[0] + left, point[1] + top)
		return (parent as? ViewGroup)?.children?.filter {
			it is ButtonView && it.visibility == View.VISIBLE && it.containsInParent(touch)
		}?.minByOrNull {
			val center = floatArrayOf(it.width * 0.5f, it.height * 0.5f)
			it.matrix.mapPoints(center)
			(touch - Vector(center[0] + it.left, center[1] + it.top)).lengthSq
		} ?: this
	}

	private fun View.containsInParent(position: Vector): Boolean
	{
		val inverse = Matrix()
		if(!matrix.invert(inverse))
			return false
		val point = floatArrayOf(position.x - left, position.y - top)
		inverse.mapPoints(point)
		return point[0] >= 0 && point[0] < width && point[1] >= 0 && point[1] < height
	}

	/**
	 * The fingers pressing this button. Android also hands a button the fingers that land where it
	 * overlaps a closer sibling, which it turns away, so only the ones it took count.
	 */
	private val pressingPointerIds = mutableSetOf<Int>()

	override fun onTouchEvent(event: MotionEvent): Boolean
	{
		// Deliver moves as they come in, instead of holding them for the next screen refresh
		if(event.actionMasked == MotionEvent.ACTION_DOWN)
			requestUnbufferedDispatch(event)
		when(event.actionMasked)
		{
			MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
				if(bestFittingTouchView(event.getX(event.actionIndex), event.getY(event.actionIndex)) != this)
					return false
				pressingPointerIds.add(event.getPointerId(event.actionIndex))
				buttonPressed = true
			}
			// The button stays pressed while another finger still holds it
			MotionEvent.ACTION_POINTER_UP -> {
				pressingPointerIds.remove(event.getPointerId(event.actionIndex))
				if(pressingPointerIds.isEmpty())
					buttonPressed = false
			}
			// The last finger, or the system took the touch away (a gesture, a screenshot)
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
				pressingPointerIds.clear()
				buttonPressed = false
			}
		}
		return true
	}
}