# LedgerFlow API

Transactional ledger API built with Java and Spring Boot.

Read `docs/project-brief.md` before making product or architecture decisions. That document is the source of truth for scope, domain rules, and delivery phases.

## Stack

- Java 25, Eclipse Temurin
- Spring Boot 4.2.1
- Gradle with Kotlin DSL and the Gradle Wrapper
- Spring Web MVC, Bean Validation, Spring Data JPA
- PostgreSQL 18 through Docker Compose
- Flyway for database migrations
- JUnit 5, AssertJ, MockMvc, and Testcontainers

## Commands

```powershell
docker compose up -d
.\gradlew.bat test
.\gradlew.bat bootRun
```

On Linux or macOS, use `./gradlew` instead of `.\gradlew.bat`.

## Working rules

- Work on one issue or phase at a time.
- Before editing code, present a short plan with the files to create or change, the tests to run, and any decision that needs approval.
- Do not expand the scope into later phases without approval.
- Do not add Redis, Kafka, microservices, a front end, or real payment integrations unless the current issue explicitly asks for them.
- Never commit secrets. Use `.env.example` with placeholder values and keep real values in local environment variables or ignored files.
- Keep money as integer cents. Never use floating-point types for money.
- PostgreSQL is the source of truth for balances and idempotency.
- Database changes must go through Flyway migrations.
- Add or update tests for every behavior change.
- Run the relevant tests before saying the work is done.
- Show the diff summary and test results before committing.
- Do not commit, push, merge, or open a pull request unless explicitly asked in the current task.

## Architecture

This is a modular monolith organized by business capability:

```text
accounts/
transfers/
ledger/
shared/
```

Use `api`, `application`, `domain`, and `infrastructure` packages inside a module only when they clarify responsibilities. Avoid abstractions that do not serve the current phase.

## Code comments

- Write code comments and Javadoc in Brazilian Portuguese, with correct accents and UTF-8 encoding.
- Comment methods and non-obvious code when the explanation helps a future reader understand intent, invariants, concurrency, idempotency, transaction boundaries, trade-offs, or edge cases.
- Prefer explaining why the code behaves that way instead of narrating what each line does.
- Do not add comments that merely repeat the method name, variable name, or obvious control flow.
- Keep class, method, variable, package, and test names in English.
- Keep log messages and API error codes in English unless a task explicitly asks otherwise.

## Documentation

- Keep the README in Brazilian Portuguese.
- Record important architecture decisions in `docs/adr`.
- Update `docs/project-brief.md` only when a product or architecture decision changes.
