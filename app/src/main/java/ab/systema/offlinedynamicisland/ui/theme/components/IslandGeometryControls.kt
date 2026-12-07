package ab.systema.offlinedynamicisland.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ab.systema.offlinedynamicisland.island.IslandGeometryState
import kotlin.math.roundToInt

@Composable
fun IslandGeometryControls() {

    val geometry by IslandGeometryState.geometry.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        Text(
            text = "Настройки островка",
            style = MaterialTheme.typography.titleLarge
        )

        GeometrySlider(
            title = "Ширина",
            value = geometry.width,
            range = 60f..220f,
            onValueChange = { value ->
                IslandGeometryState.update {
                    it.copy(width = value)
                }
            }
        )

        GeometrySlider(
            title = "Высота",
            value = geometry.height,
            range = 16f..64f,
            onValueChange = { value ->
                IslandGeometryState.update {
                    it.copy(height = value)
                }
            }
        )

        GeometrySlider(
            title = "Положение X",
            value = geometry.offsetX,
            range = -80f..80f,
            onValueChange = { value ->
                IslandGeometryState.update {
                    it.copy(offsetX = value)
                }
            }
        )

        GeometrySlider(
            title = "Положение Y",
            value = geometry.offsetY,
            range = 0f..120f,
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

        Slider(
            value = value.toFloat(),
            onValueChange = {
                onValueChange(it.roundToInt())
            },
            valueRange = range
        )
    }
}