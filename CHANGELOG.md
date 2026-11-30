# Changelog

## 1.0.0 (unreleased)

First stable release of FIT4J, a functional integration testing library for Spring Boot services.

### Highlights

- `@FIT` and `@IT` integrate with Spring Boot tests. `@FIT` automatically configures `TestRestTemplate` when a local HTTP test server is available.
- HTTP and gRPC mocks support declarative YAML fixtures and request-response DSLs. The HTTP DSL supports request matching, typed response bodies, and request-aware templates.
- Kafka message tracking supports verification of produced and consumed messages. FIT4J uses execution IDs to associate HTTP, gRPC, and Kafka activity with the corresponding test.
- OpenFeign clients can propagate the FIT4J execution ID through the optional Feign request interceptor.
- Embedded Kafka, Redis, PostgreSQL, and DynamoDB Local support integration tests. Testcontainers can provision services, and Toxiproxy can simulate network faults for selected containers.
- Configurable database cleanup supports H2, MySQL, and PostgreSQL, including table exclusions. Automatic cleanup defaults to on for `@FIT` and off for `@IT`.

### Requirements

- FIT4J ships as a single Maven artifact for Spring Boot 4.1.x and Java 17 or newer.
- gRPC and embedded DynamoDB require explicit test dependencies. Container-backed tests require a Docker-compatible runtime.
- Run `@FIT` and `@IT` tests sequentially within each JVM.

See the [release notes](docs/releases/RELEASE_NOTES_1.0.0.md), [user guide](docs/USER_GUIDE.md), and [compatibility contract](COMPATIBILITY.md).
