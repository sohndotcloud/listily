package com.listily.invite;

import com.listily.common.CurrentUser;
import com.listily.invite.InviteService.CreatedInvite;
import com.listily.invite.InviteService.InviteDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/invites")
public class InviteController {

    public record InviteRequest(@NotBlank @Email String email) {}

    private final InviteService invites;

    public InviteController(InviteService invites) {
        this.invites = invites;
    }

    @GetMapping
    public List<InviteDto> list(@AuthenticationPrincipal Jwt jwt) {
        return invites.listSentBy(CurrentUser.id(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedInvite create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody InviteRequest req) {
        return invites.create(CurrentUser.id(jwt), req.email());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        invites.revoke(CurrentUser.id(jwt), id);
    }
}
