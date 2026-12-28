# FIT4J 1.x Compatibility Contract

This document defines the supported platform, public feature status, and semantic-versioning promise for
FIT4J 1.x. It applies from `1.0.0`; pre-release builds may still change while the release-readiness plan is in
progress.

## Supported platform

The versions below are the resolved and tested baseline for 1.0. Later patch releases in a listed line are
supported unless their release notes introduce a known incompatibility. A new minor or major dependency line
is supported only after it appears in this table and CI.

| Component | 1.0 baseline and policy |
|---|---|
| Java runtime | Java 17 minimum; CI runs the FIT4J suite on Java 17 and 25. Other Java releases are not claimed until added to CI. |
| Java bytecode | Java 17 (`--release`/JVM target 17), compiled with a Java 25 toolchain. |
| Kotlin | Kotlin 2.3.21 compiler and standard library; Kotlin 2.3.x consumers are supported. Java consumers do not need the Kotlin compiler. |
| Spring Boot | 4.1.0 baseline; compatible 4.1.x patches are supported. Spring Boot 3.x and 4.2+ are outside the 1.0 contract. |
| JUnit | JUnit Jupiter and JUnit Platform 6.0.3; the Jupiter extension model is required. JUnit 4 is unsupported. |
| gRPC and protobuf | Spring Boot gRPC starters 4.1.0, Spring gRPC 1.1.0, grpc-java 1.81.0, grpc-kotlin 1.5.0, and protobuf-java 4.34.2. gRPC remains optional at runtime. |
| Testcontainers | Testcontainers 2.0.5. A Docker-compatible runtime is required only for container-backed features. |
| Kafka | Spring Kafka 4.1.0 and Kafka clients 4.2.1. Embedded Kafka and Testcontainers Kafka are tested; the container fixture uses `confluentinc/cp-kafka:7.6.1`. |
| Databases | H2 2.4.240; MySQL Connector/J 9.7.0 with `mysql:8.0.37`; PostgreSQL JDBC 42.7.15 with `postgres:16.1`; embedded PostgreSQL 2.2.3. Database cleanup is tested for H2, MySQL, and PostgreSQL. |
| Redis | Jedis 8.1.0, `redis:6.2.1`, and embedded-redis 1.4.3. Embedded Redis depends on platform-native binaries supplied by that project. |
| Elasticsearch | Elasticsearch Java client 9.5.7 and the tested container image `elasticsearch:9.0.4`. |
| DynamoDB Local | DynamoDB Local 2.6.1 is consumer opt-in and governed by its upstream license. It includes native SQLite libraries; supported host architectures are limited to those for which the upstream artifact supplies a working native library. A Docker-backed DynamoDB definition remains available as an alternative. |

### Host operating systems

| Host | 1.0 status |
|---|---|
| Linux on `ubuntu-latest` | Supported release-CI environment. The complete suite runs on JDK 17 and 25. |
| macOS on Apple silicon | Locally verified development environment, not a continuously verified CI platform. The complete suite, including embedded Redis, PostgreSQL, DynamoDB Local, and container integrations, is verified on macOS 26.6 arm64 with a Docker-compatible runtime. GitHub-hosted macOS runners cannot provide the Docker/Testcontainers coverage required for the release suite. |
| macOS on Intel | Not verified for 1.0; no native embedded-service support claim is made. Container-backed alternatives may still work. |
| Windows | Not verified for 1.0; no native embedded-service support claim is made. Container-backed alternatives are recommended. |

The repository release suite requires a Docker-compatible runtime for container-backed tests. Maintainers should
allocate at least 4 CPUs, 8 GiB of memory, and 10 GiB of free disk to that runtime; lower allocations are not part
of the 1.0 release-verification profile. Embedded Redis, PostgreSQL, and DynamoDB Local remain subject to their
upstream native-binary availability even on an otherwise supported host.

Linux is the only continuously verified 1.0 host platform. Full macOS CI support requires a self-hosted Mac
runner with a Docker-compatible runtime; a partial GitHub-hosted macOS job is intentionally not treated as
release evidence because it cannot exercise the container-backed feature set.

FIT4J uses the Spring Boot 4.1 BOM internally to resolve its build and test classpaths, but does not publish the
BOM as a platform dependency. Published Maven and Gradle metadata instead contains explicit versions only for
FIT4J's direct dependencies. Adding FIT4J therefore does not import the entire Boot dependency-management
policy into a consumer project. Applications should continue to use their own supported Spring Boot 4.1.x BOM.

## Feature and API stability

See the [public API inventory](docs/API_SURFACE.md) and the [dependency scope guide](docs/DEPENDENCY_SURFACE.md) for details.

The owner for every row is **FIT4J maintainers**. Ownership means reviewing compatibility, documentation,
tests, and dependency upgrades for that feature.

