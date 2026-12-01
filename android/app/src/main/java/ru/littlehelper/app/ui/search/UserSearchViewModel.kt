package ru.littlehelper.app.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.littlehelper.app.data.ApiFailure
import ru.littlehelper.app.data.AppRepository
import ru.littlehelper.app.data.LearningConnection
import ru.littlehelper.app.data.UserSearchResult

internal const val MAX_QUERY_LENGTH = 100

data class UserSearchState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<UserSearchResult>? = null,
    val nextPage: Int? = null,
    val error: String? = null,
    val sessionExpired: Boolean = false,
    val connections: Map<Long, LearningConnection> = emptyMap(),
    val sendingTo: Long? = null,
    val connectionError: String? = null,
) {
    val searchTerm: String get() = query.trim().removePrefix("@").trim()
    val canSearch: Boolean get() = !loading && !sessionExpired && sendingTo == null &&
        (searchTerm.length >= 2 || query.isBlank())
}

class UserSearchViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository.get(application)
    private val mutableState = MutableStateFlow(UserSearchState())
    val state = mutableState.asStateFlow()
    private var searchJob: Job? = null

    fun loadInitialDirectory() {
        val current = mutableState.value
        if (current.query.isBlank() && current.results == null && current.error == null) search()
    }

    fun changeQuery(query: String) {
        val limitedQuery = query.take(MAX_QUERY_LENGTH)
        val current = mutableState.value
        if (limitedQuery == current.query || current.sessionExpired) return
        searchJob?.cancel()
        mutableState.update {
            it.copy(query = limitedQuery, loading = false, results = null, nextPage = null, error = null,
                connectionError = null)
        }
        if (limitedQuery.isBlank()) search()
    }

    fun search() {
        val current = mutableState.value
        if (!current.canSearch) return
        val page = if (current.query.isBlank()) 0 else null
        loadResults(current.copy(results = null, nextPage = null), page)
    }

    fun loadMore() {
        val current = mutableState.value
        val page = current.nextPage ?: return
        if (current.canSearch) loadResults(current, page)
    }

    private fun loadResults(current: UserSearchState, page: Int?) {
        mutableState.value = current.copy(loading = true, error = null, connectionError = null)
        searchJob = viewModelScope.launch {
            try {
                val directoryPage = page?.let { repository.userDirectory(it) }
                val results = directoryPage?.items ?: repository.searchUsers(current.searchTerm)
                val connections = if (current.results != null) current.connections else {
                    if (results.isEmpty()) emptyMap() else repository.connections().associateBy { it.userId }
                }
                val allResults = if (current.results == null) results else (current.results + results).distinctBy { it.id }
                mutableState.update {
                    it.copy(loading = false, results = allResults, connections = connections,
                        nextPage = page?.takeIf { directoryPage?.hasNext == true }?.plus(1))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiFailure) {
                mutableState.update {
                    it.copy(loading = false, sessionExpired = error.unauthorized, error = when (error.status) {
                        404 -> if (page != null) "Каталог недоступен на этой версии сервера. Поиск по имени или нику можно попробовать отдельно."
                            else "Поиск пока недоступен"
                        else -> error.message
                    })
                }
            } catch (_: Exception) {
                mutableState.update { it.copy(loading = false, error = "Не удалось загрузить результаты") }
            }
        }
    }

    fun requestConnection(userId: Long) {
        val current = mutableState.value
        if (current.sendingTo != null || current.sessionExpired) return
        mutableState.update { it.copy(sendingTo = userId, connectionError = null) }
        viewModelScope.launch {
            try {
                val connection = repository.requestConnection(userId)
                mutableState.update { it.copy(sendingTo = null, connections = it.connections + (userId to connection)) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(sendingTo = null, sessionExpired = error is ApiFailure && error.unauthorized,
                        connectionError = error.message ?: "Не удалось отправить заявку")
                }
            }
        }
    }
}
