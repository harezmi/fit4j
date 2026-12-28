# Functional Integration Tests Library Usage Examples

This project contains examples of how to use FIT with various other libraries and frameworks. The example projects are completely self-contained. They can be run independently.
Aside from the library dependency itself, the other dependencies listed in each example project's `build.gradle.kts` file is sufficient
to make use of the example in your own service.

**Build notes:** Examples share the same toolchain as the main library — JDK **25** for compile/test (Gradle auto-provisioned), **Java 17** bytecode, Spring Boot **4.1.x**, FIT4J **<!--fit4jVersion-->1.1.0-SNAPSHOT<!--/fit4jVersion-->**. Version pins live in [`gradle.properties`](gradle.properties).

Examples resolve FIT4J from the isolated candidate repository under the root build directory. This verifies the
published Gradle module metadata without relying on a composite build or `mavenLocal()`. Run from the repository root:

```bash
./gradlew verifyExamples
```

Migrating from Boot 3.5? See the [Spring Boot migration guide](../docs/BOOT4_MIGRATION.md).

## HTTP Test Client

`@FIT` automatically configures Spring Boot's `TestRestTemplate` when a local HTTP test server is available.
You do not need to add `@AutoConfigureTestRestTemplate` to individual FIT classes; existing redundant annotations can be removed.

```kotlin
import org.fit4j.annotation.FIT
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.TestRestTemplate

@FIT
class MyHttpFIT {
    @Autowired
    lateinit var testRestTemplate: TestRestTemplate
}
```

The default `@FIT` web environment is `RANDOM_PORT`. `MOCK`, `NONE`, and gRPC-only contexts without a local HTTP
server do not receive an automatically configured `TestRestTemplate`. A user-defined bean takes precedence.

This client calls the application under test. It does not replace the `RestClient` or `RestTemplate` configuration
used to call external services, such as the clients in `example-rest` that exercise FIT4J's mock HTTP server.

Here is the list of examples:
* [Basic](example-basic/) contains test examples to demonstrate how to start writing FITs using the library.
* [Async execution](example-async/) tests payment notification shells with probes and verifies persisted delivery and executor routing in a FIT.
* [gRPC](example-grpc/) contains test examples to demonstrate how to write FITs for gRPC calls (`@ImportGrpcClients`).
* [HTTP/REST](example-rest/) contains test examples to demonstrate how to write FITs for HTTP/REST calls.
* [Cucumber](example-cucumber/) runs Cucumber scenarios with `@FIT` Spring context, execution-scope hooks, and mock HTTP worker stubbing (`Fit4J.http`).
* [Kafka Embedded](example-kafka/) contains test examples to demonstrate how to write FITs for Kafka using Embedded Kafka Broker coming with Spring Kafka Test Library.
* [Kafka with Testcontainers](example-kafka-testcontainers) contains test examples to demonstrate how to write FITs for Kafka using Testcontainers.
* [Elasticsearch](example-elastic-search/) contains test examples to demonstrate how to write FITs accessing Elasticsearch using Testcontainers.
* [Redis](example-redis/) contains test examples to demonstrate how to write FITs tests accessing Redis using Testcontainers.
* [Redis Embedded](example-redis-embedded) contains test examples to demonstrate how to write FITs accessing Redis running as Embedded.
* [MySQL DB](example-mysql/) contains test examples to demonstrate how to write FITs accessing MySQL using Testcontainers.
* [H2 DB InMemory](example-h2/) contains test examples to demonstrate how to write FITs using H2 Embedded Database.
* [DynamoDB Embedded](example-dynamodb/) contains test examples to demonstrate how to write FITs accessing DynamoDB running as Embedded.
* [DynamoDB with Testcontainers](example-dynamodb-testcontainers/) contains test examples to demonstrate how to write FITs accessing DynamoDB using Testcontainers.
* [S3](example-s3) contains test examples to demonstrate how to write FITs accessing AWS S3 using Localstack Testcontainers.
