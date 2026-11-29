package ru.littlehelper.backend.user;

public record UserSearchResult(Long id, String fullName, String username, Role role,
                               TutorQuestionnaire questionnaire) {
    public UserSearchResult(Long id, String fullName, String username, Role role,
                            String subjects, Integer experienceYears, Integer lessonPrice) {
        this(id, fullName, username, role,
                subjects == null ? null : new TutorQuestionnaire(subjects, experienceYears, lessonPrice));
    }
}
