package ab.systema.offlinedynamicisland.devices

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

object DeviceBatteryProbe {

    private val BATTERY_SERVICE = UUID.fromString(
        "0000180f-0000-1000-8000-00805f9b34fb"
    )

    private val BATTERY_LEVEL = UUID.fromString(
        "00002a19-0000-1000-8000-00805f9b34fb"
    )

    fun connectedAudioDevices(
        context: Context
    ): List<String> {

        val manager = context.getSystemService(
            AudioManager::class.java
        ) ?: return emptyList()

        return try {

            val devices = manager.getDevices(
                AudioManager.GET_DEVICES_OUTPUTS
            ).filter {

                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            }

            Log.d(
                "DynamicDevices",
                "Connected audio outputs: " + devices.size
            )

            devices.map {
                it.productName.toString()
            }.distinct()

        } catch (e: SecurityException) {

            Log.e(
                "DynamicDevices",
                "Cannot read audio devices",
                e
            )

            emptyList()
        }
    }

    fun hasPermission(context: Context): Boolean {

        return Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun pairedDevices(
        context: Context
    ): List<BluetoothDevice> {

        if (!hasPermission(context)) {
            return emptyList()
        }

        val manager = context.getSystemService(
            BluetoothManager::class.java
        )

        return try {

            val adapter = manager?.adapter

            if (adapter?.isEnabled == true) {

                val devices = adapter.bondedDevices

                Log.d(
                    "DynamicDevices",
                    "Bonded devices: " + devices.size
                )

                devices.sortedBy {
                    it.name.orEmpty()
                }

            } else {

                emptyList()
            }

        } catch (e: SecurityException) {

            Log.e(
                "DynamicDevices",
                "Cannot read bonded devices",
                e
            )

            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    suspend fun readBattery(
        context: Context,
        device: BluetoothDevice
    ): String {

        if (!hasPermission(context)) {
            return "Нет разрешения Bluetooth"
        }

        val answer = CompletableDeferred<String>()

        val callback = object : BluetoothGattCallback() {

            override fun onConnectionStateChange(
                gatt: BluetoothGatt,
                status: Int,
                newState: Int
            ) {

                if (status != BluetoothGatt.GATT_SUCCESS) {

                    answer.complete(
                        "Ошибка подключения: $status"
                    )

                    return
                }

                when (newState) {

                    BluetoothProfile.STATE_CONNECTED -> {

                        try {

                            if (!gatt.discoverServices()) {

                                answer.complete(
                                    "Не удалось прочитать сервисы"
                                )
                            }

                        } catch (_: SecurityException) {

                            answer.complete(
                                "Нет разрешения Bluetooth"
                            )
                        }
                    }

                    BluetoothProfile.STATE_DISCONNECTED -> {

                        answer.complete(
                            "Устройство отключилось"
                        )
                    }
                }
            }

            override fun onServicesDiscovered(
                gatt: BluetoothGatt,
                status: Int
            ) {

                if (status != BluetoothGatt.GATT_SUCCESS) {

                    answer.complete(
                        "Ошибка чтения сервисов: $status"
                    )

                    return
                }

                val characteristics = gatt.services
                    .filter {
                        it.uuid == BATTERY_SERVICE
                    }
                    .mapNotNull {
                        it.getCharacteristic(BATTERY_LEVEL)
                    }

                if (characteristics.isEmpty()) {

                    answer.complete(
                        "Стандартный Battery Service недоступен"
                    )

                    return
                }

                if (characteristics.size > 1) {

                    answer.complete(
                        "Найдено несколько батарей"
                    )

                    return
                }

                try {

                    if (!gatt.readCharacteristic(
                            characteristics.first()
                        )
                    ) {

                        answer.complete(
                            "Не удалось запросить заряд"
                        )
                    }

                } catch (_: SecurityException) {

                    answer.complete(
                        "Нет разрешения Bluetooth"
                    )
                }
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) {

                processBattery(
                    characteristic,
                    value,
                    status
                )
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {

                processBattery(
                    characteristic,
                    characteristic.value ?: byteArrayOf(),
                    status
                )
            }

            private fun processBattery(
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) {

                if (characteristic.uuid != BATTERY_LEVEL) {
                    return
                }

                if (status != BluetoothGatt.GATT_SUCCESS) {

                    answer.complete(
                        "Ошибка чтения батареи: $status"
                    )

                    return
                }

                val level = value.firstOrNull()
                    ?.toInt()
                    ?.and(0xFF)

                if (level != null && level in 0..100) {

                    answer.complete("$level%")

                } else {

                    answer.complete(
                        "Некорректные данные батареи"
                    )
                }
            }
        }

        val gatt = try {

            device.connectGatt(
                context.applicationContext,
                false,
                callback,
                BluetoothDevice.TRANSPORT_LE
            )

        } catch (_: SecurityException) {

            return "Нет разрешения Bluetooth"

        } catch (_: IllegalArgumentException) {

            return "Устройство недоступно"
        } ?: return "Не удалось подключиться"

        return try {

            withTimeoutOrNull(10000L) {

                answer.await()

            } ?: "Устройство не ответило"

        } finally {

            try {
                gatt.close()
            } catch (_: SecurityException) {
                // Permission was revoked.
            }
        }
    }
}
