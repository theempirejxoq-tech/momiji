
// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.metallic.chiaki.R

/** Covers the controls while they're edited, so dragging one doesn't press it in the game */
@SuppressLint("ViewConstructor")
class LayoutEditorView(
    context: Context,
    private val controls: Map<String, View>,
    private val placements: MutableMap<String, ControlPlacement>,
    private val applyPlacement: (String, ControlPlacement) -> Unit,
    fixedSticksInitially: Boolean,
    onFixedSticksChanged: (Boolean) -> Unit,
    centeredSticksInitially: Boolean,
    onCenteredSticksChanged: (Boolean) -> Unit,
    onDone: () -> Unit
) : FrameLayout(context)
{
    companion object
    {
        private const val SCALE_MIN = 0.5f
        private const val SCALE_MAX = 2.0f
        private const val SCALE_STEPS = 30
        private const val OPACITY_MIN = 0.1f
        private const val OPACITY_STEPS = 18
        private const val SENSITIVITY_MIN = 0.5f
        private const val SENSITIVITY_MAX = 2.0f
        private const val SENSITIVITY_STEPS = 30
        private const val ROTATION_STEP = 15
        private const val ROTATION_STEPS = 360 / ROTATION_STEP
    }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var selected: String? = null
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    private val selectionButtons = linkedMapOf(
        "cross" to selectorButton("cross", "X"),
        "circle" to selectorButton("circle", "○"),
        "triangle" to selectorButton("triangle", "△"),
        "square" to selectorButton("square", "□"))

    /** Only does something while the sticks are fixed */
    private val centeredSticksCheckBox = CheckBox(context).apply {
        text = context.getString(R.string.layout_editor_centered_sticks)
        setTextColor(Color.WHITE)
        isChecked = centeredSticksInitially
        isEnabled = fixedSticksInitially
        setOnCheckedChangeListener { _, checked ->
            onCenteredSticksChanged(checked)
        }
    }

    private val fixedSticksCheckBox = CheckBox(context).apply {
        text = context.getString(R.string.layout_editor_fixed_sticks)
        setTextColor(Color.WHITE)
        isChecked = fixedSticksInitially
        setOnCheckedChangeListener { _, checked ->
            onFixedSticksChanged(checked)
            centeredSticksCheckBox.isEnabled = checked
        }
    }

    private val sizeBar = slider(SCALE_STEPS, R.string.layout_editor_size) { progress ->
        val key = selected ?: return@slider
        update(key, placement(key).copy(scale = SCALE_MIN + (SCALE_MAX - SCALE_MIN) * progress / SCALE_STEPS))
    }

    /** Applies to the selected control, or to all of them if none is selected */
    private val opacityBar = slider(OPACITY_STEPS, R.string.layout_editor_opacity) { progress ->
        val opacity = OPACITY_MIN + (1f - OPACITY_MIN) * progress / OPACITY_STEPS
        (selected?.let { listOf(it) } ?: controls.keys).forEach {
            update(it, placement(it).copy(opacity = opacity))
        }
    }

    /** Not for the sticks, whose directions follow the screen */
    private val rotationBar = slider(ROTATION_STEPS, R.string.layout_editor_rotation) { progress ->
        val key = selected ?: return@slider
        update(key, placement(key).copy(rotation = (progress * ROTATION_STEP - 180).toFloat()))
    }

    /** Each stick has its own */
    private val sensitivityBar = slider(SENSITIVITY_STEPS, R.string.layout_editor_sensitivity) { progress ->
        val key = selected ?: return@slider
        val sensitivity = SENSITIVITY_MIN + (SENSITIVITY_MAX - SENSITIVITY_MIN) * progress / SENSITIVITY_STEPS
        update(key, placement(key).copy(sensitivity = sensitivity))
        showSensitivity(sensitivity)
    }
    private val sensitivityLabel = TextView(context).apply { setTextColor(Color.WHITE) }
    private var rotationRow: View? = null
    private var sensitivityRow: View? = null

    private fun showSensitivity(value: Float) {
        sensitivityLabel.text = context.getString(R.string.layout_editor_sensitivity_value, Math.round(value * 100))
    }

    private val hideButton = Button(context).apply {
        setOnClickListener {
            val key = selected ?: return@setOnClickListener
            update(key, placement(key).copy(hidden = !placement(key).hidden))
            select(key)
        }
    }

    private fun slider(steps: Int, description: Int, changed: (Int) -> Unit) = SeekBar(context).apply {
        max = steps
        contentDescription = context.getString(description)
        setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if(fromUser)
                    changed(progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
    }

    private fun selectorButton(key: String, label: String) = Button(context).apply {
        text = label
        isAllCaps = false
        setOnClickListener { select(key) }
    }

    private fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun labelledRow(label: Int, bar: SeekBar) = row().apply {
        addView(TextView(context).apply {
            setText(label)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams((90 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(bar, LinearLayout.LayoutParams((180 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    init {
        setWillNotDraw(false)
        isClickable = true

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            setBackgroundColor(Color.argb(220, 30, 30, 30))
            isClickable = true
        }

        panel.addView(row().apply {
            selectionButtons.values.forEach { button ->
                addView(button, LinearLayout.LayoutParams((48 * density).toInt(), (48 * density).toInt()).apply {
                    setMargins((4 * density).toInt(), 0, (4 * density).toInt(), 0)
                })
            }
        })

        // Side by side, so the panel gets no taller
        panel.addView(row().apply {
            addView(fixedSticksCheckBox)
            addView(centeredSticksCheckBox)
        })
        panel.addView(labelledRow(R.string.layout_editor_size, sizeBar))
        panel.addView(labelledRow(R.string.layout_editor_opacity, opacityBar))
        // Rotation and sensitivity share a place, so the panel still fits a phone held sideways
        rotationRow = labelledRow(R.string.layout_editor_rotation, rotationBar).also { panel.addView(it) }
        sensitivityRow = row().apply {
            addView(sensitivityLabel, LinearLayout.LayoutParams((90 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(sensitivityBar, LinearLayout.LayoutParams((180 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        }.also { panel.addView(it) }

        panel.addView(row().apply {
            addView(hideButton)
            addView(Button(context).apply {
                setText(R.string.layout_editor_reset)
                setOnClickListener {
                    controls.keys.forEach { update(it, ControlPlacement()) }
                    select(null)
                }
            })
            addView(Button(context).apply {
                setText(R.string.layout_editor_done)
                setOnClickListener { onDone() }
            })
        })

        addView(panel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        select(null)
    }

    private fun placement(key: String) = placements[key] ?: ControlPlacement()

    private fun update(key: String, placement: ControlPlacement) {
        placements[key] = placement
        applyPlacement(key, placement)
        invalidate()
    }

    private fun select(key: String?) {
        selected = key
        sizeBar.isEnabled = key != null
        val current = key?.let { placement(it) } ?: ControlPlacement()
        sizeBar.progress = Math.round((current.scale - SCALE_MIN) / (SCALE_MAX - SCALE_MIN) * SCALE_STEPS)
        opacityBar.progress = Math.round((current.opacity - OPACITY_MIN) / (1f - OPACITY_MIN) * OPACITY_STEPS)
        rotationBar.progress = (Math.round(current.rotation) + 180) / ROTATION_STEP
        rotationBar.isEnabled = key != null && controls[key] !is AnalogStickView
        val isStick = controls[key] is AnalogStickView
        rotationRow?.visibility = if(isStick) View.GONE else View.VISIBLE
        sensitivityRow?.visibility = if(isStick) View.VISIBLE else View.GONE
        sensitivityBar.progress = Math.round((current.sensitivity - SENSITIVITY_MIN) / (SENSITIVITY_MAX - SENSITIVITY_MIN) * SENSITIVITY_STEPS)
        showSensitivity(current.sensitivity)
        hideButton.isEnabled = key != null
        hideButton.setText(if(current.hidden) R.string.layout_editor_show else R.string.layout_editor_hide)

        selectionButtons.forEach { (buttonKey, button) ->
            val isSelected = buttonKey == key
            button.isSelected = isSelected
            button.setBackgroundTintList(ColorStateList.valueOf(if(isSelected) Color.YELLOW else Color.DKGRAY))
            button.setTextColor(if(isSelected) Color.BLACK else Color.WHITE)
        }
        invalidate()
    }

    /** Where a control is on screen, including how it was moved and resized */
    private fun bounds(view: View) = RectF(
        view.paddingLeft.toFloat(),
        view.paddingTop.toFloat(),
        (view.width - view.paddingRight).toFloat(),
        (view.height - view.paddingBottom).toFloat()
    ).also {
        view.matrix.mapRect(it)
        it.offset(view.left.toFloat(), view.top.toFloat())
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The smallest control wins, as the stick areas are large and lie under others
                val hit = controls.entries
                    .filter { it.value.visibility == View.VISIBLE && bounds(it.value).contains(event.x, event.y) }
                    .minByOrNull { bounds(it.value).let { r -> r.width() * r.height() } }
                select(hit?.key)
                dragging = hit != null
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                val key = selected
                val view = controls[key]
                if(dragging && key != null && view != null && width > 0 && height > 0) {
                    // The center stays on the screen, so a control can't get lost
                    val centerX = bounds(view).centerX()
                    val centerY = bounds(view).centerY()
                    val moveX = (centerX + event.x - lastX).coerceIn(0f, width.toFloat()) - centerX
                    val moveY = (centerY + event.y - lastY).coerceIn(0f, height.toFloat()) - centerY
                    val p = placement(key)
                    update(key, p.copy(dx = p.dx + moveX / width, dy = p.dy + moveY / height))
                    lastX = event.x
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        controls.forEach { (key, view) ->
            if(view.visibility != View.VISIBLE)
                return@forEach
            val rect = bounds(view)
            paint.color = if(key == selected) Color.YELLOW else Color.argb(150, 255, 255, 255)
            paint.strokeWidth = (if(key == selected) 3 else 1) * density
            canvas.drawRect(rect, paint)
            // Sticks only draw under a thumb, so show their size here
            if(view is AnalogStickView)
                canvas.drawCircle(rect.centerX(), rect.centerY(), view.radius, paint)
        }
    }
}
