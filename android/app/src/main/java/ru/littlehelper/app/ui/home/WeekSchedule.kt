package ru.littlehelper.app.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.littlehelper.app.data.AppUser
import ru.littlehelper.app.data.Lesson
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val dayHeading = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))

internal fun weekLabel(date: LocalDate): String {
    val monday = date.with(DayOfWeek.MONDAY)
    return "${monday.format(shortDate)} – ${monday.plusDays(6).format(shortDate)}"
}

internal fun weekDays(date: LocalDate): List<LocalDate> {
    val monday = date.with(DayOfWeek.MONDAY)
    return List(7) { monday.plusDays(it.toLong()) }
}

@Composable
internal fun WeekSchedule(date: LocalDate, lessons: List<Lesson>, user: AppUser, onDay: (LocalDate) -> Unit) {
    val days = remember(date) { weekDays(date) }
    val byDate = remember(lessons) { lessons.groupBy { it.date } }
    val today = LocalDate.now()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(days, key = { it.toEpochDay() }) { day ->
            val entries = byDate[day].orEmpty()
            Card(onClick = { onDay(day) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val heading = day.format(dayHeading).replaceFirstChar { it.uppercase() }
                        Text(
                            if (day == today) "Сегодня · $heading" else heading,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Icon(Icons.Default.ChevronRight, contentDescription = "Открыть день")
                    }
                    if (entries.isEmpty()) {
                        Text("Нет занятий", style = MaterialTheme.typography.bodyMedium)
                    }
                    entries.forEach { lesson ->
                        HorizontalDivider()
                        Text("${lesson.startTime}–${lesson.endTime} · ${lesson.subject}", fontWeight = FontWeight.Medium)
                        Text(lesson.participantName(user), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
