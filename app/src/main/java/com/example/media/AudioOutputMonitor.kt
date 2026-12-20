package com.example.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.audio.OutputDeviceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AudioOutputDevice(
    val label: String = "This phone",
    val deviceKey: String = "speaker",
    val type: OutputDeviceType = OutputDeviceType.SPEAKER,
    val isBluetooth: Boolean = false,
    val isWiredHeadset: Boolean = false
)

/**
 * Observes active audio output devices via [AudioManager.registerAudioDeviceCallback] to:
 * 1. Keep the output-device chip ("This phone" / connected Bluetooth headset name) synced within ~1s.
 * 2. Emit structured connect / disconnect events with stable device keys (address or productName)
 *    for [com.example.audio.AudioFocusStateMachine].
 * 3. Detect active phone/VoIP calls (`MODE_IN_CALL` / `MODE_IN_COMMUNICATION`) and safely respect
 *    the Android 12+ `BLUETOOTH_CONNECT` runtime permission without crashing if denied.
 */
class AudioOutputMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val _outputDevice = MutableStateFlow(resolveCurrentOutputDevice())
    val outputDevice: StateFlow<AudioOutputDevice> = _outputDevice.asStateFlow()

    private var onDeviceConnectedListener: ((AudioOutputDevice, Boolean) -> Unit)? = null
    private var onDeviceDisconnectedListener: ((AudioOutputDevice) -> Unit)? = null
    private var registered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val prev = _outputDevice.value
            val updated = resolveCurrentOutputDevice()
            _outputDevice.value = updated
            val addedExternal = addedDevices.firstOrNull { isBluetoothOutput(it.type) || isWiredOutput(it.type) }
            if (addedExternal != null && updated.type != OutputDeviceType.SPEAKER && updated.deviceKey != prev.deviceKey) {
                onDeviceConnectedListener?.invoke(updated, isCallActive())
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val prev = _outputDevice.value
            val updated = resolveCurrentOutputDevice()
            _outputDevice.value = updated
            if (prev.type != OutputDeviceType.SPEAKER && updated.type == OutputDeviceType.SPEAKER) {
                onDeviceDisconnectedListener?.invoke(prev)
            }
        }
    }

    fun start(
        onDeviceConnected: ((AudioOutputDevice, isCallActive: Boolean) -> Unit)? = null,
        onDeviceDisconnected: ((AudioOutputDevice) -> Unit)? = null
    ) {
        onDeviceConnectedListener = onDeviceConnected
        onDeviceDisconnectedListener = onDeviceDisconnected
        _outputDevice.value = resolveCurrentOutputDevice()
        if (!registered) {
            registered = true
            audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        }
    }

    fun stop() {
        onDeviceConnectedListener = null
        onDeviceDisconnectedListener = null
        if (registered) {
            registered = false
            runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        }
    }

    fun isCallActive(): Boolean {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        return mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
    }

    fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun resolveCurrentOutputDevice(): AudioOutputDevice {
        val outputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrDefault(emptyArray())

        // Prefer active Bluetooth A2DP / BLE headset / SCO device
        val btDevice = outputs.firstOrNull { isBluetoothOutput(it.type) }
        if (btDevice != null) {
            val rawName = if (hasBluetoothConnectPermission()) {
                btDevice.productName?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val label = rawName.takeIf { it.isNotBlank() && !it.equals("Android", ignoreCase = true) }
                ?: "Bluetooth"
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hasBluetoothConnectPermission()) {
                runCatching { btDevice.address?.trim().orEmpty() }.getOrDefault("")
            } else {
                ""
            }
            val key = addr.ifBlank { "bt:${label.lowercase()}" }
            return AudioOutputDevice(
                label = label,
                deviceKey = key,
                type = OutputDeviceType.BLUETOOTH,
                isBluetooth = true
            )
        }

        // Next check wired headphones / USB headset
        val wired = outputs.firstOrNull { isWiredOutput(it.type) }
        if (wired != null) {
            val label = wired.productName?.toString()?.trim().orEmpty()
                .takeIf { it.isNotBlank() && !it.equals("Android", ignoreCase = true) }
                ?: "Headphones"
            return AudioOutputDevice(
                label = label,
                deviceKey = "wired:${wired.id}",
                type = OutputDeviceType.WIRED_OR_USB,
                isWiredHeadset = true
            )
        }

        return AudioOutputDevice(
            label = "This phone",
            deviceKey = "speaker",
            type = OutputDeviceType.SPEAKER
        )
    }

    private fun isBluetoothOutput(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            return true
        }
        return false
    }

    private fun isWiredOutput(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET
        ) {
            return true
        }
        return false
    }
}
