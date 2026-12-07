package ab.systema.offlinedynamicisland.island

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

private val Context.islandDataStore by preferencesDataStore(
    name = "island_settings"
)

enum class IslandMode {
    ALWAYS_ON,
    SMART
}

data class IslandGeometry(
    val width: Int = 120,
    val height: Int = 32,
    val offsetX: Int = 0,
    val offsetY: Int = 4,
    val cornerRadius: Int = 16
)

enum class IslandPetKind {
    CAT,
    DOG
}

data class IslandPetSettings(
    val enabled: Boolean = true,
    val kind: IslandPetKind = IslandPetKind.CAT
)

object IslandGeometryState {

    private val PET_ENABLED =
        booleanPreferencesKey("pet_enabled")

    private val PET_KIND =
        stringPreferencesKey("pet_kind")

    private val _petSettings =
        MutableStateFlow(IslandPetSettings())

    val petSettings = _petSettings.asStateFlow()

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate
    )

    private lateinit var store: DataStore<Preferences>

    private var initialized = false

    private val _geometry = MutableStateFlow(IslandGeometry())
    val geometry = _geometry.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready = _ready.asStateFlow()

    private val _mode = MutableStateFlow(IslandMode.ALWAYS_ON)
    val mode = _mode.asStateFlow()

    private val _eventDuration = MutableStateFlow(3)
    val eventDuration = _eventDuration.asStateFlow()

    private val pendingWrites =
        Channel<IslandGeometry>(Channel.CONFLATED)

    private val WIDTH = intPreferencesKey("width")
    private val HEIGHT = intPreferencesKey("height")
    private val OFFSET_X = intPreferencesKey("offset_x")
    private val OFFSET_Y = intPreferencesKey("offset_y")
    private val CORNER_RADIUS = intPreferencesKey("corner_radius")
    private val MODE = stringPreferencesKey("island_mode")
    private val EVENT_DURATION = intPreferencesKey("event_duration")

    fun initialize(context: Context) {

        if (initialized) return

        initialized = true

        store = context.applicationContext.islandDataStore

        scope.launch {

            val preferences = try {

                store.data.first()

            } catch (e: IOException) {

                Log.e(
                    "IslandGeometry",
                    "Cannot load settings",
                    e
                )

                emptyPreferences()
            }

            _geometry.value = IslandGeometry(
                width = preferences[WIDTH] ?: 120,
                height = preferences[HEIGHT] ?: 32,
                offsetX = preferences[OFFSET_X] ?: 0,
                offsetY = preferences[OFFSET_Y] ?: 4,
                cornerRadius = preferences[CORNER_RADIUS] ?: 16
            )

            _mode.value = IslandMode.entries.firstOrNull {
                it.name == preferences[MODE]
            } ?: IslandMode.ALWAYS_ON

            _eventDuration.value =
                (preferences[EVENT_DURATION] ?: 3)
                    .coerceIn(2, 10)

            _petSettings.value = IslandPetSettings(
                enabled = preferences[PET_ENABLED] ?: true,

                kind = IslandPetKind.entries.firstOrNull {
                    it.name == preferences[PET_KIND]
                } ?: IslandPetKind.CAT
            )

            _ready.value = true

            for (settings in pendingWrites) {

                try {

                    store.edit { preferences ->

                        preferences[WIDTH] = settings.width
                        preferences[HEIGHT] = settings.height

                        preferences[OFFSET_X] = settings.offsetX
                        preferences[OFFSET_Y] = settings.offsetY

                        preferences[CORNER_RADIUS] =
                            settings.cornerRadius
                    }

                } catch (e: IOException) {

                    Log.e(
                        "IslandGeometry",
                        "Cannot save geometry",
                        e
                    )
                }
            }
        }
    }

    fun update(
        transform: (IslandGeometry) -> IslandGeometry
    ) {

        if (!_ready.value) return

        val updated = transform(_geometry.value)

        if (updated == _geometry.value) return

        _geometry.value = updated

        pendingWrites.trySend(updated)
    }

    fun setMode(mode: IslandMode) {

        if (!_ready.value) return

        if (_mode.value == mode) return

        _mode.value = mode

        scope.launch {

            try {

                store.edit { preferences ->
                    preferences[MODE] = mode.name
                }

            } catch (e: IOException) {

                Log.e(
                    "IslandGeometry",
                    "Cannot save island mode",
                    e
                )
            }
        }
    }

    fun setEventDuration(seconds: Int) {

        if (!_ready.value) return

        val duration = seconds.coerceIn(2, 10)

        if (_eventDuration.value == duration) return

        _eventDuration.value = duration

        scope.launch {

            try {

                store.edit { preferences ->
                    preferences[EVENT_DURATION] = duration
                }

            } catch (e: IOException) {

                Log.e(
                    "IslandGeometry",
                    "Cannot save event duration",
                    e
                )
            }
        }
    }

    fun updatePet(
        transform: (IslandPetSettings) -> IslandPetSettings
    ) {

        if (!_ready.value) return

        val updated = transform(_petSettings.value)

        if (updated == _petSettings.value) return

        _petSettings.value = updated

        scope.launch {

            try {

                store.edit { preferences ->

                    preferences[PET_ENABLED] =
                        updated.enabled

                    preferences[PET_KIND] =
                        updated.kind.name
                }

            } catch (e: IOException) {

                Log.e(
                    "IslandGeometry",
                    "Cannot save pet settings",
                    e
                )
            }
        }
    }

    fun reset() {
        update {
            IslandGeometry()
        }
    }
}
