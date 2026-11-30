# Changelog

## 1.0.0 (unreleased)

### Added

- HTTP and gRPC request-response DSLs. HTTP supports request matchers, typed response bodies, and request-aware templates. Matching DSL responses take precedence over response builders and declarative fixtures.
- Embedded PostgreSQL support via `@EnableEmbeddedPostgres`, and network fault injection for selected Testcontainers services via Toxiproxy.
- A Spring Cucumber example covering HTTP mocks and per-scenario test state.
- A documented compatibility contract for the FIT4J 1.x API, configuration, dependency scopes, and supported platforms.

### Changed

- FIT4J publishes a single test-library artifact for Spring Boot 4.1.x and Java 17 or newer. gRPC and DynamoDB Local require explicit test dependencies when used.
- `@FIT` configures `TestRestTemplate` automatically when a local HTTP test server is available.
- `@EnableEmbeddedRedis` enables embedded Redis. Database cleanup support is available in both `@FIT` and `@IT`, with automatic cleanup enabled by default for `@FIT` and disabled by default for `@IT`.
- `fit4j.dbcleanup.exclude-tables` preserves selected tables during cleanup on H2, MySQL, and PostgreSQL.

### Fixed

- Execution IDs associate HTTP, gRPC, and Kafka worker activity with the correct test. Servlet propagation covers Spring MVC async dispatch.
- Embedded Kafka configuration is isolated per Spring test context. Kafka test support validates its configuration when enabled.
- Resource lifecycle fixes cover embedded DynamoDB shutdown and storage isolation, failed Toxiproxy registration, and Elasticsearch HTTP readiness.
- Updated runtime dependencies to address known vulnerabilities. Publication checks cover the runtime SBOM, Maven and Gradle metadata, signatures, and checksums.
