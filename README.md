# e-računi: e-route provider prototype (sending)

A runnable prototype of the **outbound path** of a Slovenian e-route provider (ponudnik e-poti) under ZIERDED,
built on the stack from the technical plan: Java 21, Spring Boot 4, PostgreSQL (H2 for local runs), phive/Saxon
for validation.

An accounting program sends an invoice to the REST API. The platform gives it an ID and a hash, validates it,
routes it to UJP, Peppol or one of its own customers, sends it through the matching transport adapter, and tracks
its status until the recipient's receipt and approve/reject message come back. Companies sign up through a small
web UI and get an API key.

```
accounting program ──REST──▶ ingestion ──▶ validation ──▶ routing ──▶ transport adapters ──▶ UJP hub (mock)
     ▲      (UUIDv7, SHA-256)   (XSD + Schematron)  (UJP register →   ├─ UJP B2B             Peppol AP (mock)
     │                                               Peppol SMP →      ├─ Peppol AS4          own inbox
     └──── webhook / changes feed / receipts ◀────── local registry)   └─ local delivery
                         ▲
               status state machine: RECEIVED → VALIDATED → DISPATCHING → SENT → DELIVERED → APPROVED | REJECTED
```

## Run it

```bash
mvn spring-boot:run          # or: mvn package && java -jar target/eroute-prototype-0.1.0-SNAPSHOT.jar
./demo.sh                    # sends every file in samples/ and prints where each one ended up
```

Open <http://localhost:8080/> for company registration. The API description is at
<http://localhost:8080/openapi.yaml>. A demo company is preloaded with API key `demo-key-123`.

With PostgreSQL: `docker compose up -d --build` (data is kept in Docker volumes; `docker compose down -v` wipes it), or start the jar with `--spring.profiles.active=postgres` against a
local `eroute` database (user/password `eroute`). Flyway creates the schema.

Running it in an Ubuntu VM in VirtualBox (e.g. on a Windows laptop), reachable from the host's browser: see
[docs/virtualbox.md](docs/virtualbox.md).

Developing in IntelliJ IDEA (shared run configurations for the app, PostgreSQL, tests and the demo script): see
[docs/intellij.md](docs/intellij.md). `./mvnw` runs Maven without installing it.

Expected `demo.sh` result:

| Sample | Ends as | Channel | Why |
|---|---|---|---|
| `eslog-to-ujp-recipient.xml` | APPROVED | UJP | recipient is in the UJP register; mock hub delivers, then approves |
| `ubl-peppol-invoice.xml` | DELIVERED | PEPPOL | passes CEN EN 16931 + Peppol BIS 3.0 rules; AS4 receipt from mock C3 |
| `eslog-to-local-recipient.xml` | DELIVERED | LOCAL | recipient is our own customer |
| `eslog-rejected-by-recipient.xml` | REJECTED | UJP | mock recipient disputes the invoice |
| `eslog-unknown-recipient.xml` | FAILED | none | recipient in no directory |
| `eslog-invalid.xml` | INVALID (HTTP 422) | none | line sum ≠ total; buyer tax number has a bad check digit |

## Accounting-program API

All calls send `X-Api-Key`. Full schema: [`openapi.yaml`](src/main/resources/static/openapi.yaml).

| Call | Purpose |
|---|---|
| `GET /api/v1/recipients/{taxNumber}` | Can this buyer receive e-invoices, over which channel, in which format? |
| `POST /api/v1/documents/validate` | Dry-run validation, nothing stored or sent |
| `POST /api/v1/documents` | Send an invoice (raw XML). 202 queued, 422 invalid with machine-readable issues, 200 duplicate. Supports `Idempotency-Key` |
| `GET /api/v1/documents/{id}` | Status, route, receipt, validation issues |
| `GET /api/v1/documents/{id}/events` | Full status history; every event carries the document hash |
| `GET /api/v1/documents/{id}/receipt` | Delivery receipt to keep with the invoice |
| `GET /api/v1/documents/{id}/payload` | Original XML (410 once deleted after delivery) |
| `GET /api/v1/documents?status=` | List documents |
| `GET /api/v1/events?after={eventId}` | Changes feed for polling integrations |
| `PUT /api/v1/webhook` `{url, secret}` | Push every status change, in order, signed with HMAC-SHA256 (`X-Eroute-Signature`) |

```bash
curl -X POST localhost:8080/api/v1/documents \
  -H 'X-Api-Key: demo-key-123' -H 'Content-Type: application/xml' -H 'Idempotency-Key: ERP-2026-0001' \
  --data-binary @samples/eslog-to-ujp-recipient.xml
```

## Company registration (web UI)

