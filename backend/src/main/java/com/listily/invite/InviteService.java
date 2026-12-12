package com.listily.invite;

import com.listily.common.ApiErrors;
import com.listily.common.Tokens;
import com.listily.config.AppProperties;
import com.listily.mail.Mailer;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InviteService {

    public enum Status { PENDING, ACCEPTED, EXPIRED }

    public record InviteDto(long id, String email, Status status, OffsetDateTime createdAt, OffsetDateTime expiresAt,
                            String groupName) {}

    /** The link is returned once, so the inviter can pass it on by hand if email isn't set up. */
    public record CreatedInvite(InviteDto invite, String link) {}

    public record Issued(long id, String link) {}

    record InviteRow(long id, String email, OffsetDateTime createdAt, OffsetDateTime expiresAt,
                     OffsetDateTime acceptedAt, String groupName) {
        InviteDto dto() {
            Status status = acceptedAt != null ? Status.ACCEPTED
                    : expiresAt.isBefore(OffsetDateTime.now()) ? Status.EXPIRED
                    : Status.PENDING;
            return new InviteDto(id, email, status, createdAt, expiresAt, groupName);
        }
    }

    private static final String SELECT = """
            select i.id, i.email, i.created_at, i.expires_at, i.accepted_at, g.name as group_name
            from invites i left join groups g on g.id = i.group_id
            """;

    private final JdbcClient db;
    private final Mailer mailer;
    private final AppProperties props;

    public InviteService(JdbcClient db, Mailer mailer, AppProperties props) {
        this.db = db;
        this.mailer = mailer;
        this.props = props;
    }

    public List<InviteDto> listSentBy(long userId) {
        return db.sql(SELECT + "where i.invited_by = :uid order by i.created_at desc")
                .param("uid", userId).query(InviteRow.class).list()
                .stream().map(InviteRow::dto).toList();
    }

    @Transactional
    public CreatedInvite create(long inviterId, String rawEmail) {
        String email = Tokens.normalizeEmail(rawEmail);
        if (userExists(email)) {
            throw ApiErrors.conflict(email + " already has an account");
        }
        Issued issued = issue(inviterId, email, null, null);
        InviteRow row = db.sql(SELECT + "where i.id = :id").param("id", issued.id()).query(InviteRow.class).single();
        return new CreatedInvite(row.dto(), issued.link());
    }

    public void revoke(long inviterId, long inviteId) {
        int deleted = db.sql("delete from invites where id = :id and invited_by = :uid and accepted_at is null")
                .param("id", inviteId).param("uid", inviterId).update();
        if (deleted == 0) {
            throw ApiErrors.notFound("Invite not found");
        }
    }

    public boolean userExists(String email) {
        return db.sql("select count(*) from users where email = :email")
                .param("email", email).query(Long.class).single() > 0;
    }

    /**
     * Creates an invite and emails it.
     *
     * @param inviterId who is inviting, or null for the startup bootstrap invite
     * @param groupId   group the person joins when they sign up, or null
     * @param reason    optional extra sentence for the email (e.g. which list was shared)
     */
    public Issued issue(Long inviterId, String email, Long groupId, String reason) {
        String token = Tokens.newToken();
        long id = db.sql("""
                        insert into invites (email, token_hash, invited_by, group_id, expires_at)
                        values (:email, :hash, :uid, :gid, now() + interval '7 days') returning id""")
                .param("email", email)
                .param("hash", Tokens.hash(token))
                .param("uid", inviterId)
                .param("gid", groupId)
                .query(Long.class).single();

        String link = props.link("/invite/" + token);
        String inviter = inviterId == null ? null
                : db.sql("select display_name from users where id = :id").param("id", inviterId)
                    .query(String.class).optional().orElse(null);
        String opener = inviter == null
                ? "You've been invited to join Listily, a place to share gift lists for holidays and birthdays."
                : inviter + " invited you to join Listily, a place to share gift lists for holidays and birthdays.";

        mailer.send(email, inviter == null ? "Your Listily invite" : inviter + " invited you to Listily", """
                Hi,

                %s
                %s
                Create your account here:

                %s

                This invite expires in 7 days.
                """.formatted(opener, reason == null ? "" : "\n" + reason + "\n", link));
        return new Issued(id, link);
    }
}
