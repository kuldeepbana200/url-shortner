# URL Shortener — Java 21 + Spring Boot

> A learning-first, production-oriented URL shortener. We will build it step by step, explain every important decision in plain language, measure performance, and keep this README as the project's long-term system-design notebook.

**Repository:** `kuldeepbana200/url-shortner`  
**Language:** Java 21  
**Framework:** Spring Boot 4.2.0  
**Build:** Maven  
**IDE:** IntelliJ IDEA  
**Current stage:** Phase 0 — repository and application bootstrap

---

## 1. What are we building?

A URL shortener accepts a long URL, creates a compact code, stores the relationship, and redirects anyone who visits the short link to the original destination.

Example:

```text
Long URL:
https://www.example.com/products/category/some-very-long-product-name

Short URL:
https://sho.rt/Ab3xYz9

When someone opens https://sho.rt/Ab3xYz9, the service finds the original URL
and responds with an HTTP redirect.
```

This is not intended to remain a basic CRUD application. We will begin with a working small application and progressively introduce the distributed-systems techniques required by the workload below. We will not pretend that a laptop-sized setup can prove a 365-billion-record production target; we will design for it, test what we can, and document what still requires production-scale infrastructure.

## 2. Requirements and capacity planning

| Requirement | Target |
|---|---:|
| URL creations | 100 million/day |
| Read-to-write ratio | 10:1 |
| Average URL creations | ~1,157 writes/second |
| Average redirects | ~11,574 reads/second |
| Support horizon | 10 years |
| New mappings over 10 years | ~365 billion |
| Storage planning target | ~365 TB |

The calculations and assumptions are explained in [`docs/scale/capacity-estimates.md`](docs/scale/capacity-estimates.md).

### Important interpretation

- The request rates above are **daily averages**, not peak rates. We must choose explicit peak multipliers and load-test them before making a capacity claim.
- 365 billion records assumes 100 million new URLs every day for 10 × 365 days. Leap days are ignored in this first estimate.
- 365 TB divided by 365 billion records is approximately 1,000 bytes per record. That is a planning average. Database indexes, replicas, backups, logs, and headroom need separate estimates.
- The read-heavy workload means redirect latency and cache effectiveness are major design priorities.

## 3. Target architecture (evolves as we build)

The following is the **long-term target**, not the implementation status today. We will add components gradually and update this diagram whenever the real design changes.

```mermaid
flowchart TD
    C[Clients / Browsers] --> EDGE[CDN / WAF / Load Balancer]
    EDGE --> A1[Spring Boot Instance A]
    EDGE --> A2[Spring Boot Instance B]
    EDGE --> AN[Spring Boot Instance N]
    A1 --> R[(Redis Cluster)]
    A2 --> R
    AN --> R
    A1 --> DB[(Sharded URL Mapping Store)]
    A2 --> DB
    AN --> DB
    A1 --> ID[Distributed ID Block Allocator]
    A2 --> ID
    AN --> ID
    A1 --> K[Kafka]
    A2 --> K
    AN --> K
    K --> ANALYTICS[Analytics Processing / Store]
    OBS[Metrics, Logs and Traces] -. monitors .-> A1
    OBS -. monitors .-> A2
    OBS -. monitors .-> AN
```

### Main responsibilities

| Component | Responsibility | Why it exists |
|---|---|---|
| Edge / Load balancer | Distributes traffic and applies edge protections | Avoids sending every request to one application instance |
| Spring Boot application | Validates requests and coordinates domain logic | Main API and redirect behaviour |
| ID block allocator | Reserves non-overlapping ID ranges for application instances | Avoids a central ID lookup on every URL creation |
| Base62 encoder | Converts a numeric ID to a URL-safe short code | Makes an ID compact and human-friendly |
| URL database | Durable source of truth for code-to-URL mappings | Data must survive restarts and cache loss |
| Redis | Stores frequently requested mappings | Reduces database reads and redirect latency |
| Kafka | Carries click events asynchronously | Analytics should not slow down user redirects |
| Observability stack | Collects metrics, logs, and traces | Helps detect latency, failures, and capacity limits |

### Architecture diagrams

Editable Mermaid sources are stored in [`docs/diagrams/`](docs/diagrams/):

