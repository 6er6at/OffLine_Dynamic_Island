package ab.systema.offlinedynamicisland.devices

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.util.Log
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AudioAccessory(
    val address: String,
    val name: String,
    val battery: Int? = null,
    val approximate: Boolean = false
)

object AudioAccessoryState {

    private val _devices =
        MutableStateFlow<List<AudioAccessory>>(emptyList())

    val devices = _devices.asStateFlow()

    private val readMutex = Mutex()

    fun setApproximateBattery(
        address: String,
        level: Int
    ): Boolean {

        if (level !in 0..100) return false

        if (_devices.value.none {
                it.address.equals(address, ignoreCase = true)
            }
        ) return false

        _devices.value = _devices.value.map {

            if (it.address.equals(address, ignoreCase = true)) {

                it.copy(
                    battery = level,
                    approximate = true
                )

            } else {
                it
            }
        }

        return true
    }

    private var profileAccessories =
        emptyList<AudioAccessory>()

    private val _permission =
        MutableStateFlow(false)

    val permission = _permission.asStateFlow()

    @SuppressLint("MissingPermission")
    fun setProfileDevices(
        context: Context,
        devices: List<BluetoothDevice>
    ) {

        profileAccessories = try {

            devices.map { device ->

                AudioAccessory(
                    address = device.address.uppercase(),
                    name = device.name
                        ?: "Bluetooth"
                )
            }

        } catch (_: SecurityException) {

            emptyList()
        }

        refresh(context)
    }

    fun refresh(context: Context) {

        val granted =
            DeviceBatteryProbe.hasPermission(context)

        _permission.value = granted

        if (!granted) {

            profileAccessories = emptyList()
            _devices.value = emptyList()

            return
        }

        val manager = context.getSystemService(
            AudioManager::class.java
        )

        val previous = _devices.value

        val audio = try {

            manager?.getDevices(
                AudioManager.GET_DEVICES_OUTPUTS
            ).orEmpty().filter {

                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER

            }.filter {

                // Prefer the actual Bluetooth profile
                // for classic Bluetooth audio.

                profileAccessories.isEmpty() ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER

            }.map { device ->

                AudioAccessory(
                    address = device.address.uppercase(),

                    name = device.productName
                        .toString()
                        .ifBlank { "Bluetooth" }
                )
            }

        } catch (_: SecurityException) {

            emptyList()
        }

        val combined =
            (profileAccessories + audio)
                .distinctBy {

                    it.address.ifBlank { it.name }

                }.map { device ->

                    val cached = previous.firstOrNull {
                        device.address.isNotBlank() &&
                            it.address == device.address
                    }

                    device.copy(
                        battery = cached?.battery,
                        approximate = cached?.approximate ?: false
                    )
                }

        _devices.value = combined

        Log.d(
            "DynamicDevices",
            "Profile devices=" +
                profileAccessories.size +
                ", audio outputs=" + audio.size +
                ", published=" + combined.size
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun read(
        context: Context,
        device: BluetoothDevice
    ): String = readMutex.withLock {

        val result = DeviceBatteryProbe.readBattery(
            context,
            device
        )

        val battery = result
            .removeSuffix("%")
            .toIntOrNull()
            ?.takeIf { it in 0..100 }

        val address = device.address.uppercase()

        _devices.value = _devices.value.map {

            if (it.address == address) {
                if (battery == null && it.approximate) {
                    it
                } else {
                    it.copy(
                        battery = battery,
                        approximate = false
                    )
                }
            } else {
                it
            }
        }

        result
    }
}
