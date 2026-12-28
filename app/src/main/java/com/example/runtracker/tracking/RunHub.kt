package com.example.runtracker.tracking

import com.example.runtracker.core.LiveStats
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.RunState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Live run state shared between the service and the UI in the same process. */
data class HubState(
    val runId: Long? = null,
    val state: RunState = RunState.IDLE,
    val stats: LiveStats? = null,
    val route: List<RoutePoint> = emptyList(),
    val message: String? = null,
    val lastFinishedId: Long? = null,
    val splitNotice: String? = null,
    val splitNoticeId: Long = 0L,
)

object RunHub {
    private val _state = MutableStateFlow(HubState())
    val state: StateFlow<HubState> = _state.asStateFlow()

    fun update(transform: (HubState) -> HubState) = _state.update(transform)

    fun clearMessage() = _state.update { it.copy(message = null) }
}