`/` is a Slovenian/English form: company name, registration number, tax number (mod-11 check digit is
validated in the browser and on the server), address, contact person, whether the company also wants to receive
e-invoices and in which format, and acceptance of the terms. On success the page shows the API key once, with a
ready-to-run curl command. A company that opts in to receiving is added to the recipient registry, which is the
data the provider must publish to UJP's list (ZIERDED Art. 12). An admin listing is at
`GET /api/v1/registrations` with header `X-Admin-Key` (default `admin-dev-key`; change it outside local dev).

![Registration form](docs/registration-ui.png)

## How it maps to the plan

| Plan component | Prototype | Code |
|---|---|---|
| Ingestion: REST API, UUIDv7 + SHA-256 at the door (Art. 17(1)(2), (4)) | done; API key per tenant instead of OAuth 2.0 | `ingestion/`, `api/`, `common/UuidV7` |
| Validation: XSD + Schematron, versioned artefacts | UBL 2.1 and CII: official CEN EN 16931 1.3.x and Peppol BIS 3.0 artefacts via phive. e-SLOG 2.0: built-in rules, plus the GZS XSD when configured. Rule-set versions are stored per document | `validation/` |
| Sender is a verified customer | seller tax ID must match the authenticated company | `IngestionService.envelopeChecks` |
| Conversion engine (Art. 5(4)) | **not built**; routing records when a conversion would be needed | `RoutingService.conversionNote` |
| Routing: UJP list → Peppol SMP → own registry | done, backed by a directory table seeded with demo recipients | `routing/` |
| Transport adapters behind one interface | UJP (send, commit, delivery check), Peppol (SBDH + AS4 receipt), local | `transport/` |
| Receipt and status state machine (Art. 17(1)(6)-(7)) | done, with guarded transitions and an append-only event log | `document/DocumentStatus`, `dispatch/` |
| Retries, idempotent sends | exponential backoff, compare-and-set claim, stuck-dispatch recovery | `dispatch/DispatchService` |
| Delete payload after delivery (Art. 18(3)) | on by default (`eroute.retention.delete-payload-on-delivery`) | `DispatchService.afterDelivery` |
| Customer portal onboarding | registration form and API; AJPES check and e-mail confirmation not done | `registration/`, `static/index.html` |
| Message queue | the database acts as the queue (polling); swap for RabbitMQ/Kafka without changing the dispatch logic | `dispatch/DispatchScheduler` |
| Object storage | local filesystem behind a `PayloadStore` interface | `storage/` |

## What is mocked, and what replaces it

| Mock | Replace with |
|---|---|
| `/mock/ujp/b2b/*`: UJP hub (send, commit, delivery; delays and rejections configurable under `eroute.mock`) | SOAP client for UJP's B2B web service, mutual TLS, in UJP's test environment |
| UJP envelope (`transport/UjpEnvelope`): placeholder XML of our own | UJP's published e-invoice envelope schema |
| `/mock/peppol/as4`: receiving access point | phase4 AS4 sender with Peppol PKI test certificates and SML/SMP lookup |
| `recipient_directory` rows for `UJP_REGISTER` and `PEPPOL_SMP` | nightly UJPnet register download; live SMP lookup |
| `/mock/accounting/webhook`: pretend accounting program | the customer's endpoint |
| Built-in e-SLOG rules (`SI-ESLOG-PROTO-*`) | GZS XSD (drop into `schemas/`) and GZS business rules |

Set `eroute.mock.enabled=false` to switch the mocks off; then point `eroute.ujp.base-url` and
`eroute.peppol.base-url` at real endpoints.

## Caveats

* **e-SLOG samples are approximations.** The GZS schema could not be downloaded from this environment, so the
  sample files follow the e-SLOG 2.0 segment structure from memory and have not been checked against the official
  XSD. Validate them with the real XSD before relying on them.
* No conversion between e-SLOG and UBL/CII yet, no qualified e-seal on receipts, and no encryption at rest.
* Demo tax numbers are fictitious but carry valid check digits.

## Tests

`mvn test` runs 24 tests. Unit tests cover UUIDv7, tax-number checksums and the state machine. Integration tests
start the app on a real port and drive it over HTTP:

* `SendPathIT`: every route (UJP to approval, Peppol, local, rejection, unroutable), CEN rule violation (BR-CO-16),
  e-SLOG errors, impersonated sender, duplicate bytes, Idempotency-Key, missing key, XXE attempt
* `RetryIT`: the mock UJP fails twice, the dispatcher backs off and succeeds
* `AccountingIntegrationIT`: recipient lookup, validate-only, signed webhooks, changes feed, receipt, payload deletion
* `RegistrationIT`: registration page, per-field errors, duplicate tax number, a new company sending with its own key
