-- Groups: everyone in a group can see each other's lists (unless a list is marked private)
-- and check off gifts on lists that aren't their own.
create table groups (
    id         bigserial primary key,
    name       varchar(80) not null,
    created_by bigint references users (id) on delete set null,
    created_at timestamptz not null default now()
);

create table group_members (
    group_id  bigint      not null references groups (id) on delete cascade,
    user_id   bigint      not null references users (id) on delete cascade,
    joined_at timestamptz not null default now(),
    primary key (group_id, user_id)
);
create index group_members_user_idx on group_members (user_id);

-- An invite can bring someone into a group; they join it when they sign up.
alter table invites add column group_id bigint references groups (id) on delete cascade;

-- Lists are visible to the owner's groups by default; private lists only to people shared with directly.
alter table gift_lists add column group_visible boolean not null default true;

-- Existing installs: put everyone who already has an account into one group so nothing disappears.
do $$
declare
    first_user bigint;
    gid        bigint;
begin
    select min(id) into first_user from users;
    if first_user is not null then
        insert into groups (name, created_by) values ('Family & friends', first_user) returning id into gid;
        insert into group_members (group_id, user_id) select gid, id from users;
    end if;
end $$;
