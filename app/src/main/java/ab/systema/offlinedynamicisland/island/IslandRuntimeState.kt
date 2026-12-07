package ab.systema.offlinedynamicisland.island

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class IslandRuntimeStatus {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING
}

object IslandRuntimeState {

    private val _status = MutableStateFlow(
        IslandRuntimeStatus.STOPPED
    )

    val status = _status.asStateFlow()

    internal fun setStatus(
        status: IslandRuntimeStatus
    ) {
        _status.value = status
    }
}
