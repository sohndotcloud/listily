package com.listily.invite;

import com.listily.common.Tokens;
import com.listily.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Signup is invite-only, so the very first account needs an invite created at startup. */
@Component
public class BootstrapInvite implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapInvite.class);

    private final JdbcClient db;
    private final InviteService invites;
    private final AppProperties props;

    public BootstrapInvite(JdbcClient db, InviteService invites, AppProperties props) {
        this.db = db;
        this.invites = invites;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        long users = db.sql("select count(*) from users").query(Long.class).single();
        if (users > 0) {
            return;
        }
        String email = Tokens.normalizeEmail(props.adminEmail());
        if (email == null || email.isBlank()) {
            log.warn("No users exist yet. Set ADMIN_EMAIL=you@example.com and restart to get the first invite link.");
            return;
        }
        var issued = invites.issue(null, email, null, null);
        log.info("No users exist yet. First-account invite for {}: {}", email, issued.link());
    }
}
