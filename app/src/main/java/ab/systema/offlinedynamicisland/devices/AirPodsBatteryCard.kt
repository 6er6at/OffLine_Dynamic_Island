package ab.systema.offlinedynamicisland.devices

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun AirPodsBatteryCard() {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val devices by
        AudioAccessoryState.devices.collectAsState()

    val target = devices.singleOrNull {
        it.name.contains(
            "AirPods",
            ignoreCase = true
        )
    }

    var scanning by remember {
        mutableStateOf(false)
    }

    var message by remember {
        mutableStateOf("")
    }

    var pending by remember {
        mutableStateOf<
            Pair<String, AirPodsBatterySample>?
        >(null)
    }

    fun publish(
        address: String,
        sample: AirPodsBatterySample
    ) {

        val level = sample.battery ?: return

        val success =
            AudioAccessoryState.setApproximateBattery(
                address,
                level
            )

        message = if (success) {

            val first = sample.first
                ?.let { "≈$it%" } ?: "—"

            val second = sample.second
                ?.let { "≈$it%" } ?: "—"

            val case = sample.case
                ?.let { "≈$it%" } ?: "—"

            "Наушники: $first / $second\n" +
                "Кейс: $case"

        } else {

            "Гарнитура больше не подключена"
        }
    }

    fun scan() {

        val address = target?.address ?: return

        if (scanning) return

        scanning = true
        pending = null
        message = "Получаем данные AirPods..."

        scope.launch {

            try {

                val result =
                    AirPodsBatteryScanner.scan(context)

                val exact = result.samples.firstOrNull {
                    it.address.equals(
                        address,
                        ignoreCase = true
                    )
                }

                when {

                    result.error != null -> {
                        message = result.error
                    }

                    exact != null -> {
                        publish(address, exact)
                    }

                    result.samples.size == 1 -> {

                        pending = address to
                            result.samples.first()

                        message =
                            "Найден BLE-пакет AirPods"
                    }

                    result.samples.isEmpty() -> {

                        message =
                            "Данные батареи не найдены. " +
                            "Откройте кейс и повторите."
                    }

                    else -> {

                        message =
                            "Обнаружено несколько BLE-адресов. " +
                            "Нельзя надёжно выбрать гарнитуру."
                    }
                }

            } finally {

                scanning = false
            }
        }
    }

    val launcher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->

            if (granted) {
                scan()
            } else {
                message = "BLE-доступ не предоставлен"
            }
        }

    if (target == null) return

    HorizontalDivider()

    Text(
        "Аккумуляторы AirPods",
        style = MaterialTheme.typography.titleMedium
    )

    if (Build.VERSION.SDK_INT < 31) {

        Text(
            "BLE-режим без геолокации доступен " +
                "начиная с Android 12."
        )

        return
    }

    OutlinedButton(
        modifier = Modifier.fillMaxWidth(),
        enabled = !scanning,
        onClick = {

            if (
                AirPodsBatteryScanner
                    .hasPermission(context)
            ) {

                scan()

            } else {

                launcher.launch(
                    Manifest.permission.BLUETOOTH_SCAN
                )
            }
        }
    ) {

        Text(
            if (scanning) {
                "Получение заряда..."
            } else {
                "Прочитать заряд AirPods"
            }
        )
    }

    if (scanning) {

        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (message.isNotBlank()) {

        Text(
            message,
            style = MaterialTheme.typography.bodySmall
        )
    }

    val candidate = pending

    if (candidate != null) {

        AlertDialog(
            onDismissRequest = {
                pending = null
            },
            title = {
                Text("Подтвердите AirPods")
            },
            text = {
                Text(
                    "BLE-адрес отличается от адреса " +
                        "подключённой гарнитуры. " +
                        "Подтвердите, только если рядом " +
                        "нет других AirPods и вы уверены, " +
                        "что это ваши наушники."
                )
            },
            confirmButton = {

                TextButton(
                    onClick = {

                        publish(
                            candidate.first,
                            candidate.second
                        )

                        pending = null
                    }
                ) {
                    Text("Мои AirPods")
                }
            },
            dismissButton = {

                TextButton(
                    onClick = {
                        pending = null
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    Spacer(Modifier.height(4.dp))

    HorizontalDivider()
}
