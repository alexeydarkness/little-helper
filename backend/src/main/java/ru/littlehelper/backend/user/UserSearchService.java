package ru.littlehelper.backend.user;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.common.ApiException;

import java.util.List;

@Service
public class UserSearchService {
    private static final int MAX_RESULTS = 20;
    private final UserRepository users;

    public UserSearchService(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<UserSearchResult> findUsers(Long userId, String query) {
        String term = query.strip();
        if (term.startsWith("@")) term = term.substring(1).strip();
        int length = term.codePointCount(0, term.length());
        if (length < 2 || length > 100) {
            throw ApiException.badRequest("Запрос должен содержать от 2 до 100 символов");
        }
        User user = requireUser(userId);
        Role targetRole = user.getRole() == Role.TUTOR ? Role.STUDENT : Role.TUTOR;
        return users.searchByRoleAndTerm(targetRole, targetRole == Role.STUDENT, term, PageRequest.of(0, MAX_RESULTS));
    }

    @Transactional(readOnly = true)
    public DirectoryPage listStudents(Long userId, int page) {
        if (requireUser(userId).getRole() != Role.TUTOR) {
            throw ApiException.forbidden("Список учеников доступен репетиторам");
        }
        return directoryPage(Role.STUDENT, page);
    }

    @Transactional(readOnly = true)
    public DirectoryPage listDirectory(Long userId, int page) {
        Role role = requireUser(userId).getRole();
        return directoryPage(role == Role.TUTOR ? Role.STUDENT : Role.TUTOR, page);
    }

    private DirectoryPage directoryPage(Role role, int page) {
        if (page < 0 || page > Integer.MAX_VALUE / MAX_RESULTS) {
            throw ApiException.badRequest("Недопустимый номер страницы");
        }
        var students = users.findDirectory(role, role == Role.STUDENT, PageRequest.of(page, MAX_RESULTS));
        return new DirectoryPage(students.getContent(), students.hasNext());
    }

    private User requireUser(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
    }

    public record DirectoryPage(List<UserSearchResult> items, boolean hasNext) {}
}
