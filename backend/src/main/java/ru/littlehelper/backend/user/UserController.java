package ru.littlehelper.backend.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.littlehelper.backend.common.ApiException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

	private final UserRepository users;
	private final ProfileService profiles;
	private final UserSearchService search;
	private final AccountDeletion deletion;

	public UserController(UserRepository users, ProfileService profiles, UserSearchService search, AccountDeletion deletion) {
		this.users = users;
		this.profiles = profiles;
		this.search = search;
		this.deletion = deletion;
	}

	@GetMapping("/search")
	public List<UserSearchResult> search(@AuthenticationPrincipal Jwt jwt, @RequestParam(name = "q", defaultValue = "") String query) {
		return search.findUsers(Long.valueOf(jwt.getSubject()), query);
	}

	@GetMapping("/directory")
	public UserSearchService.DirectoryPage directory(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(name = "page", defaultValue = "0") int page) {
		return search.listDirectory(Long.valueOf(jwt.getSubject()), page);
	}

	@GetMapping("/students")
	public UserSearchService.DirectoryPage students(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(name = "page", defaultValue = "0") int page) {
		return search.listStudents(Long.valueOf(jwt.getSubject()), page);
	}

	@GetMapping("/me")
	public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
		Long id = Long.valueOf(jwt.getSubject());
		return users.findById(id)
				.map(UserResponse::from)
				.orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
	}

	@DeleteMapping("/me")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DeletionRequest request) {
		deletion.delete(Long.valueOf(jwt.getSubject()), request.password());
	}

	public record DeletionRequest(@NotBlank String password) {}

	@PutMapping("/me")
	public UserResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
		return profiles.update(Long.valueOf(jwt.getSubject()), request);
	}
}
