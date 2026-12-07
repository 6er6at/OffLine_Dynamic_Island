package ab.systema.offlinedynamicisland.devices

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

data class AirPodsBatterySample(
    val address: String,
    val first: Int?,
    val second: Int?,
    val case: Int?
) {
    val battery: Int?
        get() = listOfNotNull(first, second)
            .minOrNull()
}

data class AirPodsScanResult(
    val samples: List<AirPodsBatterySample>,
    val error: String? = null
)

object AirPodsBatteryScanner {

    private const val APPLE_ID = 0x004C

    private val supportedModels = setOf(
        0x0220, // AirPods 1
        0x0F20, // AirPods 2
        0x1320, // AirPods 3
        0x0E20, // AirPods Pro
        0x1420, // AirPods Pro 2
        0x2420  // AirPods Pro 2 USB-C
    )

    fun hasPermission(context: Context): Boolean {

        return Build.VERSION.SDK_INT >= 31 &&
            context.checkSelfPermission(
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun decodeLevel(value: Int): Int? {

        return when (value) {
            in 0..9 -> value * 10 + 5
            10 -> 100
            else -> null
        }
    }

    private fun extractMessages(
        data: ByteArray
    ): List<ByteArray> {

        val messages = mutableListOf<ByteArray>()

        var offset = 0

        while (offset + 2 <= data.size) {

            val length =
                data[offset + 1].toInt() and 0xFF

            val end = offset + 2 + length

            if (end > data.size) break

            messages.add(
                data.copyOfRange(offset, end)
            )

            offset = end
        }

        return messages
    }

    private fun parse(
        address: String,
        data: ByteArray
    ): AirPodsBatterySample? {

        fun byte(index: Int): Int {
            return data[index].toInt() and 0xFF
        }

        if (data.size < 11) return null

        if (byte(0) != 0x07 ||
            byte(2) != 0x01
        ) return null

        val payloadLength = byte(1)

        if (payloadLength + 2 != data.size) {
            return null
        }

        // Supported Proximity Pairing variants.
        if (payloadLength != 0x19 &&
            payloadLength != 0x13
        ) return null

        val model =
            (byte(3) shl 8) or byte(4)

        if (model !in supportedModels) return null

        val first =
            decodeLevel(byte(6) and 0x0F)

        val second =
            decodeLevel(byte(6) shr 4)

        val case =
            decodeLevel(byte(7) and 0x0F)

        if (first == null && second == null) {
            return null
        }

        Log.d(
            "AirPodsBLE",
            "Decoded battery: " +
                "model=" + model.toString(16) +
                ", length=" + data.size +
                ", first=" + first +
                ", second=" + second +
                ", case=" + case
        )

        return AirPodsBatterySample(
            address = address,
            first = first,
            second = second,
            case = case
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun scan(
        context: Context
    ): AirPodsScanResult {

        if (!hasPermission(context) ||
            !DeviceBatteryProbe.hasPermission(context)
        ) {
            return AirPodsScanResult(
                emptyList(),
                "Нет разрешения Bluetooth"
            )
        }

        val scanner = try {

            context.getSystemService(
                BluetoothManager::class.java
            )?.adapter?.bluetoothLeScanner

        } catch (_: SecurityException) {
            null
        } ?: return AirPodsScanResult(
            emptyList(),
            "BLE-сканер недоступен"
        )

        val samples =
            mutableMapOf<String, AirPodsBatterySample>()

        val failure = CompletableDeferred<Int>()

        val totalPackets = AtomicInteger()
        val applePackets = AtomicInteger()
        val validPackets = AtomicInteger()

        val proximityPackets = AtomicInteger()

        val seenHeaders = mutableSetOf<String>()

        val callback = object : ScanCallback() {

            override fun onScanResult(
                callbackType: Int,
                result: ScanResult
            ) {

                totalPackets.incrementAndGet()

                val data = result.scanRecord
                    ?.getManufacturerSpecificData(
                        APPLE_ID
                    ) ?: return

                applePackets.incrementAndGet()

                val header = data.take(5)
                    .joinToString(" ") {
                        "%02X".format(it.toInt() and 0xFF)
                    }

                val signature =
                    "length=" + data.size + ", header=" + header

                synchronized(seenHeaders) {
                    if (seenHeaders.add(signature)) {
                        Log.d("AirPodsBLE", signature)
                    }
                }

                val address = result.device.address

                val messages = extractMessages(data)

                for (message in messages) {

                    val type =
                        message[0].toInt() and 0xFF

                    if (type != 0x07) continue

                    proximityPackets.incrementAndGet()

                    val signature = message.take(5)
                        .joinToString(" ") {
                            "%02X".format(
                                it.toInt() and 0xFF
                            )
                        }

                    synchronized(seenHeaders) {

                        val key =
                            "Proximity length=" +
                                message.size +
                                ", header=" + signature

                        if (seenHeaders.add(key)) {
                            Log.d("AirPodsBLE", key)
                        }
                    }
                }

                val sample = messages.firstNotNullOfOrNull {
                    parse(address, it)
                } ?: return

                validPackets.incrementAndGet()

                synchronized(samples) {
                    samples[address] = sample
                }
            }

            override fun onScanFailed(
                errorCode: Int
            ) {
                Log.e(
                    "AirPodsBLE",
                    "Scan failed: $errorCode"
                )

                failure.complete(errorCode)
            }
        }

        val filters = listOf(

            ScanFilter.Builder()
                .setManufacturerData(
                    APPLE_ID,
                    byteArrayOf(0x07)
                )
                .build()
        )

        val settings = ScanSettings.Builder()
            .setScanMode(
                ScanSettings.SCAN_MODE_LOW_LATENCY
            )
            .build()

        var started = false

        return try {

            Log.d(
                "AirPodsBLE",
                "Scan started: " +
                    Build.MANUFACTURER + " " +
                    Build.MODEL + ", SDK=" +
                    Build.VERSION.SDK_INT
            )

            scanner.startScan(
                emptyList<ScanFilter>(),
                settings,
                callback
            )

            started = true

            val error = withTimeoutOrNull(20000L) {
                failure.await()
            }

            Log.d(
                "AirPodsBLE",
                "Total=" + totalPackets.get() +
                    ", Apple=" + applePackets.get() +
                    ", Proximity=" + proximityPackets.get() +
                    ", Valid=" + validPackets.get()
            )

            val result = synchronized(samples) {
                samples.values.toList()
            }

            AirPodsScanResult(
                samples = result,
                error = error?.let {
                    "Ошибка BLE: $it"
                }
            )

        } catch (_: SecurityException) {

            AirPodsScanResult(
                emptyList(),
                "Доступ к Bluetooth недоступен"
            )

        } catch (_: IllegalStateException) {

            AirPodsScanResult(
                emptyList(),
                "Bluetooth выключен"
            )

        } finally {

            if (started) {

                try {
                    scanner.stopScan(callback)
                } catch (_: SecurityException) {
                } catch (_: IllegalStateException) {
                }
            }
        }
    }
}
