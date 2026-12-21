package ru.littlehelper.backend.lesson;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ru.littlehelper.backend.user.User;

@Component
class GradeRewards {
    private final JdbcTemplate db;

    GradeRewards(JdbcTemplate db) {
        this.db = db;
    }

    private record Best(int lesson, int homework) {
        int value() {
            return coins(lesson) + coins(homework);
        }

        private static int coins(int grade) {
            return switch (grade) {
                case 5 -> 50;
                case 4 -> 30;
                case 3 -> 10;
                default -> 0;
            };
        }
    }

    // LessonService holds both participant locks until the lesson and balance commit together.
    void award(Lesson lesson) {
        LessonGrades grades = lesson.getGrades();
        if (grades.lesson() == null && grades.homework() == null) return;

        User student = lesson.getStudent();
        var previous = db.query("""
                SELECT best_lesson, best_homework FROM lesson_grade_rewards
                WHERE lesson_id = ? AND student_id = ?
                """, (rs, row) -> new Best(rs.getInt(1), rs.getInt(2)), lesson.getId(), student.getId());
        Best old = previous.isEmpty() ? new Best(0, 0) : previous.getFirst();
        Best next = new Best(
                grades.lesson() == null ? old.lesson() : Math.max(old.lesson(), grades.lesson()),
                grades.homework() == null ? old.homework() : Math.max(old.homework(), grades.homework()));
        int earned = next.value() - old.value();
        if (earned == 0) return;

        if (previous.isEmpty()) {
            db.update("""
                    INSERT INTO lesson_grade_rewards (lesson_id, student_id, best_lesson, best_homework)
                    VALUES (?, ?, ?, ?)
                    """, lesson.getId(), student.getId(), next.lesson(), next.homework());
        } else {
            db.update("""
                    UPDATE lesson_grade_rewards SET best_lesson = ?, best_homework = ?
                    WHERE lesson_id = ? AND student_id = ?
                    """, next.lesson(), next.homework(), lesson.getId(), student.getId());
        }
        student.creditGradeCoins(earned);
    }
}
