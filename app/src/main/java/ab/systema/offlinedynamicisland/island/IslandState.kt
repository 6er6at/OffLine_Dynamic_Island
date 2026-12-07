package ab.systema.offlinedynamicisland.island

import ab.systema.offlinedynamicisland.music.MusicTrack

sealed interface IslandState {

    data class Music(
        val track: MusicTrack,
        val expanded: Boolean = false,
        val opensUp: Boolean = false,
        val reservedHeight: Int = 32
    ) : IslandState

    data object Idle : IslandState

    data class BatteryDetails(
        val batteryLevel: Int?,
        val plugged: Boolean?
    ) : IslandState

    data class Charging(
        val batteryLevel: Int
    ) : IslandState
}
