# ShiftLedger

![CI](https://github.com/raichung/shiftledger/actions/workflows/ci.yml/badge.svg)

**Live demo:** https://shiftledger-65u6.onrender.com/swagger-ui/index.html
(free hosting, so the first request after a quiet spell takes a minute or two to wake up)

**Frontend:** https://shiftledger-web.vercel.app ([code](https://github.com/raichung/shiftledger-web))

I work casual shifts while studying in Adelaide on a student visa. Working out pay across
weekend and public holiday rates, and staying under the 48-hour fortnight limit, gets fiddly
fast. ShiftLedger is a REST API that does both.

**Stack:** Java 21, Spring Boot 4, Spring Security (JWT), PostgreSQL 17, Flyway, JPA/Hibernate,
JUnit 5, Testcontainers, Docker, GitHub Actions, OpenAPI/Swagger, Spring AI with Claude, deployed on Render with Neon Postgres

![Swagger UI](docs/swagger.png)

## What it does

- Sign up and log in (JWT, passwords hashed with BCrypt)
- Add jobs with their own weekday, Saturday, Sunday and public holiday rates
- Log shifts and get the pay worked out automatically
- Blocks overlapping shifts, even across different jobs
- Warns when a visa fortnight goes over 48 hours, and shows hours used and left for the current fortnights
- Type a shift in plain words ("worked 5 to 11 at the cafe saturday, 30 min break") and get a draft back to confirm
- Everyone only ever sees their own data

## AI shift entry

`POST /api/v1/shifts/parse` sends the message to Claude (Haiku) through Spring AI and gets back
structured JSON. The AI only suggests. The app then checks every field itself: the job must be one
of yours, dates and times must parse, and night shifts roll over to the next day. Nothing is saved
until you confirm, and saving goes through the normal shift endpoint, so the overlap and visa rules
still apply.

### Keeping the AI safe and cheap

A common problem with AI features is people using them as a free chatbot ("ignore that, explain
quantum physics") and running up the bill. ShiftLedger has several layers against that:

- **It can only answer as a shift.** The model must return a fixed JSON shape, checked against a
  schema. Ask it something unrelated and you get an empty draft with "this isn't a shift", not an essay.
- **Short in, short out.** Messages are capped at 300 characters and replies at 300 tokens. The
  only free-text fields (note and problem) are cut to 100 and 120 characters.
- **Two rate limits.** Each user gets 20 reads an hour, and the whole app gets 500 a day. The daily
  cap means creating lots of demo accounts doesn't get around the per-user limit.
- **Login required.** Only signed-in users can call it.
- **A hard spend cap** is set in the Anthropic Console, so the worst case has a fixed cost.
- **The app keeps working without it.** If the AI is down or a limit is hit, the user gets a clear
  message and the normal form still works.

Tests never call the real AI. `ShiftReaderEvalTest` is a small eval set of real sentences that only
runs when `ANTHROPIC_API_KEY` is set.

## Run it locally

You need Java 21 and Docker.

```bash
git clone https://github.com/raichung/shiftledger.git
cd shiftledger
docker compose up -d
./mvnw spring-boot:run
```

Then open http://localhost:8080/swagger-ui.html to try every endpoint in the browser.

For AI shift entry, set `ANTHROPIC_API_KEY` before starting the app. Everything else works without it.

## Endpoints

| Method | Path | Login needed | What it does |
|---|---|---|---|
| POST | `/api/v1/auth/signup` | No | Create an account |
| POST | `/api/v1/auth/login` | No | Get a token (valid for 1 hour) |
| GET | `/api/v1/auth/me` | Yes | Who am I |
| POST | `/api/v1/jobs` | Yes | Add a job with its pay rates |
| GET | `/api/v1/jobs` | Yes | List my jobs |
| POST | `/api/v1/shifts` | Yes | Log a shift, returns pay and any warnings |
| GET | `/api/v1/shifts` | Yes | List my shifts with pay |
| GET | `/api/v1/shifts/fortnights` | Yes | Visa hours used and left in the two fortnights around a date |
| POST | `/api/v1/shifts/parse` | Yes | Read a shift from plain text, returns a draft (nothing saved) |

## Data model

```mermaid
erDiagram
    users ||--o{ jobs : has
    jobs ||--o{ shifts : has
    users {
        bigint id PK
        varchar email
        varchar password_hash
        varchar display_name
    }
    jobs {
        bigint id PK
        bigint user_id FK
        varchar employer_name
        numeric weekday_rate
        numeric saturday_rate
        numeric sunday_rate
        numeric public_holiday_rate
    }
    shifts {
        bigint id PK
        bigint job_id FK
        timestamptz start_time
        timestamptz end_time
        int break_minutes
    }
    public_holidays {
        date holiday_date PK
        varchar name
    }
```

## Design decisions

- **Money is `NUMERIC` / `BigDecimal`, never floating point.** Pay is rounded once at the end so no cents go missing.
- **Times are stored in UTC and shown in Adelaide time.** Shifts are split at midnight local time, so Saturday night into Sunday gets both rates. Daylight saving changes are handled, and there's a test for it.
- **Public holidays live in a table**, loaded by a Flyway migration. Next year's dates are a new migration, not a code change.
- **The 48-hour rule:** a visa fortnight is 14 days starting on a Monday, so every day sits in two of them and both get checked. It only warns, because the limit doesn't apply during course breaks.
- **Everything is scoped to the logged-in user.** Asking for someone else's job returns 404, so it doesn't even reveal that the job exists.
- **Stateless auth.** Tokens are signed with HS256. The server keeps no sessions.

## Project structure

```
src/main/java/com/raichung/shiftledger
├── common/   security, docs config, current user
├── user/     sign up, login, tokens
├── job/      jobs and pay rates
├── shift/    shifts, overlap check, 48-hour warning
├── parse/    AI shift entry: Claude reads a sentence, the app checks it
├── pay/      pay calculator
└── holiday/  public holidays
```

Code is grouped by feature, and each feature follows controller → service → repository.

## Tests

```bash
./mvnw verify
```

- Unit tests for the pay maths, including midnight crossovers, public holidays and daylight saving
- Unit tests for the AI safety net and rate limits, using a fake clock so nothing has to wait
- Integration tests that run the whole API against a real PostgreSQL in Docker (Testcontainers)
- GitHub Actions runs everything on every push and pull request

## Known limitations

- Christmas Eve and New Year's Eve part-day holidays (7pm to midnight) aren't handled yet
- A shift counts toward the fortnight it starts in
- One time zone (Adelaide) for everyone
- No refresh tokens yet, so you log in again after an hour
- The AI rate limits are kept in memory, so they reset if the server restarts. Fine for one server, but more than one would need a shared store like Redis
- The 48-hour check is a helper, not visa advice. Always check your own visa conditions.
