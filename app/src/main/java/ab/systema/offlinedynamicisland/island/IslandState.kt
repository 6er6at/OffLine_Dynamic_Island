package ab.systema.offlinedynamicisland.island

sealed interface IslandState {

    data object Idle : IslandState

    data class Charging(
        val batteryLevel: Int
    ) : IslandState
}
