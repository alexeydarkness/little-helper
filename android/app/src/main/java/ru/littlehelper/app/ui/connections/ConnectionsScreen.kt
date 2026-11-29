package ru.littlehelper.app.ui.connections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.littlehelper.app.data.ConnectionStatus
import ru.littlehelper.app.data.LearningConnection
import ru.littlehelper.app.ui.theme.GreenTopBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsScreen(
    isTutor: Boolean,
    onBack: () -> Unit,
    onFind: () -> Unit,
    onSessionExpired: () -> Unit,
    viewModel: ConnectionsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.sessionExpired) { if (state.sessionExpired) onSessionExpired() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val busy = state.loading || state.decidingId != null
    val pending = state.connections.filter { it.status == ConnectionStatus.PENDING }
    val sections = listOf(
        "Входящие заявки" to pending.filter { it.incoming },
        "Отправленные заявки" to pending.filterNot { it.incoming },
        (if (isTutor) "Мои ученики" else "Мои репетиторы") to state.connections.filter { it.status == ConnectionStatus.ACCEPTED },
        "Отклонённые заявки" to state.connections.filter { it.status == ConnectionStatus.REJECTED },
    )

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Заявки") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
            },
            actions = {
                IconButton(onClick = viewModel::refresh, enabled = !busy) { Icon(Icons.Default.Refresh, "Обновить") }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = GreenTopBar,
                titleContentColor = MaterialTheme.colorScheme.surface,
                navigationIconContentColor = MaterialTheme.colorScheme.surface,
                actionIconContentColor = MaterialTheme.colorScheme.surface),
        )
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedButton(onClick = onFind, enabled = !busy) {
                    Text(if (isTutor) "Найти ученика" else "Найти репетитора")
                }
            }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
            if (!state.loading && state.error == null && state.connections.isEmpty()) {
                item { Text("Заявок пока нет. Найдите пользователя, чтобы отправить заявку.") }
            }
            sections.forEach { (title, connections) ->
                if (connections.isNotEmpty()) {
                    item { Text(title, style = MaterialTheme.typography.titleMedium) }
                    items(connections, key = { it.id }) { connection ->
                        ConnectionCard(connection, !busy, viewModel::decide)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionCard(connection: LearningConnection, enabled: Boolean, onDecision: (Long, Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(connection.fullName, style = MaterialTheme.typography.titleMedium)
            Text("@${connection.username}", style = MaterialTheme.typography.bodyMedium)
            if (connection.status == ConnectionStatus.PENDING && connection.incoming) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onDecision(connection.id, true) }, enabled = enabled) { Text("Принять") }
                    OutlinedButton(onClick = { onDecision(connection.id, false) }, enabled = enabled) { Text("Отклонить") }
                }
            }
        }
    }
}
