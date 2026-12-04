package ru.littlehelper.backend.shop;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.littlehelper.backend.common.OpenApiConfig;

@RestController
@RequestMapping("/api/v1/shop")
@Tag(name = "Магазин оформления")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class ShopController {

    private final ShopService shop;

    public ShopController(ShopService shop) {
        this.shop = shop;
    }

    @GetMapping
    @Operation(summary = "Посмотреть каталог оформления и баланс монет")
    public ShopService.Catalog catalog(@AuthenticationPrincipal Jwt jwt) {
        return shop.catalog(Long.valueOf(jwt.getSubject()));
    }

    @PostMapping("/purchases")
    @Operation(summary = "Купить оформление за игровые монеты",
            description = "За уже купленный предмет монеты повторно не списываются.")
    public ShopService.PurchaseResult purchase(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ItemRequest request) {
        return shop.purchase(Long.valueOf(jwt.getSubject()), request.itemId().trim());
    }

    @PutMapping("/appearance")
    @Operation(summary = "Применить доступную рамку или фон")
    public ShopService.Catalog applyAppearance(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ItemRequest request) {
        return shop.applyAppearance(Long.valueOf(jwt.getSubject()), request.itemId().trim());
    }

    public record ItemRequest(
            @NotBlank(message = "Выберите товар") @Size(max = 40, message = "Некорректный ID товара") String itemId
    ) {
    }
}