- [High-level architecture](docs/diagrams/high-level-architecture.mmd)
- [Create URL sequence](docs/diagrams/create-url-sequence.mmd)
- [Redirect sequence](docs/diagrams/redirect-url-sequence.mmd)

GitHub can render Mermaid diagrams directly in Markdown. We keep the text source under version control so changes are reviewable. When a diagram becomes stable, we can also export an SVG or PNG for documents and presentations.

## 4. Core design ideas we will implement

### 4.1 Short-code generation: numeric ID + Base62

Base62 uses 62 characters:

```text
0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ
```

The case of a character matters. `a` and `A` are different characters.

The capacity of a fixed-width code is:

| Code length | Possible combinations | Enough for 365 billion? |
|---:|---:|---|
| 6 | 62^6 = 56,800,235,584 | No |
| 7 | 62^7 = 3,521,614,606,208 | Yes |

Seven characters are the minimum fixed length that covers the full ten-year target. A variable-width Base62 representation can be shorter at first and grow up to seven characters over time.

**Important:** Base62 only changes how a number is represented. It does not create unique IDs. Uniqueness comes from the ID allocator and is backed by a unique constraint in the database.

### 4.2 Candidate ID allocation: leased blocks from a 40-bit space

Our initial candidate is a positive 40-bit ID space:

```text
2^40 - 1 = 1,099,511,627,775 usable positive values (reserve zero)
```

That is larger than the 365-billion requirement and still fits within seven Base62 characters. A durable allocator can reserve non-overlapping ranges (blocks) for application instances. An instance uses its reserved range locally rather than contacting the allocator for every URL.

Example:

```text
Allocator reserves block 1: IDs 1,000,000 to 1,009,999 -> Instance A
Allocator reserves block 2: IDs 1,010,000 to 1,019,999 -> Instance B

A and B can generate IDs independently without overlapping.
```

If an instance restarts and has unused IDs, we can safely abandon those IDs. Gaps are acceptable; reusing an ID is not. The allocator must persist reservations atomically and remain safe during failover. We will design and test that before calling it production-ready.

This is a **candidate design**, not yet implemented. We will compare it with alternatives such as a Snowflake-style ID and explain the trade-offs in a future ADR.

### 4.3 Code predictability is a separate concern

A sequential ID converted to Base62 is predictable. Base62 is not encryption and does not prevent enumeration. Uniqueness and unguessability are different requirements. We will decide whether to add a reversible keyed permutation/obfuscation layer after we define the threat model; we will not treat obfuscation as access control.

### 4.4 Read path: cache-aside

The intended read flow is:

1. Browser requests `GET /{shortCode}`.
2. Application looks up the mapping in Redis.
3. On a cache hit, return the destination immediately.
4. On a cache miss, look up the database, populate Redis, and then return the destination.
5. Publish click analytics asynchronously so the redirect does not wait for analytics processing.

The database remains the source of truth. Cache loss must not lose URL mappings.

### 4.5 Start as a modular monolith

We will initially run one Spring Boot application with clear package boundaries (`url`, `id`, `analytics`, `common`). We can run multiple identical instances behind a load balancer later. Horizontal scaling does not require us to split the code into microservices on day one.

See [ADR-0001](docs/decisions/ADR-0001-start-with-a-modular-monolith.md).

## 5. API design (planned contract)

We will implement and refine these endpoints in the API phase.

### Create a short URL

```http
POST /api/v1/urls
Content-Type: application/json
Idempotency-Key: 6e95a0d1-...

{
  "url": "https://www.example.com/a/very/long/path"
}
```

Planned success response:

```http
HTTP/1.1 201 Created
Content-Type: application/json

{
  "shortCode": "Ab3xYz9",
  "shortUrl": "https://sho.rt/Ab3xYz9",
  "originalUrl": "https://www.example.com/a/very/long/path"
}
```

The final response fields, custom alias behaviour, expiry policy, and idempotency semantics will be made explicit before this endpoint is implemented.

### Redirect to the original URL

```http
GET /Ab3xYz9
```

Planned behaviour:

```http
HTTP/1.1 302 Found
Location: https://www.example.com/a/very/long/path
```

We will begin with 302 redirects because they give the service more control over redirect behaviour and measurement. We will document the 301/302 trade-off before changing it.

## 6. Repository structure

This is the intended structure. Some directories will be created only when their phase begins; we will avoid empty packages and premature abstraction.

