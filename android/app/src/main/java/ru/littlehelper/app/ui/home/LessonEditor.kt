package ru.littlehelper.app.ui.home

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.littlehelper.app.data.LessonDraft
import ru.littlehelper.app.data.LessonGrades
import ru.littlehelper.app.data.Student
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Composable
fun LessonEditor(
    draft: LessonDraft,
    students: List<Student>,
    saving: Boolean,
    error: String?,
    onChange: (LessonDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    studentName: String?,
    onConnections: () -> Unit,
) {
    if (draft.id == null && students.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Сначала добавьте ученика") },
            text = { Text("Примите заявку в разделе «Заявки и мои ученики» или пригласите ученика через поиск. После принятия заявки можно назначить занятие.") },
            confirmButton = { TextButton(onClick = onConnections) { Text("Открыть заявки") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
        )
        return
    }
    var calendarOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selected = students.firstOrNull { it.id == draft.studentId }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth()) {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (draft.id == null) "Новое занятие" else "Редактирование занятия",
                    style = MaterialTheme.typography.titleLarge)
                if (draft.id != null) {
                    OutlinedTextField(
                        value = studentName ?: selected?.fullName.orEmpty(),
                        onValueChange = {}, readOnly = true,
                        label = { Text("Ученик") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    StudentPicker(students, selected, enabled = !saving) { student ->
                        onChange(draft.withStudent(student.id))
                    }
                }
                OutlinedTextField(value = draft.subject, onValueChange = { if (it.length <= 100) onChange(draft.copy(subject = it)) },
                    label = { Text("Предмет") }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { calendarOpen = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Text(draft.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeButton("Начало", draft.startTime, !saving, Modifier.weight(1f)) { onChange(draft.copy(startTime = it)) }
                    TimeButton("Конец", draft.endTime, !saving, Modifier.weight(1f)) { onChange(draft.copy(endTime = it)) }
                }
                OutlinedTextField(value = draft.homework, onValueChange = {
                    if (it.length <= 2000) onChange(draft.copy(homework = it))
                }, label = { Text("Домашнее задание") }, minLines = 2, maxLines = 4,
                    enabled = !saving, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = draft.comment, onValueChange = {
                    if (it.length <= 2000) onChange(draft.copy(comment = it))
                }, label = { Text("Комментарий") }, minLines = 2, maxLines = 4,
                    enabled = !saving, modifier = Modifier.fillMaxWidth())
                GradePicker("Оценка за занятие", draft.grades.lesson, !saving) {
                    onChange(draft.copy(grades = draft.grades.copy(lesson = it)))
                }
                GradePicker("Оценка за ДЗ", draft.grades.homework, !saving) {
                    onChange(draft.copy(grades = draft.grades.copy(homework = it)))
                }
                Row {
                    Checkbox(checked = draft.paid, onCheckedChange = { onChange(draft.copy(paid = it)) }, enabled = !saving)
                    Text("Занятие оплачено", modifier = Modifier.padding(top = 12.dp))
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Button(onClick = onSave, enabled = !saving && (draft.id != null || selected != null),
                    modifier = Modifier.fillMaxWidth()) {
                    Text("Сохранить")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (draft.id != null) {
                        TextButton(onClick = { confirmDelete = true }, enabled = !saving) {
                            Text("Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = onDismiss, enabled = !saving) { Text("Отмена") }
                }
            }
        }
    }
    if (calendarOpen) CalendarDialog(draft.date, onDismiss = { calendarOpen = false }, onSelected = {
        calendarOpen = false
        onChange(draft.copy(date = it))
    })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Удалить занятие?") },
        text = { Text("Занятие будет удалено из расписания обоих участников.") },
        confirmButton = { TextButton(onClick = {
            confirmDelete = false
            onDelete()
        }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } })
}

internal fun LessonDraft.withStudent(newId: Long): LessonDraft = when {
    id != null || studentId == newId -> this
    studentId == null -> copy(studentId = newId)
    else -> copy(studentId = newId, homework = "", comment = "", grades = LessonGrades(), paid = false)
}

@Composable
private fun StudentPicker(students: List<Student>, selected: Student?, enabled: Boolean, onSelect: (Student) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(if (selected == null) "Ученик" else "${selected.fullName} · @${selected.username}")
    }
    if (!open) return
    var query by remember { mutableStateOf("") }
    val matches = remember(students, query) {
        val term = query.trim().removePrefix("@")
        students.filter { it.fullName.contains(term, ignoreCase = true) || it.username.contains(term, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Мои ученики") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text("Имя или никнейм") }, modifier = Modifier.fillMaxWidth(),
                )
                if (selected != null) {
                    Text("При смене ученика ДЗ, комментарий, оценки и отметка об оплате будут сброшены.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (matches.isEmpty()) Text("Ученик не найден")
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(matches, key = { it.id }) { student ->
                        TextButton(onClick = {
                            onSelect(student)
                            open = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("${student.fullName} · @${student.username}")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GradePicker(label: String, grade: Int?, enabled: Boolean, onChange: (Int?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }) {
        OutlinedTextField(
            value = grade?.toString() ?: "Без оценки",
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Без оценки") }, onClick = {
                onChange(null)
                expanded = false
            })
            (1..5).forEach { score ->
                DropdownMenuItem(text = { Text(score.toString()) }, onClick = {
                    onChange(score)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun TimeButton(label: String, time: LocalTime, enabled: Boolean, modifier: Modifier,
                       onSelected: (LocalTime) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, hour, minute -> onSelected(LocalTime.of(hour, minute)) },
            time.hour, time.minute, true).show()
    }, enabled = enabled, modifier = modifier) {
        Text("$label $time")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarDialog(date: LocalDate, onDismiss: () -> Unit, onSelected: (LocalDate) -> Unit) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(onDismissRequest = onDismiss, confirmButton = {
        TextButton(onClick = {
            picker.selectedDateMillis?.let { onSelected(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
        }, enabled = picker.selectedDateMillis != null) { Text("Выбрать") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }) {
        DatePicker(state = picker)
    }
}
