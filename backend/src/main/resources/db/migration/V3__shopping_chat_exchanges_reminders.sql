-- Product photo, read from the link when the gift is added.
alter table gift_items add column image_url varchar(2000);

-- Progress on a gift you've checked off: null (just checked off), BOUGHT, WRAPPED. Only the checker sees it.
alter table gift_items add column purchase_status varchar(10)
    check (purchase_status in ('BOUGHT', 'WRAPPED'));

-- Optional personal spending budget, shown on the shopping page.
alter table users add column gift_budget numeric(10, 2);

-- Comments on a gift. Visible to everyone who can see the list EXCEPT its owner, so people can coordinate.
create table item_comments (
    id         bigserial primary key,
    item_id    bigint      not null references gift_items (id) on delete cascade,
    user_id    bigint      not null references users (id) on delete cascade,
    body       text        not null,
    created_at timestamptz not null default now()
);
create index item_comments_item_idx on item_comments (item_id);

-- Secret Santa style gift exchanges inside a group.
create table exchanges (
    id            bigserial primary key,
    group_id      bigint       not null references groups (id) on delete cascade,
    name          varchar(80)  not null,
    budget        numeric(10, 2),
    exchange_date date,
    created_by    bigint references users (id) on delete set null,
    drawn_at      timestamptz,
    created_at    timestamptz  not null default now()
);
create index exchanges_group_idx on exchanges (group_id);

create table exchange_participants (
    exchange_id  bigint not null references exchanges (id) on delete cascade,
    user_id      bigint not null references users (id) on delete cascade,
    recipient_id bigint references users (id) on delete set null,
    primary key (exchange_id, user_id)
);

-- Reminder emails already sent, so each person gets each reminder once.
create table reminder_log (
    list_id bigint      not null references gift_lists (id) on delete cascade,
    user_id bigint      not null references users (id) on delete cascade,
    kind    varchar(10) not null,
    sent_at timestamptz not null default now(),
    primary key (list_id, user_id, kind)
);