```text
url-shortner/
├── README.md
├── pom.xml
├── .gitignore
├── .editorconfig
├── docs/
│   ├── README.md
│   ├── decisions/
│   │   ├── ADR-0001-start-with-a-modular-monolith.md
│   │   ├── ADR-0002-id-generation.md                 # Phase 2
│   │   ├── ADR-0003-database-and-sharding.md         # Phase 4
│   │   └── ADR-0004-cache-strategy.md                # Phase 5
│   ├── diagrams/
│   │   ├── high-level-architecture.mmd
│   │   ├── create-url-sequence.mmd
│   │   └── redirect-url-sequence.mmd
│   ├── learning/
│   │   └── learning-log.md
│   └── scale/
│       └── capacity-estimates.md
├── src/
│   ├── main/
│   │   ├── java/com/kuldeepbana/urlshortener/
│   │   │   ├── UrlShortenerApplication.java
│   │   │   ├── common/
│   │   │   │   ├── config/                           # Shared configuration
│   │   │   │   └── error/                            # Consistent API errors
│   │   │   ├── url/
│   │   │   │   ├── api/                              # Controllers and request/response DTOs
│   │   │   │   ├── application/                      # Create/resolve use cases
│   │   │   │   ├── domain/                           # URL mapping and short-code rules
│   │   │   │   └── infrastructure/
│   │   │   │       ├── persistence/                  # Database entities/repositories
│   │   │   │       └── cache/                        # Redis adapter
│   │   │   ├── id/
│   │   │   │   ├── application/                      # ID allocation use case
│   │   │   │   ├── domain/                           # ID value objects / allocator contract
│   │   │   │   └── infrastructure/                   # Durable block allocation
│   │   │   └── analytics/
│   │   │       ├── application/                      # Click-event handling
│   │   │       └── infrastructure/                   # Kafka producer/consumer
│   │   └── resources/
│   │       ├── application.yml
│   │       └── db/migration/                         # Flyway migrations, when added
│   └── test/
│       ├── java/com/kuldeepbana/urlshortener/        # Unit and integration tests
│       └── resources/application-test.yml
├── infra/
│   └── docker-compose.yml                            # Local dependencies, introduced later
└── load-tests/
    └── k6/                                           # Load-test scenarios, introduced later
```

### Package responsibilities

| Package | What belongs here | What should not belong here |
|---|---|---|
| `url.api` | HTTP routes, request/response DTOs, input validation | SQL queries and ID allocation logic |
| `url.application` | Use cases such as create and resolve | HTTP-specific details |
| `url.domain` | Business rules and domain types | Spring or database-specific code where avoidable |
| `url.infrastructure.persistence` | ORM entities, repositories, database mapping | Business workflow decisions |
| `url.infrastructure.cache` | Cache reads/writes and cache-specific configuration | Source-of-truth decisions |
| `id` | ID reservation, allocation, and encoding responsibilities | URL HTTP routes |
| `analytics` | Event publication and processing | Blocking the redirect request for analytics |
| `common` | Truly shared configuration and error handling | A dumping ground for unrelated code |

## 7. Implementation roadmap — phases, files, and exit criteria

We will complete phases in order. The planned files below are a guide; we may adjust names when the implementation teaches us a better boundary. Each phase must include tests and a README/learning-log update.

### Phase 0 — Repository and application bootstrap (**in progress**)

**Learn:** Maven project structure, Spring Boot startup, dependency management, application configuration, and Actuator.

**Files now:**

- `pom.xml` — project metadata, Java 21, Spring Boot dependencies, build plugin.
- `src/main/java/.../UrlShortenerApplication.java` — application entry point.
- `src/main/resources/application.yml` — app name, port, and health endpoint exposure.
- `src/test/java/.../UrlShortenerApplicationTests.java` — verifies that the Spring context starts.
- `.gitignore`, `.editorconfig` — keeps generated/local files out of Git and standardises formatting.
- `README.md`, `docs/learning/learning-log.md`, `docs/scale/capacity-estimates.md`, diagrams, and ADR-0001 — project notes.

**Exit criteria:** IntelliJ imports the Maven project, JDK 21 is selected, tests pass, application starts, and `/actuator/health` returns `UP`.

### Phase 1 — Requirements and detailed system design

