# CareerAI – CV Analyzer

A web app for job seekers. It compares a CV with a job advertisement, shows
which requirements are met and which are missing, and writes a cover letter
that uses only facts from the CV the user has confirmed.

## What it does

- **CV profile** – upload a PDF; the AI extracts a structured profile, which
  the user reviews, edits and confirms.
- **Match analysis** – met and missing requirements with evidence from the CV.
  The score is calculated with fixed rules in Java, not by the AI.
- **Requirement extractor** – lists the requirements of a job ad (required /
  optional); every requirement must quote the ad word for word.
- **Cover letter** (German / English) – from the confirmed profile only. Word
  rules and an AI fact check find statements the profile does not support;
  flagged sentences are corrected one by one, the rest is shown as hints.

## Stack

Java 17, Spring Boot 4, Spring Security (session login, CSRF), PostgreSQL 17,
Flyway, PDFBox · React 19, Vite · LLM API (Groq, OpenAI-compatible) behind
one client class (`LlmChatClient`) · JUnit 5, Mockito, Testcontainers,
embedded PostgreSQL · Docker, nginx, GitHub Actions.

## Run everything with Docker

```bash
cp .env.example .env      # then set DB_PASSWORD and LLM_API_KEY
docker compose up --build
```

Open http://localhost:3000. nginx serves the frontend and forwards `/api` to
the backend, so the browser talks to a single origin. The backend is not
published on a port of its own.

| Variable | Purpose |
|---|---|
| `DB_PASSWORD` | Password of the PostgreSQL user `cv_user` |
| `LLM_API_KEY` | API key of the AI provider |
| `SESSION_COOKIE_SECURE` | `true` as soon as the app runs behind HTTPS |
| `APP_ORIGIN` | Address users open, default `http://localhost:3000` |
| `REGISTRATION_INVITE_CODE` | Closed beta: only people with this code can register. Empty: open registration |

`.env` is in `.gitignore`; secrets never go into the repository or the images.

The per-IP login limit counts the address that nginx sees. When another reverse
proxy (Caddy, Traefik, a load balancer) runs in front of it, enable the
`set_real_ip_from` lines in `frontend/nginx.conf` for that proxy's address;
otherwise all visitors share one login limit.

## Hosting on Fly.io with Neon (no own machine)

The app runs on one small Fly.io machine in Frankfurt; the database is a
free Neon Postgres, also in Frankfurt. `Dockerfile.fly` builds a single
image in which Spring Boot serves the page and the API itself (no nginx).
The compose setup below stays available for running on your own machine.

Cost: Fly's Free plan includes 5 US dollars of usage a month; one
`shared-cpu-1x` machine with 512 MB stays below that. Usage above it is
billed (Pay As You Go), so check the usage page in the Fly dashboard now
and then. Neon's Free plan costs nothing; its database sleeps after
5 minutes without queries and wakes on the next one.

### 1. Database on Neon

1. Create a project on neon.com: region *AWS Europe Central 1 (Frankfurt)*,
   Postgres 17.
2. Under *Connect*, turn **off** *Connection pooling* (Flyway needs a direct
   connection) and note host, database, user and password.
3. The JDBC URL is `jdbc:postgresql://<host>/<database>?sslmode=require`.

Flyway creates the tables on the first start. To take your current data
along, restore a dump from the compose setup into Neon once:
`pg_restore --no-owner --clean --if-exists -d "<neon connection string>" careerai.dump`.

### 2. App on Fly.io

```bash
# Install flyctl: https://fly.io/docs/flyctl/install/ , then
fly auth login
fly apps create <your-app-name>      # e.g. careerai-yourname
```

Set `app = "<your-app-name>"` in `fly.toml`. Then store the settings as
secrets (they never go into the repo or the image):

```bash
fly secrets set \
  DB_URL="jdbc:postgresql://<host>/<database>?sslmode=require" \
  DB_USER="<user>" DB_PASSWORD="<password>" \
  LLM_API_KEY="<groq key>" \
  REGISTRATION_INVITE_CODE="<invite code>" \
  CORS_ALLOWED_ORIGINS="https://<your-app-name>.fly.dev" \
  APP_PUBLIC_URL="https://<your-app-name>.fly.dev"
fly deploy
```

Optional: `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`,
`MAIL_FROM` for password reset mails, and `LLM_REFINE_MODEL`.

The app is then at `https://<your-app-name>.fly.dev`. Useful commands:
`fly logs` (log), `fly status` (machine), `fly deploy` (after a `git pull`).

Notes:
- `fly.toml` keeps exactly one machine always on: sessions and rate limits
  live in memory, and a sleeping machine would make the first visitor wait.
