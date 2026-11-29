package ru.littlehelper.app.ui.connections

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.littlehelper.app.data.ApiFailure
import ru.littlehelper.app.data.AppRepository
import ru.littlehelper.app.data.LearningConnection

data class ConnectionsState(
    val connections: List<LearningConnection> = emptyList(),
    val loading: Boolean = false,
    val decidingId: Long? = null,
    val error: String? = null,
    val sessionExpired: Boolean = false,
)

class ConnectionsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository.get(application)
    private val mutableState = MutableStateFlow(ConnectionsState())
    val state = mutableState.asStateFlow()

    fun refresh() {
        if (isBusy()) return
        mutableState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val connections = repository.connections()
                mutableState.update { it.copy(loading = false, connections = connections) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(error)
            }
        }
    }

    fun decide(id: Long, accept: Boolean) {
        if (isBusy()) return
        mutableState.update { it.copy(decidingId = id, error = null) }
        viewModelScope.launch {
            try {
                val result = repository.decideConnection(id, accept)
                mutableState.update { state ->
                    state.copy(decidingId = null, connections = state.connections.map { if (it.id == id) result else it })
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(error)
            }
        }
    }

    private fun isBusy(): Boolean {
        val current = mutableState.value
        return current.loading || current.decidingId != null || current.sessionExpired
    }

    private fun fail(error: Exception) = mutableState.update {
        it.copy(loading = false, decidingId = null, sessionExpired = error is ApiFailure && error.unauthorized,
            error = error.message ?: "Не удалось обновить заявки")
    }
}