**Learn:** functional vs non-functional requirements, capacity estimation, API design, consistency, availability, latency, failure modes, and trade-offs.

**Documents to add/update:**

- `docs/requirements/functional-requirements.md`
- `docs/requirements/non-functional-requirements.md`
- `docs/scale/peak-traffic-estimates.md`
- `docs/diagrams/url-creation-sequence.mmd`
- `docs/diagrams/redirect-url-sequence.mmd`
- `docs/decisions/ADR-0002-id-generation.md` (after comparing options)

**Exit criteria:** we can explain the write path, read path, traffic assumptions, failure cases, and why each major component exists.

### Phase 2 — Base62 and distributed ID generation

**Learn:** number systems, radix conversion, collision probability, uniqueness, sequence allocation, leased ID blocks, atomic reservation, concurrency, and restart behaviour.

**Likely files:**

```text
src/main/java/com/kuldeepbana/urlshortener/id/
├── domain/
│   ├── NumericId.java
│   └── IdBlock.java
├── application/
│   ├── IdGenerator.java
│   └── IdBlockAllocator.java
└── infrastructure/
    ├── encoding/Base62Encoder.java
    └── allocation/DatabaseIdBlockAllocator.java

src/test/java/com/kuldeepbana/urlshortener/id/
├── infrastructure/encoding/Base62EncoderTest.java
└── application/IdBlockAllocatorTest.java
```

Potential additional files after design: `IdBlockEntity.java`, `IdBlockRepository.java`, and a Flyway migration for the allocator table.

**Tests:** zero and boundary values, round-trip encode/decode, max supported ID, invalid characters, concurrent calls, non-overlapping blocks, restart/gap behaviour, and exhaustion handling.

**Exit criteria:** independent application instances can obtain IDs without overlap; tests demonstrate uniqueness under concurrency; no ID is reused after a restart.

### Phase 3 — URL domain and REST APIs

**Learn:** Spring MVC controllers, DTOs, validation, dependency injection, service boundaries, exception handling, HTTP status codes, and redirects.

**Likely files:**

```text
url/api/UrlController.java
url/api/dto/CreateShortUrlRequest.java
url/api/dto/CreateShortUrlResponse.java
url/application/CreateShortUrlService.java
url/application/ResolveShortUrlService.java
url/domain/UrlMapping.java
url/domain/ShortCode.java
common/error/GlobalExceptionHandler.java
common/error/ApiErrorResponse.java
```

**Tests:** valid URL, malformed URL, unsupported scheme, empty input, code not found, duplicate/idempotent request behaviour, and redirect response headers.

**Exit criteria:** an API caller can create a short URL and resolve it with predictable HTTP responses. Persistence can initially be a simple adapter only if we explicitly label it temporary; we will not claim durability until the database phase.

### Phase 4 — Durable storage and schema design

**Learn:** relational modelling, indexes, unique constraints, transactions, connection pools, Flyway migrations, partitioning, sharding, replication, and consistency trade-offs.

**Likely files:**

```text
src/main/resources/db/migration/V1__create_url_mappings.sql
src/main/resources/db/migration/V2__create_id_blocks.sql
url/infrastructure/persistence/UrlMappingEntity.java
url/infrastructure/persistence/UrlMappingRepository.java
url/infrastructure/persistence/UrlMappingPersistenceAdapter.java
id/infrastructure/allocation/IdBlockEntity.java
id/infrastructure/allocation/IdBlockRepository.java
infra/docker-compose.yml
```

**Initial choice:** PostgreSQL for local development and correctness. A single PostgreSQL node is not our final storage architecture for 365 billion rows. We will compare sharding and distributed storage options before scaling beyond the prototype.

**Tests:** migration from an empty database, unique short-code constraint, transaction rollback, concurrent insert behaviour, indexed lookup query plan, and persistence across restart.

**Exit criteria:** mappings are durable, lookup is indexed, and the schema plus its scaling limits are documented.

### Phase 5 — Redis and read-path optimisation

**Learn:** cache-aside, TTL, cache hit ratio, eviction, negative caching, hot keys, cache stampede, invalidation, and graceful fallback.

**Likely files:**

```text
url/infrastructure/cache/UrlMappingCache.java
url/infrastructure/cache/RedisUrlMappingCache.java
common/config/RedisConfiguration.java
src/test/.../RedisUrlMappingCacheIntegrationTest.java
infra/docker-compose.yml
```

