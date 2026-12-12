package com.listily.group;

import com.listily.common.ApiErrors;
import com.listily.common.Tokens;
import com.listily.config.AppProperties;
import com.listily.invite.InviteService;
import com.listily.mail.Mailer;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Groups are the circles people share with: everyone in a group sees the others' lists
 * and can check off gifts on them. A person can be in several groups (family, friends, work).
 */
@Service
public class GroupService {

    public record MemberDto(long id, String displayName, String email, boolean creator, long listCount) {}

    public record PendingDto(long inviteId, String email, OffsetDateTime expiresAt) {}

    public record GroupDto(long id, String name, boolean creator, List<MemberDto> members, List<PendingDto> pending) {}

    /** Exactly one of member / pending is set. inviteLink is set when an invite was emailed. */
    public record AddResult(MemberDto member, PendingDto pending, String inviteLink) {}

    record GroupRow(long id, String name, Long createdBy) {}

    record MemberRow(long groupId, long id, String displayName, String email, long listCount) {}

    record PendingRow(long groupId, long inviteId, String email, OffsetDateTime expiresAt) {}

    record UserRef(long id, String displayName, String email) {}

    private final JdbcClient db;
    private final InviteService invites;
    private final Mailer mailer;
    private final AppProperties props;

    public GroupService(JdbcClient db, InviteService invites, Mailer mailer, AppProperties props) {
        this.db = db;
        this.invites = invites;
        this.mailer = mailer;
        this.props = props;
    }

    public List<GroupDto> myGroups(long uid) {
        List<GroupRow> groups = db.sql("""
                        select g.id, g.name, g.created_by from groups g
                        join group_members m on m.group_id = g.id and m.user_id = :uid
                        order by g.created_at""")
                .param("uid", uid).query(GroupRow.class).list();
        if (groups.isEmpty()) return List.of();
        List<Long> ids = groups.stream().map(GroupRow::id).toList();

        Map<Long, List<MemberRow>> members = db.sql("""
                        select m.group_id, u.id, u.display_name, u.email,
                               (select count(*) from gift_lists l where l.owner_id = u.id and l.group_visible) as list_count
                        from group_members m join users u on u.id = m.user_id
                        where m.group_id in (:ids)
                        order by u.display_name""")
                .param("ids", ids).query(MemberRow.class).list()
                .stream().collect(Collectors.groupingBy(MemberRow::groupId));

        Map<Long, List<PendingRow>> pending = db.sql("""
                        select group_id, id as invite_id, email, expires_at from invites
                        where group_id in (:ids) and accepted_at is null and expires_at > now()
                        order by created_at""")
                .param("ids", ids).query(PendingRow.class).list()
                .stream().collect(Collectors.groupingBy(PendingRow::groupId));

        return groups.stream().map(g -> new GroupDto(
                g.id(), g.name(), g.createdBy() != null && g.createdBy() == uid,
                members.getOrDefault(g.id(), List.of()).stream()
                        .map(m -> new MemberDto(m.id(), m.displayName(), m.email(),
                                g.createdBy() != null && g.createdBy() == m.id(), m.listCount()))
                        .toList(),
                pending.getOrDefault(g.id(), List.of()).stream()
                        .map(p -> new PendingDto(p.inviteId(), p.email(), p.expiresAt()))
                        .toList()))
                .toList();
    }

    @Transactional
    public GroupDto create(long uid, String name) {
        long id = createGroup(uid, name.trim());
        return find(uid, id);
    }

    /** Also used when someone signs up without being invited into a group. */
    public long createGroup(long uid, String name) {
        long id = db.sql("insert into groups (name, created_by) values (:name, :uid) returning id")
                .param("name", name).param("uid", uid).query(Long.class).single();
        db.sql("insert into group_members (group_id, user_id) values (:gid, :uid)")
                .param("gid", id).param("uid", uid).update();
        return id;
    }

    public GroupDto rename(long uid, long groupId, String name) {
        requireMember(uid, groupId);
        db.sql("update groups set name = :name where id = :id").param("name", name.trim()).param("id", groupId).update();
        return find(uid, groupId);
    }

