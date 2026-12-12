package com.listily.group;

import com.listily.common.CurrentUser;
import com.listily.group.GroupService.AddResult;
import com.listily.group.GroupService.GroupDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    public record GroupRequest(@NotBlank @Size(max = 80) String name) {}

    public record MemberRequest(@NotBlank @Email String email) {}

    private final GroupService groups;

    public GroupController(GroupService groups) {
        this.groups = groups;
    }

    @GetMapping
    public List<GroupDto> mine(@AuthenticationPrincipal Jwt jwt) {
        return groups.myGroups(CurrentUser.id(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupDto create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody GroupRequest req) {
        return groups.create(CurrentUser.id(jwt), req.name());
    }

    @PatchMapping("/{id}")
    public GroupDto rename(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody GroupRequest req) {
        return groups.rename(CurrentUser.id(jwt), id, req.name());
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public AddResult addMember(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                               @Valid @RequestBody MemberRequest req) {
        return groups.addMember(CurrentUser.id(jwt), id, req.email());
    }

    @DeleteMapping("/{id}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long userId) {
        groups.removeMember(CurrentUser.id(jwt), id, userId);
    }

    @DeleteMapping("/{id}/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelInvite(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long inviteId) {
        groups.cancelInvite(CurrentUser.id(jwt), id, inviteId);
    }
}
