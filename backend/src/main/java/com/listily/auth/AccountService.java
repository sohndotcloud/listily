package com.listily.auth;

import com.listily.auth.AuthDtos.AuthResponse;
import com.listily.auth.AuthDtos.InviteInfo;
import com.listily.auth.AuthDtos.UserDto;
import com.listily.common.ApiErrors;
import com.listily.common.Tokens;
import com.listily.config.AppProperties;
import com.listily.group.GroupService;
import com.listily.mail.Mailer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private static final String INVALID_LOGIN = "Invalid email or password";

    record UserRow(long id, String email, String displayName, String passwordHash) {
        UserDto dto() {
            return new UserDto(id, email, displayName);
        }
    }

    record InviteRow(long id, String email, String invitedBy) {}

    record ResetRow(long id, long userId) {}

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final Mailer mailer;
    private final AppProperties props;
    private final GroupService groups;
    /** Compared against when the email is unknown, so login timing doesn't reveal which emails exist. */
    private final String dummyHash;

    public AccountService(JdbcClient db, PasswordEncoder passwords, TokenService tokens, Mailer mailer,
                          AppProperties props, GroupService groups) {
        this.db = db;
        this.passwords = passwords;
        this.tokens = tokens;
        this.mailer = mailer;
        this.props = props;
        this.groups = groups;
        this.dummyHash = passwords.encode("not-a-real-password");
    }

    public AuthResponse login(String email, String password) {
        UserRow user = findByEmail(Tokens.normalizeEmail(email));
        if (user == null) {
            passwords.matches(password, dummyHash);
            throw ApiErrors.unauthorized(INVALID_LOGIN);
        }
        if (!passwords.matches(password, user.passwordHash())) {
            throw ApiErrors.unauthorized(INVALID_LOGIN);
        }
        return authFor(user);
    }

    public InviteInfo inviteInfo(String token) {
        InviteRow invite = findValidInvite(token, false);
        return new InviteInfo(invite.email(), invite.invitedBy());
    }

    @Transactional
    public AuthResponse register(String token, String displayName, String password) {
        InviteRow invite = findValidInvite(token, true);
        if (findByEmail(invite.email()) != null) {
            throw ApiErrors.conflict("An account with this email already exists. Try signing in instead.");
        }
        long id = db.sql("""
                        insert into users (email, display_name, password_hash)
                        values (:email, :name, :hash) returning id""")
                .param("email", invite.email())
                .param("name", displayName.trim())
                .param("hash", passwords.encode(password))
                .query(Long.class).single();

        // Join every group this address was invited to (not just the link that was clicked).
        int joined = db.sql("""
                        insert into group_members (group_id, user_id)
                        select distinct group_id, :id from invites
                        where email = :email and accepted_at is null and expires_at > now() and group_id is not null
                        on conflict do nothing""")
                .param("id", id).param("email", invite.email()).update();
        if (joined == 0) {
            // Everyone starts with a group of their own, so they have somewhere to invite people to.
            groups.createGroup(id, displayName.trim() + "'s group");
        }

        // Close every outstanding invite for this address, and attach lists already shared with it.
        db.sql("update invites set accepted_at = now() where email = :email and accepted_at is null")
                .param("email", invite.email()).update();
        db.sql("update list_shares set user_id = :id where email = :email and user_id is null")
                .param("id", id).param("email", invite.email()).update();

        return authFor(findById(id));
    }

    public void forgotPassword(String email) {
        UserRow user = findByEmail(Tokens.normalizeEmail(email));
        if (user == null) {
            return; // Same response either way, so this can't be used to probe for accounts.
        }
        String token = Tokens.newToken();
        db.sql("""
                        insert into password_resets (user_id, token_hash, expires_at)
                        values (:uid, :hash, now() + interval '1 hour')""")
                .param("uid", user.id()).param("hash", Tokens.hash(token)).update();
        mailer.send(user.email(), "Reset your Listily password", """
                Hi %s,

                Someone (hopefully you) asked to reset your Listily password. Choose a new one here:

                %s

                This link expires in 1 hour. If you didn't ask for this, you can ignore this email.
                """.formatted(user.displayName(), props.link("/reset/" + token)));
    }

    @Transactional
    public AuthResponse resetPassword(String token, String newPassword) {
        ResetRow reset = db.sql("""
                        select id, user_id from password_resets
                        where token_hash = :hash and used_at is null and expires_at > now()
                        for update""")
                .param("hash", Tokens.hash(token))
                .query(ResetRow.class).optional()
                .orElseThrow(() -> ApiErrors.notFound("This reset link is invalid or has expired"));
        db.sql("update users set password_hash = :hash where id = :id")
                .param("hash", passwords.encode(newPassword)).param("id", reset.userId()).update();
        db.sql("update password_resets set used_at = now() where user_id = :id and used_at is null")
                .param("id", reset.userId()).update();
        return authFor(findById(reset.userId()));
    }

    public UserDto me(long userId) {
        UserRow user = findById(userId);
        if (user == null) {
            throw ApiErrors.unauthorized("Account not found");
        }
        return user.dto();
    }

    public UserDto updateProfile(long userId, String displayName) {
        db.sql("update users set display_name = :name where id = :id")
                .param("name", displayName.trim()).param("id", userId).update();
        return me(userId);
    }

    public void changePassword(long userId, String current, String next) {
        UserRow user = findById(userId);
        if (user == null || !passwords.matches(current, user.passwordHash())) {
            throw ApiErrors.badRequest("Current password is incorrect");
        }
        db.sql("update users set password_hash = :hash where id = :id")
                .param("hash", passwords.encode(next)).param("id", userId).update();
    }

    private InviteRow findValidInvite(String token, boolean lock) {
        String sql = """
                select i.id, i.email, u.display_name as invited_by
                from invites i left join users u on u.id = i.invited_by
                where i.token_hash = :hash and i.accepted_at is null and i.expires_at > now()""";
        return db.sql(lock ? sql + " for update of i" : sql)
                .param("hash", Tokens.hash(token))
                .query(InviteRow.class).optional()
                .orElseThrow(() -> ApiErrors.notFound("This invite link is invalid or has expired"));
    }

    private AuthResponse authFor(UserRow user) {
        return new AuthResponse(tokens.issue(user.id(), user.email()), user.dto());
    }

    private UserRow findByEmail(String email) {
        return db.sql("select id, email, display_name, password_hash from users where email = :email")
                .param("email", email).query(UserRow.class).optional().orElse(null);
    }

    private UserRow findById(long id) {
        return db.sql("select id, email, display_name, password_hash from users where id = :id")
                .param("id", id).query(UserRow.class).optional().orElse(null);
    }
}
