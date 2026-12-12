package com.listily.list;

import com.listily.common.CurrentUser;
import com.listily.list.ListDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/lists")
public class ListController {
    private final ListService lists;
    private final ShareService shares;
    private final CommentService comments;

    public ListController(ListService lists, ShareService shares, CommentService comments) {
        this.lists = lists;
        this.shares = shares;
        this.comments = comments;
    }

    // ---- lists ----

    @GetMapping
    public List<GiftListDto> all(@AuthenticationPrincipal Jwt jwt) {
        return lists.visibleLists(CurrentUser.id(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GiftListDto create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ListRequest req) {
        return lists.create(CurrentUser.id(jwt), req);
    }

    @GetMapping("/{id}")
    public ListDetail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return lists.detail(CurrentUser.id(jwt), id);
    }

    @PutMapping("/{id}")
    public GiftListDto update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                              @Valid @RequestBody ListRequest req) {
        return lists.update(CurrentUser.id(jwt), id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        lists.delete(CurrentUser.id(jwt), id);
    }

    // ---- items ----

    @PostMapping("/{id}/items")
    @ResponseStatus(HttpStatus.CREATED)
    public ItemDto addItem(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                           @Valid @RequestBody ItemRequest req) {
        return lists.addItem(CurrentUser.id(jwt), id, req);
    }

    @PutMapping("/{id}/items/{itemId}")
    public ItemDto updateItem(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId,
                              @Valid @RequestBody ItemRequest req) {
        return lists.updateItem(CurrentUser.id(jwt), id, itemId, req);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteItem(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId) {
        lists.deleteItem(CurrentUser.id(jwt), id, itemId);
    }

    @PostMapping("/{id}/items/{itemId}/claim")
    public ItemDto claim(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId) {
        return lists.claim(CurrentUser.id(jwt), id, itemId);
    }

    @DeleteMapping("/{id}/items/{itemId}/claim")
    public ItemDto unclaim(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId) {
        return lists.unclaim(CurrentUser.id(jwt), id, itemId);
    }

    @PutMapping("/{id}/items/{itemId}/status")
    public ItemDto status(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId,
                          @Valid @RequestBody StatusRequest req) {
        return lists.setStatus(CurrentUser.id(jwt), id, itemId, req.status());
    }

    @PostMapping("/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    public GiftListDto copy(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody CopyRequest req) {
        return lists.copy(CurrentUser.id(jwt), id, req);
    }

    // ---- comments (hidden from the list owner) ----

    @GetMapping("/{id}/items/{itemId}/comments")
    public List<CommentDto> comments(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId) {
        return comments.list(CurrentUser.id(jwt), id, itemId);
    }

    @PostMapping("/{id}/items/{itemId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentDto comment(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId,
                              @Valid @RequestBody CommentRequest req) {
        return comments.add(CurrentUser.id(jwt), id, itemId, req.body());
    }

    @DeleteMapping("/{id}/items/{itemId}/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long itemId,
                              @PathVariable long commentId) {
        comments.delete(CurrentUser.id(jwt), id, itemId, commentId);
    }

    // ---- sharing ----

    @GetMapping("/{id}/shares")
    public List<ShareDto> shares(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return shares.list(CurrentUser.id(jwt), id);
    }

    @PostMapping("/{id}/shares")
    @ResponseStatus(HttpStatus.CREATED)
    public ShareResult share(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                             @Valid @RequestBody ShareRequest req) {
        return shares.add(CurrentUser.id(jwt), id, req.email());
    }

    @DeleteMapping("/{id}/shares/{shareId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unshare(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long shareId) {
        shares.remove(CurrentUser.id(jwt), id, shareId);
    }

    @DeleteMapping("/{id}/membership")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        shares.leave(CurrentUser.id(jwt), id);
    }
}
