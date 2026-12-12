# Listily

Gift lists for holidays and birthdays. Make a list, share it with family and friends by email,
and let them quietly mark what they're getting. The list owner never sees who claimed what, so gifts stay a surprise.

- **Backend:** Java 21, Spring Boot 3.5, Spring Security (JWT bearer tokens), JDBC, Flyway
- **Frontend:** React 18, TypeScript, Vite, React Router
- **Database:** PostgreSQL

## Features

- **Invite-only accounts.** Nobody can sign up without an emailed invite link (valid 7 days, single use).
  Any member can invite people from the Account page, see who joined, and cancel pending invites.
- **Email-based account management.** Sign in with email + password, reset a forgotten password by email
  (1-hour link), change name and password.
- **Gift lists** tagged Holiday, Birthday, or Other, with an optional date (shown as a countdown) and a note for gift-givers.
- **Gift items** with link, price, notes, and priority (Must have / Would love / Nice to have).
- **Groups.** Everyone in a group (family, friends, …) sees each other's lists on the dashboard, grouped by person.
  Add people to a group by email from the Groups page: existing members join right away, anyone else gets an invite
  and joins when they sign up. A list can be marked private to hide it from groups. Someone who signs up without
  a group invite gets a group of their own.
- **Sharing.** Share a list with any email address, inside or outside your groups.
- **Product links.** Paste a link and the name, price and photo are filled in from the shop's page.
- **Gift chat.** Discuss any gift on someone else's list ("want to split it?"). The list's owner can't see it.
- **Shopping.** One page with everything you've checked off, grouped by person, with To buy / Bought / Wrapped
  progress, planned vs. spent totals, and an optional budget.
- **Secret Santa.** Start a gift exchange in a group (with a spending limit and date), let people opt in or out,
  then draw names. Everyone is emailed their person and only sees their own assignment.
- **Copy a list.** Turn last year's list into this year's; gifts come along, check-offs don't.
- **Reminders.** A week and a day before a list's date, everyone who can see it (not the owner) gets an email
  with how many gifts are still open. Runs daily at 9:00 (`REMINDERS_CRON`).
- **Rate limiting.** Per-IP limits on sign-in (10 per 5 min), password reset emails (5 per 15 min),
  signup, invite lookups and link lookups (30 per min). Over the limit gets HTTP 429 with `Retry-After`.
- **Dashboard search** across list titles and people, and past lists tucked into their own section. If the person isn't a member yet, they get an invite
  and the list is waiting for them when they sign up.
- **Checking off.** On anyone else's list you can check off what you're getting; others see who's on it so nobody
  doubles up. The list's owner never sees what's been checked off.

## Running locally

You need Java 21, Maven, Node 20+, and PostgreSQL.

### 1. Database

```bash
createdb listily
```

The app connects as `listily` / `listily` by default. Point it elsewhere with `DB_URL`, `DB_USER`, `DB_PASSWORD`.
Flyway creates the tables on first start.

### 2. Backend (port 8080)

```bash
cd backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # macOS; any JDK 21+ works
ADMIN_EMAIL=you@example.com DB_USER=$(whoami) DB_PASSWORD= mvn spring-boot:run
```

With no users in the database, startup creates an invite for `ADMIN_EMAIL` and prints the link in the log.
Open it to create the first account, then invite everyone else from the app.

Without SMTP configured, **every email is printed to the backend log** instead of being sent,
so you can copy invite and reset links from there. The app also shows each new invite link once so you can send it yourself.

### 3. Frontend (port 5173)