    @Transactional
    public AddResult addMember(long uid, long groupId, String rawEmail) {
        GroupRow group = requireMember(uid, groupId);
        String email = Tokens.normalizeEmail(rawEmail);
        String inviterName = db.sql("select display_name from users where id = :id").param("id", uid)
                .query(String.class).single();

        UserRef existing = db.sql("select id, display_name, email from users where email = :email")
                .param("email", email).query(UserRef.class).optional().orElse(null);

        if (existing != null) {
            int added = db.sql("""
                            insert into group_members (group_id, user_id) values (:gid, :uid)
                            on conflict do nothing""")
                    .param("gid", groupId).param("uid", existing.id()).update();
            if (added == 0) {
                throw ApiErrors.conflict(existing.displayName() + " is already in " + group.name());
            }
            mailer.send(email, inviterName + " added you to " + group.name() + " on Listily", """
                    Hi %s,

                    %s added you to the group "%s" on Listily. You can now see everyone's gift lists \
                    in the group and check off what you're getting.

                    %s
                    """.formatted(existing.displayName(), inviterName, group.name(), props.link("/groups")));
            long lists = db.sql("select count(*) from gift_lists where owner_id = :id and group_visible")
                    .param("id", existing.id()).query(Long.class).single();
            return new AddResult(new MemberDto(existing.id(), existing.displayName(), existing.email(), false, lists),
                    null, null);
        }

        boolean alreadyInvited = db.sql("""
                        select count(*) from invites
                        where group_id = :gid and email = :email and accepted_at is null and expires_at > now()""")
                .param("gid", groupId).param("email", email).query(Long.class).single() > 0;
        if (alreadyInvited) {
            // Replace the old invite so the person gets a fresh link.
            db.sql("delete from invites where group_id = :gid and email = :email and accepted_at is null")
                    .param("gid", groupId).param("email", email).update();
        }
        InviteService.Issued issued = invites.issue(uid, email, groupId,
                "You'll join the group \"" + group.name() + "\", where everyone shares their gift lists.");
        OffsetDateTime expires = db.sql("select expires_at from invites where id = :id").param("id", issued.id())
                .query(OffsetDateTime.class).single();
        return new AddResult(null, new PendingDto(issued.id(), email, expires), issued.link());
    }

    /** Removing yourself = leaving. Removing someone else is for the group's creator. */
    @Transactional
    public void removeMember(long uid, long groupId, long memberId) {
        GroupRow group = requireMember(uid, groupId);
        if (memberId != uid && (group.createdBy() == null || group.createdBy() != uid)) {
            throw ApiErrors.forbidden("Only the person who made this group can remove members");
        }
        int removed = db.sql("delete from group_members where group_id = :gid and user_id = :uid")
                .param("gid", groupId).param("uid", memberId).update();
        if (removed == 0) {
            throw ApiErrors.notFound("Member not found");
        }
        long left = db.sql("select count(*) from group_members where group_id = :gid")
                .param("gid", groupId).query(Long.class).single();
        if (left == 0) {
            db.sql("delete from groups where id = :gid").param("gid", groupId).update();
        }
    }

    public void cancelInvite(long uid, long groupId, long inviteId) {
        requireMember(uid, groupId);
        int deleted = db.sql("delete from invites where id = :id and group_id = :gid and accepted_at is null")
                .param("id", inviteId).param("gid", groupId).update();
        if (deleted == 0) {
            throw ApiErrors.notFound("Invite not found");
        }
    }

    private GroupDto find(long uid, long groupId) {
        return myGroups(uid).stream().filter(g -> g.id() == groupId).findFirst()
                .orElseThrow(() -> ApiErrors.notFound("Group not found"));
    }

    private GroupRow requireMember(long uid, long groupId) {
        return db.sql("""
                        select g.id, g.name, g.created_by from groups g
                        join group_members m on m.group_id = g.id and m.user_id = :uid
                        where g.id = :gid""")
                .param("uid", uid).param("gid", groupId).query(GroupRow.class).optional()
                .orElseThrow(() -> ApiErrors.notFound("Group not found"));
    }
}
