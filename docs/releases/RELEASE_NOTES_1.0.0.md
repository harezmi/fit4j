# FIT4J 1.0.0 release notes

FIT4J 1.0.0 establishes the stable API for functional integration tests on Spring Boot 4.1.x and Java 17 or newer.
The release coordinates are `io.github.harezmi:fit4j:1.0.0`. Add FIT4J to your test dependencies. See the
[installation guide](../../README.md#add-the-library-dependency) for Maven and Gradle examples.

- Define HTTP and gRPC request-response behavior with the DSL, or use declarative fixtures.
- Run embedded PostgreSQL, Redis, Kafka, and DynamoDB Local for integration tests. Use Testcontainers and Toxiproxy to exercise container-backed services and network failure scenarios.
- Use automatic HTTP test-client configuration and configurable cleanup for H2, MySQL, and PostgreSQL.

Add gRPC dependencies when writing gRPC tests. Embedded DynamoDB requires the upstream DynamoDB Local test
dependency and is subject to its license terms. See the [feature classpath guide](../DEPENDENCY_SURFACE.md#feature-classpath-guide).

Run `@FIT` and `@IT` tests sequentially within each JVM. Container-backed tests require a Docker-compatible runtime, and
native embedded services depend on upstream platform support. See the [operational limits](../../README.md#operational-limits)
and [compatibility contract](../../COMPATIBILITY.md) for details.

See the [changelog](../../CHANGELOG.md) for the full change list and the [security policy](../../SECURITY.md) for reporting instructions.
