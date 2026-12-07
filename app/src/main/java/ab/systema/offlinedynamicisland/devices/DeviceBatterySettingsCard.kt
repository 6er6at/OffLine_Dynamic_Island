package ab.systema.offlinedynamicisland.devices

import android.Manifest
import android.util.Log
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@SuppressLint("MissingPermission")
@Composable
fun DeviceBatterySettingsCard() {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var expanded by rememberSaveable {
        mutableStateOf(false)
    }

    var permissionRequested by rememberSaveable {
        mutableStateOf(false)
    }

    var permissionDenied by rememberSaveable {
        mutableStateOf(false)
    }

    var permission by remember {
        mutableStateOf(
            DeviceBatteryProbe.hasPermission(context)
        )
    }

    var devices by remember {
        mutableStateOf<List<BluetoothDevice>>(
            emptyList()
        )
    }

    var connectedAudio by remember {
        mutableStateOf<List<String>>(emptyList())
    }

    var busy by remember {
        mutableStateOf(false)
    }

    var result by remember {
        mutableStateOf("")
    }

    fun reload() {

        permission =
            DeviceBatteryProbe.hasPermission(context)

        Log.d(
            "DynamicDevices",
            "Bluetooth permission: " + permission
        )

        AudioAccessoryState.refresh(context)

        connectedAudio = if (permission) {
            DeviceBatteryProbe.connectedAudioDevices(context)
        } else {
            emptyList()
        }

        devices = if (permission) {

            permissionDenied = false

            DeviceBatteryProbe.pairedDevices(context)

        } else {

            result = ""

            emptyList()
        }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->

            permissionDenied = !granted

            reload()
        }

    fun requestBluetoothPermission() {

        if (DeviceBatteryProbe.hasPermission(context)) {

            reload()

        } else if (Build.VERSION.SDK_INT >= 31) {

            permissionRequested = true

            permissionLauncher.launch(
                Manifest.permission.BLUETOOTH_CONNECT
            )
        }
    }

    val settingsLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {

            reload()
        }

    // Find the lifecycle owner of the hosting Activity.

    val lifecycleOwner = remember(context) {

        var current = context

        while (
            current !is LifecycleOwner &&
            current is ContextWrapper
        ) {

            val base = current.baseContext

            if (base === current) break

            current = base
        }

        current as? LifecycleOwner
    }

    DisposableEffect(lifecycleOwner) {

        val observer = LifecycleEventObserver { _, event ->

            if (event == Lifecycle.Event.ON_RESUME) {

                reload()
            }
        }

        lifecycleOwner?.lifecycle?.addObserver(observer)

        onDispose {

            lifecycleOwner?.lifecycle
                ?.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {

        reload()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement =
                Arrangement.spacedBy(12.dp)
        ) {

            Row(
                verticalAlignment =
                    Alignment.CenterVertically
            ) {

                Column(
                    modifier = Modifier.weight(1f)
                ) {

                    Text(
                        "Dynamic Devices",
                        style =
                            MaterialTheme.typography.titleMedium
                    )

                    Text(
                        if (permission) {
                            "Доступ к Bluetooth предоставлен"
                        } else {
                            "Необходим доступ к Bluetooth"
                        },
                        style =
                            MaterialTheme.typography.bodySmall
                    )
                }

                TextButton(
                    onClick = {

                        expanded = !expanded

                        if (expanded) {

                            reload()

                            if (
                                !permission &&
                                !permissionRequested
                            ) {

                                requestBluetoothPermission()
                            }
                        }
                    }
                ) {

                    Text(
                        if (expanded) "Скрыть"
                        else "Открыть"
                    )
                }
            }

            if (expanded) {

                HorizontalDivider()

                if (!permission) {

                    Text(
                        "Для чтения заряда Bluetooth-устройств " +
                            "необходим доступ к ближайшим устройствам."
                    )

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {

                            requestBluetoothPermission()
                        }
                    ) {

                        Text("Предоставить доступ")
                    }

                    if (permissionDenied) {

                        Text(
                            "Доступ не предоставлен. " +
                                "Bluetooth-функции недоступны.",
                            style =
                                MaterialTheme.typography.bodySmall
                        )
                    }

                    if (permissionRequested) {

                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {

                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts(
                                        "package",
                                        context.packageName,
                                        null
                                    )
                                )

                                settingsLauncher.launch(intent)
                            }
                        ) {

                            Text("Настройки разрешений")
                        }
                    }

                } else {

                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = {
                            reload()
                        }
                    ) {

                        Text("Обновить список")
                    }

                    AirPodsBatteryCard()

                    Text(
                        "Подключённые аудиоустройства",
                        style =
                            MaterialTheme.typography.titleSmall
                    )

                    if (connectedAudio.isEmpty()) {

                        Text(
                            "Нет подключённых Bluetooth-аудиоустройств",
                            style =
                                MaterialTheme.typography.bodySmall
                        )

                    } else {

                        connectedAudio.forEach { name ->

                            Text(
                                text = name,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Text(
                                "Подключено",
                                style =
                                    MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    HorizontalDivider()

                    Text(
                        "Сопряжённые устройства",
                        style =
                            MaterialTheme.typography.titleSmall
                    )

                    if (devices.isEmpty()) {

                        Text(
                            "Нет устройств или Bluetooth выключен",
                            style =
                                MaterialTheme.typography.bodySmall
                        )
                    }

                    devices.forEach { device ->

                        val name = try {
                            device.name ?: "Bluetooth-устройство"
                        } catch (_: SecurityException) {
                            "Bluetooth-устройство"
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {

                            Text(
                                text = name,
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                enabled = !busy,
                                onClick = {

                                    busy = true

                                    result =
                                        "$name: чтение..."

                                    scope.launch {

                                        try {

                                            val battery =
                                                AudioAccessoryState
                                                    .read(
                                                        context,
                                                        device
                                                    )

                                            result =
                                                "$name: $battery"

                                        } finally {

                                            busy = false
                                        }
                                    }
                                }
                            ) {

                                Text("Заряд")
                            }
                        }
                    }

                    if (busy) {

                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (result.isNotEmpty()) {

                        HorizontalDivider()

                        Text(
                            result,
                            style =
                                MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}
