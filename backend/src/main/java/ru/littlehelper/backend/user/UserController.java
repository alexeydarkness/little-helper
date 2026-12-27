package ru.littlehelper.backend.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ru.littlehelper.backend.auth.PasswordResetService;
import ru.littlehelper.backend.auth.RegisterRequest;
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
import ru.littlehelper.backend.common.OpenApiConfig;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Профили и поиск")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class UserController {

	private final UserRepository users;
	private final ProfileService profiles;
	private final UserSearchService search;
	private final AccountDeletion deletion;
	private final PasswordResetService passwords;

	public UserController(UserRepository users, ProfileService profiles, UserSearchService search, AccountDeletion deletion, PasswordResetService passwords) {
		this.users = users;
		this.profiles = profiles;
		this.search = search;
		this.deletion = deletion;
		this.passwords = passwords;
	}

	@GetMapping("/search")
	@Operation(summary = "Найти ученика или репетитора",
			description = "Поиск по имени, никнейму и предметам репетитора. Видны только ученики, которые ищут репетитора. Запрос от 2 до 100 символов.")
	public List<UserSearchResult> search(@AuthenticationPrincipal Jwt jwt,
			@Parameter(example = "Математика") @RequestParam(name = "q", defaultValue = "") String query) {
		return search.findUsers(Long.valueOf(jwt.getSubject()), query);
	}

	@GetMapping("/directory")
	@Operation(summary = "Открыть каталог репетиторов или учеников",
			description = "Репетитор видит учеников, которые ищут репетитора. Нумерация страниц начинается с 0.")
	public UserSearchService.DirectoryPage directory(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(name = "page", defaultValue = "0") int page) {
		return search.listDirectory(Long.valueOf(jwt.getSubject()), page);
	}

	@GetMapping("/students")
	@Operation(summary = "Открыть каталог учеников, которые ищут репетитора",
			description = "Доступно репетитору. Нумерация страниц начинается с 0.")
	public UserSearchService.DirectoryPage students(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(name = "page", defaultValue = "0") int page) {
		return search.listStudents(Long.valueOf(jwt.getSubject()), page);
	}

	@GetMapping("/me")
	@Operation(summary = "Посмотреть свой профиль")
	public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
		Long id = Long.valueOf(jwt.getSubject());
		return users.findById(id)
				.map(UserResponse::from)
				.orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
	}

	@PutMapping("/me/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Сменить пароль по текущему паролю и завершить сеансы")
	public void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PasswordChange request) {
		passwords.change(Long.valueOf(jwt.getSubject()), request.currentPassword(), request.newPassword());
	}

	public record PasswordChange(@NotBlank String currentPassword,
			@NotBlank @Size(min = 8, max = 72) @Pattern(regexp = RegisterRequest.PASSWORD_FORMAT) String newPassword) {}

	@DeleteMapping("/me")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Удалить свой аккаунт",
			description = "Требуется текущий пароль. Вместе с аккаунтом удаляются его занятия, заявки и покупки.")
	public void delete(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DeletionRequest request) {
		deletion.delete(Long.valueOf(jwt.getSubject()), request.password());
	}

	public record DeletionRequest(@NotBlank String password) {}

	@PutMapping("/me")
	@Operation(summary = "Обновить профиль и анкету",
			description = "Для смены адреса почты требуется текущий пароль.")
	public UserResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
		return profiles.update(Long.valueOf(jwt.getSubject()), request);
	}
}
