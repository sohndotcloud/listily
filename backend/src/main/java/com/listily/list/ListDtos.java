package com.listily.list;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public final class ListDtos {
    private ListDtos() {}

    public enum Occasion { HOLIDAY, BIRTHDAY, OTHER }

    /**
     * claimedCount is null for the owner (gifts stay a surprise); shareCount is only shown to the owner.
     * groupVisible: everyone in the owner's groups can see it. sharedDirectly: the viewer was sent it by email
     */
    public record GiftListDto(
            long id, String title, Occasion occasion, LocalDate eventDate, String description,
            long ownerId, String ownerName, boolean owner,
            long itemCount, Long claimedCount, Long shareCount, OffsetDateTime createdAt,
            boolean groupVisible, boolean sharedDirectly) {}

    /**
     * For the owner, claimed / claimedByMe / claimedByName / commentCount are always null/false: what other
     * people are doing about their gifts stays hidden. purchaseStatus is only set for the person who checked it off.
     */
    public record ItemDto(
            long id, String name, String url, BigDecimal price, String notes, int priority,
            Boolean claimed, boolean claimedByMe, String claimedByName, OffsetDateTime createdAt,
            String imageUrl, String purchaseStatus, Long commentCount) {}

    public record ListDetail(GiftListDto list, List<ItemDto> items) {}

    public record ListRequest(
            @NotBlank @Size(max = 120) String title,
            @NotNull Occasion occasion,
            LocalDate eventDate,
            @Size(max = 2000) String description,
            Boolean groupVisible) {}

    public record ItemRequest(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 2000) @Pattern(regexp = "^https?://\\S+$", message = "must start with http:// or https://")
            String url,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @Size(max = 2000) String notes,
            @Min(1) @Max(3) Integer priority,
            @Size(max = 2000) @Pattern(regexp = "^https?://\\S+$", message = "must start with http:// or https://")
            String imageUrl) {}

    public enum PurchaseStatus { CLAIMED, BOUGHT, WRAPPED }

    public record StatusRequest(@NotNull PurchaseStatus status) {}

    public record CopyRequest(@NotBlank @Size(max = 120) String title, LocalDate eventDate) {}

    /** A gift the viewer has checked off on someone else's list, for the shopping page. */
    public record ShoppingItem(
            long itemId, String name, String url, String imageUrl, BigDecimal price, String status,
            long listId, String listTitle, String occasion, LocalDate eventDate,
            long recipientId, String recipientName) {}

    public record Shopping(BigDecimal budget, List<ShoppingItem> items) {}

    public record BudgetRequest(@DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal budget) {}

    public record CommentDto(long id, long authorId, String authorName, boolean mine, String body,
                             OffsetDateTime createdAt) {}

    public record CommentRequest(@NotBlank @Size(max = 1000) String body) {}

    public record ShareDto(long id, String email, String displayName, boolean pending, OffsetDateTime createdAt) {}

    public record ShareRequest(@NotBlank @Email String email) {}

    /** inviteLink is set when the person had no account and an invite was sent. */
    public record ShareResult(ShareDto share, String inviteLink) {}
}
