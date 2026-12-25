
// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.metallic.chiaki.R
import kotlin.math.abs

class AnalogStickView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr)
{
    private val baseRadius: Float
    private val baseHandleRadius: Float

    /** The size of the stick itself; the area that takes the thumb is the view */
    var sizeScale = 1f
        set(value)
        {
            field = value
            invalidate()
        }

    /**
     * When enabled, the stick base stays at the center of its view.
     * When disabled, the original touch-following behavior is used.
     */
    var fixedPosition = false
        set(value)
        {
            field = value
            if(value)
                center = null
            invalidate()
        }

    /**
     * Only with fixedPosition: the stick starts in the middle wherever the thumb lands,
     * and moves by how far the thumb has slid from there.
     */
    var startCentered = false

    /** Where the thumb movement is measured from */
    private var origin: Vector? = null

    /** Above 1, full tilt takes less thumb movement; below 1, more */
    var sensitivity = 1f

    val radius get() = baseRadius * sizeScale
    private val handleRadius get() = baseHandleRadius * sizeScale
    private val drawableBase: Drawable?
    private val drawableHandle: Drawable?

    var state = Vector(0f, 0f)
        private set(value)
        {
            field = value
            stateChangedCallback?.let { it(field) }
        }

    var stateChangedCallback: ((Vector) -> Unit)? = null

    private val touchTracker = TouchTracker().also {
        it.positionChangedCallback = this::updateState
    }

    private var center: Vector? = null

    /** Same as state, but scaled to the circle */
    private var handlePosition: Vector = Vector(0f, 0f)

    private val clipBoundsTmp = Rect()

    init
    {
        context.theme.obtainStyledAttributes(attrs, R.styleable.AnalogStickView, 0, 0).apply {
            baseRadius = getDimension(R.styleable.AnalogStickView_radius, 0f)
            baseHandleRadius = getDimension(R.styleable.AnalogStickView_handleRadius, 0f)
            drawableBase = getDrawable(R.styleable.AnalogStickView_drawableBase)
            drawableHandle = getDrawable(R.styleable.AnalogStickView_drawableHandle)
            recycle()
        }
    }

    override fun onDraw(canvas: Canvas)
    {
        super.onDraw(canvas)

        val center = center
        if(center != null)
        {
            val circleRadius = radius + handleRadius
            drawableBase?.setBounds(
                (center.x - circleRadius).toInt(),
                (center.y - circleRadius).toInt(),
                (center.x + circleRadius).toInt(),
                (center.y + circleRadius).toInt()
            )
            drawableBase?.draw(canvas)

            val handleX = center.x + handlePosition.x * radius
            val handleY = center.y + handlePosition.y * radius
            drawableHandle?.setBounds(
                (handleX - handleRadius).toInt(),
                (handleY - handleRadius).toInt(),
                (handleX + handleRadius).toInt(),
                (handleY + handleRadius).toInt()
            )
            drawableHandle?.draw(canvas)
        }
    }

    private fun updateState(position: Vector?)
    {
        if(radius <= 0f)
            return

        if(position == null)
        {
            center = null
            origin = null
            state = Vector(0f, 0f)
            handlePosition = Vector(0f, 0f)
            invalidate()
            return
        }

        val center: Vector = this.center ?: if(fixedPosition)
            Vector(width * 0.5f, height * 0.5f)
        else
            position

        this.center = center

        val origin = this.origin ?: if(fixedPosition && startCentered) position else center
        this.origin = origin

        val dir = position - origin
        val length = dir.length
        if(length > 0)
        {
            val strength = (length * sensitivity / radius).coerceAtMost(1.0f)
            val dirNormalized = dir / length
            handlePosition = dirNormalized * strength
            val dirBoxNormalized =
                if(abs(dirNormalized.x) > abs(dirNormalized.y))
                    dirNormalized / abs(dirNormalized.x)
                else
                    dirNormalized / abs(dirNormalized.y)
            state = dirBoxNormalized * strength
        }
        else
        {
            handlePosition = Vector(0f, 0f)
            state = Vector(0f, 0f)
        }

        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean
    {
        // Deliver moves as they come in, instead of holding them for the next screen refresh
        if(event.actionMasked == MotionEvent.ACTION_DOWN)
            requestUnbufferedDispatch(event)

        touchTracker.touchEvent(event)
        return true
    }
}
