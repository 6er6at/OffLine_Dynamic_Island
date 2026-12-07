package ab.systema.offlinedynamicisland.devices

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log

@SuppressLint("MissingPermission")
class BluetoothAudioMonitor(
    context: Context
) {

    private val context = context.applicationContext

    private val adapter = this.context
        .getSystemService(BluetoothManager::class.java)
        ?.adapter

    private var profile: BluetoothProfile? = null

    private var running = false
    private var connecting = false

    private val listener =
        object : BluetoothProfile.ServiceListener {

            override fun onServiceConnected(
                type: Int,
                proxy: BluetoothProfile
            ) {

                connecting = false

                if (
                    !running ||
                    !DeviceBatteryProbe.hasPermission(context)
                ) {

                    closeProfile(proxy)
                    return
                }

                profile = proxy

                refresh()
            }

            override fun onServiceDisconnected(
                type: Int
            ) {

                profile = null
                connecting = false

                AudioAccessoryState.setProfileDevices(
                    context,
                    emptyList()
                )
            }
        }

    private val receiver = object : BroadcastReceiver() {

        override fun onReceive(
            context: Context?,
            intent: Intent?
        ) {

            refresh()
        }
    }

    fun start() {

        if (running) return

        val filter = IntentFilter().apply {

            addAction(
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED
            )

            addAction(
                BluetoothAdapter.ACTION_STATE_CHANGED
            )
        }

        if (Build.VERSION.SDK_INT >= 33) {

            context.registerReceiver(
                receiver,
                filter,
                Context.RECEIVER_EXPORTED
            )

        } else {

            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }

        running = true

        refresh()
    }

    fun refresh() {

        if (!running) return

        if (
            !DeviceBatteryProbe.hasPermission(context)
        ) {

            profile?.let(::closeProfile)
            profile = null

            AudioAccessoryState.setProfileDevices(
                context,
                emptyList()
            )

            return
        }

        try {

            if (adapter?.isEnabled != true) {

                AudioAccessoryState.setProfileDevices(
                    context,
                    emptyList()
                )

                return
            }

            val current = profile

            if (current != null) {

                val devices =
                    current.connectedDevices

                Log.d(
                    "DynamicDevices",
                    "A2DP connected devices: " +
                        devices.size
                )

                AudioAccessoryState.setProfileDevices(
                    context,
                    devices
                )

            } else if (!connecting) {

                connecting = true

                val requested = adapter.getProfileProxy(
                    context,
                    listener,
                    BluetoothProfile.A2DP
                )

                if (!requested) {
                    connecting = false
                }
            }

        } catch (e: SecurityException) {

            Log.e(
                "DynamicDevices",
                "Cannot access Bluetooth profile",
                e
            )

            connecting = false

            AudioAccessoryState.setProfileDevices(
                context,
                emptyList()
            )
        }
    }

    private fun closeProfile(
        proxy: BluetoothProfile
    ) {

        try {

            adapter?.closeProfileProxy(
                BluetoothProfile.A2DP,
                proxy
            )

        } catch (_: SecurityException) {
            // Permission was revoked.
        }
    }

    fun stop() {

        if (!running) return

        running = false

        context.unregisterReceiver(receiver)

        profile?.let(::closeProfile)

        profile = null
        connecting = false

        AudioAccessoryState.setProfileDevices(
            context,
            emptyList()
        )
    }
}
