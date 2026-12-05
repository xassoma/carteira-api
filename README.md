# carteira-api

**A digital wallet REST API in Java 21 and Spring Boot 4**, built the way payment systems are: money is never a float, every movement is an immutable ledger line, and retrying a request can never pay twice.

![CI](https://github.com/xassoma/carteira-api/actions/workflows/ci.yml/badge.svg)

![Swagger UI listing the account, auth and transfer endpoints](docs/swagger.png)

## What it does

Users sign up, get a wallet, add (simulated) funds and send money to each other by email, like a Pix key. Each wallet has a paginated statement.

| Method | Path | |
| --- | --- | --- |
| `POST` | `/auth/register` | Create a user and wallet, returns a JWT |
| `POST` | `/auth/login` | Email and password for a JWT |
| `GET` | `/accounts/me` | Balance |
| `POST` | `/accounts/me/deposits` | Add simulated funds |
| `GET` | `/accounts/me/statement` | Ledger lines, newest first |
| `POST` | `/transfers` | Send money (requires `Idempotency-Key`) |
| `GET` | `/transfers/{id}` | A transfer you sent or received |

Interactive docs at **`/docs`** (Swagger UI, OpenAPI 3.1).

## The interesting parts

**Double-entry ledger.** A transfer writes two lines in one transaction: a debit on the payer and a credit on the payee, each with the balance after it. The stored balance is a cache of the ledger, and the tests assert that `sum(ledger lines) == balance` after every scenario.

**Idempotent transfers.** Clients send an `Idempotency-Key` header. A retry with the same key and body returns the original transfer with `200` and `Idempotent-Replay: true`. The same key with a different body is rejected with `409`. A unique constraint on `(from_account_id, idempotency_key)` backs this up at the database level.

**Safe under concurrency.** Transfers lock both account rows (`SELECT … FOR UPDATE`) **in a fixed order by id**, so two opposite transfers can't deadlock, and a balance check can't race with another debit. A test fires 20 parallel R$ 0,10 transfers at a wallet holding R$ 1,00: exactly 10 succeed and the balance ends at zero, never negative. A `CHECK (balance_cents >= 0)` in the schema is the last line of defence.

**Money as integers.** Amounts are `long` cents end to end (R$ 12,34 = `1234`), so there are no rounding errors.

**Errors that explain themselves.** Every error is an [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem response:

```json
{
  "type": "https://github.com/xassoma/carteira-api#errors-insufficient-funds",
  "title": "Insufficient funds",
  "status": 422,
  "detail": "The balance is lower than the amount of this transfer."
}
```

## Stack

Java 21 · Spring Boot 4 (Web MVC, Data JPA, Security, OAuth2 Resource Server) · JWT (HS256) · BCrypt · Flyway · PostgreSQL / H2 · springdoc-openapi · JUnit 5 + MockMvc · Docker · GitHub Actions

## Run it

With Docker (API + PostgreSQL):

```bash
docker compose up --build
# http://localhost:8080/docs
```

Without Docker (in-memory H2, needs JDK 21):

```bash
./mvnw spring-boot:run
./mvnw verify          # tests
```

Quick tour with curl:

```bash
TOKEN=$(curl -s -X POST localhost:8080/auth/register -H 'Content-Type: application/json' \
  -d '{"name":"Ana","email":"ana@example.com","password":"senha-forte-123"}' | jq -r .accessToken)
curl -s -X POST localhost:8080/auth/register -H 'Content-Type: application/json' \
  -d '{"name":"Bia","email":"bia@example.com","password":"senha-forte-123"}' > /dev/null

curl -s -X POST localhost:8080/accounts/me/deposits -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"amountCents":15000}'

curl -s -X POST localhost:8080/transfers -H "Authorization: Bearer $TOKEN" \
  -H 'Idempotency-Key: order-1' -H 'Content-Type: application/json' \
  -d '{"toEmail":"bia@example.com","amountCents":4990,"description":"Pizza"}'
```

CI runs the test suite twice, against H2 and against a real PostgreSQL 17 service container, and checks that the Docker image builds.

## Errors

| `type` suffix | Status | When |
| --- | --- | --- |
| <a id="errors-validation"></a>`validation` | 400 | A field is missing or invalid. `fields` lists each one |
| <a id="errors-bad-credentials"></a>`bad-credentials` | 401 | Wrong email or password |
| <a id="errors-account-not-found"></a>`account-not-found` | 404 | The token's user has no wallet |
| <a id="errors-recipient-not-found"></a>`recipient-not-found` | 404 | No wallet for `toEmail` |
| <a id="errors-transfer-not-found"></a>`transfer-not-found` | 404 | The transfer doesn't exist or isn't yours |
| <a id="errors-email-taken"></a>`email-taken` | 409 | Email already registered |
| <a id="errors-idempotency-key-reused"></a>`idempotency-key-reused` | 409 | Same key, different transfer |
| <a id="errors-insufficient-funds"></a>`insufficient-funds` | 422 | Balance lower than the amount |
| <a id="errors-self-transfer"></a>`self-transfer` | 422 | Payer and payee are the same wallet |

## Project layout

```
src/main/java/dev/xassoma/carteira
├── auth/       users, JWT issuing, security config
├── account/    wallet, ledger lines, deposits, statement
├── transfer/   idempotent transfers
└── common/     RFC 9457 error handling, OpenAPI setup
src/main/resources/db/migration   Flyway schema
```
