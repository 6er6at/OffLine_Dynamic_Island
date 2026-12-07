package ab.systema.offlinedynamicisland.island

sealed interface IslandState {

    data object Idle : IslandState

    data class BatteryDetails(
        val batteryLevel: Int?,
        val plugged: Boolean?
    ) : IslandState

    data class Charging(
        val batteryLevel: Int
    ) : IslandState
}
