
// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.metallic.chiaki.databinding.FragmentControlsBinding
import com.metallic.chiaki.lib.ControllerState
import io.reactivex.Observable
import io.reactivex.rxkotlin.Observables.combineLatest
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject

abstract class TouchControlsFragment : Fragment()
{
    protected var ownControllerState = ControllerState()
        set(value)
        {
            val diff = field != value
            field = value
            if(diff)
                ownControllerStateSubject.onNext(ownControllerState)
        }

    protected val ownControllerStateSubject: Subject<ControllerState>
        = BehaviorSubject.create<ControllerState>().also { it.onNext(ownControllerState) }

    protected val controllerStateProxy: Subject<Observable<ControllerState>>
        = BehaviorSubject.create<Observable<ControllerState>>().also { it.onNext(ownControllerStateSubject) }

    val controllerState: Observable<ControllerState> get() =
        controllerStateProxy.flatMap { it }

    var onScreenControlsEnabled: LiveData<Boolean>? = null

    /** A double tap beside the controls */
    var onBackgroundDoubleTap: (() -> Unit)? = null

    abstract fun startLayoutEditing()
    abstract fun stopLayoutEditing()
}

class DefaultTouchControlsFragment : TouchControlsFragment()
{
    private var _binding: FragmentControlsBinding? = null
    private val binding get() = _binding!!

    private lateinit var layoutStore: ControlLayoutStore
    private val placements = mutableMapOf<String, ControlPlacement>()
    private var editor: LayoutEditorView? = null

    private var fixedSticks = false
    private var centeredSticks = false

    /** The keys are saved with the layout, so they must not change */
    private val movableControls get() = mapOf(
        "dpad" to binding.dpadView,
        "cross" to binding.crossButtonView,
        "circle" to binding.moonButtonView,
        "triangle" to binding.pyramidButtonView,
        "square" to binding.boxButtonView,
        "left_stick" to binding.leftAnalogStickView,
        "right_stick" to binding.rightAnalogStickView,
        "touchpad" to binding.touchpadView,
        "l1" to binding.l1ButtonView,
        "l2" to binding.l2ButtonView,
        "l3" to binding.l3ButtonView,
        "r1" to binding.r1ButtonView,
        "r2" to binding.r2ButtonView,
        "r3" to binding.r3ButtonView,
        "share" to binding.shareButtonView,
        "options" to binding.optionsButtonView,
        "ps" to binding.psButtonView)

    private fun applyFixedSticks(enabled: Boolean)
    {
        fixedSticks = enabled
        binding.leftAnalogStickView.fixedPosition = enabled
        binding.rightAnalogStickView.fixedPosition = enabled
    }

    private fun applyCenteredSticks(enabled: Boolean)
    {
        centeredSticks = enabled
        binding.leftAnalogStickView.startCentered = enabled
        binding.rightAnalogStickView.startCentered = enabled
    }

    private fun applyPlacement(key: String, placement: ControlPlacement)
    {
        val view = movableControls[key] ?: return
        val root = binding.root
        view.translationX = placement.dx * root.width
        view.translationY = placement.dy * root.height

        if(view is AnalogStickView)
        {
            view.sizeScale = placement.scale
            view.sensitivity = placement.sensitivity
        }
        else
        {
            view.pivotX = view.paddingLeft + (view.width - view.paddingLeft - view.paddingRight) * 0.5f
            view.pivotY = view.paddingTop + (view.height - view.paddingTop - view.paddingBottom) * 0.5f
            view.scaleX = placement.scale
            view.scaleY = placement.scale
            view.rotation = placement.rotation
        }

        val editing = editor != null
        view.alpha = if(placement.hidden) 0.25f else placement.opacity
        view.visibility = if(placement.hidden && !editing) View.INVISIBLE else View.VISIBLE
    }

    private fun applyLayout() = placements.forEach { (key, placement) ->
        applyPlacement(key, placement)
    }

    override fun startLayoutEditing()
    {
        if(editor != null || _binding == null)
            return

        val view = LayoutEditorView(
            requireContext(),
            movableControls,
            placements,
            this::applyPlacement,
            fixedSticks,
            { enabled ->
                applyFixedSticks(enabled)
                layoutStore.saveFixedSticks(enabled)
            },
            centeredSticks,
            { enabled ->
                applyCenteredSticks(enabled)
                layoutStore.saveCenteredSticks(enabled)
            },
            this::stopLayoutEditing
        )

        editor = view
        binding.root.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        applyLayout()
    }

    override fun stopLayoutEditing()
    {
        val view = editor ?: return
        editor = null
        binding.root.removeView(view)
        applyLayout()
        layoutStore.save(placements)
    }

