package com.listily.list;

import com.listily.common.ApiErrors;
import com.listily.list.ListDtos.CommentDto;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Comments on a gift ("I'll go halves with you", "they already have the blue one"). Everyone who can see the
 * list can read and write them, except the list's owner, who never sees them.
 */
@Service
public class CommentService {

    record CommentRow(long id, long authorId, String authorName, String body, OffsetDateTime createdAt) {
        CommentDto dto(long viewerId) {
            return new CommentDto(id, authorId, authorName, authorId == viewerId, body, createdAt);
        }
    }

    private final JdbcClient db;
    private final ListService lists;

    public CommentService(JdbcClient db, ListService lists) {
        this.db = db;
        this.lists = lists;
    }

    public List<CommentDto> list(long uid, long listId, long itemId) {
        requireNotOwner(uid, listId, itemId);
        return db.sql("""
                        select c.id, c.user_id as author_id, u.display_name as author_name, c.body, c.created_at
                        from item_comments c join users u on u.id = c.user_id
                        where c.item_id = :item order by c.created_at""")
                .param("item", itemId).query(CommentRow.class).list()
                .stream().map(r -> r.dto(uid)).toList();
    }

    public CommentDto add(long uid, long listId, long itemId, String body) {
        requireNotOwner(uid, listId, itemId);
        long id = db.sql("insert into item_comments (item_id, user_id, body) values (:item, :uid, :body) returning id")
                .param("item", itemId).param("uid", uid).param("body", body.trim())
                .query(Long.class).single();
        return db.sql("""
                        select c.id, c.user_id as author_id, u.display_name as author_name, c.body, c.created_at
                        from item_comments c join users u on u.id = c.user_id where c.id = :id""")
                .param("id", id).query(CommentRow.class).single().dto(uid);
    }

    public void delete(long uid, long listId, long itemId, long commentId) {
        requireNotOwner(uid, listId, itemId);
        int deleted = db.sql("delete from item_comments where id = :id and item_id = :item and user_id = :uid")
                .param("id", commentId).param("item", itemId).param("uid", uid).update();
        if (deleted == 0) {
            throw ApiErrors.notFound("Comment not found");
        }
    }

    private void requireNotOwner(long uid, long listId, long itemId) {
        ListService.ListRow list = lists.requireVisible(uid, listId);
        if (list.ownerId() == uid) {
            // Same answer as for a missing item, so the owner can't even tell there's a conversation.
            throw ApiErrors.notFound("Item not found");
        }
        boolean exists = db.sql("select count(*) from gift_items where id = :item and list_id = :list")
                .param("item", itemId).param("list", listId).query(Long.class).single() > 0;
        if (!exists) {
            throw ApiErrors.notFound("Item not found");
        }
    }
}
