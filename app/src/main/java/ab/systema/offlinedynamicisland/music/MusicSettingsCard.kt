package ab.systema.offlinedynamicisland.music

import android.content.Intent
import android.os.Process
import android.util.Log
import android.media.session.PlaybackState
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun MusicSettingsCard() {

    val context = LocalContext.current

    val connected by MusicState.connected.collectAsState()

    val track by MusicState.track.collectAsState()

    var expanded by remember {
        mutableStateOf(true)
    }

    LaunchedEffect(
        connected,
        track?.packageName,
        track?.playing,
        track?.artwork != null
    ) {

        Log.d(
            "DynamicMusicUI",
            "pid=" + Process.myPid() +
                ", connected=" + connected +
                ", track=" + track?.packageName +
                ", artwork=" + (track?.artwork != null) +
                ", playing=" + track?.playing
        )
    }

    LaunchedEffect(track?.packageName) {
        if (track != null) {
            expanded = true
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                Column(
                    modifier = Modifier.weight(1f)
                ) {

                    Text(
                        text = "Dynamic Music",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = if (connected) {
                            if (track != null) {
                                "Музыкальная сессия найдена"
                            } else {
                                "Ожидание воспроизведения"
                            }
                        } else {
                            "Необходим доступ"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                TextButton(
                    onClick = {
                        expanded = !expanded
                    }
                ) {
                    Text(
                        if (expanded) "Скрыть" else "Открыть"
                    )
                }
            }

            if (expanded) {

                HorizontalDivider()

                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {

                        context.startActivity(
                            Intent(
                                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                            )
                        )
                    }
                ) {
                    Text("Настроить доступ")
                }

                val current = track

                if (current == null) {

                    Text(
                        "Запустите музыку в любом плеере",
                        style = MaterialTheme.typography.bodySmall
                    )

                } else {

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                        val artwork = current.artwork

                        if (artwork != null) {

                            Image(
                                bitmap = artwork.asImageBitmap(),
                                contentDescription = "Обложка альбома",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )

                        } else {

                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("♪")
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f)
                        ) {

                            Text(
                                text = current.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                text = current.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                text = current.album,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.SpaceEvenly
                    ) {

                        TextButton(
                            enabled = current.supports(
                                PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            ),
                            onClick = MusicState::previous
                        ) {
                            Text("◀◀")
                        }

                        TextButton(
                            enabled = current.supports(
                                if (current.playing) {
                                    PlaybackState.ACTION_PAUSE
                                } else {
                                    PlaybackState.ACTION_PLAY
                                }
                            ) || current.supports(
                                PlaybackState.ACTION_PLAY_PAUSE
                            ),
                            onClick = MusicState::togglePlayback
                        ) {
                            Text(
                                if (current.playing) "Ⅱ" else "▶"
                            )
                        }

                        TextButton(
                            enabled = current.supports(
                                PlaybackState.ACTION_SKIP_TO_NEXT
                            ),
                            onClick = MusicState::next
                        ) {
                            Text("▶▶")
                        }
                    }
                }
            }
        }
    }
}
