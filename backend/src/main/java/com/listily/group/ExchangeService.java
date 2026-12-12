package com.listily.group;

import com.listily.common.ApiErrors;
import com.listily.config.AppProperties;
import com.listily.list.ListDtos.GiftListDto;
import com.listily.list.ListService;
import com.listily.mail.Mailer;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Secret Santa: everyone in the exchange is secretly assigned one other person to buy for.
 * Each participant only ever sees their own assignment.
 */
@Service
public class ExchangeService {

    public record ListRef(long id, String title, String occasion) {}

    public record Recipient(long id, String displayName, List<ListRef> lists) {}

    public record ExchangeDto(long id, long groupId, String groupName, String name, BigDecimal budget,
                              LocalDate exchangeDate, boolean drawn, boolean creator, boolean joined,
                              List<String> participants, Recipient recipient) {}

    record ExchangeRow(long id, long groupId, String groupName, String name, BigDecimal budget,
                       LocalDate exchangeDate, OffsetDateTime drawnAt, Long createdBy) {}

    record ParticipantRow(long exchangeId, long userId, String displayName, Long recipientId, String recipientName) {}

    record Person(long id, String displayName, String email) {}

    private static final SecureRandom RNG = new SecureRandom();
    private static final String SELECT = """
            select e.id, e.group_id, g.name as group_name, e.name, e.budget, e.exchange_date, e.drawn_at, e.created_by
            from exchanges e join groups g on g.id = e.group_id
            join group_members m on m.group_id = e.group_id and m.user_id = :uid
            """;

    private final JdbcClient db;
    private final ListService lists;
    private final Mailer mailer;
    private final AppProperties props;

    public ExchangeService(JdbcClient db, ListService lists, Mailer mailer, AppProperties props) {
        this.db = db;
        this.lists = lists;
        this.mailer = mailer;
        this.props = props;
    }

    public List<ExchangeDto> mine(long uid) {
        List<ExchangeRow> rows = db.sql(SELECT + "order by e.exchange_date nulls last, e.created_at desc")
                .param("uid", uid).query(ExchangeRow.class).list();
        if (rows.isEmpty()) return List.of();
        Map<Long, List<ParticipantRow>> participants = participants(rows.stream().map(ExchangeRow::id).toList());
        List<GiftListDto> visible = lists.visibleLists(uid);
        return rows.stream().map(r -> dto(uid, r, participants.getOrDefault(r.id(), List.of()), visible)).toList();
    }

    @Transactional
    public ExchangeDto create(long uid, long groupId, String name, BigDecimal budget, LocalDate date) {
        boolean member = db.sql("select count(*) from group_members where group_id = :g and user_id = :u")
                .param("g", groupId).param("u", uid).query(Long.class).single() > 0;
        if (!member) throw ApiErrors.notFound("Group not found");
        long id = db.sql("""
                        insert into exchanges (group_id, name, budget, exchange_date, created_by)
                        values (:g, :name, :budget, :date, :uid) returning id""")
                .param("g", groupId).param("name", name.trim()).param("budget", budget)
                .param("date", date).param("uid", uid).query(Long.class).single();
        // Everyone in the group starts in; people can opt out before names are drawn.
        db.sql("insert into exchange_participants (exchange_id, user_id) select :id, user_id from group_members where group_id = :g")
                .param("id", id).param("g", groupId).update();
        return find(uid, id);
    }

    public ExchangeDto setJoined(long uid, long exchangeId, boolean joined) {
        ExchangeRow e = require(uid, exchangeId);
        if (e.drawnAt() != null) throw ApiErrors.conflict("Names have already been drawn");
        if (joined) {
            db.sql("insert into exchange_participants (exchange_id, user_id) values (:id, :uid) on conflict do nothing")
                    .param("id", exchangeId).param("uid", uid).update();
        } else {
            db.sql("delete from exchange_participants where exchange_id = :id and user_id = :uid")
                    .param("id", exchangeId).param("uid", uid).update();
        }
        return find(uid, exchangeId);
    }