    override fun onDestroyView()
    {
        editor = null
        super.onDestroyView()
        _binding = null
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View =
        FragmentControlsBinding.inflate(inflater, container, false).let {
            _binding = it
            controllerStateProxy.onNext(
                combineLatest(
                    ownControllerStateSubject,
                    binding.touchpadView.controllerState
                ) { a, b -> a or b }
            )
            it.root
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?)
    {
        super.onViewCreated(view, savedInstanceState)

        layoutStore = ControlLayoutStore(view.context)
        movableControls.keys.forEach { placements[it] = layoutStore.load(it) }

        // Restore the fixed-stick preference for both sticks.
        applyFixedSticks(layoutStore.loadFixedSticks())
        applyCenteredSticks(layoutStore.loadCenteredSticks())

        binding.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyLayout()
        }

        binding.controlsBackgroundView.onDoubleTap = {
            onBackgroundDoubleTap?.invoke()
        }

        binding.dpadView.stateChangeCallback = this::dpadStateChanged
        binding.crossButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_CROSS)
        binding.moonButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_MOON)
        binding.pyramidButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_PYRAMID)
        binding.boxButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_BOX)
        binding.l1ButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_L1)
        binding.r1ButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_R1)
        binding.l3ButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_L3)
        binding.r3ButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_R3)
        binding.optionsButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_OPTIONS)
        binding.shareButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_SHARE)
        binding.psButtonView.buttonPressedCallback = buttonStateChanged(ControllerState.BUTTON_PS)

        binding.l2ButtonView.buttonPressedCallback = {
            ownControllerState = ownControllerState.copy().apply {
                l2State = if(it) 255U else 0U
            }
        }

        binding.r2ButtonView.buttonPressedCallback = {
            ownControllerState = ownControllerState.copy().apply {
                r2State = if(it) 255U else 0U
            }
        }

        val quantizeStick = { f: Float ->
            (Short.MAX_VALUE * f).toInt().toShort()
        }

        binding.leftAnalogStickView.stateChangedCallback = {
            ownControllerState = ownControllerState.copy().apply {
                leftX = quantizeStick(it.x)
                leftY = quantizeStick(it.y)
            }
        }

        binding.rightAnalogStickView.stateChangedCallback = {
            ownControllerState = ownControllerState.copy().apply {
                rightX = quantizeStick(it.x)
                rightY = quantizeStick(it.y)
            }
        }

        onScreenControlsEnabled?.observe(viewLifecycleOwner, Observer {
            val inPictureInPicture = activity?.isInPictureInPictureMode == true
            view.visibility = if(it && !inPictureInPicture) View.VISIBLE else View.GONE
        })
    }

    private fun dpadStateChanged(direction: DPadView.Direction?)
    {
        ownControllerState = ownControllerState.copy().apply {
            buttons = (
                (buttons
                    and ControllerState.BUTTON_DPAD_LEFT.inv()
                    and ControllerState.BUTTON_DPAD_RIGHT.inv()
                    and ControllerState.BUTTON_DPAD_UP.inv()
                    and ControllerState.BUTTON_DPAD_DOWN.inv())
                or when(direction)
                {
                    DPadView.Direction.UP -> ControllerState.BUTTON_DPAD_UP
                    DPadView.Direction.DOWN -> ControllerState.BUTTON_DPAD_DOWN
                    DPadView.Direction.LEFT -> ControllerState.BUTTON_DPAD_LEFT
                    DPadView.Direction.RIGHT -> ControllerState.BUTTON_DPAD_RIGHT
                    DPadView.Direction.LEFT_UP -> ControllerState.BUTTON_DPAD_LEFT or ControllerState.BUTTON_DPAD_UP
                    DPadView.Direction.LEFT_DOWN -> ControllerState.BUTTON_DPAD_LEFT or ControllerState.BUTTON_DPAD_DOWN
                    DPadView.Direction.RIGHT_UP -> ControllerState.BUTTON_DPAD_RIGHT or ControllerState.BUTTON_DPAD_UP
                    DPadView.Direction.RIGHT_DOWN -> ControllerState.BUTTON_DPAD_RIGHT or ControllerState.BUTTON_DPAD_DOWN
                    null -> 0U
                }
            )
        }
    }

    private fun buttonStateChanged(buttonMask: UInt) = { pressed: Boolean ->
        ownControllerState = ownControllerState.copy().apply {
            buttons =
                if(pressed)
                    buttons or buttonMask
                else
                    buttons and buttonMask.inv()
        }
    }
}