**Tests:** hit, miss, cache fill, expiry, missing code caching, Redis unavailable, stale value handling, and concurrent miss behaviour.

**Exit criteria:** redirects consult Redis first; database remains correct if Redis is flushed or unavailable; cache metrics are visible.

### Phase 6 — Horizontal scaling and data distribution

**Learn:** stateless services, load balancing, consistent hashing, shard keys, replication, hot partitions, and rebalancing.

**Likely additions:**

- `infra/docker-compose.yml` or deployment manifests for multiple application instances.
- `docs/decisions/ADR-0003-database-and-sharding.md`.
- `docs/diagrams/sharding-and-replication.mmd`.
- `docs/scale/shard-key-analysis.md`.

**Exit criteria:** two or more application instances can serve requests without local in-memory state being required for correctness; shard and replica trade-offs are documented and tested in a representative environment.

### Phase 7 — Reliability, abuse protection, and failure handling

**Learn:** rate limiting, token buckets, timeouts, bounded retries, circuit breakers, idempotency, health/readiness, graceful degradation, backups, and recovery objectives.

**Likely files:**

```text
common/config/ResilienceConfiguration.java
common/error/RateLimitExceededException.java
url/api/filter/RequestIdFilter.java
url/application/UrlCreationIdempotencyService.java
```

Add tests for rate limits, retry bounds, timeout behaviour, dependency outage, duplicate creation requests, and recovery from a failed dependency.

**Exit criteria:** dependency failures do not cascade without bound; retries are safe; abusive clients are controlled; operational recovery steps are documented.

### Phase 8 — Asynchronous analytics with Kafka

**Learn:** event-driven architecture, producer/consumer, delivery guarantees, idempotent consumers, ordering, retries, dead-letter queues, and eventual consistency.

**Likely files:**

```text
analytics/domain/ClickEvent.java
analytics/application/ClickEventPublisher.java
analytics/infrastructure/kafka/KafkaClickEventPublisher.java
analytics/infrastructure/kafka/ClickEventConsumer.java
analytics/infrastructure/persistence/ClickEventRepository.java
```

**Tests:** event publish, duplicate delivery, consumer retry, dead-letter handling, and redirect behaviour while Kafka is unavailable.

**Exit criteria:** a redirect does not wait for analytics persistence; analytics can catch up after temporary failure; duplicate events are handled safely.

### Phase 9 — Observability and operations

**Learn:** RED metrics (rate, errors, duration), USE metrics (utilisation, saturation, errors), structured logs, tracing, dashboards, alerts, SLOs, and runbooks.

**Likely additions:**

```text
infra/monitoring/prometheus.yml
infra/monitoring/grafana/
docs/operations/metrics-and-alerts.md
docs/operations/runbook.md
```

Measure create/redirect throughput, p50/p95/p99 latency, cache hit ratio, DB query latency, connection pool saturation, Kafka lag, error rate, and resource utilisation.

**Exit criteria:** a developer can identify the major bottleneck from dashboards and follow a runbook for common failures.

### Phase 10 — Load, stress, and resilience testing

**Learn:** open vs closed workload models, ramp-up, steady state, spike tests, soak tests, bottleneck analysis, and capacity extrapolation.

**Likely files:**

```text
load-tests/k6/create-urls.js
load-tests/k6/redirect-urls.js
load-tests/k6/spike-test.js
docs/performance/test-plan.md
docs/performance/results/
```

**Test scenarios:** typical workload, 10:1 read/write mix, peak multiplier, hot-key traffic, cache cold start, database slowdown, Redis outage, Kafka lag, and sustained soak.

**Exit criteria:** measured results and hardware/configuration are recorded. We state clearly what scale was tested and what remains an extrapolation. We do not claim 100 million creations/day or 365 billion stored records without representative infrastructure and evidence.

## 9. Quality checklist for every feature

Before calling a feature complete, ask:

- What happens for invalid input?
- What happens when two requests arrive at the same time?
- What happens if the process crashes halfway through?
- What happens if a dependency is slow or unavailable?
- Can the operation be retried safely?
- Is the data durable, and what is the source of truth?
- Are logs/metrics useful without leaking sensitive URLs or secrets?
- Is there a test for the expected behaviour and an important failure case?
- Has the README, diagram, learning log, or ADR been updated?

