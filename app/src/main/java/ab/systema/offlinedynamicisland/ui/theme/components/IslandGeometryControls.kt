package ab.systema.offlinedynamicisland.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ab.systema.offlinedynamicisland.island.IslandEditState
import ab.systema.offlinedynamicisland.island.IslandGeometryState
import ab.systema.offlinedynamicisland.island.IslandPositioning
import kotlin.math.roundToInt

@Composable
fun IslandGeometryControls() {

    val geometry by
    IslandGeometryState.geometry.collectAsState()

    val editing by
    IslandEditState.editing.collectAsState()

    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    val bounds = remember(
        context,
        configuration,
        geometry.width,
        geometry.height
    ) {
        IslandPositioning.getBounds(
            context,
            geometry
        )
    }

    val visibleGeometry = bounds.clamp(geometry)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Text(
            text = "Настройки островка",
            style = MaterialTheme.typography.titleLarge
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor =
                    MaterialTheme.colorScheme.surface
            )
        ) {

            Column(
                modifier = Modifier.padding(16.dp)
            ) {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Column(
                        modifier = Modifier.weight(1f)
                    ) {

                        Text(
                            text = "Редактирование положения",
                            style =
                                MaterialTheme.typography.titleMedium
                        )

                        Spacer(Modifier.height(4.dp))

                        Text(
                            text = if (editing) {
                                "Перетащи островок пальцем"
                            } else {
                                "Положение зафиксировано"
                            },
                            style =
                                MaterialTheme.typography.bodySmall,
                            color =
                                MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Switch(
                        checked = editing,
                        onCheckedChange = {
                            IslandEditState.setEditing(it)
                        }
                    )
                }
            }
        }

        GeometrySlider(
            title = "Ширина",
            value = geometry.width,
            range = 60f..220f,
            onValueChange = { value ->

                IslandGeometryState.update {
                    val updated = it.copy(width = value)

                    IslandPositioning.getBounds(
                        context,
                        updated
                    ).clamp(updated)
                }
            }
        )

        GeometrySlider(
            title = "Высота",
            value = geometry.height,
            range = 16f..64f,
            onValueChange = { value ->

                IslandGeometryState.update {
                    val updated = it.copy(height = value)

                    IslandPositioning.getBounds(
                        context,
                        updated
                    ).clamp(updated)
                }
            }
        )

        GeometrySlider(
            title = "Положение X",
            value = visibleGeometry.offsetX,
            range = -bounds.maxX.toFloat()..
                    bounds.maxX.toFloat(),
            enabled = editing && bounds.maxX > 0,
            onValueChange = { value ->

                IslandGeometryState.update {
                    it.copy(offsetX = value)
                }
            }
        )

        GeometrySlider(
            title = "Положение Y",
            value = visibleGeometry.offsetY,
            range = 0f..bounds.maxY.toFloat(),
            enabled = editing && bounds.maxY > 0,
            onValueChange = { value ->

                IslandGeometryState.update {
                    it.copy(offsetY = value)
                }
            }
        )

        GeometrySlider(
            title = "Скругление",
            value = geometry.cornerRadius,
            range = 0f..32f,
            onValueChange = { value ->

                IslandGeometryState.update {
                    it.copy(cornerRadius = value)
                }
            }
        )

        OutlinedButton(
            onClick = {
                IslandGeometryState.reset()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Сбросить настройки")
        }
    }
}

@Composable
private fun GeometrySlider(
    title: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onValueChange: (Int) -> Unit
) {

    Column {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title)
            Text("$value dp")
        }

        if (range.endInclusive > range.start) {

            Slider(
                value = value.toFloat().coerceIn(
                    range.start,
                    range.endInclusive
                ),
                onValueChange = {
                    onValueChange(it.roundToInt())
                },
                valueRange = range,
                enabled = enabled
            )

        } else {

            Spacer(Modifier.height(24.dp))
        }
    }
}