```bash
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. Vite proxies `/api` to the backend.

## Running with Docker

```bash
ADMIN_EMAIL=you@example.com docker compose up --build
```

- App: http://localhost:8080
- Mailpit inbox (all outgoing mail lands here): http://localhost:8025

The first-account invite email shows up in Mailpit.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/listily` | JDBC URL |
| `DB_USER` / `DB_PASSWORD` | `listily` / `listily` | Database credentials |
| `APP_BASE_URL` | `http://localhost:5173` | Public URL of the UI, used in email links |
| `JWT_SECRET` | dev value | HMAC key for login tokens, 32+ characters. **Set this in production.** |
| `JWT_TTL_HOURS` | `168` | How long a sign-in lasts |
| `ADMIN_EMAIL` | (none) | Gets the first invite when the database has no users |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | (none) | SMTP server. Unset = emails go to the log |
| `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE` | (none) | Set `true` for most hosted SMTP providers |
| `REMINDERS_CRON` | `0 0 9 * * *` | When reminder emails go out (Spring cron, with seconds) |
| `MAIL_FROM` | `Listily <no-reply@listily.local>` | From address |

## API overview

All endpoints are under `/api`. Everything except `/api/auth/**` needs `Authorization: Bearer <token>`.
Errors come back as `{ "message": "..." }`.

| Method | Path | |
| --- | --- | --- |
| POST | `/auth/login` | `{email, password}` → `{token, user}` |
| GET | `/auth/invites/{token}` | Check an invite link |
| GET | `/link-preview?url=` | Read name and price from a product page |
| POST | `/auth/register` | `{token, displayName, password}` → `{token, user}` |
| POST | `/auth/forgot-password` | `{email}` (always 204) |
| POST | `/auth/reset-password` | `{token, password}` → `{token, user}` |
| GET / PATCH | `/me` | Profile |
| POST | `/me/password` | `{currentPassword, newPassword}` |
| GET / POST | `/invites` | List / send invites |
| DELETE | `/invites/{id}` | Cancel a pending invite |
| GET / POST | `/lists` | Your lists and lists shared with you / create |
| GET / PUT / DELETE | `/lists/{id}` | |
| POST | `/lists/{id}/items` | Add a gift |
| PUT / DELETE | `/lists/{id}/items/{itemId}` | |
| POST / DELETE | `/lists/{id}/items/{itemId}/claim` | Check off / uncheck (not the owner) |
| PUT | `/lists/{id}/items/{itemId}/status` | `{status: CLAIMED / BOUGHT / WRAPPED}` for a gift you checked off |
| GET / POST | `/lists/{id}/items/{itemId}/comments` | Gift chat (not for the owner) |
| DELETE | `/lists/{id}/items/{itemId}/comments/{commentId}` | Delete your message |
| POST | `/lists/{id}/copy` | `{title, eventDate}` → new list with the same gifts |
| GET | `/shopping` | Everything you've checked off, plus your budget |
| PUT | `/shopping/budget` | `{budget}` |
| GET | `/exchanges` | Secret Santa exchanges in your groups, with your assignment |
| POST | `/groups/{id}/exchanges` | `{name, budget, exchangeDate}` |
| POST / DELETE | `/exchanges/{id}/participants/me` | Opt in / out before the draw |
| POST | `/exchanges/{id}/draw` | Draw names (creator, 3+ people) |
| DELETE | `/exchanges/{id}` | Delete (creator) |
| GET / POST | `/lists/{id}/shares` | Who it's shared with / share by email |
| DELETE | `/lists/{id}/shares/{shareId}` | Unshare |
| DELETE | `/lists/{id}/membership` | Remove a shared list from your dashboard |
| GET / POST | `/groups` | Your groups with members and pending invites / create |
| PATCH | `/groups/{id}` | Rename |
| POST | `/groups/{id}/members` | `{email}`: adds an existing user or emails an invite |
| DELETE | `/groups/{id}/members/{userId}` | Leave (yourself) or remove (group creator) |
| DELETE | `/groups/{id}/invites/{inviteId}` | Cancel a pending group invite |

## Production notes

- Set a long random `JWT_SECRET` and serve over HTTPS.
- Login tokens live in `localStorage` and stay valid until they expire; changing a password doesn't sign out other devices.
- There's no rate limiting on login, invite, or password-reset endpoints yet. Put it behind a proxy that does, or add it before going public.
