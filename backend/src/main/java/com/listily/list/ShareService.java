package com.listily.list;

import com.listily.common.ApiErrors;
import com.listily.common.Tokens;
import com.listily.config.AppProperties;
import com.listily.invite.InviteService;
import com.listily.list.ListDtos.ShareDto;
import com.listily.list.ListDtos.ShareResult;
import com.listily.mail.Mailer;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShareService {

    record ShareRow(long id, String email, String displayName, Long userId, OffsetDateTime createdAt) {
        ShareDto dto() {
            return new ShareDto(id, email, displayName, userId == null, createdAt);
        }
    }

    record UserRef(long id, String displayName) {}

    private static final String SELECT = """
            select s.id, s.email, u.display_name, s.user_id, s.created_at
            from list_shares s left join users u on u.id = s.user_id
            """;

    private final JdbcClient db;
    private final ListService lists;
    private final InviteService invites;
    private final Mailer mailer;
    private final AppProperties props;

    public ShareService(JdbcClient db, ListService lists, InviteService invites, Mailer mailer,
                        AppProperties props) {
        this.db = db;
        this.lists = lists;
        this.invites = invites;
        this.mailer = mailer;
        this.props = props;
    }

    public List<ShareDto> list(long uid, long listId) {
        lists.requireOwner(uid, listId);
        return db.sql(SELECT + "where s.list_id = :id order by s.created_at")
                .param("id", listId).query(ShareRow.class).list()
                .stream().map(ShareRow::dto).toList();
    }

    @Transactional
    public ShareResult add(long uid, long listId, String rawEmail) {
        ListService.ListRow list = lists.requireOwner(uid, listId);
        String email = Tokens.normalizeEmail(rawEmail);

        String ownEmail = db.sql("select email from users where id = :id").param("id", uid)
                .query(String.class).single();
        if (email.equals(ownEmail)) {
            throw ApiErrors.badRequest("That's you! You already have this list.");
        }

        UserRef recipient = db.sql("select id, display_name from users where email = :email")
                .param("email", email).query(UserRef.class).optional().orElse(null);

        Long shareId = db.sql("""
                        insert into list_shares (list_id, email, user_id) values (:list, :email, :user)
                        on conflict (list_id, email) do nothing returning id""")
                .param("list", listId).param("email", email)
                .param("user", recipient == null ? null : recipient.id())
                .query(Long.class).optional().orElse(null);
        if (shareId == null) {
            throw ApiErrors.conflict("This list is already shared with " + email);
        }

        String listLink = props.link("/lists/" + listId);
        String inviteLink = null;
        if (recipient != null) {
            mailer.send(email, list.ownerName() + " shared a gift list with you", """
                    Hi %s,

                    %s shared their list "%s" with you on Listily.

                    %s
                    """.formatted(recipient.displayName(), list.ownerName(), list.title(), listLink));
        } else {
            inviteLink = invites.issue(uid, email, null,
                    list.ownerName() + " shared their gift list \"" + list.title()
                            + "\" with you. It will be waiting for you once you sign up.").link();
        }

        ShareDto share = db.sql(SELECT + "where s.id = :id").param("id", shareId)
                .query(ShareRow.class).single().dto();
        return new ShareResult(share, inviteLink);
    }

    public void remove(long uid, long listId, long shareId) {
        lists.requireOwner(uid, listId);
        int deleted = db.sql("delete from list_shares where id = :id and list_id = :list")
                .param("id", shareId).param("list", listId).update();
        if (deleted == 0) {
            throw ApiErrors.notFound("Share not found");
        }
    }

    /** Lets someone remove a list that was shared with them from their dashboard. */
    public void leave(long uid, long listId) {
        int deleted = db.sql("delete from list_shares where list_id = :list and user_id = :uid")
                .param("list", listId).param("uid", uid).update();
        if (deleted == 0) {
            throw ApiErrors.notFound("List not found");
        }
    }
}