| Feature or surface | Status | 1.x contract |
|---|---|---|
| [Async execution testing](docs/USER_GUIDE.md#testing-async-execution) | Planned stable API for 1.1 | The [eight application-facing types](docs/API_SURFACE.md#async-execution-testing) and [configuration defaults](docs/USER_GUIDE.md#fit4j-configuration-properties) may change until first release. Immutable history snapshots are public. Live task records and executor instrumentation remain internal. |
| `@FIT`, `@IT`, `@FixtureForFIT` and JUnit integration | Stable API | Annotation names, targets, documented attributes, defaults, and lifecycle behavior are covered. |
| Programmatic and declarative fixtures | Stable API | Public builders plus the documented `fit4j-fixtures.yml` structure and matching rules are covered. |
| HTTP mocking, tracing, and HTTP DSL | Stable API | Documented DSL entry points, request/response models, extension interfaces, and behavior are covered. |
| gRPC mocking, tracing, and gRPC DSL | Stable API | Documented DSL entry points and extension interfaces are covered when gRPC dependencies are present. |
| Kafka message tracking and consumer fixtures | Stable API | `KafkaMessageTracker`, documented activation properties, and `fit4j-kafka-consumers.yml` are covered. |
| H2, MySQL, and PostgreSQL cleanup | Stable API | `DatabaseTestSupport`, cleanup properties, exclusions, and documented post-test behavior are covered. |
| Embedded Redis, PostgreSQL, DynamoDB, and Kafka | Stable API | Enabling annotations, their defaults, and documented exposed properties are covered, subject to upstream native/platform limits. |
| Declarative Testcontainers definitions | Stable API | `@Testcontainers`, `TestContainerDefinition`, supported YAML fields, expression resolution, and documented exposed properties are covered. Container images themselves remain user-selected external dependencies. |
| Network fault injection and Toxiproxy controls | Stable API | `NetworkFault`, `NetworkFaultProxy`, documented proxy bean names, configuration properties, defaults, and behavior are covered. |
| Mock response and container extension points | Stable SPI | `MockResponseProvider`, `MockResponseJsonBuilder`, `CallTraceFactory`, `JsonToMockResponseConverter`, `TestContainerDataPopulator`, and documented builder interfaces are intended for third-party implementations. |
| Helper beans documented for direct injection | Stable API | `VerificationHelper`, `JsonHelper`, `MockResponseFactory`, `MockServiceCallTracker`, and documented tracker types are covered. |
| Spring auto-configuration and context-customizer classes | Internal implementation | Classes under `org.fit4j.autoconfigure` and `org.fit4j.context` are public for framework discovery, not for direct use. Their class names, ordering, conditions, and undocumented bean names may change. |
| Other undocumented public classes | Internal implementation | Public JVM visibility alone does not make a type supported. A type must be documented here or in the README as API/SPI. |

There are no experimental APIs and no APIs currently deprecated for removal before 1.0. Any such removal
discovered before the final release must be completed before `1.0.0`, not carried into the stable contract
accidentally.

## Semantic-versioning promise

For stable API and SPI, a FIT4J 1.x patch or minor release will preserve:

- Java source compatibility for documented Java entry points and JVM binary compatibility for already compiled
  Java and Kotlin callers;
- Kotlin source compatibility for documented Kotlin DSL calls when compiled with the supported Kotlin line;
- documented annotations, annotation defaults, DSL entry points, public extension-interface methods, and
  documented model semantics;
- documented Spring bean types and explicitly documented bean names; auto-configuration implementation class
  names and undocumented infrastructure bean names are excluded;
- documented `fit4j.*` property keys, meanings, and defaults;
- documented fixture, Kafka consumer, and Testcontainers YAML fields. New optional fields may be added in a
  backward-compatible minor release; existing fields will not be removed or reinterpreted incompatibly;
- serialized fixture/configuration formats. FIT4J does not promise Java native serialization compatibility for
  internal model objects.

Bug fixes may reject input that was never valid according to the documentation, close accidental loopholes,
or change logging without being considered breaking.

## Support policy

FIT4J 1.0.x receives bug and security fixes while it is the current maintained release line. Fixes are
delivered in patch releases. Support covers the platforms and dependency versions listed in
[Supported platform](#supported-platform). When a newer release line supersedes 1.0.x, its release notes
will communicate the support transition. The 0.1.x previews and development snapshots are outside this policy.

Report vulnerabilities using the [security policy](SECURITY.md).

## Deprecation and removal policy

Stable API/SPI is not removed or incompatibly changed within 1.x without first being deprecated in a minor
release. A deprecation includes a replacement or migration path and remains for at least one subsequent minor
release. Normal removal occurs in 2.0. Security, data-loss, or ecosystem-breaking defects may require a faster
change; such an exception must be prominently documented in the release notes.

If experimental APIs are introduced later, they must be explicitly documented and can change or be removed in
a 1.x minor release without the stable deprecation window. Internal implementation can change in any release.

## Concurrency and process model

With async support enabled, selected Spring `AsyncTaskExecutor` beans propagate the execution ID in
both `@IT` and `@FIT`. Automatic tracking defaults to on in a FIT. For a tracked
`ThreadPoolTaskExecutor`, fit4j requires the standard JDK `AbortPolicy` or `CallerRunsPolicy`
implementation and adapts `CallerRunsPolicy` for submission records. Other `AsyncTaskExecutor`
implementations keep their native rejection behavior; rejections thrown at submission still close the
matching record. Inline execution under pool saturation is tracked and fails a probe's distinct-worker
check. An IT or a FIT with tracking disabled keeps the original handler on pool executors. Direct native
pool calls bypass automatic integration. Manual decoration alone only propagates the ID.

Tracked records belong to one execution. Both `awaitCompletion` overloads leave registration open.
`executionHistory()` returns immutable entries in registration order. Each entry is internally consistent,
but the list does not represent a single instant across workers. Scope disposal ends access through the
registry. Previously returned snapshots remain readable.
[Finalization](docs/ARCHITECTURE.md#tracked-fit-finalization) waits for submitted task bodies, excluding
downstream future continuations unless separately submitted through a selected executor.

JUnit parallel execution of `@FIT`/`@IT` classes or methods inside one JVM is unsupported because FIT4J still
has context-associated shared state. Tests must execute sequentially within each test JVM. Multiple isolated
JVM forks are supported and are the recommended form of parallelism, provided each process has sufficient
memory and does not contend for user-configured fixed ports or external services. Testcontainers reuse and
network-fault proxy state must not be shared across concurrently mutating tests.
