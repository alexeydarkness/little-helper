package ru.littlehelper.backend.connection;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

interface ConnectionRepository extends JpaRepository<LearningConnection, Long> {
    @EntityGraph(attributePaths = {"tutor", "student"})
    List<LearningConnection> findByTutor_IdOrStudent_IdOrderByIdDesc(Long tutorId, Long studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LearningConnection> findByTutor_IdAndStudent_Id(Long tutorId, Long studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from LearningConnection c where c.id = :id")
    Optional<LearningConnection> findForUpdate(Long id);

    @Query("""
            select s.id as id, s.fullName as fullName, s.username as username
            from LearningConnection c join c.student s
            where c.tutor.id = :tutorId and c.status = :status and s.emailVerified = true
            order by s.fullName, s.id
            """)
    List<ConnectionService.Student> findStudents(Long tutorId, LearningConnection.Status status);

    boolean existsByTutor_IdAndStudent_IdAndStatus(Long tutorId, Long studentId, LearningConnection.Status status);
}
