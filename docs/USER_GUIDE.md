# FIT4J User Guide

# Table of Contents

- [Table of Contents](#table-of-contents)
- [What is This Library About?](#what-is-this-library-about)
- [Why Should You Use This Library in Your Service?](#why-should-you-use-this-library-in-your-service)
- [Examples](#-examples)
- [Compatibility & Requirements](#compatibility--requirements)
- [1.0.x support policy](../COMPATIBILITY.md#support-policy)
- [Security policy](../SECURITY.md)
- [Operational limits](#operational-limits)
- [Spring Boot 4 migration](#spring-boot-4-migration)
- [How to Start Working with This Library?](#how-to-start-working-with-this-library)
    * [Add the Library Dependency](../README.md#add-the-library-dependency)
    * [Create a Test Class](#create-a-test-class)
    * [Add the Necessary Configuration for Your Test Class](#add-the-necessary-configuration-for-your-test-class)
- [What is @IT Annotation? What is It Used For?](#what-is-it-annotation-what-is-it-used-for)
- [Testing async execution](#testing-async-execution)
  - [Verify a future-returning shell](#verify-a-future-returning-shell)
  - [Verify failure and fire-and-forget behavior](#verify-failure-and-fire-and-forget-behavior)
  - [Select workers and propagate the execution ID](#select-workers-and-propagate-the-execution-id)
  - [Verify a fire-and-forget result in a FIT](#verify-a-fire-and-forget-result-in-a-fit)
  - [Inspect tracked submissions](#inspect-tracked-submissions)
  - [Wait for tracked work before cleanup](#wait-for-tracked-work-before-cleanup)
- [How to Define Request-Response Trainings for External Services?](#how-to-define-request-response-trainings-for-external-services)
    * [Define Request-Response Trainings for External gRPC Endpoints](#define-request-response-trainings-for-external-grpc-endpoints)
        + [How the gRPC Communication is Redirected to the Mock gRPC Server?](#how-the-grpc-communication-is-redirected-to-the-mock-grpc-server)
    * [Define Request-Response Trainings for External HTTP/REST Endpoints](#define-request-response-trainings-for-external-httprest-endpoints)
        + [HTTP/REST DSL API Reference](#httprest-dsl-api-reference)
        + [HTTP/REST DSL Examples](#httprest-dsl-examples)
- [How to Initiate Request Processing Flow in Your Service?](#how-to-initiate-request-processing-flow-in-your-service)
    * [Calling gRPC Endpoints of Your Service](#calling-grpc-endpoints-of-your-service)
    * [Calling REST Endpoints of Your Service](#calling-rest-endpoints-of-your-service)
    * [Publishing Kafka Messages to be Consumed by Your Service](#publishing-kafka-messages-to-be-consumed-by-your-service)
    * [Verify the Kafka Messages Published by Your Service](#verify-the-kafka-messages-published-by-your-service)
        + [Define Kafka Consumer Definitions to Consume Kafka Messages for Verification in Your Tests](#define-kafka-consumer-definitions-to-consume-kafka-messages-for-verification-in-your-tests)
        + [Waiting For Kafka Messages to be Published or Consumed](#waiting-for-kafka-messages-to-be-published-or-consumed)
        + [Verify Published or Consumed Kafka Messages](#verify-published-or-consumed-kafka-messages)
- [How to Work with TestContainers?](#how-to-work-with-testcontainers)
    * [Selectively Registering Your TestContainers](#selectively-registering-your-testcontainers)
    * [Network Fault Injection (Toxiproxy)](#network-fault-injection-toxiproxy)
    * [Initial Data Population for TestContainers](#initial-data-population-for-testcontainers)
        + [Initial Data Population for MySQL Container](#initial-data-population-for-mysql-container)
        + [Initial Data Population for ElasticSearch Container](#initial-data-population-for-elasticsearch-container)
        + [Initial Data Population for Redis Container](#initial-data-population-for-redis-container)
- [How to Work with Embedded DynamoDB?](#how-to-work-with-embedded-dynamodb)
- [How to Work with Embedded Redis?](#how-to-work-with-embedded-redis)
- [How to Work with Embedded Postgres?](#how-to-work-with-embedded-postgres)
- [How to Work with Other Misc Stuff?](#how-to-work-with-other-misc-stuff)
    * [Using VerificationHelper for Object and Request Verification](#using-verificationhelper-for-object-and-request-verification)
- [Configuration Properties Reference](#configuration-properties-reference)
- [Known Limitations](#️-important-limitations)
- [License](#license)
- [Contributing](#contributing)
- [How to Get More Help & Support?](#how-to-get-more-help--support)
- [FAQ](#faq)

# What is This Library About?

The Functional Integration Testing Library (fit4j) helps you write functional integration tests for your Java/Kotlin
microservices. The scope of those tests usually aim to test the complete request-response flow of your microservice for
a given endpoint. Therefore, those functional integration (aka acceptance) tests written to verify complete request-response
flows could be regarded as the acceptance criteria of the service from the perspective of its clients.

The difference between functional integration tests and other types of integration tests is that, other kind of integration
tests have much narrower scopes, and to narrow their scope they both exclude parts of ApplicationContext configuration, and
introduce mocks around. On the other hand, functional integration tests bootstrap whole ApplicationContext and contain
almost no mock objects within the system boundary itself. The only mocked parts are the external boundaries, in this case,
gRPC or REST endpoints of other internal microservices, or any other third-party external systems. It is sufficient to mock
only these external boundaries so that they would respond according to the current request flow being tested.
In short, we can say that "not every IT is a FIT, but every FIT is also an IT".

# Why Should You Use This Library in Your Service?

This library greatly simplifies the mock setup and request-response training for these external boundaries, aside from providing
you with the other necessary infrastructure, such as running your service against a real database (H2, MySQL, PostgreSQL, DynamoDB),
Kafka broker, Redis, and ElasticSearch, to write and run your functional integration tests.

While writing functional integration tests, the possible entry points for your service could be gRPC, REST, or Kafka controller layers.
With the help of this library, you can write tests to simulate handling requests from these entry points and verify the
eventual response of your service. This way, you can verify the end-to-end functionality of your service, including any
side effects that might be created around.

Here is a short list of the features provided by this library:

* Declarative &  programmatic request-response training for gRPC and REST endpoints
* Declarative Kafka Consumer definitions for consuming Kafka messages to verify within the test method
* Declarative TestContainers support for MySQL, DynamoDB, Kafka, Redis, ElasticSearch etc.
* Initial data population for MySQL, Redis and ElasticSearch containers
* Embedded DynamoDB support
* Embedded Redis support with configurable ports
* Embedded Postgres support (Zonky; no Docker)
* Built-in Embedded Kafka broker configuration for Kafka message publishing and verification
* Automatic tracing of Kafka messages published and consumed by your service
* Built-in in-process gRPC Server configuration and automatic discovery of all GRPC endpoints available
* Built-in MockWebServer configuration for REST endpoints
* Test-scoped beans for per-test-method bean isolation

## 📚 Examples

For comprehensive, self-contained examples demonstrating how to use FIT4J with various technologies and frameworks, please refer to the **[examples](../examples/)** directory.

The examples cover:
- **Basic** - Getting started with FIT4J
- **gRPC** - Mocking gRPC services
- **HTTP/REST** - Mocking REST endpoints
- **Kafka** - Both embedded Kafka and Testcontainers
- **Databases** - MySQL, H2, DynamoDB
- **Caching** - Redis (embedded and Testcontainers)
- **Search** - Elasticsearch
- **AWS** - S3 using Localstack

Each example project is completely self-contained and can be run independently. See the **[examples/README.md](../examples/README.md)** for the full list and descriptions.

# Compatibility & Requirements

FIT4J 1.0 uses the following exact tested baseline. Compatible patch releases within the listed Spring Boot
4.1 and Kotlin 2.3 lines are supported; other dependency lines are supported only after they are added to CI
and the [FIT4J 1.x compatibility contract](../COMPATIBILITY.md).

| Component | Tested baseline | Support policy |
|---|---|---|
| **Java runtime / bytecode** | Runtime 17 and 25; bytecode 17 | Java 17 is the minimum. CI runs the suite on 17 and 25; compilation uses a JDK 25 toolchain. |
| **Kotlin** | 2.3.21 | Kotlin 2.3.x consumers are supported. Java consumers do not need the Kotlin compiler. |
| **Spring Boot** | 4.1.0 | Spring Boot 4.1.x is supported. Boot 3.x and 4.2+ are outside the 1.0 contract. |
| **JUnit** | Jupiter / Platform 6.0.3 | Jupiter is required for `@FIT` and `@IT`; JUnit 4 is unsupported. |
| **gRPC / protobuf** | Boot gRPC 4.1.0, Spring gRPC 1.1.0, grpc-java 1.81.0, grpc-kotlin 1.5.0, protobuf 4.34.2 | Optional; required only for gRPC features. |
| **Testcontainers** | 2.0.5 | Docker-compatible runtime required for container-backed features. |
| **Kafka** | Spring Kafka 4.1.0, Kafka clients 4.2.1 | Embedded and Testcontainers-backed Kafka are tested. |
| **Databases** | H2 2.4.240; MySQL driver 9.7.0/image 8.0.37; PostgreSQL driver 42.7.15/image 16.1 | Cleanup behavior is supported for H2, MySQL, and PostgreSQL. |
| **Redis** | Jedis 8.1.0; Redis image 6.2.1; embedded-redis 1.4.3 | Container and embedded modes are tested; embedded mode is subject to upstream native-binary support. |
| **Elasticsearch** | Client 9.5.7; image 9.0.4 | Testcontainers-backed integration is tested. |
| **DynamoDB Local** | 2.6.1 | Consumer opt-in dependency governed by its upstream license; embedded mode is subject to native SQLite support. |
| **Build tools** | Gradle wrapper 9.1.0; Maven Central metadata | Consumers may use Gradle or Maven. FIT4J development uses the checked-in wrapper. |

The release suite is continuously verified on Linux CI and has also passed locally on Apple-silicon macOS with
a Docker-compatible runtime. GitHub-hosted macOS runners cannot run the required Testcontainers coverage, so
macOS is not claimed as a continuously verified CI platform. Windows and Intel macOS native embedded-service
support is not claimed for 1.0. See the
[host operating-system matrix and Docker resource profile](../COMPATIBILITY.md#host-operating-systems).

FIT4J uses the Spring Boot 4.1 BOM internally but does not export it. Your application retains control of its
own Boot BOM and unrelated dependency versions. Feature stability, extension SPI, dependency scopes,
deprecation rules, configuration-format guarantees, and concurrency limitations are defined in
[COMPATIBILITY.md](../COMPATIBILITY.md) and [DEPENDENCY_SURFACE.md](DEPENDENCY_SURFACE.md).

### Version alignment with your service

- **Java:** Run your tests on JDK 17 or newer. FIT4J is compiled with **JDK 25**, emits **Java 17** bytecode, and is tested at runtime on **JDK 17 and 25**.
- **Spring Boot:** Use **4.1.x** with the FIT4J 1.x line. Migrating from Boot 3.5? See **[BOOT4_MIGRATION.md](BOOT4_MIGRATION.md)** (gRPC, HTTP, Jackson, Testcontainers 2.0).
- **Kotlin:** If you use Kotlin, use the supported **2.3.x** line and target JVM 17 (`jvmTarget = "17"`). FIT4J itself is built with Kotlin Gradle plugin **2.3.21**.

Version pins for the FIT4J build itself live in [`gradle.properties`](../gradle.properties) (`springBootVersion`, `springGrpcVersion`, `javaToolchainVersion`, `javaBytecodeVersion`, `kotlinPluginVersion`, etc.).

## Spring Boot 4 migration

FIT4J on this branch requires **Spring Boot 4.1.x**. If you are upgrading from FIT4J on Boot 3.5, read **[BOOT4_MIGRATION.md](BOOT4_MIGRATION.md)** for dependency, gRPC (`@ImportGrpcClients`), automatic HTTP test client support, Jackson, and Testcontainers 2.0 changes.



## ⚠️ Important Limitations

<a id="operational-limits"></a>

- **Test scheduling and context reuse.** Run `@FIT` and `@IT` tests sequentially within each JVM. Tests that reuse a Spring context can share brokers, containers, and other infrastructure. Separate JVM forks can run in parallel if they use distinct fixed ports and avoid conflicting writes to shared services. Use dynamically assigned ports where supported. [Concurrency and process model](../COMPATIBILITY.md#concurrency-and-process-model)
- **Docker and native services.** Container-backed tests need a Docker-compatible runtime. Embedded Redis, PostgreSQL, and DynamoDB Local depend on upstream native binaries. Linux runs the full release suite in CI. Apple Silicon macOS has been verified locally with a Docker-compatible runtime. [Host operating system matrix](../COMPATIBILITY.md#host-operating-systems)
- **Database cleanup.** Automatic cleanup applies to H2, MySQL, and PostgreSQL. FIT4J uses a transaction manager tied to the selected data source. Keep the test database free of concurrent writes and set `fit4j.dbcleanup.exclude-tables` for tables you need to preserve. PostgreSQL exclusions must respect foreign key constraints. [Configuration properties](#configuration-properties-reference)
- **Optional integrations and configuration.** Add the appropriate gRPC starters for gRPC tests and add DynamoDB Local explicitly for embedded DynamoDB. Use the documented YAML fields for fixtures, Kafka consumers, and Testcontainers definitions. [Feature classpath guide](DEPENDENCY_SURFACE.md#feature-classpath-guide), [Compatibility contract](../COMPATIBILITY.md#semantic-versioning-promise)

### Parallel test execution (same JVM vs. multiple JVMs)

FIT4J still **caches Spring contexts** and may share embedded brokers, Testcontainers, and other infrastructure across tests in one JVM. Mock HTTP/gRPC **worker threads** correlate stubs, untrained-call tracking, failed calls, and `@TestScoped` beans via a **per-test-method execution id** (ThreadLocal plus HTTP/gRPC propagation)—not a global JUnit `ExtensionContext`. That isolates mock-side state per test method or Cucumber scenario, but does **not** make every shared resource parallel-safe. Because of that:

- **Concurrent execution inside a single JVM is not supported** — do not enable JUnit 5 parallel mode (`@Execution(CONCURRENT)`, parallel classes/methods, etc.) for `@FIT` / `@IT` suites. Doing so can cause races, wrong fixture selection, and flaky failures.
- **Running tests sequentially is still required within each test JVM process.** Defaults are usually safe: Gradle and Surefire run tests one after another inside a fork unless you explicitly turn on JUnit parallel execution.

**JUnit Platform — keep parallel execution disabled** (recommended even when using multiple Gradle/Maven forks):

```properties
# src/test/resources/junit-platform.properties
junit.jupiter.execution.parallel.enabled = false
```

### Speeding up CI with multiple processes (“Solution 0”)

You can often **shorten total wall-clock time** by running tests in **several separate JVM processes** (each process has its own static state). In each fork, tests still run **sequentially**, which matches FIT4J’s expectations.

**Trade-offs:** higher aggregate memory use, more CPU contention, and possible stress on shared resources (Docker/Testcontainers, fixed ports, disk). Tune fork count to your environment.

**Gradle** — example: four forks, one test class per fork is a common pattern; adjust `forkEvery` / filtering as needed:

```kotlin
tasks.test {
    maxParallelForks = 4   // number of parallel JVM processes, not concurrent tests inside one JVM
    // Optional: cap workers on small machines, e.g. maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
}
```

To force a **single** test JVM (maximum isolation of static state from other modules, simplest mental model):

```kotlin
tasks.test {
    maxParallelForks = 1
}
```

**Maven** — multiple JVMs (example):

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration>
        <forkCount>4</forkCount>
        <reuseForks>true</reuseForks>
    </configuration>
</plugin>
```

To use only one JVM:

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration>
        <forkCount>1</forkCount>
        <reuseForks>false</reuseForks>
    </configuration>
</plugin>
```

**Summary:** Multi-fork / multi-process parallelism is a practical way to improve throughput **without** changing FIT4J; **in-process** JUnit parallelism remains unsupported because of shared Spring context caching and infrastructure, not because mock HTTP/gRPC stubs still leak through a static `ExtensionContext`.

### Test execution id (worker-thread correlation)

FIT4J registers a **per-test-method execution id** and resolves the matching **[Fit4jExecutionState](../src/main/kotlin/org/fit4j/context/Fit4jExecutionState.kt)** on mock **HTTP** and **gRPC** worker threads by propagating that id on each outgoing call:

- **HTTP:** header `X-Fit4j-Test-Execution-Id` — added automatically for Spring `RestTemplate` beans via a `RestTemplateCustomizer` (runs with highest precedence so it combines with optional custom `HttpHeadersSource` beans). Boot 4's `TestRestTemplate` delegates to an underlying `RestTemplate` (`postForObject` etc.); FIT4J also post-processes the `TestRestTemplate` bean and, on each test method, re-attaches the interceptor after your `@BeforeEach` runs (`Fit4JTestExtension` `beforeTestExecution`) so a prior `getInterceptors().clear()` does not drop propagation. On the **embedded system under test** (servlet stack), `Fit4jExecutionIdServletFilter` reads the same header at request entry and binds the id for the request so `@TestScoped` beans resolve on Tomcat worker threads during `TestRestTemplate` calls. Application outbound calls to the mock HTTP server use `RestClientCustomizer` on the same execution-id interceptor while the active servlet request scope has the id bound.
- **gRPC:** metadata key `x-fit4j-test-execution-id` — attached on spring-grpc client channels via `GrpcChannelBuilderCustomizer` and read by a server interceptor on the mock gRPC server.
- **Kafka:** record header `x-fit4j-test-execution-id` — stamped on every `KafkaTemplate` send via `ProducerInterceptor` on Boot's `DefaultKafkaProducerFactory`, and bound on the listener worker thread by a Spring `RecordInterceptor` on each `ConcurrentKafkaListenerContainerFactory` before `@KafkaListener` runs so `@TestScoped` beans and DSL state resolve during async consumption. Disable with `fit4j.kafka.executionIdPropagation.enabled=false`. Raw `KafkaProducer` / non-Spring clients must add the same header manually.

If you use **WebClient**, raw `HttpURLConnection`, or a non-Spring HTTP client, add the same header yourself on outbound calls to FIT mock servers, using the current value from `Fit4jTestExecutionRegistry.currentExecutionId()` when present.

This mechanism isolates **DSL trainings**, **failed-call tracking**, and **`@TestScoped` beans** per execution id on mock worker threads. **Cucumber** scenarios should use `beginExecutionScope` / `endExecutionScope` (and `attachApplicationContext` when DSL SpEL or scoped beans need Spring); see the FIT4J Cucumber test hooks in this repo.

Other shared resources (for example a singleton embedded Kafka broker in some configurations) may still need care; keep JUnit parallel mode disabled unless you have validated your full stack.

# How to Start Working with This Library?

There is a separate examples project which demonstrates the
usage of this library. There are various examples in that project to show you how to write functional integration tests for
different scenarios. You can make use of example tests in those examples project to get an idea about how to
write functional integration tests for your service.

## Create a Test Class

```kotlin
import org.fit4j.annotation.FIT
import org.fit4j.annotation.FixtureForFIT
import org.junit.jupiter.api.Test

@FIT
class SampleFIT {

    @Test
    fun `test something`() {

    }
}

// Example with method-level fixtures
@FIT(fixtureFilePath = "classpath:custom-fixtures.yml")
class SampleFITWithMethodLevelFixtures {

    @Test
    @FixtureForFIT("fixture-group-1")
    fun `test with custom fixtures`() {
        // This test uses fixtures from the "fixture-group-1" section in custom-fixtures.yml
    }
}
```
The `@FIT` annotation marks the test class as an FIT test class. FIT test classes are basically
`@SpringBootTest` classes with some additional capability. It also activates `test` profile in
your service and enables bean overriding capability of the Spring Container.

The `@FIT` annotation accepts two optional parameters:
* `fixtureFilePath`: Specifies a custom path to the YAML fixture file (default: uses `fit4j-fixtures.yml` from classpath)
* `webEnvironment`: Specifies the web environment type (default: `SpringBootTest.WebEnvironment.RANDOM_PORT`)

You can also use method-level fixtures by combining `fixtureFilePath` parameter on the `@FIT` annotation with the `@FixtureForFIT` annotation on test methods. This allows different test methods to use different fixture groups from the same file. See the example below for usage.

## Add the Necessary Configuration for Your Test Class

Before proceeding with the sample configuration, let's also speak about the basic structure of any FIT test method,
or any test method in general. A test method usually consists of 3 parts:
1. **Arrange**: In this part, you prepare the test environment within which the test method will be run. This includes creating the necessary data in the database, setting up mock objects, training them etc.
2. **Act**: In this part, you execute the code under test. This includes sending a request to your service, and let the service do the necessary processing, and produce the response.
3. **Assert**: In this part, you verify the result of the code under test. This includes verifying the response returned from your service, verifying the data in the database, verifying the external calls made, messages published to Kafka, etc.

You can add an inner class to your test class and mark it with the `@TestConfiguration` annotation as follows.

```kotlin
import org.fit4j.annotation.FIT
import org.springframework.boot.test.context.TestConfiguration
import org.junit.jupiter.api.Test

@FIT
class SampleFIT {

    @TestConfiguration
    class TestConfig {

    }

    @Test
    fun `test something`() {

    }
}
```
This inner configuration class will be part of  the **Arrange** phase. For example, setting up and training any external
service dependencies, what they will return for a given request will be defined in this configuration class unless the
declarative way of defining those request-response trainings wouldn't suffice in your scenario. Any data that is necessary
during the execution of the current request, such as any database record, or Redis cache entry should also be prepared in
this **Arrange** phase. Simply populating necessary data could either be done within a `setUp` method marked with
`@BeforeEach` annotation. In the **Act** phase, you basically send the request, or submit the message for processing, then
wait for the response. In the **Assert** phase, you verify the response from your service, fetch any data from the environment
and verify them, verify the interactions with the external systems, published message payloads etc.

# What is @IT Annotation? What is It Used For?

Use `@IT` for focused Spring integration tests, such as verifying how a service uses its repository.
`@IT` and `@FIT` are separate annotations. Both activate the test profile. Choose `@FIT` when you need
the per-test execution scope and lifecycle managed by `Fit4JTestExtension`.

```kotlin
import org.fit4j.annotation.IT
import org.junit.jupiter.api.Test

@IT
class SampleIntegrationTest {
    @Test
    fun `it should work`() {

    }
}
```
The following are the features that are enabled when you employ `@IT` annotation in your ordinary integration
tests:

* activating `test` profile, and enabling bean definition override in Spring ApplicationContext
* running gRPC server in process mode, assigning a random value to the in-process name in order to avoid collisions among tests using grpc functionality
* exposing embedded kafka broker as a bean and its address as property if `@EnableEmbeddedKafka` annotation is available
* exposing embedded redis as a bean and its port as a property if `@EnableEmbeddedRedis` annotation is available
* exposing embedded Postgres as a bean and its port as a property if `@EnableEmbeddedPostgres` annotation is available
* enabling declarative test container support if `@Testcontainers` annotation is available. Look at the related section for further info about declarative test containers support
* exposing embedded dynamo db as a bean if `@EmbeddedDynamoDB` annotation is available
* registering a `DatabaseTestSupport` bean (H2/MySQL/PostgreSQL) when a `DataSource` is present. Automatic post-test cleanup defaults to off for `@IT` (`fit4j.dbcleanup.enabled=false`); `@FIT` turns it on (`fit4j.dbcleanup.enabled=true`). Override with `fit4j.dbcleanup.enabled` as needed.

# Testing async execution

Included in the FIT4J 1.1 development build. Add `org.fit4j.async.EnableFit4jAsync` to an `@IT` or `@FIT` class, or set `fit4j.async.enabled=true` in its test configuration. Async support is off by default. Your application still supplies its executors and enables Spring `@Async` where needed.

| What do you want to verify? | How to test it |
|---|---|
| Business rules | Call the Business Core directly and assert the outcome. |
| The Execution Shell returns while the core is still working | Use the real Spring proxy or programmatic shell with a fake or mocked core and an `AsyncProbe`. |
| A real worker can use HTTP or gRPC stubs | Use `@FIT` with a selected worker and the real core. Assert the response or interaction. |
| A worker produced the expected result | [Wait before asserting the business effect](#verify-a-fire-and-forget-result-in-a-fit). |
| The shell submitted work to the expected executor | [Inspect tracked submissions](#inspect-tracked-submissions). |
| Background work finishes before FIT cleanup | Leave [automatic waiting](#wait-for-tracked-work-before-cleanup) enabled. |

Choose `@IT` for a focused shell test like the [payment notification example](../examples/example-async/README.md).
Use `@FIT` for per-test stubs, explicit waits, execution history or automatic waiting before cleanup.

| Async-enabled context | Selected workers | Automatic wait | Rejection handler |
|---|---|---|---|
| `@IT` | Propagate an available execution ID | Never, even with tracking requested | Original |
| `@FIT` with default settings | Propagate the ID and track submissions | Before failed-call verification | Standard JDK `AbortPolicy` or `CallerRunsPolicy` |
| `@FIT` with `fit4j.async.tracking.enabled=false` | Propagate the ID only | None | Original |

Both `awaitCompletion()` and `executionHistory()` require an active tracked `@FIT`. Outside that scope,
`awaitCompletion()` throws [AwaitCompletionFailedException](../src/main/kotlin/org/fit4j/async/AwaitCompletionFailedException.kt)
with an `IllegalStateException` cause. `executionHistory()` throws `IllegalStateException` directly.

## Verify a future-returning shell

Inject `org.fit4j.async.AsyncTestSupport` and create one probe per invocation. Give the shell a processor that calls `holdReturning` when the worker enters the core. The probe releases the worker after it sees the caller return a pending future. No mocking library is required.

This Java example runs inside an `@FIT` class annotated with `@EnableFit4jAsync(executors = {"applicationTaskExecutor"})`. The [complete Java test](../verification/consumers/gradle/java-consumer/src/test/java/example/AsyncJavaConsumerTest.java#L31) includes imports and Spring injection.

```java
private record Notifications(AsyncTaskExecutor executor, LongFunction<String> processor) {
    CompletableFuture<String> send(long id) {
        return executor.submitCompletable(() -> processor.apply(id));
    }
}

@Test
void verifiesProgrammaticSubmission(
        @Autowired AsyncTestSupport async,
        @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor) {
    AsyncProbe<String> probe = async.probe(Duration.ofSeconds(5));
    Notifications service = new Notifications(executor, id -> probe.holdReturning("sent " + id));

    AsyncExecution<String> execution = probe.verifyFuture(() -> service.send(42L));

    assertEquals("sent 42", execution.getResult());
    assertNotEquals(execution.getCaller().getId(), execution.getWorker().getId());
}
```

The caller is a dedicated FIT4J thread that invokes the shell. The worker runs the processor. The test thread coordinates both. See the [thread sequence](ARCHITECTURE.md#async-probe-coordination). For Spring `@Async`, inject the proxied service so that calls cross the real async boundary.

`verifyFuture` returns the service future's value, including any transformation by the shell. A successful null completion is valid for `AsyncProbe<Void>` or a nullable Kotlin type. Returning a null future fails verification. To check arguments or invocation counts, use your fake or mock.

## Verify failure and fire-and-forget behavior

The [Kotlin consumer](../verification/consumers/gradle/kotlin-consumer/src/test/kotlin/example/AsyncKotlinConsumerTest.kt) injects a Spring `@Async` service and a fake processor. To check exceptional completion, configure the processor to throw after release.

```kotlin
val probe = async.probe<String>()
val failure = IllegalStateException("Notification failed")
processor.process = { probe.holdThrowing(failure) }

val execution = probe.verifyFailure { service.send(42L) }

assertSame(failure, execution.cause)
```

`verifyFailure` expects the service future to fail after the core is released. A synchronous exception, a rejected submission, cancellation or a verification timeout fails the check. Each verification consumes the probe, even when it fails.

For a Kotlin `Unit` or Java `void` shell, choose the probe type to match the processor's return type. Here the processor returns a string. The test observes that string separately because `verifyFireAndForget` returns after releasing the core.

```kotlin
val probe = async.probe<String>()
val sent = CompletableFuture<String>()
processor.process = { id -> probe.holdReturning("sent $id").also { sent.complete(it) } }

probe.verifyFireAndForget { service.sendAndForget(73L) }

assertEquals("sent 73", sent.get(5, TimeUnit.SECONDS))
```

Check error delivery through the application's own handler. See [Spring's uncaught exception handler](../src/test/kotlin/org/fit4j/async/FireAndForgetIT.kt#L60), [programmatic error handling](../src/test/kotlin/org/fit4j/async/FireAndForgetIT.kt#L75) and the [Java Maven example](../verification/consumers/maven/src/test/java/example/AsyncMavenConsumerTest.java#L28).

## Select workers and propagate the execution ID

With `@EnableFit4jAsync` alone, FIT4J discovers local singleton `AsyncTaskExecutor` beans with Spring's application role. This includes `ThreadPoolTaskExecutor`, `SimpleAsyncTaskExecutor` and other Spring async workers. Parent-context beans, prototypes and beans marked as support or infrastructure are excluded from discovery. Framework beans sometimes use the application role too. To limit coverage to specific workers, list their bean names.

```kotlin
@FIT
@EnableFit4jAsync(executors = ["notificationExecutor", "auditExecutor"])
class PaymentNotificationFIT
```

A nonempty annotation list takes precedence over `fit4j.async.executors`. An empty list falls back to the property, then to discovery. Explicit names must resolve to local `AsyncTaskExecutor` beans. If discovery finds no eligible executor, probes remain available.

Selected workers always capture the submitting execution ID and restore the previous ID on exit. In a FIT, this lets a worker [resolve a trained HTTP response](../src/test/kotlin/org/fit4j/async/AsyncHttpFIT.kt#L38) and [report untrained calls](../src/test/kotlin/org/fit4j/async/AsyncHttpFIT.kt#L55) to the originating test. The application owns transaction, security and MDC propagation. FIT4J preserves the executor's existing task decorator.

In a tracked FIT, rejection-handler adaptation applies only to `ThreadPoolTaskExecutor` beans. Other async executors keep their native behavior.

Automatic integration covers `execute`, `submit` and `submitCompletable` through the Spring bean, including calls from `@Async`. Native pool access, unmanaged threads and the common pool bypass this integration. For a worker outside selection that supports a Spring task decorator, install `async.taskDecorator()` before initialization. Use `CompositeTaskDecorator` to combine it with existing decoration. Manual decoration carries the ID only and does not register tasks for finalization.

## Verify a fire-and-forget result in a FIT

The [payment delivery test](../examples/example-async/src/test/kotlin/org/fit4j/examples/async/PaymentNotificationFIT.kt#L23) uses a synchronous processor that writes to H2.
The shell returns no future. Call `async.awaitCompletion()` on the test thread before querying the row. The automatic wait happens too late for this assertion.

```kotlin
service.notifyPaymentCompletedAndForget(123L)
async.awaitCompletion()

val status = jdbc.queryForObject(
    "SELECT status FROM payment_notification WHERE payment_id = ?", String::class.java, 123L
)
assertEquals("DELIVERED", status)
```

The worker must commit its change before it exits, and the test transaction must be able to see it.
A worker that exits exceptionally also counts as complete, so check the business result directly.

An explicit wait returns immediately if nothing is pending and leaves registration open for later submissions.
The default budget is `fit4j.async.tracking.await-timeout` (10 seconds). Pass a positive `Duration` that fits in nanoseconds to override it for one call, as in the routing test below. Later waits, probes and finalization keep their own budgets.

[Java callers](../verification/consumers/gradle/java-consumer/src/test/java/example/AsyncJavaConsumerTest.java#L44) can call
`awaitCompletion` without checked exceptions. On failure, inspect
`AwaitCompletionFailedException.getCause()` for `TimeoutException`, `InterruptedException`,
`IllegalStateException` or `IllegalArgumentException`. An interrupted wait restores the interrupt flag on
the waiting thread. JUnit finalization still reports `TimeoutException` directly when the automatic wait
expires.

## Inspect tracked submissions

`async.executionHistory()` returns immediately an [AsyncExecutionHistory](../src/main/kotlin/org/fit4j/async/AsyncExecutionHistory.kt)
snapshot. Wait first if your assertion depends on the final state. It implements `List` for streams and
indexing, provides `filterByExecutor` for routing checks and formats every entry through `toString` for logs.
It starts empty for each test. Neither waiting nor reading clears it.

The [routing test](../examples/example-async/src/test/kotlin/org/fit4j/examples/async/PaymentNotificationFIT.kt#L34) requires one submission to a dedicated executor.
Both the default and dedicated executors are tracked, so routing to either is observable.

```kotlin
service.notifyPaymentCompletedAndForget(456L)
async.awaitCompletion(Duration.ofSeconds(5))

val submission = async.executionHistory().single()
assertEquals("notificationExecutor", submission.executorName)
```

Each entry is consistent, but workers can progress between entries. Read again for updated results. A task ID matches its number in timeout diagnostics. The worker is available once the body starts.

`REJECTED` means submission failed before the task body started. This includes executor rejection and an application `TaskDecorator` throwing from `decorate`. If `CallerRunsPolicy` runs the body inline and the body throws, the entry is `COMPLETED` with the caller as its worker. In both cases the original exception can reach the submitter.

## Wait for tracked work before cleanup

After the test method returns, FIT4J waits again even if the test called `awaitCompletion()`. It closes registration before failed-call verification, user `@AfterEach`, scope disposal and database cleanup.

Each wait shares one budget across all tracked tasks, including [children submitted by active tasks](../src/test/kotlin/org/fit4j/async/AsyncFinalizationFIT.kt#L41). Cancelling a running future leaves the task pending until its body exits, including cleanup. A future continuation counts only if submitted separately through a selected executor. Use the application future for its result or failure and wait separately for work outside tracked executors.

A timeout reports [outstanding tasks](../src/test/kotlin/org/fit4j/async/AsyncTaskTimeoutFIT.kt#L43) and leaves application work running. If the test already failed, look for the finalization timeout in its [suppressed exceptions](../src/test/kotlin/org/fit4j/async/AsyncTaskTimeoutFIT.kt#L113).

Tracked executors must use the standard JDK `AbortPolicy` or `CallerRunsPolicy`. Other handlers, including subclasses, fail validation when the executor initializes. With a full pool, caller-runs execution can complete inline and fail a probe's thread check. During shutdown, the policy can silently discard work and leave its future incomplete. FIT4J records that rejection. Use bounded waits on application futures. For discard or custom policies, narrow the selection or set `fit4j.async.tracking.enabled=false` to keep propagation without tracking.

| Symptom | What to check |
|---|---|
| [Inline execution](../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt#L234) | Check proxy activation, self-invocation and caller-runs saturation. |
| [Caller blocked](../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt#L246) | Look for `join()` or `get()` inside the shell. |
| [Premature completion](../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt#L260) | Check that the returned future represents the submitted work. |
| [No core entry](../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt#L306) | Check fake arguments, executor selection and queue capacity. |

See the [configuration reference](#fit4j-configuration-properties) for timeout budgets and defaults.

# How to Define Request-Response Trainings for External Services?

Your microservice might have several external service dependencies. Those dependencies could be other internal microservices,
or any other 3rd party services. In case of internal microservice dependencies, your service might be communicating synchronously
with them using either REST or gRPC, so you can define the request-response trainings for those service calls in a declarative fashion.

## Define Request-Response Trainings for External gRPC Endpoints

The following example shows how to define grpc request-response trainings in your services through the file `fit4j-fixtures.yml`
in your test classpath.

```yaml
tests:
  - name: SampleFIT
    fixtures:
      - request:
          protocol: grpc
          type: com.example.FooGrpcService$GetFooByIdRequest
          predicate: "#request.id == 123"
          response:
            body:
              id: 123
              name: "Foo1"
```

Current request object is provided to the predicate expression as `#request` variable. You can write SpEL expressions as
predicates which should evaluate to a boolean value. If the expression evaluates to true, then the response defined in
the same block will be returned. The predicate is optional, unless it is provided, the response will be returned for any
request of the same type. You can write SpEL expressions in other parts of the declarative test fixtures, for example in
the body part as well. The current `request` object is already exposed within the evaluation context. Indeed, the full SpEL
functionality is available here, so for example you can even refer to Spring managed beans within those SpEL expressions
aside from accessing the current request object. In the above example, you already notice that `fooId`attribute value
will be obtained via evaluating `#{#request.fooId}` SpEL expression. As you may have already noticed, you need to write
the expression within `#{}` here. In the `predicate` attribute this is not necessary, as the whole `predicate`attribute
value is regarded as SpEL expression itself.

In case declarative way of defining request-response trainings is not capable of what you are trying to do, you can still
return responses programmatically within the test class via creating a bean from
`org.fit4j.grpc.GrpcResponseJsonBuilder` interface as follows.

```kotlin
@FIT
class SampleFIT {

    @TestConfiguration
    class TestConfig {
        @Bean
        fun grpcResponseJsonBuilder(): GrpcResponseJsonBuilder<Message> {
            return GrpcResponseJsonBuilder {
                if (it is GetFooByIdRequest) {
                    """
                        throw {
                            "status": "PERMISSION_DENIED"
                        }
                    """.trimIndent()
                }
                else {
                    null
                }
            }
        }
    }

    @Test
    fun `test something`() {
        //perform your test here
    }
}
```

It is just enough to define the bean with type `GrpcResponseJsonBuilder` in the test configuration class and within its `build`
method you can inspect the current request and return the response accordingly. In the above example, if the current
request contains a particular `fooId` value, then the service is trained to throw an exception with the status
`"PERMISSION_DENIED"`. The order of those request-response training evaluations is that first the `GrpcResponseJsonBuilder`
bean is asked for an answer, then if it returns null the `fit4j-fixtures.yml` yml file is queried. If there is
no answer found either of those two places, your test will fail while stating you are expected to train for that particular
service call.

### How the gRPC Communication is Redirected to the Mock gRPC Server?

Use **spring-grpc** client stubs in FIT tests (see [BOOT4_MIGRATION.md](BOOT4_MIGRATION.md)). Annotate your test with `@ImportGrpcClients` and point the channel at the in-process mock server — FIT4J sets this up automatically via `GrpcContextCustomizer` (`spring.grpc.client.channel.testGrpcService.target=in-process:<random-name>`).

```kotlin
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.grpc.client.ImportGrpcClients

@ImportGrpcClients(target = "testGrpcService", types = [FooServiceGrpc.FooServiceBlockingStub::class])
@FIT
class MyFIT {
    @Autowired
    private lateinit var fooGrpcService: FooServiceGrpc.FooServiceBlockingStub
}
```

For production service code that uses named channels under `spring.grpc.client.channel.*`, keep your channel names in `application-test` aligned with Boot gRPC property layout (`spring.grpc.client.channel.<name>.target`). If you still define raw `ManagedChannel` `@Bean`s, configure them to use `in-process:${spring.grpc.server.inprocess.name}` yourself — FIT4J does not override those beans.
## Define Request-Response Trainings for External HTTP/REST Endpoints

In case your service hits some REST endpoints of any other service, you will need to provide request-response
trainings for those calls as well. Let's assume you have already defined an interface to access those REST endpoints using
the Retrofit Library in your service codebase as follows.

```kotlin
interface ExampleRestClient {
    @POST("/hello")
    fun sayHello(@Body helloRequest: ExampleRestRequest): Call<ExampleRestResponse>

    @POST("/bye")
    fun sayBye(@Body byeRequest: ExampleRestRequest): Call<ExampleRestResponse>
}

@EnableConfigurationProperties(HttpProperties::class)
@Configuration
class HttpConfig {
    @Bean
    fun createExampleRestClient(retrofit: Retrofit) = retrofit.create(ExampleRestClient::class.java)

    @Bean
    fun okHttpExampleRestClient(): OkHttpClient {
        return OkHttpClient
            .Builder()
            .build()
    }

    @Bean
    fun retrofit(okHttpExampleRestClient: OkHttpClient, httpProperties: HttpProperties): Retrofit {
        return Retrofit.Builder()
            .baseUrl("${httpProperties.protocol}://${httpProperties.hostname}:${httpProperties.port}")
            .addConverterFactory(GsonConverterFactory.create())
            .client(okHttpExampleRestClient)
            .build()
    }
}

@ConfigurationProperties("externalService")
data class HttpProperties(val protocol:String="http", val hostname:String="localhost", val port:Int=8080) {
}
```

Then you can define request-response trainings directly inside the test method, either with the Kotlin DSL or with the
Java-friendly `Consumer` overloads. The test method itself is the natural scope, so no extra `scenario` block is needed.
Each `path(...).respond { ... }` or `path(...).responds { ... }` chain registers one training.

### HTTP/REST DSL API Reference

The table below summarizes the public HTTP DSL surface that is intended to stay stable.

| Kotlin API | Java API | Purpose |
| --- | --- | --- |
| `Fit4J.http { ... }` | `Fit4J.http(Consumer<HttpDsl>)` | Start a group of HTTP trainings inside a test method |
| `path(String)` | `path(String)` | Start a request training; `pathTemplate(String)` is a readability alias |
| `request { ... }` | `request(Consumer<HttpRequestTrainingDsl>)` | Add a request training when you want to compose the DSL without starting from a path first |
| `method(String)` | `method(String)` | Match HTTP method |
| `header(...)`, `headers { ... }` | `header(...)`, `headers(...)` | Exact header matches |
| `contentType(...)`, `contentTypeContains(...)`, `contentTypeMatches(...)` | same | Convenience wrappers for `Content-Type` matching |
| `headerContains(...)`, `headerMatches(...)` | same | Richer header matching for substring and regex checks |
| `queryParam(...)`, `queryParamContains(...)`, `queryParamRegex(...)` | same | Exact, contains, and regex query parameter matching |
| `pathVariable(...)` | same | Match templated path variables such as `/foo/{id}` |
| `body(...)`, `bodyContains(...)`, `bodyMatches(...)` | same | Plain text request body matching |
| `bodyAsJson(String)`, `bodyAsJson(Any)` | same | JSON request body matching; `Any` uses Spring-managed `JsonHelper` / `JsonMapper` when available |
| `bodyEmpty()` | same | Match an empty body |
| `bodyAbsent()` | same | Alias of `bodyEmpty()` |
| `noContent()` | same | Alias of `bodyEmpty()` for readability |
| `predicate(String)`, `predicate(Predicate<HttpRequest>)` | same | Custom request predicate; string expressions are resolved in the active FIT4J test context |
| `respond { ... }` | `respond(Consumer<HttpResponseDsl>)` | Register a single response |
| `responds { ... }` | `responds(Consumer<HttpResponseSequenceDsl>)` | Register a response sequence for repeated hits |
| `status(...)`, `header(...)`, `headers { ... }` | same | Build an HTTP response |
| `bodyAsText(...)`, `bodyAsJson(...)`, `bodyAsBytes(...)`, `bodyAsResource(...)` | same | Response body variants |

`bodyAsResource(...)` accepts either a resource location string such as `classpath:http-dsl-body.txt` or a Spring `Resource`.
`bodyAsJson(Any)` is the recommended choice when you want the DSL to serialize an object directly instead of writing JSON by hand.
For a response with no content, simply omit the body and use `status(204)`.
When you build a response with `bodyAsText(...)`, `bodyAsJson(...)`, `bodyAsBytes(...)`, or `bodyAsResource(...)` and do not
set `Content-Type` explicitly, FIT4J will now add a sensible default automatically:
`text/plain`, `application/json`, or `application/octet-stream`.

### HTTP/REST DSL Examples

#### Example 1: 1:1 YAML parity in Kotlin

This is the direct DSL equivalent of the example REST YAML fixture used in `examples/example-rest`:

```kotlin
@FIT
class RestExampleFIT {
    @Autowired
    private lateinit var exampleRestClient: ExampleRestClient

    @TestConfiguration
    class TestConfig {
        @Bean
        fun testFixture() = TestFixture("John", "Joe")
    }

    data class TestFixture(val helloName: String, val byeName: String)

    @Test
    fun `rest trainings defined inline in the test method`() {
        Fit4J.http {
            path("/hello")
                .method("POST")
                .respond {
                    status(200)
                    bodyAsJson("""{"message":"Hello, #{@testFixture.helloName}!"}""")
                }

            path("/bye")
                .predicate("#request.method == 'POST'")
                .respond {
                    status(200)
                    bodyAsJson("""{"message":"Bye, #{@testFixture.byeName}!"}""")
                }
        }

        val hello = exampleRestClient.sayHello(ExampleRestRequest().apply { name = "John" })
        val bye = exampleRestClient.sayBye(ExampleRestRequest().apply { name = "Joe" })

        Assertions.assertEquals("Hello, John!", hello.message)
        Assertions.assertEquals("Bye, Joe!", bye.message)
    }
}
```

#### Example 1: 1:1 YAML parity in Java

```java
@FIT
class RestExampleFIT {

    @Autowired
    private ExampleRestClient exampleRestClient;

    @Test
    void rest_trainings_defined_inline_in_the_test_method() {
        Fit4J.http(dsl -> {
            dsl.path("/hello")
                .method("POST")
                .respond(response -> response
                    .status(200)
                    .bodyAsJson("{\"message\":\"Hello, #{@testFixture.helloName}!\"}"));

            dsl.path("/bye")
                .predicate("#request.method == 'POST'")
                .respond(response -> response
                    .status(200)
                    .bodyAsJson("{\"message\":\"Bye, #{@testFixture.byeName}!\"}"));
        });

        ExampleRestRequest helloRequest = new ExampleRestRequest();
        helloRequest.setName("John");
        ExampleRestRequest byeRequest = new ExampleRestRequest();
        byeRequest.setName("Joe");

        ExampleRestResponse hello = exampleRestClient.sayHello(helloRequest);
        ExampleRestResponse bye = exampleRestClient.sayBye(byeRequest);

        Assertions.assertEquals("Hello, John!", hello.message);
        Assertions.assertEquals("Bye, Joe!", bye.message);
    }
}
```

#### Example 2: richer request matching, response sequence, and body variants

```kotlin
data class GreetingResponse(val message: String, val count: Int)

@FIT
class HttpDslParityFIT {
    @Autowired
    private lateinit var mockResponseFactory: org.fit4j.mock.MockResponseFactory

    @Test
    fun `rich matching and response variants`() {
        Fit4J.http {
            path("/rich-match/{id}")
                .pathVariable("id", "123")
                .headerContains("X-Trace", "trace-123")
                .headerMatches("X-Request-Id", "req-\\d+")
                .queryParamContains("filter", "act")
                .queryParamRegex("version", "\\d+")
                .bodyEmpty()
                .respond {
                    status(207)
                    bodyAsBytes(byteArrayOf(1, 2, 3))
                }

            path("/resource")
                .method("GET")
                .respond {
                    status(200)
                    bodyAsResource("classpath:http-dsl-body.txt")
                }

            path("/json")
                .respond {
                    status(200)
                    contentType("application/json")
                    bodyAsJson(GreetingResponse("hello", 2))
                }

            path("/sequence")
                .responds {
                    response {
                        status(201)
                        bodyAsText("first")
                    }
                    response {
                        status(202)
                        bodyAsText("second")
                    }
                }

            path("/nocontent")
                .bodyEmpty()
                .respond {
                    status(204)
                }
        }
    }
}
```

```java
@FIT
class HttpDslParityFIT {

    @Autowired
    private org.fit4j.mock.MockResponseFactory mockResponseFactory;

    @Test
    void rich_matching_and_response_variants() {
        Fit4J.http(dsl -> {
            dsl.path("/rich-match/{id}")
                .pathVariable("id", "123")
                .headerContains("X-Trace", "trace-123")
                .headerMatches("X-Request-Id", "req-\\d+")
                .queryParamContains("filter", "act")
                .queryParamRegex("version", "\\d+")
                .bodyEmpty()
                .respond(response -> response
                    .status(207)
                    .bodyAsBytes(new byte[] {1, 2, 3}));

            dsl.path("/resource")
                .method("GET")
                .respond(response -> response
                    .status(200)
                    .bodyAsResource("classpath:http-dsl-body.txt"));

            dsl.path("/json")
                .respond(response -> response
                    .status(200)
                    .contentType("application/json")
                    .bodyAsJson(Map.of("message", "hello", "count", 2)));

            dsl.path("/sequence")
                .responds(sequence -> sequence
                    .response(response -> response.status(201).bodyAsText("first"))
                    .response(response -> response.status(202).bodyAsText("second")));

            dsl.path("/nocontent")
                .bodyEmpty()
                .respond(response -> response.status(204));
        });
    }
}
```

#### Example 3: request body matching with exact, contains, regex, and JSON

```kotlin
Fit4J.http {
    path("/body/exact")
        .method("POST")
        .body("exact-body")
        .respond {
            status(200)
            bodyAsText("exact")
        }

    path("/body/contains")
        .method("POST")
        .bodyContains("needle")
        .respond {
            status(200)
            bodyAsText("contains")
        }

    path("/body/regex")
        .method("POST")
        .bodyMatches("value-\\d+")
        .respond {
            status(200)
            bodyAsText("regex")
        }

    path("/body/json")
        .method("POST")
        .contentType("application/json")
        .bodyAsJson("""{"message":"hello","count":2}""")
        .respond {
            status(200)
            bodyAsText("json")
        }
}
```

The same expressive request matching is available in YAML fixtures, but the DSL makes the intent more readable when
you need a training or response sequence that is easier to understand at the call site.

If you still prefer programmatic response builders, `HttpResponseJsonBuilder` remains available as a complementary
mechanism. The inline DSL is the recommended default for test-method-local request-response training because it keeps the
training close to the test flow and supports both Kotlin and Java services naturally.

### Method-Level Fixtures

In addition to class-level fixtures, you can define method-level fixtures using the `@FixtureForFIT` annotation. This is useful when you want different test methods in the same class to use different fixture groups from a custom fixture file.

To use method-level fixtures:

1. Specify a custom fixture file path in the `@FIT` annotation using the `fixtureFilePath` parameter
2. Annotate individual test methods with `@FixtureForFIT` and specify the fixture group name

Example:

```kotlin
@FIT(fixtureFilePath = "classpath:method-level-fixtures.yml")
class MethodLevelFixtureExampleFIT {

    @Test
    @FixtureForFIT("test-fixture-1")
    fun `test with fixture group 1`() {
        // This test uses fixtures from the "test-fixture-1" section
    }

    @Test
    @FixtureForFIT("test-fixture-2")
    fun `test with fixture group 2`() {
        // This test uses fixtures from the "test-fixture-2" section
    }

    @Test
    fun `test without method-level fixture`() {
        // This test uses the default "*" fixture group if available
    }
}
```

The fixture file should be structured as follows:

```yaml
tests:
  - name: "test-fixture-1"
    fixtures:
      - request:
          protocol: http
          path: "/test-1"
          response:
            status: 200
  - name: "test-fixture-2"
    fixtures:
      - request:
          protocol: http
          path: "/test-2"
          response:
            status: 200
```

Note: If a test method does not have the `@FixtureForFIT` annotation, it will use the default fixture group named `"*"` if available, or fall back to the test class name matching logic.

```yaml
tests:
  - name: RestExampleFIT
    fixtures:
      - request:
          protocol: http
          path: "/hello"
          response:
            status: 200
            body: "#{@testFixtureCreator.EXAMPLE_RESPONSE}"
```
In the above example, the body part is written as a SpEL expression, and it refers to a Spring managed bean `testFixtureCreator`
which is defined in the `RestExampleFIT` test class as below.

```kotlin
@FIT
class RestExampleFIT {
    @TestConfiguration
    class TestConfig {
        @Bean
        fun testFixtureCreator(): TestFixtureCreator {
            return TestFixtureCreator()
        }
    }
}
```

Similar to gRPC, if you need to return HTTP responses programmatically the library provides the necessary mechanism for you.
In that case, you will need to implement a bean from `org.fit4j.http.HttpResponseJsonBuilder`
interface in the test configuration class, and prepare the response programmatically as follows.

```kotlin
@FIT
class SampleFIT {

    @TestConfiguration
    class TestConfig {
        @Bean
        fun grpcResponseBuilder(): GrpcResponseJsonBuilder<Message> {
            return GrpcResponseJsonBuilder {
                when (it) {
                    is FooGrpcService.GetFooByIdRequest ->
                        when (it.id) {
                            123.toLong() -> {
                                """
                                    {
                                        "foo": {
                                            "id":123,
                                            "name":"Foo1"
                                        }
                                    }
                                                """.trimIndent()
                            }
                            456.toLong() -> {
                                """
                                    {
                                        "foo": {
                                            "id":456,
                                            "name":"Foo2"
                                        }
                                    }
                                                """.trimIndent()
                            }
                            else -> {
                                null
                            }
                        }
                    is FooGrpcService.GetFooNameByIdRequest ->{
                        when(it.id) {
                            123.toLong() -> {
                                """
                                {
                                    "name": "Foo"
                                }
                                """.trimIndent()
                            } else -> {
                            null
                        }
                        }
                    }
                    else -> null
                }
            }
        }
    }

    @Test
    fun `test something`() {
        //perform your test here
    }
}
```

You need to define the following properties in your `application-test.properties` or `application-test.yml`
file of your service. They simply override externalService `hostname` and `port` properties of `HttpProperties` configuration
with the `hostname` and `port` values of the MockWebServer.

```properties
externalService.hostname=${fit4j.mockWebServer.host}
externalService.port=${fit4j.mockWebServer.port}
```

In case your service accesses a 3rd party service using Spring `RestTemplate`, you can similarly define request-response
trainings in a similar way, and pass `fit4j.mockWebServer.host` and `fit4j.mockWebServer.port` properties
to the place where you perform your REST calls via `RestTemplate`.

# How to Initiate Request Processing Flow in Your Service?

The request processing flow of your service currently being tested might be triggered by a gRPC or REST call, or by
submitting a Kafka message.

## Calling gRPC Endpoints of Your Service

You can call a particular grpc endpoint of your service via a gRPC stub injected into your test class. With **spring-grpc 1.0**:

```kotlin
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.grpc.client.ImportGrpcClients

@ImportGrpcClients(target = "testGrpcService", types = [FooGrpcServiceGrpc.FooGrpcServiceBlockingStub::class])
@FIT
class SampleFIT {
    @Autowired
    private lateinit var grpcClient: FooGrpcServiceGrpc.FooGrpcServiceBlockingStub

    @Test
    fun `test something`() {
        val request = GetFooByIdRequest.newBuilder()
          .setId(123).build()
        val response = grpcClient.getFooByIdResponse(request)
        Assertions.assertNotNull(response)
    }
}
```

FIT4J sets `spring.grpc.client.channel.testGrpcService.target` to the in-process mock server at runtime. See [BOOT4_MIGRATION.md](BOOT4_MIGRATION.md) for migrating from `@GrpcClient` / `grpc.*` properties.

## Calling REST Endpoints of Your Service

`@SpringBootTest` (via `@FIT`) defaults to `webEnvironment = RANDOM_PORT`, which starts a real embedded web server at a
random port. You can test REST endpoints with a `RestTemplate`/`RestClient` you configure yourself, or with Spring's
`TestRestTemplate`, which `@FIT` automatically configures when a local test web server is available. Ensure
`spring-boot-starter-webmvc` + `spring-boot-resttestclient` are on the test classpath. See [BOOT4_MIGRATION.md](BOOT4_MIGRATION.md).

```kotlin
import org.springframework.boot.resttestclient.TestRestTemplate

@FIT
class SampleFIT {
    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Test
    fun `test rest endpoint`() {
        val response = restTemplate.getForObject("/sayHello", String::class.java)
        Assertions.assertEquals("Hello World!", response)
    }
}
```

Use `@FIT(webEnvironment = SpringBootTest.WebEnvironment.MOCK)` for `MockMvc`-style tests without a real embedded port.
`MOCK`, `NONE`, and gRPC-only contexts without a local HTTP server do not automatically receive a
`TestRestTemplate`. A user-defined `TestRestTemplate` bean takes precedence over the default.

## Publishing Kafka Messages to be Consumed by Your Service

You can either use Embedded Kafka broker coming with Spring Kafka Test library, or you can use a real Kafka broker via
test containers. In order to enable Embedded Kafka in your test, you can use either:

1. **`@EnableEmbeddedKafka`** annotation provided by FIT4J library (recommended)
2. **`@EmbeddedKafka`** annotation from Spring Kafka Test library (also supported)

FIT4J Kafka support is activated automatically for these annotations and for a
Kafka Testcontainer selected for the current test context. A bootstrap address
alone does not activate FIT4J's topic cleaner or YAML test consumers: it may be a
JVM property left by an earlier embedded Kafka test.

For an external broker, explicitly enable FIT4J Kafka support:

```properties
fit4j.kafka.enabled=true
spring.kafka.bootstrap-servers=external-kafka:9092
```

Set `fit4j.kafka.enabled=false` to override automatic activation.
When activated, FIT4J requires a non-blank `spring.kafka.bootstrap-servers` and
fails context initialization with a descriptive error if it is missing or blank.
This validates configuration presence, not broker connectivity. Producer-only
contexts are supported; a `KafkaListenerEndpointRegistry` bean is not required.
`fit4j.kafka.topicCleaner.enabled=false` still disables only the topic cleaner.
Existing external-broker tests that previously relied solely on the bootstrap
property must add the opt-in above. These settings control FIT4J infrastructure,
not application-owned Kafka listeners, producers, or Spring Boot KafkaAdmin.
No JVM property filtering or broker lifecycle replacement is performed.

Both annotations will automatically configure the embedded Kafka broker and expose it as a Spring bean. If you want to use a real Kafka broker via test containers, you can look at
[Use Testcontainers](#how-to-work-with-testcontainers) section of this document for more details.

```kotlin
import org.fit4j.kafka.EnableEmbeddedKafka
import org.fit4j.annotation.FIT

@EnableEmbeddedKafka
@FIT
class SampleFIT {
    // Your test code
}
```

According to JavaDoc documentation of Spring Kafka Test library, in case you are using `@EmbeddedKafka` annotation (from Spring Kafka Test), you
should also use `@DirtiesContext` annotation in order to make sure that the context is closed after test class. This is
important in order to prevent certain race conditions on JVM shutdown when running multiple tests. It will also cause
resources held by the embedded Kafka broker to be released. However, this is not necessary when using `@EnableEmbeddedKafka`.

You can publish Kafka messages to be consumed by your service via the `KafkaTemplate` bean. You can then make use of
`KafkaMessageTracker` bean to wait for the processing of the published message and verify it.

```kotlin
import org.fit4j.kafka.EnableEmbeddedKafka
import org.fit4j.annotation.FIT
import org.fit4j.kafka.KafkaMessageTracker
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.kafka.core.KafkaTemplate

@EnableEmbeddedKafka
@FIT
class SampleFIT {

  @Autowired
  private lateinit var fooRepository: FooRepository

  @Autowired
  private lateinit var kafkaTemplate: KafkaTemplate<String, Any>

  @Autowired
  private lateinit var kafkaMessageTracker: KafkaMessageTracker

  @Test
  fun testFoo() {
      // Publish a message
      val message = Foo.newBuilder().setId(123).setName("Foo").build()
      kafkaTemplate.send("foo-create-topic", message).get()

      // Wait for the service to process the message
      val processedMessage = kafkaMessageTracker.waitForProcessing(message)
      Assertions.assertNotNull(processedMessage)

      // Verify the database state after processing
      val foo = fooRepository.findById(123)
      Assertions.assertNotNull(foo)
      Assertions.assertEquals(123, foo.id)
  }
}
```

If you need to clean up the topics in between the tests or test classes, you can benefit from the `KafkaTopicCleaner` which
deletes topics after each test method execution. It is disabled by default, you can enable it by setting the property
`fit4j.kafka.topicCleaner.enabled=true` in your `application-test.properties` file.

# How to Verify gRPC & REST Calls, Kafka Messages?

The FIT4J test library provides you with the ability to verify the gRPC and REST calls made by your service.
This can be done via a bean of type `org.fit4j.mock.MockServiceCallTracker` provided by the library. It provides methods
like `getGrpcRequest`, `getHttpRequest` to get the requests submitted by
your service. It also provides methods like `hasAnyError`, `hasGrpcError`, `hasHttpError` which will let you check
whether there are any errors with the given status codes.

The library automatically tracks all external service calls and will fail tests if there are untrained external component interactions. You can verify calls and errors in your test methods as follows:

```kotlin
@FIT
class SampleFIT {
    @Autowired
    private lateinit var mockServiceCallTracker: MockServiceCallTracker

    @Test
    fun `verify external calls`() {
        // Your test code that triggers external calls

        // Verify gRPC calls
        val grpcRequests = mockServiceCallTracker.getGrpcRequest(GetFooRequest::class.java)
        Assertions.assertNotNull(grpcRequests)

        // Verify HTTP calls
        val httpRequests = mockServiceCallTracker.getHttpRequest("/api/endpoint")
        Assertions.assertNotNull(httpRequests)

        // Check for errors (404, 500, etc.)
        mockServiceCallTracker.logFailures()
        if(mockServiceCallTracker.hasAnyError(404, 500)) {
            Assertions.fail("There are errors with given status codes")
        }
    }
}
```

## Verify the Kafka Messages Published by Your Service

During the request processing flow, your service might publish Kafka messages to be consumed by other services. You can
verify those published messages within your test method. In order to do that, you need to define Kafka Consumer definitions
for your test class so that any published message could be consumed and be available to be verified from within the test
method.

### Define Kafka Consumer Definitions to Consume Kafka Messages for Verification in Your Tests

For each different Kafka topic you publish messages, you need to define a different Kafka Consumer definition.
Kafka Consumer definitions can be done in a declarative fashion. For this purpose, you need to create a file called
`fit4j-kafka-consumers.yml` in your test classpath.

```yml
- consumer:
    topic: sample-topic-1
    containerFactory:
      consumerFactory:
        configs:
          - key.deserializer: org.apache.kafka.common.serialization.StringDeserializer
          - value.deserializer: org.apache.kafka.common.serialization.StringDeserializer
      containerProperties:
        ackMode: MANUAL_IMMEDIATE
        groupId: sample-consumer-group
```

You can define several different consumers for each different topic that should be tested against. For each Kafka consumer
definition, the test library registers a `TestMessageListener` bean that is used to track the messages published to
those topics from within the service.

###  Waiting For Kafka Messages to be Published or Consumed

The FIT4J test library registers a Spring Kafka `RecordInterceptor` on each `ConcurrentKafkaListenerContainerFactory` bean so that
messages consumed by `@KafkaListener` methods are marked as `processed` after handling (along with an optional pre-listener delay).
Therefore, you can wait for the processing of those messages to be completed by calling `waitForProcessing` on the `KafkaMessageTracker`.
In a similar manner, a `ProducerListener` is registered on each `KafkaTemplate` bean (combined with any existing listener via `CompositeProducerListener`)
so that completed sends are marked as `published`. Therefore, you can also wait for the publishing of those
messages as well. The library also provides you with the ability to wait for the messages to be received by the
`TestMessageListener` bean configured through Kafka Consumer Definitions mentioned earlier. All of those `waitForPublish`,
`waitForProcessing`, and `waitForReceiving` methods of the `KafkaMessageTracker` expect the actual message instance (not the class type), and return the corresponding `KafkaMessage` wrapper or throw `MessageNotReceivedException` if the message is not found within the timeout period.

### Verify Published or Consumed Kafka Messages

You can verify Kafka messages published by your service using the `KafkaMessageTracker` bean. It provides methods
to wait for messages to be published, processed, or received, and retrieve them for verification.

**Available KafkaMessageTracker Methods:**

* `waitForPublish(message)`: Waits for a specific Kafka message to be published and returns `KafkaMessage?` (throws exception on timeout)
* `waitForProcessing(message)`: Waits for a specific Kafka message to be processed by a `@KafkaListener` and returns `KafkaMessage?` (throws exception on timeout)
* `waitForReceiving(message)`: Waits for a specific Kafka message to be received by a test consumer and returns `KafkaMessage?` (throws exception on timeout)
* `isPublished(message)`: Returns `Boolean` indicating if the message has been published (non-blocking)
* `getMessagesPublishedAt(topic)`: Retrieves all published messages at a specific topic and returns `List<KafkaMessage>`
* `getMessagesProcessedAt(topic)`: Retrieves all processed messages at a specific topic and returns `List<KafkaMessage>`
* `getMessagesReceivedAt(topic)`: Retrieves all received messages at a specific topic and returns `List<KafkaMessage>`

**Note**: All `waitFor*` methods expect the actual message instance (not the class type) and will throw `MessageNotReceivedException` if the message is not found within the configured timeout period.

You can use these in combination with standard assertions to verify message content:

```kotlin
import org.fit4j.kafka.EnableEmbeddedKafka
import org.fit4j.annotation.FIT
import org.fit4j.kafka.KafkaMessageTracker
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.kafka.core.KafkaTemplate
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

@EnableEmbeddedKafka
@FIT
class SampleFIT {
    @Autowired
    private lateinit var fooRepository: FooRepository

    @Autowired
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>

    @Autowired
    private lateinit var kafkaMessageTracker: KafkaMessageTracker

    @Test
    fun testVerifications() {
        // Publish a Kafka message to trigger service processing
        val inputMessage = Foo.newBuilder().setId(123).setName("Foo").build()
        kafkaTemplate.send("foo-create-topic", inputMessage).get()

        // Wait for the service to process the input message
        val processedMessage = kafkaMessageTracker.waitForProcessing(inputMessage)
        Assertions.assertNotNull(processedMessage)
        Assertions.assertEquals("foo-create-topic", processedMessage?.topic)

        // Verify database state after processing
        val foo = fooRepository.findById(123)
        Assertions.assertNotNull(foo)
        Assertions.assertEquals(123, foo.id)
        Assertions.assertEquals("Foo", foo.name)

        // Wait for the event published by the service (if service publishes an event)
        // Note: You need the actual event instance to wait for
        val expectedEvent = FooCreatedEvent.newBuilder().setId(123).setName("Foo").build()
        val publishedKafkaMessage = kafkaMessageTracker.waitForPublish(expectedEvent)
        Assertions.assertNotNull(publishedKafkaMessage)

        // Access the actual event data from the KafkaMessage wrapper
        val actualEvent = publishedKafkaMessage?.data as FooCreatedEvent
        Assertions.assertEquals(123, actualEvent.id)
        Assertions.assertEquals("Foo", actualEvent.name)
    }

    @Test
    fun testUsingTopicBasedRetrieval() {
        // Alternative approach: retrieve all messages from a topic
        val inputMessage = Foo.newBuilder().setId(456).setName("Bar").build()
        kafkaTemplate.send("foo-create-topic", inputMessage).get()

        // Wait and get all messages processed at the topic
        val processedMessages = kafkaMessageTracker.getMessagesProcessedAt("foo-create-topic")
        Assertions.assertTrue(processedMessages.isNotEmpty())

        // Find the specific message
        val ourMessage = processedMessages.find {
            (it.data as? Foo)?.id == 456
        }
        Assertions.assertNotNull(ourMessage)
    }

    @Test
    fun testNonBlockingCheck() {
        val message = Foo.newBuilder().setId(789).setName("Baz").build()
        kafkaTemplate.send("foo-create-topic", message).get()

        // Non-blocking check if message was published
        Thread.sleep(100) // Give it a moment
        val isPublished = kafkaMessageTracker.isPublished(message)
        Assertions.assertTrue(isPublished)
    }
}
```

**Key Points:**

1. **Message Instances Required**: `waitFor*` methods expect actual message instances, not class types (`Foo::class` is incorrect)
2. **KafkaMessage Wrapper**: Methods return `KafkaMessage?` which wraps the actual message in its `data` property
3. **Topic-Based Retrieval**: Use `getMessagesPublishedAt(topic)`, `getMessagesProcessedAt(topic)`, or `getMessagesReceivedAt(topic)` to get all messages from a topic
4. **Non-Blocking Check**: Use `isPublished(message)` for non-blocking checks
5. **Timeout Handling**: `waitFor*` methods throw `MessageNotReceivedException` if message not found within timeout

In the examples above:
- The first test shows the typical pattern of waiting for specific message instances
- The second test shows how to retrieve all messages from a topic and search through them
- The third test shows non-blocking message checking

# How to Work with TestContainers?

FIT4J uses **Testcontainers 2.x** (aligned with the Spring Boot 4.1 BOM). Legacy 1.x container class names in YAML (e.g. `org.testcontainers.containers.MySQLContainer`) are resolved automatically. For Confluent Kafka images use **7.x+** (`confluentinc/cp-kafka` with KRaft); FIT4J selects `ConfluentKafkaContainer` for Confluent images.

The FIT4J test library provides you with the ability to run your service against a real database, Kafka broker, Redis etc.
using Testcontainers in a completely declarative fashion. In order to enable this feature, you need to add `@Testcontainers` annotation
on top of your test class.

```kotlin
import org.testcontainers.junit.jupiter.Testcontainers
import org.fit4j.annotation.FIT
import org.junit.jupiter.api.Test

@Testcontainers
@FIT
class SampleFIT {

  @Test
  fun `test something`() {

  }
}
```
Afterward, you can create a `fit4j-test-containers.yml` file in the test resources source folder of your service
and add the container definitions your service needs during the execution of test method. You can make use of the following
example to get started.

```yaml
- container: org.testcontainers.containers.MySQLContainer
  name: mySQLContainerDefinition
  image: mysql:5.7.33
  exposedPorts:
    - 3306
  username: root
  password: root
  databaseName: v1
  initScript: scripts/v1_init.sql
  env:
    - TZ: "America/Los_Angeles"
  urlParam:
    - serverTimezone: "America/Los_Angeles"
    - useLegacyDatetimeCode: "false"
  exposedProperties:
    - jdbcUrl
    - username
    - password
  reuse: true
- container: org.testcontainers.containers.GenericContainer
  name: redisContainerDefinition
  image: redis:6.2.1
  exposedPorts:
    - 6379
  exposedProperties:
    - host
    - firstMappedPort
  reuse: true
- container: org.testcontainers.elasticsearch.ElasticsearchContainer
  name: elasticSearchContainerDefinition
  image: elasticsearch:9.0.4
  initScript: scripts/elasticsearch_initial_data.yml
  exposedPorts:
    - 9200
    - 9300
  env:
    - bootstrap.memory_lock: true
    - cluster.routing.allocation.disk.threshold_enabled: false
    - ES_JAVA_OPTS: -Xms512m -Xmx512m
  reuse: false
```

You can inject **exposedProperties** into your `application-test.properties` or `application-test.yml` file of your service as follows.

```properties
spring.datasource.url=${fit4j.mySQLContainerDefinition.jdbcUrl}
spring.datasource.username=${fit4j.mySQLContainerDefinition.username}
spring.datasource.password=${fit4j.mySQLContainerDefinition.password}
```

The format to access exposed properties is of form `fit4j.<container-name>.<exposed-property-name>`.

The FIT4J test library creates those containers  to be reused in case they are marked with `reuse: true` property.
However, for reuse to work properly, developers need to enable it in their local environment by adding following property in
`.testcontainers.properties` file in their **HOME** directory.

```properties
testcontainers.reuse.enable=true
```
The testcontainers capability of the test library can be independently used by the services regardless of whether
they use rest of the library features.

## Selectively Registering Your TestContainers

By default, the test library registers all test container definitions discovered within `fit4j-test-containers.yml`
file if the test class also has `@org.testcontainers.junit.jupiter.Testcontainers` annotation. However, your test classes might not need all of them to be
bootstrapped, instead it might just need a couple of those test container definitions to be instantiated. For this purpose,
the test library provides another annotation `@org.fit4j.testcontainers.Testcontainers`
which expects you to list the container definition names for registration, and only those explicitly listed in the annotation
will be registered and available for your test. This annotation also inherits from `@org.testcontainers.junit.jupiter.Testcontainers`
so it is  just enough to place the `@org.fit4j.testcontainers.Testcontainers` annotation on the
test class.

```kotlin
@FIT
@org.fit4j.testcontainers.Testcontainers(definitions = ["redisContainerDefinition"])
class TestContainersWithSelectiveRegistrationFIT {

    @Test
    fun `test something`() {

    }
}
```

### Custom YAML location

By default, `@org.fit4j.testcontainers.Testcontainers` loads definitions from `fit4j-test-containers.yml` on the test classpath. Use `resourcePath` when a test class needs a different file:

```kotlin
@FIT
@org.fit4j.testcontainers.Testcontainers(
    resourcePath = "fit4j-test-containers-network-fault.yml",
    definitions = ["networkFaultPostgres"],
)
class NetworkFaultFIT
```

Bare filenames are resolved as `classpath:<filename>`. You may also pass an explicit prefix, e.g. `classpath:custom/containers.yml` or `file:/absolute/path/containers.yml`.

## Network Fault Injection (Toxiproxy)

FIT4J can route selected Testcontainer dependencies through a hidden [Toxiproxy](https://github.com/Shopify/toxiproxy) instance so you can simulate network failures (connection cuts, latency, timeouts) in resilience and health-probe tests.

Opt in on the test class with `networkFault` on `@org.fit4j.testcontainers.Testcontainers`. Toxiproxy is **not** declared in `fit4j-test-containers.yml` and does **not** appear in `definitions` — fit4j starts it programmatically on the same Docker network as your other containers.

When enabled, `${fit4j.<container-name>.host}`, `.port`, and exposed properties such as `.jdbcUrl` are rewritten to point at the proxy endpoint. Your `application-test.properties` can keep using the usual placeholders unchanged.

```kotlin
@FIT
@org.fit4j.testcontainers.Testcontainers(
    resourcePath = "fit4j-test-containers-network-fault.yml",
    definitions = ["postgreSQLContainerDefinition", "vaultContainerDefinition"],
    networkFault = org.fit4j.testcontainers.NetworkFault(
        proxied = ["postgreSQLContainerDefinition", "vaultContainerDefinition:8200"]
    ),
)
class HealthProbeFIT {

    @Autowired
    private lateinit var fit4jPostgreSQLContainerDefinitionProxy: org.fit4j.testcontainers.NetworkFaultProxy

    @Test
    fun `readiness is down when database is unreachable`() {
        fit4jPostgreSQLContainerDefinitionProxy.setConnectionCut(true)
        try {
            // assert readiness returns 503 ...
        } finally {
            fit4jPostgreSQLContainerDefinitionProxy.setConnectionCut(false)
        }
    }
}
```

### Syntax

| Form | Meaning |
|------|---------|
| `NetworkFault()` or `proxied = []` | Disabled (default). No toxiproxy, direct container properties. |
| `proxied = ["postgreSQLContainerDefinition"]` | Proxy target; upstream port inferred from container type. |
| `proxied = ["vaultContainerDefinition:8200"]` | Required `name:port` form for `GenericContainer` and other targets without a known default port. |

Every name in `proxied` must also appear in `definitions`. fit4j fails fast at context startup if a proxied target is missing from `definitions` or from `fit4j-test-containers.yml`.

### Injected proxy beans

For each proxied target named `<name>`, fit4j registers a Spring bean `fit4j<Name>Proxy` (first letter of `<name>` capitalized), e.g. `fit4jPostgresProxy` for `postgres`. Inject this bean as `org.fit4j.testcontainers.NetworkFaultProxy` to call `setConnectionCut`, `toxics()`, etc. from your tests.

### Default upstream ports (when port omitted)

| Container type | Port |
|----------------|------|
| PostgreSQL | 5432 |
| MySQL | 3306 |
| Elasticsearch | 9200 |
| Kafka | 9092 |
| `GenericContainer` with `exposedPorts` | First exposed port |
| Other | Use `name:port` in `proxied` |

### Configuration properties

| Property | Default | Description |
|----------|---------|-------------|
| `fit4j.network-fault.toxiproxy.image` | `ghcr.io/shopify/toxiproxy:latest` | Docker image for the hidden toxiproxy container. |
| `fit4j.network-fault.toxiproxy.compatible-substitute-for` | *(none)* | Passed to `DockerImageName.asCompatibleSubstituteFor` for private registry mirrors. |

### Notes

- **Connection pools:** After cutting connections, evict pooled connections (e.g. HikariCP `softEvictConnections()`) before asserting recovery; stale pool entries can otherwise block until JDBC timeouts expire.
- **Reuse:** Prefer `reuse: false` on containers used in fault-injection suites.
- **Parallel tests:** Do not combine network fault injection with JUnit parallel execution; proxy state is shared within a Spring context.

## Initial Data Population for TestContainers

### Initial Data Population for MySQL Container

If you are using `org.testcontainers.containers.MySQLContainer` to create your test container it already has built-in
capability to process an init script provided in the `initScript` property of the container definition. The file content
should be SQL statements that you want to execute to populate initial data in the database.

### Initial Data Population for ElasticSearch Container

For elastic search users, if you are using `org.testcontainers.elasticsearch.ElasticsearchContainer` to create your test
container, the FIT4J Library provides you with a similar capability to populate initial data in the elastic search index.
You can provide an `initScript` property in the container definition with the path to the file containing the initial data in
YAML format. Here is an example of how you can define the initial data for elastic search.

```yaml
- document:
    index: "test"
    id: "1"
    body:
      name: "John Doe"
      age: 25
      email: "john.doe@example.com"
- document:
    index: "test"
    id: "2"
    body:
      name: "Jane Doe"
      age: 30
      email: "jane.doe@example.com"
```

### Initial Data Population for Redis Container

For redis users, if you are using `org.testcontainers.containers.GenericContainer` to create your test container, you can
provide an `initScript` property in the container definition with the path to the file containing the initial data in YAML
format. Here is an example of how you can define the initial data for redis.

```yaml
- entry:
    type: "string"
    data:
        key: "stringKey"
        value: "stringValue"
- entry:
    type: "hash"
    data:
        key: "hashKey"
        fields:
            field1: "value1"
            field2: "value2"
```
The supported data types for redis are `string`, `hash`, `list`, `set`, `sortedset`, `bitmap`, `hyperloglog`,
`geospatial`, `stream`. You can look at this [file](../src/test/resources/scripts/redis_initial_data.yml) for the data
structure of each data type.

# How to Work with Embedded DynamoDB?

Aside from utilizing declarative Testcontainers support to test against dynamoDB usage, the test library also
provides you with the ability to run your service against a local embedded DynamoDB instance independent of Testcontainers.
Because DynamoDB Local is governed by the non-standard
[DynamoDB Local License Agreement](https://aws.amazon.com/dynamodb/dynamodblocallicense/), FIT4J does not publish it
as a transitive dependency. Review and accept those terms, then add DynamoDB Local explicitly to the test classpath:

```kotlin
dependencies {
    testImplementation("com.amazonaws:DynamoDBLocal:2.6.1")
}
```

FIT4J does not copy or bundle DynamoDB Local into its artifacts. Applications must not assume FIT4J's Apache-2.0
license grants any right to use or redistribute DynamoDB Local. After adding the dependency, place
`@EmbeddedDynamoDB` on the test class. That way
the test library will start an embedded DynamoDB instance and override the AWS DynamoDB client bean definition
in your service with the embedded DynamoDB client.

# How to Work with Embedded Redis?

If you don't want to use Testcontainers to bootstrap Redis server, you have another choice, running redis embedded. You
can use `@EnableEmbeddedRedis` annotation on top of your test to enable it.

```kotlin
@EnableEmbeddedRedis  // Uses random port (default behavior)
@FIT
class SampleFIT {
    @Test
    fun `test with embedded redis`() {
        // Redis is available at the port exposed in fit4j.embeddedRedisServer.port
    }
}
```

The `@EnableEmbeddedRedis` annotation accepts optional parameters:
* `port`: Specific port to run Redis on (default: `6379`)
* `useRandomPort`: Whether to use a random port instead of the specified port (default: `true`)

Examples:

```kotlin
@EnableEmbeddedRedis(useRandomPort = true)  // Use random port (default)
@FIT
class RandomPortRedisFIT { }

@EnableEmbeddedRedis(port = 6379, useRandomPort = false)  // Use specific port 6379
@FIT
class FixedPortRedisFIT { }
```

The port on which Redis runs is exposed as `fit4j.embeddedRedisServer.port` property in the ApplicationContext, which you can reference in your `application-test.properties`:

```properties
spring.redis.port=${fit4j.embeddedRedisServer.port}
```

# How to Work with Embedded Postgres?

If you do not want to use Testcontainers for PostgreSQL, you can run an embedded Postgres instance (powered by [Zonky Embedded Postgres](https://github.com/zonkyio/embedded-postgres)). Annotate the test class with `@EnableEmbeddedPostgres`. FIT4J starts the server on a **random free TCP port** before the Spring `ApplicationContext` is refreshed and registers an `EmbeddedPostgresServer` bean.

```kotlin
import org.fit4j.annotation.FIT
import org.fit4j.postgres.EnableEmbeddedPostgres

@EnableEmbeddedPostgres
@FIT
class SampleFIT {
    @Test
    fun `test with embedded postgres`() {
        // Postgres is available at the port exposed in fit4j.embeddedPostgresServer.port
    }
}
```

The port is exposed as `fit4j.embeddedPostgresServer.port`. Point your datasource at it in `application-test.properties` (Zonky defaults: user `postgres`, password `postgres`, database `postgres`):

```properties
spring.datasource.url=jdbc:postgresql://localhost:${fit4j.embeddedPostgresServer.port}/postgres
spring.datasource.username=postgres
spring.datasource.password=postgres
```

### Optional init script

After the server starts, FIT4J looks for an optional SQL init script on the classpath and runs it once if the resource exists. The classpath-relative path is configurable via `fit4j.embeddedPostgresServer.initScript` (default: `embedded-postgres-init.sql`):

```properties
fit4j.embeddedPostgresServer.initScript=schema/postgres-init.sql
```

Use this for schema or seed data that should exist for every test sharing that context.

Docker is not required. Prefer Testcontainers PostgreSQL when you need a specific image, extra extensions, or network-fault injection.

# How to Work with Other Misc Stuff?

## Using VerificationHelper for Object and Request Verification

FIT4J provides a `VerificationHelper` bean that simplifies verification of objects, JSON content, and HTTP requests in your tests. This helper is automatically configured and can be injected into your test classes.

### Available VerificationHelper Methods

The `VerificationHelper` bean (available as `verifier`) provides the following methods:

* **`verifyObject(expectedJson: String, entity: Any)`**: Verifies an object (Protobuf message or regular object) against expected JSON representation
* **`verifyJson(expectedJson: String, actualJson: String)`**: Compares two JSON strings for equality
* **`verifyHttpRequest(path: String, method: String, requestBody: Any?, position: Int)`**: Verifies HTTP requests made to external services

### Verifying Protobuf Messages

The `verifyObject` method works seamlessly with Protobuf messages. When verifying Protobuf objects, it uses the `JsonFormat.Parser` and `JsonFormat.Printer` beans provided by the library for JSON serialization and deserialization.

The library handles complex Protobuf types automatically, including those with `com.google.protobuf.Any` fields. Normally, you would need to configure the `Parser` and `Printer` beans with `com.google.protobuf.Descriptors.Descriptor` instances, but FIT4J transparently handles this registration behind the scenes.

**Example:**

```kotlin
import org.fit4j.annotation.FIT
import org.fit4j.helper.VerificationHelper
import org.springframework.beans.factory.annotation.Autowired
import org.junit.jupiter.api.Test

@FIT
class SampleFIT {
    @Autowired
    private lateinit var verifier: VerificationHelper

    @Test
    fun `verify protobuf message with nested Any fields`() {
        // Get a protobuf object from your service
        val actualProtoObject = getProtoObjectFromService()

        // Verify it against expected JSON
        verifier.verifyObject(
            """
            {
                "values": {
                    "@type": "type.googleapis.com/com.example.Foo",
                    "id": 123,
                    "name": "Foo"
                }
            }
            """.trimIndent(),
            actualProtoObject
        )
    }
}
```

### Verifying Regular Objects

The `verifyObject` method also works with regular Java/Kotlin objects. It compares field values using reflection:

```kotlin
@Test
fun `verify regular object`() {
    val user = User(id = 1, name = "John", email = "john@example.com")

    verifier.verifyObject(
        """
        {
            "id": "1",
            "name": "John",
            "email": "john@example.com"
        }
        """.trimIndent(),
        user
    )
}
```

### Verifying JSON Strings

When you have two JSON strings and want to compare them semantically (ignoring formatting differences):

```kotlin
@Test
fun `verify JSON equality`() {
    val expectedJson = """{"id": 123, "name": "Foo"}"""
    val actualJson = getJsonFromService()

    verifier.verifyJson(expectedJson, actualJson)
}
```

### Verifying HTTP Requests Made to External Services

The `verifyHttpRequest` method allows you to verify that your service made the correct HTTP calls to external services (via MockWebServer):

```kotlin
@Test
fun `verify HTTP request to external service`() {
    // Trigger your service logic that makes HTTP calls
    myService.performAction()

    // Verify the HTTP request made by your service
    verifier.verifyHttpRequest(
        path = "/api/external/endpoint",
        method = "POST",
        requestBody = mapOf("key" to "value"),
        position = 0  // First request to this path
    )
}

@Test
fun `verify HTTP request without checking body`() {
    myService.performAction()

    // Verify just path and method (default position = 0)
    verifier.verifyHttpRequest(
        path = "/api/health",
        method = "GET",
        requestBody = null
    )
}
```

**Note**: The `position` parameter allows you to verify multiple requests to the same endpoint (0-indexed).

# Configuration Properties Reference

The FIT4J library exposes and uses various configuration properties starting with `fit4j.`. This section provides a comprehensive reference of all available properties.

## FIT4J Configuration Properties

| Property Name                                                  | Type | Default Value | Description |
|----------------------------------------------------------------|------|---------------|-------------|
| **Test Class Properties**                                      |
| `fit4j.testClass.name`                                         | String | *Auto-set* | Fully qualified name of the current test class. Set automatically when using `@IT` or `@FIT` annotations. |
| `fit4j.testClass.simpleName`                                   | String | *Auto-set* | Simple name of the current test class. Set automatically when using `@IT` or `@FIT` annotations. |
| `fit4j.testClass.isIntegrationTest`                            | Boolean | `true` | Flag indicating that the test class is an integration test. Set automatically when using `@IT` annotation. |
| `fit4j.testClass.isFunctionalIntegrationTest`                  | Boolean | `true` | Flag indicating that the test class is a functional integration test. Set automatically when using `@FIT` annotation. |
| **[Async execution](#testing-async-execution)** |
| `fit4j.async.enabled` | Boolean | `false` | Enables async support in an IT or FIT. `@EnableFit4jAsync` also enables it independently of this flag. |
| `fit4j.async.executors` | String list | Automatic discovery | Comma-separated worker bean names. A nonempty annotation list takes precedence. |
| `fit4j.async.timeout` | Duration | `5s` | Shared budget for caller return, core entry and future completion. Override with `probe(Duration)`. |
| `fit4j.async.probe-release-timeout` | Duration | `15s` | Safety limit for a held worker. The effective limit is at least the probe timeout plus one second. |
| `fit4j.async.tracking.enabled` | Boolean | `true` | Applies only to selected executors in an async-enabled FIT. Disabling tracking preserves execution ID propagation. |
| `fit4j.async.tracking.await-timeout` | Duration | `10s` | Shared wait budget for pending tasks. Ignored when tracking is inactive. |
| **MockWebServer Properties**                                   |
| `fit4j.mockWebServer.host`                                     | String | *Auto-set* | Hostname of the MockWebServer instance. Set automatically when HTTP mocking is enabled. |
| `fit4j.mockWebServer.port`                                     | Integer | *Auto-set* | Port number of the MockWebServer instance. Set automatically when HTTP mocking is enabled. |
| **Embedded Redis Properties**                                  |
| `fit4j.embeddedRedisServer.port`                               | Integer | *Auto-set* | Port number of the embedded Redis server. Set automatically when `@EnableEmbeddedRedis` annotation is used. |
| **Embedded Postgres Properties**                               |
| `fit4j.embeddedPostgresServer.port`                            | Integer | *Auto-set* | Port number of the embedded Postgres server. Set automatically when `@EnableEmbeddedPostgres` annotation is used. |
| `fit4j.embeddedPostgresServer.initScript`                      | String | `embedded-postgres-init.sql` | Classpath-relative path of an optional SQL script executed once after `@EnableEmbeddedPostgres` starts the server. Skipped if the resource does not exist. |
| **Kafka Properties**                                           |
| `fit4j.kafka.waitTimeout`                                      | Long | `1000` | Timeout in milliseconds for waiting between retry attempts when checking for Kafka messages. |
| `fit4j.kafka.waitLoopCount`                                    | Integer | `30` | Maximum number of retry loops when waiting for Kafka messages. Total timeout = `waitTimeout * waitLoopCount` (default: 30 seconds). |
| `fit4j.kafka.delayBeforeMessageConsumption`                    | Long | `500` | Delay in milliseconds introduced before Kafka message consumption. Helps ensure database transactions are committed before message processing. |
| `fit4j.kafka.executionIdPropagation.enabled`                   | Boolean | `true` | When `true`, stamps `x-fit4j-test-execution-id` on `KafkaTemplate` sends and binds the id on `@KafkaListener` worker threads. |
| `fit4j.kafka.topicCleaner.enabled`                             | Boolean | `false` | Enables automatic cleanup of Kafka topics after each test method execution. Set to `true` to enable. |
| **Declarative Fixture Properties**                             |
| `fit4j.declarativeTestFixtureDrivenResponseGeneration.enabled` | Boolean | `false` | Enables declarative test fixture-driven response generation mode. When enabled, only declarative fixtures are used (programmatic builders are ignored). |
| **Database Cleanup Properties**                                |
| `fit4j.dbcleanup.enabled`                                      | Boolean | `false` (`@IT`) / `true` (`@FIT`) | Enables automatic database cleanup after each test method when a `DataSource` is present. Set by `@IT` / `@FIT` via `@TestPropertySource`; override per test if needed. |
| `fit4j.dbcleanup.dataSource`                                     | String | `dataSource` | Bean name of the `DataSource` used for cleanup when multiple `DataSource` beans exist. Ignored when exactly one `DataSource` bean is present. FIT4J creates its own transaction manager for cleanup scoped to this data source. |
| `fit4j.dbcleanup.exclude-tables`                               | String (comma-separated) | *(empty)* | Simple table names skipped by post-test truncate and identifier reset. Matching is case-insensitive. PostgreSQL truncates the remaining tables in one `TRUNCATE t1, t2, …` statement (no `CASCADE`, no `session_replication_role`). Excluding a referenced parent while truncating only the child is supported; excluding a parent that must still be truncated while leaving a referencing child will fail at truncate time. |
| **TestContainer Properties**                                   |
| `fit4j.<container-name>.host`                                  | String | *Auto-set* | Host address of the container. Set automatically for each container definition in `fit4j-test-containers.yml`. |
| `fit4j.<container-name>.port`                                  | Integer | *Auto-set* | First mapped port of the container. Set automatically for containers with exposed ports. |
| `fit4j.<container-name>.<exposed-property>`                    | Various | *Auto-set* | Any property listed in the `exposedProperties` section of a container definition. For example, `jdbcUrl`, `username`, `password`, etc. |
| **Network Fault Properties**                                   |
| `fit4j.network-fault.toxiproxy.image`                          | String | `ghcr.io/shopify/toxiproxy:latest` | Docker image for the hidden Toxiproxy container when `networkFault` is enabled. |
| `fit4j.network-fault.toxiproxy.compatible-substitute-for`      | String | *(none)* | Compatible substitute image name for private registry mirrors. |

### Notes on Properties:

1. **Auto-set Properties**: Properties marked as "Auto-set" are automatically configured by the library and should not be manually set in your configuration files. They are exposed for use in your test configuration (e.g., `application-test.properties`).

2. **Container Properties**: The format `fit4j.<container-name>.<property>` is dynamic based on your container definitions. The `container-name` corresponds to the `name` field in your `fit4j-test-containers.yml` file.

3. **Usage Example**:
   ```properties
   # Using MockWebServer properties
   externalService.hostname=${fit4j.mockWebServer.host}
   externalService.port=${fit4j.mockWebServer.port}

   # Using embedded Postgres
   spring.datasource.url=jdbc:postgresql://localhost:${fit4j.embeddedPostgresServer.port}/postgres
   spring.datasource.username=postgres
   spring.datasource.password=postgres
   fit4j.embeddedPostgresServer.initScript=schema/postgres-init.sql

   # Using TestContainer properties
   spring.datasource.url=${fit4j.mySQLContainerDefinition.jdbcUrl}
   spring.datasource.username=${fit4j.mySQLContainerDefinition.username}
   spring.datasource.password=${fit4j.mySQLContainerDefinition.password}

   # Configuring Kafka timeouts
   fit4j.kafka.waitTimeout=2000
   fit4j.kafka.waitLoopCount=50

   # Enabling topic cleanup
   fit4j.kafka.topicCleaner.enabled=true

   # Skip seed / migration tables during post-test DB cleanup
   fit4j.dbcleanup.exclude-tables=flyway_schema_history,seed_country
   ```

# License

FIT4J is licensed under the [Apache License, Version 2.0](../LICENSE).

```
Copyright 2024 FIT4J Contributors

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

## Third-Party Licenses

See the [third-party license notice](../LICENSE-THIRD-PARTY.md) for the runtime dependency inventory procedure. The generated CycloneDX SBOM lists the resolved components and their declared licenses. See the [license review record](maintainers/LICENSE_COMPATIBILITY_ANALYSIS.md) for release-specific findings.

# Contributing

We welcome contributions to FIT4J! Please see our [Contributing Guidelines](../CONTRIBUTING.md) for details on how to contribute.

## Quick Start for Contributors

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Make your changes
4. Ensure all tests pass (`./gradlew test`)
5. Commit your changes (`git commit -m 'Add some amazing feature'`)
6. Push to the branch (`git push origin feature/amazing-feature`)
7. Open a Pull Request

Please ensure that:
- All new code follows the existing code style
- Tests are included for new functionality
- Documentation is updated as needed
- Your contributions are licensed under Apache License 2.0

# FAQ

**Q**: Does FIT4J support parallel test execution?

**A**: **Not inside a single JVM** for full `@FIT` / `@IT` suites. FIT4J isolates mock HTTP/gRPC stub state, failed calls, and `@TestScoped` beans by **execution id**, but Spring **context caching**, Testcontainers, and many embedded services are still shared in one process—enabling JUnit 5 parallel execution can cause races and flaky tests. **Within each test JVM, `@FIT` / `@IT` tests should run sequentially**, and you should keep `junit.jupiter.execution.parallel.enabled=false` (see [Important Limitations](#️-important-limitations)). **You can still speed up CI** by running tests in **multiple forked JVMs** (e.g. Gradle `maxParallelForks` > 1 or Maven Surefire `forkCount` > 1), which isolates process-wide state while tests in each fork run one after another. Watch memory, CPU, and shared resources such as Testcontainers.

**Q**: Which method should I prefer to use for FITs, declarative or programmatic fixture definitions?

**A**: The FIT4J test library provides you with the ability to define your test fixtures both in a programmatic and
declarative fashion. They are functionally equivalent, and you can choose the one that fits your needs better. However,
be aware that the programmatic fixture definitions are defined with the creation of a `@TestConfiguration` class in your test
and this will cause the Spring ApplicationContext to be recreated for your test class. This means that if the number of
your tests are high, and for example, you also depend on Testcontainers, it might slow down your test execution
and memory consumption of the TestContainers platform (Rancher Desktop) might increase. On the other hand, declarative
fixture definitions are defined in a YAML file, and they are read only once by the test infrastructure and
served to all test classes. This means that the Spring ApplicationContext is not recreated for each test class, and the
test execution is faster and more memory efficient. Therefore, it is recommended to use declarative fixture definitions
whenever possible.

**Q**: What is the difference between `@FIT` and `@IT` annotations?

**A**: `@IT` annotation just enables several configuration properties and infrastructural beans that are useful or
necessary for ordinary integration tests which try to verify interactions among several components such as interaction between
gRPC controller and service layers, or interactions between service and repository layers etc. Those configuration properties
and infrastructural beans are also provides a basis for the tests written with `@FIT` annotation. That annotation enable full
FIT environment such as programmatic and declarative request-response trainings support, sync call and async message tracking
etc, which are not available when `@IT` annotation is used. Here is the complete list of features that are available for tests
written with those annotations. Here is a more detailed table that lists available functionalities with each annotation.

|                                                                                                                                                                                                                                                                     | @IT | @FIT | @FIT(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) |
|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------|-----------------|----------------------------------------------------------------|
| testClass FQN and simple names are exposed as an environment properties fit4j.testClass.name, fit4j.testClass.simpleName                                                                                                                                            | Yes              | Yes             | Yes                                                            |
| DynamoDBEmbedded is exposed as a Spring bean if @EmbeddedDynamoDB annotation is used in test class                                                                                                                                                                  | Yes              | Yes             | Yes                                                            |
| spring.kafka.bootstrap-servers property is set if @EnableEmbeddedKafka or @EmbeddedKafka is used in test class                                                                                                                                                      | Yes              | Yes             | Yes                                                            |
| EmbeddedRedisServer is exposed as a Spring bean along with its port as an environment property fit4j.embeddedRedisServer.port if @EnableEmbeddedRedis annotation is used in test class                                                                                    | Yes              | Yes             | Yes                                                            |
| EmbeddedPostgresServer is exposed as a Spring bean along with its port as an environment property fit4j.embeddedPostgresServer.port if @EnableEmbeddedPostgres annotation is used in test class                                                                    | Yes              | Yes             | Yes                                                            |
| gRPC server runs in-process; FIT4J sets `spring.grpc.client.channel.testGrpcService.target` to the mock server channel | Yes              | Yes             | Yes                                                            |
| okhttp3 MockWebServer is exposed as a Spring bean along with its host and port values as environment properties fit4j.mockWebServer.host, fit4j.mockWebServer.port if it is available in test classpath | Yes              | Yes             | Yes                                                            |
| Declarative Test Container support is enabled if @Testcontainers annotation is used in test class                                                                                                                                                                   | Yes              | Yes             | Yes                                                            |
| `DatabaseTestSupport` bean (H2/MySQL/PostgreSQL) when a `DataSource` is present                                                                                                                                                                                      | Yes              | Yes             | Yes                                                            |
| Automatic post-test DB cleanup (`fit4j.dbcleanup.enabled`; default off for `@IT`, on for `@FIT`)                                                                                                                                                                     | No (default)     | Yes (default)   | Yes (default)                                                  |
| [Async probes and execution ID propagation](#testing-async-execution) when async support is enabled | Yes | Yes | Yes |
| Automatic task tracking and finalization for selected executors when async support is enabled | No | Yes by default | Yes by default |
| gRPC & HTTP request-response training and call tracking capability is enabled                                                                                                                                                                                       | No               | Yes             | Yes                                                            |
| gRPC automatic service and type descriptor discovery capability is enabled                                                                                                                                                                                          | No               | Yes             | Yes                                                            |
| Kafka message tracking capability is enabled                                                                                                                                                                                                                        | No               | Yes             | Yes                                                            |
| Google JsonFormat Printer & Parser classes are exposed as Spring bean if they are in class path                                                                                                                                                                     | No               | Yes             | Yes                                                            |
| `TestRestTemplate` (automatically configured when a local test web server is available) | No | Yes (with local HTTP server) | Yes (with local HTTP server) |
