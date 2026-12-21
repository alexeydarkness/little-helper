-- Keep independent high-water marks even when a lesson is reassigned to another student.
CREATE TABLE lesson_grade_rewards (
    lesson_id BIGINT NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
    student_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    best_lesson INTEGER NOT NULL CHECK (best_lesson BETWEEN 0 AND 5),
    best_homework INTEGER NOT NULL CHECK (best_homework BETWEEN 0 AND 5),
    PRIMARY KEY (lesson_id, student_id)
);

CREATE INDEX lesson_grade_rewards_student ON lesson_grade_rewards(student_id);

-- Existing marks form the baseline. Editing an old comment must not mint coins.
INSERT INTO lesson_grade_rewards (lesson_id, student_id, best_lesson, best_homework)
SELECT id, student_id, COALESCE(lesson_grade, 0), COALESCE(homework_grade, 0)
FROM lessons WHERE lesson_grade IS NOT NULL OR homework_grade IS NOT NULL;
