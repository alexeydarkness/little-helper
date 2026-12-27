package ru.littlehelper.backend.connection;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.connection.LearningConnection.ConnectionView;
import ru.littlehelper.backend.connection.LearningConnection.Status;
import ru.littlehelper.backend.user.Role;
import ru.littlehelper.backend.user.User;
import ru.littlehelper.backend.user.UserRepository;

import java.util.List;

@Service
public class ConnectionService {
    private final ConnectionRepository connections;
    private final UserRepository users;

    ConnectionService(ConnectionRepository connections, UserRepository users) {
        this.connections = connections;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<ConnectionView> list(Long viewerId) {
        return connections.findByTutor_IdOrStudent_IdOrderByIdDesc(viewerId, viewerId).stream()
                .map(connection -> connection.viewFor(viewerId)).toList();
    }

    public interface Student {
        Long getId();
        String getFullName();
        String getUsername();
    }

    @Transactional(readOnly = true)
    public List<Student> acceptedStudents(Long tutorId) {
        return connections.findStudents(tutorId, Status.ACCEPTED);
    }

    @Transactional(readOnly = true)
    public boolean isAccepted(Long tutorId, Long studentId) {
        return connections.existsByTutor_IdAndStudent_IdAndStatus(tutorId, studentId, Status.ACCEPTED);
    }

    @Transactional
    public ConnectionView request(Long viewerId, Long targetId) {
        // Read only roles first so the locked entities include the latest profile preferences.
        Role viewerRole = users.findRoleById(viewerId).orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
        Role targetRole = users.findRoleById(targetId).orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
        if (viewerRole == targetRole) {
            throw ApiException.badRequest("Связь возможна только между учеником и репетитором");
        }

        boolean viewerIsTutor = viewerRole == Role.TUTOR;
        // Serialize the first request for the pair, when there is no connection row to lock yet.
        User tutor = users.findByIdForUpdate(viewerIsTutor ? viewerId : targetId).filter(User::isEmailVerified)
                .orElseThrow(() -> ApiException.notFound("Репетитор недоступен"));
        User student = users.findByIdForUpdate(viewerIsTutor ? targetId : viewerId).filter(User::isEmailVerified)
                .orElseThrow(() -> ApiException.notFound("Ученик недоступен"));
        LearningConnection connection = connections.findByTutor_IdAndStudent_Id(tutor.getId(), student.getId()).orElse(null);
        if (connection != null && connection.status() != Status.REJECTED) return connection.viewFor(viewerId);
        if (viewerIsTutor && !student.isLookingForTutor()) {
            throw ApiException.notFound("Ученик недоступен");
        }
        if (connection == null) {
            connection = connections.save(new LearningConnection(tutor, student, viewerIsTutor));
        } else {
            connection.request(viewerIsTutor);
        }
        return connection.viewFor(viewerId);
    }

    @Transactional
    public ConnectionView decide(Long viewerId, Long connectionId, boolean accept) {
        LearningConnection connection = connections.findForUpdate(connectionId)
                .filter(existing -> existing.includes(viewerId))
                .orElseThrow(() -> ApiException.notFound("Заявка не найдена"));
        if (!connection.isIncoming(viewerId)) {
            throw ApiException.forbidden("Ответить на заявку может только получатель");
        }
        Status decision = accept ? Status.ACCEPTED : Status.REJECTED;
        if (connection.status() == Status.PENDING) {
            connection.decide(decision);
        } else if (connection.status() != decision) {
            throw ApiException.conflict("Заявка уже обработана");
        }
        return connection.viewFor(viewerId);
    }
}
