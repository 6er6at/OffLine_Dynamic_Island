package ab.systema.offlinedynamicisland

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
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

            OffLineDynamicIslandTheme {

                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->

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

                        Button(
                            onClick = {
                                startIsland()
                            },
                            enabled = hasPermission && settingsReady,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Запустить Dynamic Island")
                        }

                        OutlinedButton(
                            onClick = {
                                stopIsland()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Остановить Dynamic Island")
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

                            IslandGeometryControls()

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

    private fun startIsland() {

        if (!PermissionManager.hasOverlayPermission(this)) {
            return
        }

        val intent = Intent(
            this,
            IslandService::class.java
        )

        ContextCompat.startForegroundService(
            this,
            intent
        )
    }

    private fun stopIsland() {

        val intent = Intent(
            this,
            IslandService::class.java
        )

        stopService(intent)
    }
}