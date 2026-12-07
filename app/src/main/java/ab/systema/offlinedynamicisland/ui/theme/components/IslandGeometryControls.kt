package ab.systema.offlinedynamicisland.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ab.systema.offlinedynamicisland.island.IslandEditState
import ab.systema.offlinedynamicisland.island.IslandPetKind
import ab.systema.offlinedynamicisland.island.IslandGeometryState
import ab.systema.offlinedynamicisland.island.IslandPositioning
import ab.systema.offlinedynamicisland.island.IslandRuntimeState
import ab.systema.offlinedynamicisland.island.IslandRuntimeStatus
import kotlin.math.roundToInt

@Composable
fun IslandGeometryControls(
    onOpenSize: () -> Unit
) {

    val status by
        IslandRuntimeState.status.collectAsState()

    val running =
        status == IslandRuntimeStatus.RUNNING

    val pet by
        IslandGeometryState.petSettings.collectAsState()

    var petDialog by remember {
        mutableStateOf(false)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Text(
            text = "Персонализация",
            style = MaterialTheme.typography.titleLarge
        )

        GeometryMenuItem(
            title = "Положение",
            description = if (running) {
                "Настроить расположение на экране"
            } else {
                "Сначала включите Dynamic Island"
            },
            enabled = running,
            onClick = {
                IslandEditState.setEditing(true)
            }
        )

        GeometryMenuItem(
            title = "Размер и форма",
            description = "Ширина, высота и скругление",
            onClick = onOpenSize
        )

        GeometryMenuItem(
            title = "Питомец",
            description = if (!pet.enabled) {
                "Выключен"
            } else {
                when (pet.kind) {
                    IslandPetKind.CAT -> "Котик"
                    IslandPetKind.DOG -> "Собачка"
                }
            },
            onClick = {
                petDialog = true
            }
        )
    }

    if (petDialog) {

        AlertDialog(
            onDismissRequest = {
                petDialog = false
            },

            title = {
                Text("Dynamic Pet")
            },

            text = {

                Column(
                    verticalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {

                        Text(
                            text = "Показывать питомца",
                            modifier = Modifier.weight(1f)
                        )

                        Switch(
                            checked = pet.enabled,
                            onCheckedChange = { enabled ->

                                IslandGeometryState.updatePet {
                                    it.copy(enabled = enabled)
                                }
                            }
                        )
                    }

                    HorizontalDivider()

                    Text(
                        text = "Выберите питомца",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {

                        IslandPetKind.entries.forEach { kind ->

                            FilterChip(
                                selected = pet.kind == kind,
                                enabled = pet.enabled,

                                onClick = {

                                    IslandGeometryState.updatePet {
                                        it.copy(kind = kind)
                                    }
                                },

                                label = {

                                    Text(
                                        when (kind) {
                                            IslandPetKind.CAT -> "Котик"
                                            IslandPetKind.DOG -> "Собачка"
                                        }
                                    )
                                },

                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Text(
                        text = "Изменения применяются сразу",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },

            confirmButton = {

                TextButton(
                    onClick = {
                        petDialog = false
                    }
                ) {
                    Text("Готово")
                }
            }
        )
    }
}

@Composable
private fun GeometryMenuItem(
    title: String,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {

    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme
                .colorScheme.surfaceVariant
                .copy(alpha = 0.45f)
        )
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "›",
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}

@Composable
fun IslandPositioningScreen(
    modifier: Modifier = Modifier,
    onDone: () -> Unit
) {

    val context = LocalContext.current

    val guideColor = MaterialTheme.colorScheme
        .onSurface.copy(alpha = 0.13f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Text(
            text = "Положение",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = "Перетащите островок в нужное место",
            style = MaterialTheme.typography.bodyMedium
        )

        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {

            val dash = PathEffect.dashPathEffect(
                floatArrayOf(10f, 10f)
            )

            drawLine(
                color = guideColor,
                start = Offset(size.width / 2f, 0f),
                end = Offset(size.width / 2f, size.height),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash
            )

            drawLine(
                color = guideColor,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash
            )
        }

        TextButton(
            onClick = {
                IslandGeometryState.update { geometry ->

                    val bounds = IslandPositioning.getBounds(
                        context,
                        geometry
                    )

                    geometry.copy(
                        offsetX = 0,
                        offsetY = bounds.maxY / 2
                    )
                }
            }
        ) {
            Text("Переместить в центр")
        }

        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("Готово")
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = "Положение сохраняется автоматически",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun IslandSizeScreen(
    modifier: Modifier = Modifier,
    onDone: () -> Unit
) {

    val geometry by
        IslandGeometryState.geometry.collectAsState()

    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        TextButton(onClick = onDone) {
            Text("‹ Назад")
        }

        Text(
            text = "Размер и форма",
            style = MaterialTheme.typography.headlineSmall
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    MaterialTheme.colorScheme.surfaceVariant
                )
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp),
                contentAlignment = Alignment.Center
            ) {

                Box(
                    modifier = Modifier
                        .width(geometry.width.dp)
                        .height(geometry.height.dp)
                        .background(
                            color = Color.Black,
                            shape = RoundedCornerShape(
                                geometry.cornerRadius.dp
                            )
                        )
                )
            }

            Text(
                text = "Предпросмотр",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    MaterialTheme.colorScheme.surfaceVariant
                        .copy(alpha = 0.3f)
                )
                .padding(16.dp)
        ) {

            CompactGeometrySlider(
                title = "Ширина",
                value = geometry.width,
                range = 60f..220f
            ) { value ->

                IslandGeometryState.update {
                    val updated = it.copy(width = value)

                    IslandPositioning.getBounds(
                        context,
                        updated
                    ).clamp(updated)
                }
            }

            HorizontalDivider()

            Spacer(Modifier.height(12.dp))

            CompactGeometrySlider(
                title = "Высота",
                value = geometry.height,
                range = 16f..64f
            ) { value ->

                IslandGeometryState.update {
                    val updated = it.copy(height = value)

                    IslandPositioning.getBounds(
                        context,
                        updated
                    ).clamp(updated)
                }
            }

            HorizontalDivider()

            Spacer(Modifier.height(12.dp))

            CompactGeometrySlider(
                title = "Скругление",
                value = geometry.cornerRadius,
                range = 0f..32f
            ) { value ->

                IslandGeometryState.update {
                    it.copy(cornerRadius = value)
                }
            }
        }

        OutlinedButton(
            onClick = {
                IslandGeometryState.update {

                    val updated = it.copy(
                        width = 120,
                        height = 32,
                        cornerRadius = 16
                    )

                    IslandPositioning.getBounds(
                        context,
                        updated
                    ).clamp(updated)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("Сбросить размеры")
        }

        Button(
            onClick = onDone,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("Готово")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactGeometrySlider(
    title: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Int) -> Unit
) {

    val accent = MaterialTheme.colorScheme.onSurface

    val inactive = accent.copy(alpha = 0.15f)

    val fraction = (
        (value - range.start) /
        (range.endInclusive - range.start)
    ).coerceIn(0f, 1f)

    Column {

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {

            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium
            )

            Text(
                text = "$value dp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Slider(
            value = value.toFloat().coerceIn(
                range.start,
                range.endInclusive
            ),
            onValueChange = {
                onValueChange(it.roundToInt())
            },
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),

            thumb = {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(accent, CircleShape)
                )
            },

            track = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(inactive)
                ) {

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(accent, CircleShape)
                    )
                }
            }
        )
    }
}
