package ru.littlehelper.app.ui.profile

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.littlehelper.app.data.TutorQuestionnaire
import ru.littlehelper.app.ui.auth.AuthValidation
import ru.littlehelper.app.ui.common.Logo
import ru.littlehelper.app.ui.theme.GreenTopBar
import ru.littlehelper.app.ui.theme.avatarFrameBrush
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
    onVerifyNewEmail: (String) -> Unit,
    viewModel: ProfileViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDeletion by remember { mutableStateOf(false) }
    val emailChanged = state.editing && state.draft?.email?.trim()?.equals(state.profile?.email, ignoreCase = true) == false
    var currentPassword by remember(emailChanged) { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(viewModel::photo)
    }
    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) onSessionExpired()
    }
    LaunchedEffect(state.verificationRequired) {
        if (state.verificationRequired) state.profile?.email?.let(onVerifyNewEmail)
    }
    BackHandler(enabled = state.editing || state.saving || state.deletingAccount) {
        if (!state.saving && !state.deletingAccount) viewModel.cancel()
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (state.editing) "Редактировать профиль" else "Профиль") },
            navigationIcon = {
                IconButton(onClick = { if (state.editing) viewModel.cancel() else onBack() }, enabled = !state.saving && !state.deletingAccount) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
            }, actions = {
                if (state.profile != null && !state.editing) IconButton(onClick = viewModel::edit, enabled = !state.deletingAccount && !state.saving) {
                    Icon(Icons.Default.Edit, contentDescription = "Редактировать профиль")
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = GreenTopBar,
                titleContentColor = MaterialTheme.colorScheme.surface,
                navigationIconContentColor = MaterialTheme.colorScheme.surface,
                actionIconContentColor = MaterialTheme.colorScheme.surface))
    }) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val profile = if (state.editing) state.draft else state.profile
                profile?.let { value ->
                    val bitmap = remember(value.avatarBase64) {
                        runCatching {
                            val bytes = Base64.decode(value.avatarBase64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val frame = remember(value.activeFrameId) { avatarFrameBrush(value.activeFrameId) }
                        val frameModifier = if (frame == null) Modifier else {
                            Modifier.border(5.dp, frame, CircleShape).padding(5.dp)
                        }
                        val photoModifier = Modifier.size(112.dp).then(frameModifier).clip(CircleShape)
                            .clickable(enabled = state.editing && !state.saving) { picker.launch("image/*") }
                        if (bitmap == null) Logo(modifier = photoModifier, size = 112.dp)
                        else Image(bitmap, contentDescription = "Аватар", modifier = photoModifier, contentScale = ContentScale.Crop)
                        if (state.editing) {
                            TextButton(onClick = { picker.launch("image/*") }, enabled = !state.saving) { Text("Выбрать фото") }
                            if (value.avatarBase64.isNotEmpty()) TextButton(onClick = {
                                viewModel.change(value.copy(avatarBase64 = ""))
                            }, enabled = !state.saving) { Text("Удалить фото") }
                        } else {
                            Text(value.fullName, style = MaterialTheme.typography.headlineSmall)
                        }
                        Text(if (value.role == "TUTOR") "Репетитор" else "Ученик")
                    }
                    if (state.editing) {
                        ProfileField("Никнейм", value.username, !state.saving) {
                            viewModel.change(value.copy(username = it))
                        }
                        ProfileField("Email", value.email, !state.saving, KeyboardType.Email, AuthValidation.EMAIL_EXAMPLE) {
                            viewModel.change(value.copy(email = it))
                        }
                        if (emailChanged) {
                            OutlinedTextField(
                                value = currentPassword,
                                onValueChange = { currentPassword = it },
                                label = { Text("Текущий пароль для смены почты") },
                                singleLine = true,
                                enabled = !state.saving,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        ProfileField("Полное имя", value.fullName, !state.saving) {
                            viewModel.change(value.copy(fullName = it))
                        }
                        ProfileField("Телефон", value.phone, !state.saving, KeyboardType.Phone, AuthValidation.PHONE_EXAMPLE) {
                            viewModel.change(value.copy(phone = it))
                        }
                        if (value.role == "STUDENT") value.lookingForTutor?.let { looking ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text("Ищу репетитора")
                                    Text("Показывать мой профиль в списке для репетиторов",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                Switch(
                                    checked = looking,
                                    onCheckedChange = { viewModel.change(value.copy(lookingForTutor = it)) },
                                    enabled = !state.saving,
                                    modifier = Modifier.semantics { contentDescription = "Ищу репетитора" },
                                )
                            }
                        }
                        if (value.role == "TUTOR") {
                            val questionnaire = value.questionnaire ?: TutorQuestionnaire()
                            Text("Анкета репетитора", style = MaterialTheme.typography.titleMedium)
                            Text("Эти данные увидят ученики в поиске.")
                            ProfileField("Предметы", questionnaire.subjects, !state.saving) {
                                viewModel.change(value.copy(questionnaire = questionnaire.copy(subjects = it.take(200))))
                            }
                            ProfileField("Опыт, лет", questionnaire.experienceYears?.toString().orEmpty(),
                                !state.saving, KeyboardType.Number) { text ->
                                val years = text.toIntOrNull()?.takeIf { it >= 0 }
                                if (text.isEmpty() || years != null) {
                                    viewModel.change(value.copy(questionnaire = questionnaire.copy(experienceYears = years)))
                                }
                            }
                            ProfileField("Цена за занятие, ₽", questionnaire.lessonPrice?.toString().orEmpty(),
                                !state.saving, KeyboardType.Number) { text ->
                                val price = text.toIntOrNull()?.takeIf { it >= 0 }
                                if (text.isEmpty() || price != null) {
                                    viewModel.change(value.copy(questionnaire = questionnaire.copy(lessonPrice = price)))
                                }
                            }
                        }
                        if (state.saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Button(onClick = { viewModel.save(currentPassword) }, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
                            Text("Сохранить")
                        }
                        OutlinedButton(onClick = viewModel::cancel, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
                            Text("Отмена")
                        }
                    } else {
                        ProfileInfo("Мой баланс", "${value.balance} монет")
                        ProfileInfo("Никнейм", value.username)
                        ProfileInfo("Email", value.email)
                        ProfileInfo("Телефон", value.phone.ifBlank { "Не указан" })
                        if (value.role == "STUDENT") value.lookingForTutor?.let { looking ->
                            ProfileInfo("Ищу репетитора", if (looking) "Да" else "Нет")
                        }
                        val date = runCatching {
                            Instant.parse(value.createdAt).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                        }.getOrDefault(value.createdAt)
                        ProfileInfo("Дата регистрации", date)
                        if (value.role == "TUTOR") {
                            val questionnaire = value.questionnaire
                            Text("Анкета репетитора", style = MaterialTheme.typography.titleMedium)
                            if (questionnaire == null) {
                                Text("Пока не заполнена")
                            } else {
                                ProfileInfo("Предметы", questionnaire.subjects)
                                ProfileInfo("Опыт (лет)", questionnaire.experienceYears.toString())
                                ProfileInfo("Цена за занятие", "${questionnaire.lessonPrice} ₽")
                            }
                        }
                        var changePassword by remember { mutableStateOf(false) }
                        if (changePassword) {
                            var current by remember { mutableStateOf("") }
                            var replacement by remember { mutableStateOf("") }
                            PasswordField("Текущий пароль", current, !state.saving) { current = it }
                            PasswordField("Новый пароль", replacement, !state.saving) { replacement = it }
                            Text("После смены пароля войдите снова на всех устройствах.")
                            Button(onClick = { viewModel.changePassword(current, replacement) },
                                enabled = !state.saving && current.isNotBlank() && replacement.isNotBlank()) {
                                Text("Сохранить пароль")
                            }
                            TextButton(onClick = { changePassword = false }, enabled = !state.saving) { Text("Отмена") }
                        } else {
                            OutlinedButton(onClick = { changePassword = true }) { Text("Сменить пароль") }
                        }
                        TextButton(onClick = {
                            viewModel.clearDeletionError()
                            confirmDeletion = true
                        }, enabled = !state.deletingAccount && !state.saving) {
                            Text("Удалить аккаунт", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    if (state.profile == null) TextButton(onClick = viewModel::load) { Text("Повторить") }
                }
            }
        }
    }
    if (confirmDeletion) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!state.deletingAccount) confirmDeletion = false },
            title = { Text("Удалить аккаунт?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Профиль, занятия, заявки и покупки будут удалены без возможности восстановления.")
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            viewModel.clearDeletionError()
                        },
                        label = { Text("Текущий пароль") },
                        singleLine = true,
                        enabled = !state.deletingAccount,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.deletionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteAccount(password) },
                    enabled = password.isNotBlank() && !state.deletingAccount && !state.sessionExpired) {
                    Text(if (state.deletingAccount) "Удаляем…" else "Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletion = false }, enabled = !state.deletingAccount) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun PasswordField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        enabled = enabled, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ProfileField(label: String, value: String, enabled: Boolean,
                         keyboardType: KeyboardType = KeyboardType.Text, placeholder: String? = null,
                         onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, enabled = enabled,
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboardType), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ProfileInfo(label: String, value: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
