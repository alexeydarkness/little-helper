package ru.littlehelper.backend.connection;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.littlehelper.backend.user.User;

@Entity
@Table(name = "learning_connections")
public class LearningConnection {
    enum Status { PENDING, ACCEPTED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tutor_id", nullable = false)
    private User tutor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(name = "requested_by_tutor", nullable = false)
    private boolean requestedByTutor;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private Status status;

    protected LearningConnection() {
    }

    LearningConnection(User tutor, User student, boolean requestedByTutor) {
        this.tutor = tutor;
        this.student = student;
        request(requestedByTutor);
    }

    void request(boolean byTutor) {
        requestedByTutor = byTutor;
        status = Status.PENDING;
    }

    boolean includes(Long userId) {
        return tutor.getId().equals(userId) || student.getId().equals(userId);
    }

    boolean isIncoming(Long viewerId) {
        return requestedByTutor != tutor.getId().equals(viewerId);
    }

    void decide(Status decision) { status = decision; }
    Status status() { return status; }

    ConnectionView viewFor(Long viewerId) {
        User other = tutor.getId().equals(viewerId) ? student : tutor;
        return new ConnectionView(id, other.getId(), other.getFullName(), other.getUsername(),
                status, isIncoming(viewerId));
    }

    public record ConnectionView(Long id, Long userId, String fullName, String username, Status status, boolean incoming) {
    }
}
