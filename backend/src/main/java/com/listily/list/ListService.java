package com.listily.list;

import com.listily.common.ApiErrors;
import com.listily.list.ListDtos.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ListService {

    record ListRow(long id, String title, String occasion, LocalDate eventDate, String description,
                   long ownerId, String ownerName, OffsetDateTime createdAt,
                   long itemCount, long claimedCount, long shareCount,
                   boolean groupVisible, boolean sharedDirectly) {
        GiftListDto dto(long viewerId) {
            boolean isOwner = ownerId == viewerId;
            return new GiftListDto(id, title, Occasion.valueOf(occasion), eventDate, description,
                    ownerId, ownerName, isOwner, itemCount,
                    isOwner ? null : claimedCount,
                    isOwner ? shareCount : null,
                    createdAt, groupVisible, sharedDirectly);
        }
    }

    record ItemRow(long id, String name, String url, BigDecimal price, String notes, int priority,
                   Long claimedBy, String claimedByName, OffsetDateTime createdAt,
                   String imageUrl, String purchaseStatus, long commentCount) {
        ItemDto dto(long viewerId, boolean viewerIsOwner) {
            if (viewerIsOwner) {
                return new ItemDto(id, name, url, price, notes, priority, null, false, null, createdAt,
                        imageUrl, null, null);
            }
            boolean mine = claimedBy != null && claimedBy == viewerId;
            return new ItemDto(id, name, url, price, notes, priority,
                    claimedBy != null, mine, claimedByName, createdAt,
                    imageUrl, mine ? (purchaseStatus == null ? "CLAIMED" : purchaseStatus) : null, commentCount);
        }
    }

    private static final String ITEM_SELECT = """
            select i.id, i.name, i.url, i.price, i.notes, i.priority, i.claimed_by,
                   u.display_name as claimed_by_name, i.created_at, i.image_url, i.purchase_status,
                   (select count(*) from item_comments c where c.item_id = i.id) as comment_count
            from gift_items i left join users u on u.id = i.claimed_by
            """;

    record ShoppingRow(long itemId, String name, String url, String imageUrl, BigDecimal price, String purchaseStatus,
                       long listId, String listTitle, String occasion, LocalDate eventDate,
                       long recipientId, String recipientName) {
        ShoppingItem dto() {
            return new ShoppingItem(itemId, name, url, imageUrl, price,
                    purchaseStatus == null ? "CLAIMED" : purchaseStatus,
                    listId, listTitle, occasion, eventDate, recipientId, recipientName);
        }
    }

    /**
     * Lists the viewer can see: their own, ones shared with them by email, and (unless the owner marked a
     * list private) every list owned by someone they share a group with.
     */
    private static final String VISIBLE_LISTS = """
            select l.id, l.title, l.occasion, l.event_date, l.description, l.owner_id,
                   u.display_name as owner_name, l.created_at,
                   (select count(*) from gift_items i where i.list_id = l.id) as item_count,
                   (select count(*) from gift_items i where i.list_id = l.id and i.claimed_by is not null) as claimed_count,
                   (select count(*) from list_shares s where s.list_id = l.id) as share_count,
                   l.group_visible,
                   exists (select 1 from list_shares s where s.list_id = l.id and s.user_id = :uid) as shared_directly
            from gift_lists l
            join users u on u.id = l.owner_id
            where (l.owner_id = :uid
                   or exists (select 1 from list_shares s where s.list_id = l.id and s.user_id = :uid)
                   or (l.group_visible and exists (
                         select 1 from group_members mine
                         join group_members theirs on theirs.group_id = mine.group_id
                         where mine.user_id = :uid and theirs.user_id = l.owner_id)))
            """;

    private final JdbcClient db;

    public ListService(JdbcClient db) {
        this.db = db;
    }

    public List<GiftListDto> visibleLists(long uid) {
        return db.sql(VISIBLE_LISTS + " order by l.event_date nulls last, l.created_at desc")
                .param("uid", uid).query(ListRow.class).list()
                .stream().map(r -> r.dto(uid)).toList();
    }

    public ListDetail detail(long uid, long listId) {
        ListRow list = requireVisible(uid, listId);
        boolean isOwner = list.ownerId() == uid;
        List<ItemDto> items = db.sql(ITEM_SELECT + "where i.list_id = :id order by i.priority, i.created_at")
                .param("id", listId).query(ItemRow.class).list()
                .stream().map(r -> r.dto(uid, isOwner)).toList();
        return new ListDetail(list.dto(uid), items);
    }

    public GiftListDto create(long uid, ListRequest req) {
        long id = db.sql("""
                        insert into gift_lists (owner_id, title, occasion, event_date, description, group_visible)
                        values (:uid, :title, :occasion, :date, :description, :visible) returning id""")
                .param("visible", req.groupVisible() == null || req.groupVisible())
                .param("uid", uid)
                .param("title", req.title().trim())
                .param("occasion", req.occasion().name())
                .param("date", req.eventDate())
                .param("description", blankToNull(req.description()))
                .query(Long.class).single();
        return requireVisible(uid, id).dto(uid);
    }

    public GiftListDto update(long uid, long listId, ListRequest req) {
        requireOwner(uid, listId);
        db.sql("""
                        update gift_lists set title = :title, occasion = :occasion,
                               event_date = :date, description = :description,
                               group_visible = coalesce(:visible, group_visible)
                        where id = :id""")
                .param("visible", req.groupVisible())
                .param("title", req.title().trim())
                .param("occasion", req.occasion().name())
                .param("date", req.eventDate())
                .param("description", blankToNull(req.description()))
                .param("id", listId)
                .update();
        return requireVisible(uid, listId).dto(uid);
    }

    public void delete(long uid, long listId) {
        requireOwner(uid, listId);
        db.sql("delete from gift_lists where id = :id").param("id", listId).update();
    }

    public ItemDto addItem(long uid, long listId, ItemRequest req) {
        requireOwner(uid, listId);
        long id = db.sql("""
                        insert into gift_items (list_id, name, url, price, notes, priority, image_url)
                        values (:list, :name, :url, :price, :notes, :priority, :image) returning id""")
                .param("image", blankToNull(req.imageUrl()))
                .param("list", listId)
                .param("name", req.name().trim())
                .param("url", blankToNull(req.url()))
                .param("price", req.price())
                .param("notes", blankToNull(req.notes()))
                .param("priority", req.priority() == null ? 2 : req.priority())
                .query(Long.class).single();
        return item(uid, listId, id, true);
    }

    public ItemDto updateItem(long uid, long listId, long itemId, ItemRequest req) {
        requireOwner(uid, listId);
        int updated = db.sql("""
                        update gift_items set name = :name, url = :url, price = :price,
                               notes = :notes, priority = :priority, image_url = :image
                        where id = :item and list_id = :list""")
                .param("image", blankToNull(req.imageUrl()))
                .param("name", req.name().trim())
                .param("url", blankToNull(req.url()))
                .param("price", req.price())
                .param("notes", blankToNull(req.notes()))
                .param("priority", req.priority() == null ? 2 : req.priority())
                .param("item", itemId)
                .param("list", listId)
                .update();
        if (updated == 0) {
            throw ApiErrors.notFound("Item not found");
        }
        return item(uid, listId, itemId, true);
    }

    public void deleteItem(long uid, long listId, long itemId) {
        requireOwner(uid, listId);
        int deleted = db.sql("delete from gift_items where id = :item and list_id = :list")
                .param("item", itemId).param("list", listId).update();
        if (deleted == 0) {
            throw ApiErrors.notFound("Item not found");
        }
    }

    /** Marks a gift as "I'm getting this". Only people the list is shared with can claim. */
    public ItemDto claim(long uid, long listId, long itemId) {
        ListRow list = requireVisible(uid, listId);
        if (list.ownerId() == uid) {
            throw ApiErrors.badRequest("You can't check off gifts on your own list");
        }
        int updated = db.sql("""
                        update gift_items set claimed_by = :uid, claimed_at = now()
                        where id = :item and list_id = :list and claimed_by is null""")
                .param("uid", uid).param("item", itemId).param("list", listId).update();
        if (updated == 0) {
            item(uid, listId, itemId, false); // 404 if missing
            throw ApiErrors.conflict("Someone else is already getting this one");
        }
        return item(uid, listId, itemId, false);
    }

    public ItemDto unclaim(long uid, long listId, long itemId) {
        requireVisible(uid, listId);
        db.sql("""
                        update gift_items set claimed_by = null, claimed_at = null, purchase_status = null
                        where id = :item and list_id = :list and claimed_by = :uid""")
                .param("uid", uid).param("item", itemId).param("list", listId).update();
        return item(uid, listId, itemId, false);
    }

    /** Tracks your progress on a gift you checked off: checked off → bought → wrapped. */
    public ItemDto setStatus(long uid, long listId, long itemId, PurchaseStatus status) {
        requireVisible(uid, listId);
        int updated = db.sql("""
                        update gift_items set purchase_status = :status
                        where id = :item and list_id = :list and claimed_by = :uid""")
                .param("status", status == PurchaseStatus.CLAIMED ? null : status.name())
                .param("item", itemId).param("list", listId).param("uid", uid).update();
        if (updated == 0) {
            throw ApiErrors.notFound("You haven't checked this gift off");
        }
        return item(uid, listId, itemId, false);
    }

    /** Everything the viewer has checked off, across every list they can still see. */
    public Shopping shopping(long uid) {
        List<ShoppingItem> items = db.sql("""
                        select i.id as item_id, i.name, i.url, i.image_url, i.price, i.purchase_status,
                               l.id as list_id, l.title as list_title, l.occasion, l.event_date,
                               o.id as recipient_id, o.display_name as recipient_name
                        from gift_items i
                        join gift_lists l on l.id = i.list_id
                        join users o on o.id = l.owner_id
                        where i.claimed_by = :uid
                        order by l.event_date nulls last, o.display_name, i.name""")
                .param("uid", uid).query(ShoppingRow.class).list()
                .stream().map(ShoppingRow::dto).toList();
        BigDecimal budget = db.sql("select gift_budget from users where id = :uid").param("uid", uid)
                .query(BigDecimal.class).optional().orElse(null);
        return new Shopping(budget, items);
    }

    public Shopping setBudget(long uid, BigDecimal budget) {
        db.sql("update users set gift_budget = :b where id = :uid").param("b", budget).param("uid", uid).update();
        return shopping(uid);
    }

    /** Copies one of your lists (e.g. last Christmas → this Christmas) with its gifts, but no check-offs. */
    @Transactional
    public GiftListDto copy(long uid, long listId, CopyRequest req) {
        requireOwner(uid, listId);
        long id = db.sql("""
                        insert into gift_lists (owner_id, title, occasion, event_date, description, group_visible)
                        select owner_id, :title, occasion, :date, description, group_visible
                        from gift_lists where id = :id returning id""")
                .param("title", req.title().trim()).param("date", req.eventDate()).param("id", listId)
                .query(Long.class).single();
        db.sql("""
                        insert into gift_items (list_id, name, url, price, notes, priority, image_url)
                        select :newId, name, url, price, notes, priority, image_url
                        from gift_items where list_id = :id order by created_at""")
                .param("newId", id).param("id", listId).update();
        return requireVisible(uid, id).dto(uid);
    }

    ListRow requireVisible(long uid, long listId) {
        return db.sql(VISIBLE_LISTS + " and l.id = :id")
                .param("uid", uid).param("id", listId)
                .query(ListRow.class).optional()
                .orElseThrow(() -> ApiErrors.notFound("List not found"));
    }

    ListRow requireOwner(long uid, long listId) {
        ListRow list = requireVisible(uid, listId);
        if (list.ownerId() != uid) {
            throw ApiErrors.forbidden("Only the list owner can do that");
        }
        return list;
    }

    private ItemDto item(long uid, long listId, long itemId, boolean viewerIsOwner) {
        return db.sql(ITEM_SELECT + "where i.id = :item and i.list_id = :list")
                .param("item", itemId).param("list", listId)
                .query(ItemRow.class).optional()
                .orElseThrow(() -> ApiErrors.notFound("Item not found"))
                .dto(uid, viewerIsOwner);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
