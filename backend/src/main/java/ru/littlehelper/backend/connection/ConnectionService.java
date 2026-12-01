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

    @Transactional(readOnly = true)
    public List<Long> acceptedStudentIds(Long tutorId) {
        return connections.findStudentIds(tutorId, Status.ACCEPTED);
    }

    @Transactional
    public ConnectionView request(Long viewerId, Long targetId) {
        User viewer = users.findById(viewerId).orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
        User target = users.findById(targetId).orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
        if (viewer.getRole() == target.getRole()) {
            throw ApiException.badRequest("Связь возможна только между учеником и репетитором");
        }

        boolean viewerIsTutor = viewer.getRole() == Role.TUTOR;
        User tutor = viewerIsTutor ? viewer : target;
        User student = viewerIsTutor ? target : viewer;
        // Serialize the first request for the pair, when there is no connection row to lock yet.
        users.findByIdForUpdate(tutor.getId()).filter(User::isEmailVerified)
                .orElseThrow(() -> ApiException.notFound("Репетитор недоступен"));
        users.findByIdForUpdate(student.getId()).filter(User::isEmailVerified)
                .orElseThrow(() -> ApiException.notFound("Ученик недоступен"));
        LearningConnection connection = connections.findByTutor_IdAndStudent_Id(tutor.getId(), student.getId())
                .orElseGet(() -> connections.save(new LearningConnection(tutor, student, viewerIsTutor)));
        if (connection.status() == Status.REJECTED) connection.request(viewerIsTutor);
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
