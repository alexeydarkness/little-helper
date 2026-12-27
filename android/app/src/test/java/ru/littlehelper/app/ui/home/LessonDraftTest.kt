package ru.littlehelper.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.littlehelper.app.data.LessonDraft
import ru.littlehelper.app.data.LessonGrades
import java.time.LocalDate
import java.time.LocalTime

class LessonDraftTest {
    private val draft = LessonDraft(
        studentId = 1L, subject = "Физика", date = LocalDate.of(2026, 12, 1),
        startTime = LocalTime.of(9, 0), endTime = LocalTime.of(10, 0),
        homework = "Задача 12", comment = "Разобрать решение", paid = true, grades = LessonGrades(4, 5),
    )

    @Test
    fun changingStudentClearsOnlyPersonalDetailsInNewDraft() {
        val expected = draft.copy(studentId = 2L, homework = "", comment = "", paid = false, grades = LessonGrades())
        assertEquals(expected, draft.withStudent(2L))
    }

    @Test
    fun firstSelectionAndReselectionKeepEnteredDetails() {
        assertEquals(draft, draft.copy(studentId = null).withStudent(1L))
        assertEquals(draft, draft.withStudent(1L))
    }

    @Test
    fun savedLessonKeepsItsOriginalStudent() {
        val existing = draft.copy(id = 123L)
        assertEquals(existing, existing.withStudent(2L))
    }
}
