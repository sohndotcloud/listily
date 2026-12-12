package com.listily.group;

import com.listily.common.CurrentUser;
import com.listily.group.ExchangeService.ExchangeDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ExchangeController {

    public record ExchangeRequest(
            @NotBlank @Size(max = 80) String name,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal budget,
            LocalDate exchangeDate) {}

    private final ExchangeService exchanges;

    public ExchangeController(ExchangeService exchanges) {
        this.exchanges = exchanges;
    }

    @GetMapping("/exchanges")
    public List<ExchangeDto> mine(@AuthenticationPrincipal Jwt jwt) {
        return exchanges.mine(CurrentUser.id(jwt));
    }

    @PostMapping("/groups/{groupId}/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    public ExchangeDto create(@AuthenticationPrincipal Jwt jwt, @PathVariable long groupId,
                              @Valid @RequestBody ExchangeRequest req) {
        return exchanges.create(CurrentUser.id(jwt), groupId, req.name(), req.budget(), req.exchangeDate());
    }

    @PostMapping("/exchanges/{id}/participants/me")
    public ExchangeDto join(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return exchanges.setJoined(CurrentUser.id(jwt), id, true);
    }

    @DeleteMapping("/exchanges/{id}/participants/me")
    public ExchangeDto leave(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return exchanges.setJoined(CurrentUser.id(jwt), id, false);
    }

    @PostMapping("/exchanges/{id}/draw")
    public ExchangeDto draw(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return exchanges.draw(CurrentUser.id(jwt), id);
    }

    @DeleteMapping("/exchanges/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        exchanges.delete(CurrentUser.id(jwt), id);
    }
}