    /** Shuffles participants into one big circle, so nobody draws themselves and everyone gives and gets once. */
    @Transactional
    public ExchangeDto draw(long uid, long exchangeId) {
        ExchangeRow e = require(uid, exchangeId);
        requireCreator(uid, e);
        if (e.drawnAt() != null) throw ApiErrors.conflict("Names have already been drawn");
        List<Person> people = new ArrayList<>(db.sql("""
                        select u.id, u.display_name, u.email from exchange_participants p
                        join users u on u.id = p.user_id where p.exchange_id = :id""")
                .param("id", exchangeId).query(Person.class).list());
        if (people.size() < 3) {
            throw ApiErrors.badRequest("You need at least 3 people to draw names (otherwise it's not much of a secret)");
        }
        Collections.shuffle(people, RNG);
        for (int i = 0; i < people.size(); i++) {
            Person giver = people.get(i);
            Person recipient = people.get((i + 1) % people.size());
            db.sql("update exchange_participants set recipient_id = :r where exchange_id = :id and user_id = :u")
                    .param("r", recipient.id()).param("id", exchangeId).param("u", giver.id()).update();
        }
        db.sql("update exchanges set drawn_at = now() where id = :id").param("id", exchangeId).update();

        for (int i = 0; i < people.size(); i++) {
            Person giver = people.get(i);
            Person recipient = people.get((i + 1) % people.size());
            StringBuilder details = new StringBuilder();
            if (e.budget() != null) details.append("Budget: $").append(e.budget().toPlainString()).append('\n');
            if (e.exchangeDate() != null) {
                details.append("Exchange day: ")
                        .append(e.exchangeDate().format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))).append('\n');
            }
            mailer.send(giver.email(), "Your Secret Santa for " + e.name(), """
                    Hi %s,

                    Names have been drawn for "%s" in %s. You're getting a gift for:

                        %s

                    %s
                    Keep it secret! See their lists here: %s
                    """.formatted(giver.displayName(), e.name(), e.groupName(), recipient.displayName(),
                    details, props.link("/secret-santa")));
        }
        return find(uid, exchangeId);
    }

    public void delete(long uid, long exchangeId) {
        ExchangeRow e = require(uid, exchangeId);
        requireCreator(uid, e);
        db.sql("delete from exchanges where id = :id").param("id", exchangeId).update();
    }

    private ExchangeDto dto(long uid, ExchangeRow r, List<ParticipantRow> ps, List<GiftListDto> visible) {
        ParticipantRow me = ps.stream().filter(p -> p.userId() == uid).findFirst().orElse(null);
        Recipient recipient = null;
        if (me != null && me.recipientId() != null) {
            List<ListRef> theirLists = visible.stream()
                    .filter(l -> l.ownerId() == me.recipientId())
                    .map(l -> new ListRef(l.id(), l.title(), l.occasion().name()))
                    .toList();
            recipient = new Recipient(me.recipientId(), me.recipientName(), theirLists);
        }
        return new ExchangeDto(r.id(), r.groupId(), r.groupName(), r.name(), r.budget(), r.exchangeDate(),
                r.drawnAt() != null, r.createdBy() != null && r.createdBy() == uid, me != null,
                ps.stream().map(ParticipantRow::displayName).sorted().toList(), recipient);
    }

    private Map<Long, List<ParticipantRow>> participants(List<Long> ids) {
        return db.sql("""
                        select p.exchange_id, p.user_id, u.display_name, p.recipient_id, r.display_name as recipient_name
                        from exchange_participants p
                        join users u on u.id = p.user_id
                        left join users r on r.id = p.recipient_id
                        where p.exchange_id in (:ids)""")
                .param("ids", ids).query(ParticipantRow.class).list()
                .stream().collect(Collectors.groupingBy(ParticipantRow::exchangeId));
    }

    private ExchangeDto find(long uid, long id) {
        ExchangeRow r = require(uid, id);
        return dto(uid, r, participants(List.of(id)).getOrDefault(id, List.of()), lists.visibleLists(uid));
    }

    private ExchangeRow require(long uid, long id) {
        return db.sql(SELECT + "where e.id = :id").param("uid", uid).param("id", id)
                .query(ExchangeRow.class).optional()
                .orElseThrow(() -> ApiErrors.notFound("Exchange not found"));
    }

    private static void requireCreator(long uid, ExchangeRow e) {
        if (e.createdBy() == null || e.createdBy() != uid) {
            throw ApiErrors.forbidden("Only the person who set up this exchange can do that");
        }
    }
}