- The pool settings in `fly.toml` let Neon sleep when nobody uses the app;
  the health check (`/api/health`) does not touch the database.
- If the JDBC driver cannot reach Neon (an "endpoint ID" error), append
  `&options=endpoint%3D<endpoint-id>` to `DB_URL`; the endpoint ID is the
  first part of the host name (`ep-...`).

## Closed beta over the internet

For a few testers, without a server: the app runs on your machine and a
tunnel publishes it over https, without an open router port. Two ways:

| Profile  | Address | Needs |
| -------- | ------- | ----- |
| `funnel` | fixed: `https://careerai.<your-tailnet>.ts.net` | free Tailscale account |
| `beta`   | random `https://….trycloudflare.com`, new on every start | nothing |

For both, set in `.env`: `REGISTRATION_INVITE_CODE` (only people with the
code can register) and `SESSION_COOKIE_SECURE=true`.

### Fixed address with Tailscale Funnel

Once, in the [Tailscale admin console](https://login.tailscale.com/admin):

1. **DNS:** MagicDNS on, and *HTTPS Certificates* enabled. Here you also see
   your tailnet name (the `….ts.net` part of the address); you can swap it once
   for a generated "fun name".
2. **Access controls:** the policy must give the node attribute `funnel`, e.g.
   `"nodeAttrs": [{"target": ["autogroup:member"], "attr": ["funnel"]}]`.
   New tailnets often have it already.
3. **Settings → Keys:** generate an auth key (not reusable, not ephemeral) and
   put it into `.env` as `TS_AUTHKEY`. Do not share it.

Then:

```bash
docker compose --profile funnel up -d --build
docker compose logs funnel     # shows the login and any setup problem
```

The app is at `https://careerai.<your-tailnet>.ts.net`. The first request
can take a few seconds while Tailscale gets the certificate. In the admin
console under **Machines**, turn off *key expiry* for `careerai`; otherwise
the machine logs out after a few months. The auth key is needed only for the
first start: the login stays in the `tailscale_state` volume.

### Password reset by e-mail

"Forgot your password?" on the login page mails a one-time link (valid for
one hour). Logged-in users change their password under **Account**. For the
mails, set in `.env`:

- `APP_ORIGIN`: the address testers open, e.g. `https://careerai.<your-tailnet>.ts.net`.
  The link in the mail points there.
- `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`: an SMTP
  account. Two free options:
  - **Brevo:** host `smtp-relay.brevo.com`, port `587`. Username and password
    are the SMTP login and an SMTP key from *SMTP & API* in Brevo. `MAIL_FROM`
    must be a sender address you verified there.
  - **Gmail:** host `smtp.gmail.com`, port `587`, username your Gmail address,
    password an *app password* (needs 2-step verification), `MAIL_FROM` the
    same Gmail address.

Then `docker compose --profile funnel up -d`. Without `MAIL_HOST` the form
still answers, but no mail goes out; `docker compose logs backend` then says
that no mail server is configured. The answer is the same whether an account
exists or not, and at most one mail per account goes out every two minutes.

### Random address with a Cloudflare Quick Tunnel

1. `docker compose --profile beta up -d --build`
2. `docker compose logs tunnel` shows the address. Send it with the invite code.

### Both

The app is reachable only while your machine runs. Both profiles also write a daily database
dump to `./backups` (kept 14 days; it holds the testers' CVs, so it is in
`.gitignore`). Restore: `docker compose exec -T postgres pg_restore -U cv_user
-d cv_analyzer --clean < backups/careerai-<date>.dump`.

Before inviting testers, turn on Zero Data Retention in the Groq console
(Settings, Data Controls).

## Development

```bash
docker compose up -d postgres          # database only
./mvnw spring-boot:run                 # backend on :8080 (needs DB_PASSWORD, LLM_API_KEY)
cd frontend && npm install && npm run dev   # frontend on :5173, /api is proxied to :8080
```

## Health and tests

- `GET /api/health` → `{"status":"ok"}` (no login needed)
- `./mvnw verify` – backend tests, including Flyway migrations on PostgreSQL 17
  (Docker needed for the Testcontainers part)

## CI (GitHub Actions)

| Workflow | Runs on | Checks |
|---|---|---|
| Backend CI | push to main, pull requests | `mvnw verify` |
| Frontend CI | changes under `frontend/` | `npm ci`, lint, build |
| Docker CI | push to main, pull requests | builds both images, `docker compose up`, health check through nginx, 401 without login, registration with CSRF token and Origin header like a browser |

A failing workflow blocks the merge. Secrets for CI are dummy values; the AI is
not called.

## More

- [Database migrations](docs/database-migrations.md)
