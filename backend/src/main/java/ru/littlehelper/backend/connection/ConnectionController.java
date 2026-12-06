package ru.littlehelper.backend.connection;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import ru.littlehelper.backend.common.OpenApiConfig;
import ru.littlehelper.backend.connection.LearningConnection.ConnectionView;

import java.util.List;

@RestController
@RequestMapping("/api/v1/connections")
@Tag(name = "Заявки на занятия")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class ConnectionController {
    private final ConnectionService connections;

    ConnectionController(ConnectionService connections) {
        this.connections = connections;
    }

    @GetMapping
    @Operation(summary = "Посмотреть свои заявки и принятые связи")
    public List<ConnectionView> list(@AuthenticationPrincipal Jwt jwt) {
        return connections.list(Long.valueOf(jwt.getSubject()));
    }

    @PostMapping
    @Operation(summary = "Отправить заявку ученику или репетитору")
    public ConnectionView request(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Request request) {
        return connections.request(Long.valueOf(jwt.getSubject()), request.userId());
    }

    @PutMapping("/{id}/decision")
    @Operation(summary = "Принять или отклонить заявку",
            description = "Ответить может получатель заявки.")
    public ConnectionView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                 @Valid @RequestBody Decision decision) {
        return connections.decide(Long.valueOf(jwt.getSubject()), id, decision.accept());
    }

    record Request(@NotNull @Positive Long userId) {
    }

    record Decision(@NotNull Boolean accept) {
    }
}
