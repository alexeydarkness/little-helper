package ru.littlehelper.backend.user;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByEmail(String email);

	@Query("select u.role from User u where u.id = :id")
	Optional<Role> findRoleById(Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.email = :email")
	Optional<User> findByEmailForUpdate(String email);

	boolean existsByIdAndEmailVerifiedTrueAndSessionVersion(Long id, int sessionVersion);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.verificationTokenHash = :tokenHash")
	Optional<User> findByVerificationTokenForUpdate(String tokenHash);

	boolean existsByEmail(String email);

	boolean existsByEmailAndIdNot(String email, Long id);

	boolean existsByUsernameIgnoreCaseAndIdNot(String username, Long id);

	boolean existsByUsernameIgnoreCase(String username);

	@Query("""
			select new ru.littlehelper.backend.user.UserSearchResult(u.id, u.fullName, u.username, u.role,
				u.tutorSubjects, u.tutorExperienceYears, u.tutorLessonPrice)
			from User u
			where u.role = :role and u.emailVerified = true
				and (:requireAvailability = false or u.lookingForTutor = true)
				and (locate(lower(:term), lower(u.fullName)) > 0
				or locate(lower(:term), lower(u.username)) > 0
				or locate(lower(:term), lower(u.tutorSubjects)) > 0)
			order by u.fullName, u.id
			""")
	List<UserSearchResult> searchByRoleAndTerm(Role role, boolean requireAvailability, String term, Pageable page);

	@Query("""
			select new ru.littlehelper.backend.user.UserSearchResult(u.id, u.fullName, u.username, u.role,
				u.tutorSubjects, u.tutorExperienceYears, u.tutorLessonPrice)
			from User u
			where u.role = :role and u.emailVerified = true
				and (:requireAvailability = false or u.lookingForTutor = true)
			order by u.id
			""")
	Slice<UserSearchResult> findDirectory(Role role, boolean requireAvailability, Pageable page);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id")
	Optional<User> findByIdForUpdate(Long id);
}
