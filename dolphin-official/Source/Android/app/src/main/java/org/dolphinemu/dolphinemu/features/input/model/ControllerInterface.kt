// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.input.model

import android.content.Context
import android.hardware.input.InputManager
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.annotation.Keep
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import org.dolphinemu.dolphinemu.DolphinApplication
import java.util.concurrent.atomic.AtomicBoolean

/**
 * This class interfaces with the native ControllerInterface,
 * which is where the emulator core gets inputs from.
 */
object ControllerInterface {
    private var inputDeviceListener: InputDeviceListener? = null
    private var handlerThread: HandlerThread? = null

    private val inputStateUpdatePending = AtomicBoolean(false)
    private val inputStateVersion = MutableLiveData(0)
    private val devicesVersion = MutableLiveData(0)

    val inputStateChanged: LiveData<Int>
        get() = inputStateVersion

    val devicesChanged: LiveData<Int>
        get() = devicesVersion

    /**
     * Activities which want to pass on inputs to native code
     * should call this in their own dispatchKeyEvent method.
     *
     * @return true if the emulator core seems to be interested in this event.
     * false if the event should be passed on to the default dispatchKeyEvent.
     */
    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val result = dispatchKeyEventNative(event.withLabelTrueFaceButtons())
        onInputStateChanged()
        return result
    }

    /**
     * Stage 9.9 (mainline v27): on Xue's AYN Thor the built-in pad's face
     * buttons arrive label-swapped at the app: physical A sends
     * KEYCODE_BUTTON_B and physical B sends KEYCODE_BUTTON_A (proven by
     * the v24/v25 two-version panel experiment, stage9-8-hotfix.log
     * Part 2). Every name-based binding in the native input stack - the
     * bundled GCPad / Wiimote defaults (Buttons/A = `Button A`, etc.)
     * and any stored hotkey expressions such as the "Emulation Menu"
     * hotkey - therefore acted on the wrong physical button: physical A
     * fed the game's B and fired the in-game menu on every press
     * (Xue's v26 Thor test), making A unusable in-game.
     *
     * Swap the two keycodes on the copy handed to native code so the
     * whole name-based stack sees each face button under its printed
     * label. The event object the caller keeps is NOT modified, so
     * anything the native side doesn't consume still falls through with
     * its original keycode, and activities that never call this method
     * (the library / bottom panel in MainActivity) are untouched - the
     * v26 panel behavior (physical A selects there) is unchanged.
     * Same fix as FG-2 fix 4 (logs/fg2-fix4.log), ported to mainline.
     */
    private fun KeyEvent.withLabelTrueFaceButtons(): KeyEvent {
        val swappedCode = when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            else -> return this
        }
        return KeyEvent(
            downTime, eventTime, action, swappedCode, repeatCount, metaState,
            deviceId, scanCode, flags, source
        )
    }

    private external fun dispatchKeyEventNative(event: KeyEvent): Boolean

    /**
     * Activities which want to pass on inputs to native code
     * should call this in their own dispatchGenericMotionEvent method.
     *
     * @return true if the emulator core seems to be interested in this event.
     * false if the event should be passed on to the default dispatchGenericMotionEvent.
     */
    fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val result = dispatchGenericMotionEventNative(event)
        onInputStateChanged()
        return result
    }

    private external fun dispatchGenericMotionEventNative(event: MotionEvent): Boolean

    /**
     * [DolphinSensorEventListener] calls this for each axis of a received SensorEvent.
     *
     * @return true if the emulator core seems to be interested in this event.
     * false if the sensor can be suspended to save battery.
     */
    fun dispatchSensorEvent(deviceQualifier: String, axisName: String, value: Float): Boolean {
        val result = dispatchSensorEventNative(deviceQualifier, axisName, value)
        onInputStateChanged()
        return result
    }

    private external fun dispatchSensorEventNative(
        deviceQualifier: String, axisName: String, value: Float
    ): Boolean

    /**
     * Called when a sensor is suspended or unsuspended.
     *
     * @param deviceQualifier A string used by native code for uniquely identifying devices.
     * @param axisNames       The name of all axes for the sensor.
     * @param suspended       Whether the sensor is now suspended.
     */
    external fun notifySensorSuspendedState(
        deviceQualifier: String, axisNames: Array<String>, suspended: Boolean
    )

    external fun getAllDeviceStrings(): Array<String>

    external fun getDevice(deviceString: String): CoreDevice?

    private fun onInputStateChanged() {
        // When a single SensorEvent is dispatched, this method is likely to get called many times.
        // For the sake of performance, let's batch input state updates so that observers only have
        // to process one update.
        if (!inputStateUpdatePending.getAndSet(true)) {
            Handler(Looper.getMainLooper()).post {
                if (inputStateUpdatePending.getAndSet(false)) {
                    inputStateVersion.value = inputStateVersion.value?.plus(1)
                }
            }
        }
    }

    @Keep
    @JvmStatic
    private fun onDevicesChanged() {
        Handler(Looper.getMainLooper()).post {
            devicesVersion.value = devicesVersion.value?.plus(1)
        }
    }

    @Keep
    @JvmStatic
    private fun registerInputDeviceListener() {
        if (inputDeviceListener == null) {
            handlerThread = HandlerThread("Hotplug thread").apply { start() }
            val thread = requireNotNull(handlerThread) { "HandlerThread is not available" }

            val im = DolphinApplication.getAppContext()
                .getSystemService(Context.INPUT_SERVICE) as InputManager
            val looper = requireNotNull(thread.looper) {
                "HandlerThread looper is not available"
            }

            inputDeviceListener = InputDeviceListener()
            im.registerInputDeviceListener(inputDeviceListener, Handler(looper))
        }
    }

    @Keep
    @JvmStatic
    private fun unregisterInputDeviceListener() {
        if (inputDeviceListener != null) {
            val im = DolphinApplication.getAppContext()
                .getSystemService(Context.INPUT_SERVICE) as InputManager

            im.unregisterInputDeviceListener(inputDeviceListener)
            inputDeviceListener = null
            handlerThread?.quitSafely()
            handlerThread = null
        }
    }

    @Keep
    @JvmStatic
    private fun getVibratorManager(device: InputDevice): DolphinVibratorManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            DolphinVibratorManagerPassthrough(device.vibratorManager)
        } else {
            @Suppress("DEPRECATION")
            DolphinVibratorManagerCompat(device.vibrator)
        }
    }

    @Keep
    @JvmStatic
    private fun getSystemVibratorManager(): DolphinVibratorManager {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = DolphinApplication.getAppContext()
                .getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager?
            if (vibratorManager != null) {
                return DolphinVibratorManagerPassthrough(vibratorManager)
            }
        }
        @Suppress("DEPRECATION")
        val vibrator = DolphinApplication.getAppContext()
            .getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        return DolphinVibratorManagerCompat(vibrator)
    }

    @Keep
    @JvmStatic
    private fun vibrate(vibrator: Vibrator) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(
                VibrationEffect.createOneShot(10000, VibrationEffect.DEFAULT_AMPLITUDE),
                VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_MEDIA).build()
            )
        } else {
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    VibrationEffect.createOneShot(10000, VibrationEffect.DEFAULT_AMPLITUDE),
                    attributes
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(10000, attributes)
            }
        }
    }

    @Keep
    @JvmStatic
    private fun cancelVibration(vibrator: Vibrator) {
        vibrator.cancel()
    }

    private class InputDeviceListener : InputManager.InputDeviceListener {
        override external fun onInputDeviceAdded(deviceId: Int)

        override external fun onInputDeviceRemoved(deviceId: Int)

        override external fun onInputDeviceChanged(deviceId: Int)
    }
}
