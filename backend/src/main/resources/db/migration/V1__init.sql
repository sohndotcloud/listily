create table users (
    id            bigserial primary key,
    email         varchar(320) not null unique,
    display_name  varchar(100) not null,
    password_hash varchar(100) not null,
    created_at    timestamptz  not null default now()
);

-- Invite and reset tokens are stored as SHA-256 hashes; the raw token only lives in the emailed link.
create table invites (
    id          bigserial primary key,
    email       varchar(320) not null,
    token_hash  char(64)     not null unique,
    invited_by  bigint references users (id) on delete set null,
    created_at  timestamptz  not null default now(),
    expires_at  timestamptz  not null,
    accepted_at timestamptz
);
create index invites_email_idx on invites (email);
create index invites_invited_by_idx on invites (invited_by);

create table password_resets (
    id         bigserial primary key,
    user_id    bigint      not null references users (id) on delete cascade,
    token_hash char(64)    not null unique,
    expires_at timestamptz not null,
    used_at    timestamptz
);

create table gift_lists (
    id          bigserial primary key,
    owner_id    bigint       not null references users (id) on delete cascade,
    title       varchar(120) not null,
    occasion    varchar(20)  not null check (occasion in ('HOLIDAY', 'BIRTHDAY', 'OTHER')),
    event_date  date,
    description text,
    created_at  timestamptz  not null default now()
);
create index gift_lists_owner_idx on gift_lists (owner_id);

create table gift_items (
    id         bigserial primary key,
    list_id    bigint        not null references gift_lists (id) on delete cascade,
    name       varchar(200)  not null,
    url        varchar(2000),
    price      numeric(10, 2),
    notes      text,
    priority   smallint      not null default 2 check (priority between 1 and 3),
    claimed_by bigint references users (id) on delete set null,
    claimed_at timestamptz,
    created_at timestamptz   not null default now()
);
create index gift_items_list_idx on gift_items (list_id);

-- A share points at an email. user_id is filled in once that person has an account,
-- so lists can be shared with people who haven't signed up yet.
create table list_shares (
    id         bigserial primary key,
    list_id    bigint       not null references gift_lists (id) on delete cascade,
    email      varchar(320) not null,
    user_id    bigint references users (id) on delete cascade,
    created_at timestamptz  not null default now(),
    unique (list_id, email)
);
create index list_shares_user_idx on list_shares (user_id);
create index list_shares_email_idx on list_shares (email);
