package ab.systema.offlinedynamicisland

import android.content.Intent
import android.os.Bundle
import ab.systema.offlinedynamicisland.devices.DeviceBatterySettingsCard
import ab.systema.offlinedynamicisland.music.MusicSettingsCard
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import ab.systema.offlinedynamicisland.island.IslandEditState
import ab.systema.offlinedynamicisland.ui.components.IslandPositioningScreen
import ab.systema.offlinedynamicisland.ui.components.IslandSizeScreen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ab.systema.offlinedynamicisland.core.PermissionManager
import ab.systema.offlinedynamicisland.island.IslandMode
import ab.systema.offlinedynamicisland.island.IslandRuntimeState
import ab.systema.offlinedynamicisland.island.IslandRuntimeStatus
import ab.systema.offlinedynamicisland.island.IslandService
import ab.systema.offlinedynamicisland.island.IslandGeometryState
import ab.systema.offlinedynamicisland.ui.components.IslandGeometryControls
import ab.systema.offlinedynamicisland.ui.theme.OffLineDynamicIslandTheme

class MainActivity : ComponentActivity() {

    private var hasPermission by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)

        IslandGeometryState.initialize(applicationContext)

        enableEdgeToEdge()

        setContent {

            val settingsReady by
            IslandGeometryState.ready.collectAsState()

            val runtimeStatus by
                IslandRuntimeState.status.collectAsState()

            val eventDuration by
                IslandGeometryState.eventDuration.collectAsState()

            val editing by
                IslandEditState.editing.collectAsState()

            var sizeScreen by rememberSaveable {
                mutableStateOf(false)
            }

            BackHandler(enabled = editing || sizeScreen) {
                if (editing) {
                    IslandEditState.setEditing(false)
                } else {
                    sizeScreen = false
                }
            }

            OffLineDynamicIslandTheme {

                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->

                    if (editing) {
                        IslandPositioningScreen(
                            modifier = Modifier.padding(innerPadding),
                            onDone = {
                                IslandEditState.setEditing(false)
                            }
                        )
                        return@Scaffold
                    }

                    if (sizeScreen) {
                        IslandSizeScreen(
                            modifier = Modifier.padding(innerPadding),
                            onDone = {
                                sizeScreen = false
                            }
                        )
                        return@Scaffold
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Top,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {

                        Text(
                            text = "Offline Dynamic Island",
                            style = MaterialTheme.typography.headlineSmall
                        )

                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = if (hasPermission) {
                                "Разрешение получено"
                            } else {
                                "Необходимо разрешение Overlay"
                            }
                        )

                        Spacer(Modifier.height(24.dp))

                        if (!hasPermission) {

                            Button(
                                onClick = {
                                    PermissionManager
                                        .requestOverlayPermission(
                                            this@MainActivity
                                        )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Предоставить разрешение")
                            }
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor =
                                    MaterialTheme.colorScheme.surface
                            )
                        ) {

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {

                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {

                                    Text(
                                        text = "Dynamic Island",
                                        style = MaterialTheme
                                            .typography.titleMedium
                                    )

                                    Spacer(
                                        Modifier.height(4.dp)
                                    )

                                    Text(
                                        text = when (runtimeStatus) {

                                            IslandRuntimeStatus.STOPPED ->
                                                "Сервис выключен"

                                            IslandRuntimeStatus.STARTING ->
                                                "Запуск..."

                                            IslandRuntimeStatus.RUNNING ->
                                                "Сервис активен"

                                            IslandRuntimeStatus.STOPPING ->
                                                "Остановка..."
                                        },
                                        style = MaterialTheme
                                            .typography.bodySmall
                                    )
                                }

                                Switch(
                                    checked =
                                        runtimeStatus ==
                                            IslandRuntimeStatus.RUNNING ||
                                        runtimeStatus ==
                                            IslandRuntimeStatus.STARTING,

                                    enabled = settingsReady && (
                                        runtimeStatus ==
                                            IslandRuntimeStatus.RUNNING ||
                                        (
                                            hasPermission &&
                                            runtimeStatus ==
                                                IslandRuntimeStatus.STOPPED
                                        )
                                    ),

                                    onCheckedChange = { enabled ->

                                        if (enabled) {
                                            startIsland()
                                        } else {
                                            stopIsland()
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(Modifier.height(24.dp))

                        HorizontalDivider()

                        Spacer(Modifier.height(16.dp))

                        if (settingsReady) {

                            val mode by
                                IslandGeometryState.mode.collectAsState()

                            Text(
                                text = "Режим работы",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {

                                FilterChip(
                                    selected =
                                        mode == IslandMode.ALWAYS_ON,
                                    onClick = {
                                        IslandGeometryState.setMode(
                                            IslandMode.ALWAYS_ON
                                        )
                                    },
                                    label = {
                                        Text("Always On")
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                FilterChip(
                                    selected =
                                        mode == IslandMode.SMART,
                                    onClick = {
                                        IslandGeometryState.setMode(
                                            IslandMode.SMART
                                        )
                                    },
                                    label = {
                                        Text("Smart Island")
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                text = when (mode) {

                                    IslandMode.ALWAYS_ON ->
                                        "Островок отображается постоянно"

                                    IslandMode.SMART ->
                                        "Островок появляется при событиях"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(24.dp))

                            HorizontalDivider()

                            Spacer(Modifier.height(16.dp))

                            Text(
                                text = "Время показа события",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.spacedBy(4.dp)
                            ) {

                                listOf(2, 3, 5, 8, 10).forEach { seconds ->

                                    FilterChip(
                                        selected =
                                            eventDuration == seconds,
                                        onClick = {
                                            IslandGeometryState
                                                .setEventDuration(seconds)
                                        },
                                        label = {
                                            Text("$seconds с")
                                        }
                                    )
                                }
                            }

                            Text(
                                text = "Время отображения: $eventDuration сек.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(24.dp))

                            HorizontalDivider()

                            Spacer(Modifier.height(16.dp))

                            MusicSettingsCard()

                            Spacer(Modifier.height(16.dp))

                            DeviceBatterySettingsCard()

                            Spacer(Modifier.height(16.dp))

                            IslandGeometryControls(
                                onOpenSize = {
                                    sizeScreen = true
                                }
                            )

                        } else {

                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp)
                            )

                            Spacer(Modifier.height(12.dp))

                            Text("Загрузка настроек")
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {

        super.onResume()

        hasPermission = PermissionManager
            .hasOverlayPermission(this)
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            IslandEditState.setEditing(false)
        }

        super.onStop()
    }

    private fun startIsland() {

        if (!PermissionManager.hasOverlayPermission(this)) {
            return
        }

        val intent = Intent(
            this,
            IslandService::class.java
        )

        IslandRuntimeState.setStatus(
            IslandRuntimeStatus.STARTING
        )

        try {

            ContextCompat.startForegroundService(
                this,
                intent
            )

        } catch (e: RuntimeException) {

            IslandRuntimeState.setStatus(
                IslandRuntimeStatus.STOPPED
            )

            Log.e(
                "MainActivity",
                "Cannot start island service",
                e
            )

            Toast.makeText(
                this,
                "Не удалось запустить Dynamic Island",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun stopIsland() {

        val intent = Intent(
            this,
            IslandService::class.java
        )

        IslandRuntimeState.setStatus(
            IslandRuntimeStatus.STOPPING
        )

        try {

            if (!stopService(intent)) {

                IslandRuntimeState.setStatus(
                    IslandRuntimeStatus.STOPPED
                )
            }

        } catch (e: RuntimeException) {

            IslandRuntimeState.setStatus(
                IslandRuntimeStatus.RUNNING
            )

            Log.e(
                "MainActivity",
                "Cannot stop island service",
                e
            )
        }
    }
}