## 10. Local setup

### Prerequisites

- JDK 21.
- IntelliJ IDEA (Community or Ultimate) with Maven project support.
- Git.
- Maven 3.6.3 or later if running Maven from a terminal. We will add the Maven Wrapper so the repository can pin its own Maven distribution.

### Open in IntelliJ IDEA

1. Clone the repository.
2. Open the folder containing `pom.xml` in IntelliJ IDEA.
3. Choose **Open as Project** / **Load Maven Project** if prompted.
4. Set **Project SDK** to JDK 21.
5. In Maven settings, confirm the importer and runner use JDK 21.
6. Wait for dependency indexing to complete.

### Run tests

```bash
mvn test
```

### Run the application

```bash
mvn spring-boot:run
```

### Check health

Open:

```text
http://localhost:8080/actuator/health
```

Expected response:

```json
{"status":"UP"}
```

> The Maven Wrapper (`mvnw` / `mvnw.cmd`) is intentionally not included in this first bootstrap bundle. We will generate and commit it from the local Maven/IntelliJ environment in the next setup step so everyone uses the same Maven distribution.

## 11. Useful commands

```bash
# Check Java
java -version

# Check Maven
mvn -version

# Run tests
mvn test

# Package the application
mvn clean package

# Run the application
mvn spring-boot:run

# Check current repository changes
git status
```

## 12. Current status

| Work item | Status |
|---|---|
| Repository documentation baseline | Added in bootstrap bundle |
| Capacity estimates | Added; assumptions need review during Phase 1 |
| Architecture and sequence diagrams | Initial target diagrams added |
| ADR-0001: modular monolith | Accepted for initial build |
| Spring Boot application entry point | Added in bootstrap bundle |
| Automated application-context test | Added in bootstrap bundle |
| Local run and test on the learner's machine | Not yet verified |
| Maven Wrapper | To be generated and committed |
| URL creation / redirect features | Not started |
| Database / Redis / Kafka | Not started |

## 13. Design references

- [System design notes — URL Shortener](https://github.com/liquidslr/system-design-notes/tree/main/08.%20URL%20Shortener)
- [Spring Boot system requirements](https://docs.spring.io/spring-boot/system-requirements.html)
- [Spring Boot build systems and starter dependencies](https://docs.spring.io/spring-boot/reference/using/build-systems.html)

The system-design notes are a learning reference, not a substitute for validating implementation choices against current framework/database documentation and measured workloads.

---

## Project rule

**Every important piece of code must be explainable.** We are not just trying to make a URL shortener run; we are building a system-design project whose code, diagrams, test results, and README explain why the system is designed the way it is.




# Base62 Encoding

## Why do we need Base62?

Our URL shortener needs to convert globally unique numeric IDs
into short strings that can be used in URLs.

Instead of generating random strings, we generate a unique
numeric ID and encode it using Base62.

## Character Set

0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz

Base62 contains 62 possible characters.

## Encoding Formula

For a decimal number N:

1. Divide N by 62.
2. Store the remainder.
3. Continue dividing the quotient by 62.
4. Reverse the collected remainders.
5. Map each remainder to the Base62 alphabet.

Example:

125 / 62 = 2 remainder 1
2 / 62 = 0 remainder 2

Base62 representation = 21

## Decoding Formula

For a Base62 string with digits d:

N = d0 * 62^0 + d1 * 62^1 + ...

Example:

21 (Base62) = 2 * 62 + 1 = 125 (Decimal)

## Capacity

62^6 = 56,800,235,584

62^7 = 3,521,614,606,208

Our requirement = 365 billion URLs.

Therefore, seven Base62 characters are sufficient.

## Important Design Considerations

- Base62 encoding is deterministic.
- Different numeric IDs produce different codes.
- It is not encryption or hashing.
- Sequential numeric IDs produce predictable codes.
- Uniqueness depends on the ID generation strategy.
- The database must enforce a unique constraint on short codes.

## Current Implementation

Class: Base62Encoder.java

Methods:
- encode(long)
- decode(String)

Tests:
- Zero and small numbers
- Large number round trips
- Negative input
- Invalid characters
- Empty input
- Numeric overflow
