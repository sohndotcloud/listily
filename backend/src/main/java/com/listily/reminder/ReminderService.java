package com.listily.reminder;

import com.listily.config.AppProperties;
import com.listily.mail.Mailer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Emails a nudge a week and a day before a list's date to everyone who can see the list — never its owner.
 * reminder_log makes each reminder go out once per person, even if the job runs more than once a day.
 */
@Service
public class ReminderService {
    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    record Due(long listId, String title, String kind, LocalDate eventDate, String ownerName,
               long userId, String email, String displayName, long openCount, long mineCount) {}

    private final JdbcClient db;
    private final Mailer mailer;
    private final AppProperties props;

    public ReminderService(JdbcClient db, Mailer mailer, AppProperties props) {
        this.db = db;
        this.mailer = mailer;
        this.props = props;
    }

    @Scheduled(cron = "${app.reminders-cron}")
    public void sendDueReminders() {
        List<Due> due = db.sql("""
                        with due as (
                            select l.id, l.title, l.owner_id, l.event_date, l.group_visible,
                                   case when l.event_date = current_date + 7 then 'WEEK' else 'DAY' end as kind
                            from gift_lists l
                            where l.event_date in (current_date + 7, current_date + 1)
                        )
                        select d.id as list_id, d.title, d.kind, d.event_date, o.display_name as owner_name,
                               u.id as user_id, u.email, u.display_name,
                               (select count(*) from gift_items i where i.list_id = d.id and i.claimed_by is null) as open_count,
                               (select count(*) from gift_items i where i.list_id = d.id and i.claimed_by = u.id) as mine_count
                        from due d
                        join users o on o.id = d.owner_id
                        join users u on u.id <> d.owner_id and (
                            exists (select 1 from list_shares s where s.list_id = d.id and s.user_id = u.id)
                            or (d.group_visible and exists (
                                select 1 from group_members a join group_members b on a.group_id = b.group_id
                                where a.user_id = u.id and b.user_id = d.owner_id)))""")
                .query(Due.class).list();

        int sent = 0;
        for (Due d : due) {
            int fresh = db.sql("""
                            insert into reminder_log (list_id, user_id, kind) values (:list, :user, :kind)
                            on conflict do nothing""")
                    .param("list", d.listId()).param("user", d.userId()).param("kind", d.kind()).update();
            if (fresh == 0) continue;

            String when = d.kind().equals("WEEK") ? "in one week" : "tomorrow";
            String status = d.mineCount() > 0
                    ? "You've checked off " + d.mineCount() + (d.mineCount() == 1 ? " gift" : " gifts") + " on it."
                    : "You haven't checked anything off yet.";
            String open = d.openCount() == 0 ? "Every gift on the list has been taken."
                    : d.openCount() + (d.openCount() == 1 ? " gift is" : " gifts are") + " still up for grabs.";
            // "Sam's birthday" already names the person; "Christmas 2026" doesn't.
            String subject = d.title().toLowerCase().contains(d.ownerName().toLowerCase())
                    ? d.title() + " is " + when
                    : d.ownerName() + "'s " + d.title() + " is " + when;
            mailer.send(d.email(), subject, """
                    Hi %s,

                    A heads-up: %s's list "%s" is for %s, %s.

                    %s %s

                    %s
                    """.formatted(d.displayName(), d.ownerName(), d.title(),
                    d.eventDate().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), when,
                    status, open, props.link("/lists/" + d.listId())));
            sent++;
        }
        if (sent > 0) log.info("Sent {} event reminder email(s)", sent);
    }
}
