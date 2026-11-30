# Spring Boot 4.1 migration guide (FIT4J consumers)

FIT4J **1.0** targets **Spring Boot 4.1.x** and requires **Java 17 or newer**. For Spring Boot 3.5, use a FIT4J release that supports that Boot line.

For FIT4J 1.0 installation and optional dependencies, see the [installation guide](../README.md#add-the-library-dependency) and [feature classpath guide](DEPENDENCY_SURFACE.md#feature-classpath-guide). Embedded DynamoDB requires an explicit DynamoDB Local test dependency.

This guide summarizes what you need to change in **your service tests** when upgrading from FIT4J on Boot 3.5 to FIT4J on Boot 4.

## Version matrix

| Component | Boot 3.5 (previous) | Boot 4 (current FIT4J) |
|-----------|---------------------|-------------------------|
| Spring Boot | 3.5.x | **4.1.0** |
| gRPC integration | `net.devh:grpc-spring-boot-starter` | **Boot gRPC starters** (`spring-boot-starter-grpc-server` + `spring-boot-starter-grpc-client`) |
| Kotlin | 2.0.x | **2.3.21** (align with Boot 4.1 BOM) |
| JUnit | JUnit 5 | **JUnit 6** (via `spring-boot-starter-test-classic`) |
| Jackson (default HTTP) | Jackson 2 | **Jackson 3** (`tools.jackson.*`) |
| Testcontainers (BOM) | 1.x | **2.0.5** (via Boot 4.1 BOM — no pin required) |

Pins for the FIT4J build: [`gradle.properties`](../gradle.properties).

## Gradle / Maven dependencies

### Spring Boot 4 modular starters

Boot 4 splits several starters. FIT4J and its examples use:

```kotlin
implementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.0"))
implementation("org.springframework.boot:spring-boot-starter-classic") // or starter-jdbc etc.
testImplementation("org.springframework.boot:spring-boot-starter-test-classic")
testImplementation("org.springframework.boot:spring-boot-starter-webmvc")   // embedded HTTP server tests
testImplementation("org.springframework.boot:spring-boot-resttestclient") // TestRestTemplate
testImplementation("org.springframework.boot:spring-boot-restclient")   // RestTemplateBuilder / RestClient
testImplementation("org.springframework.boot:spring-boot-jackson2")       // optional: Jackson 2 stack
```

### gRPC (optional — only for gRPC FIT tests)

FIT4J does **not** force `spring-boot-starter-grpc-*` on your classpath. HTTP-only, Kafka-only, or DB-only FITs work with FIT4J alone (plus the Boot BOM).

Add Boot gRPC starters **only when** you write gRPC FITs (`@ImportGrpcClients`, protobuf fixtures, etc.):

```kotlin
testImplementation("org.springframework.boot:spring-boot-starter-grpc-server")
testImplementation("org.springframework.boot:spring-boot-starter-grpc-client")
testImplementation("io.grpc:grpc-inprocess")
// optional test transport helpers:
testImplementation("org.springframework.boot:spring-boot-starter-grpc-server-test")
testImplementation("org.springframework.boot:spring-boot-starter-grpc-client-test")
```

When starters are present, FIT4J auto-registers the in-process mock gRPC server (`IntegrationTestGrpcAutoConfiguration` + `TestGrpcAutoConfiguration`). Without them, those autoconfigurations stay off.

Pin `io.grpc` artifacts to a single version if the BOM and spring-grpc-core disagree (FIT4J uses **1.81.0**):

```kotlin
val grpcVersion = "1.81.0"

configurations.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "io.grpc" && requested.name !in setOf("grpc-kotlin-stub", "protoc-gen-grpc-java", "protoc-gen-grpc-kotlin")) {
            useVersion(grpcVersion)
        }
    }
}
```

### Testcontainers 2.0

FIT4J **0.1.0+** uses Testcontainers **2.x** from the Spring Boot 4.1 BOM. **Do not** pin Testcontainers to 1.x — mixed 1.x/2.x classpaths cause `NoClassDefFoundError: org/testcontainers/shaded/...` at runtime.

Module artifact IDs changed in 2.0 (prefix `testcontainers-`):

| 1.x artifact | 2.x artifact |
|--------------|--------------|
| `junit-jupiter` | `testcontainers-junit-jupiter` |
| `kafka` | `testcontainers-kafka` |
| `mysql` | `testcontainers-mysql` |
| `postgresql` | `testcontainers-postgresql` |
| `elasticsearch` | `testcontainers-elasticsearch` |
| `localstack` | `testcontainers-localstack` |

Let the Boot BOM manage versions — declare dependencies without an explicit version:

```kotlin
testImplementation("org.testcontainers:testcontainers")
testImplementation("org.testcontainers:testcontainers-junit-jupiter")
```

**YAML container class names:** FIT4J resolves legacy 1.x FQCNs (e.g. `org.testcontainers.containers.MySQLContainer`) to their 2.x packages automatically. Updating YAML to canonical names (e.g. `org.testcontainers.mysql.MySQLContainer`) is optional.

**Confluent Kafka:** Testcontainers 2.x `KafkaContainer` targets `apache/kafka` (KRaft). For `confluentinc/cp-kafka` images, use **7.x+** (FIT4J auto-selects `ConfluentKafkaContainer` for Confluent images). Zookeeper-era images such as `cp-kafka:5.x` no longer work.

**LocalStack:** use `localStack.getEndpoint()` (not `getEndpointOverride(Service.S3)`). Package: `org.testcontainers.localstack.LocalStackContainer`.

### Elasticsearch 9.x (Testcontainers)

FIT4J Testcontainer fixtures use Elasticsearch **9.x** images with TLS enabled. The Java client version comes from the Spring Boot BOM (`elasticsearch-java` 9.x) — **do not pin** to 8.x.

**Container YAML** — use a 9.x image; security is enabled by default (do not set `xpack.security.enabled: false`):

```yaml
- container: org.testcontainers.elasticsearch.ElasticsearchContainer
  name: elasticSearchContainerDefinition
  image: elasticsearch:9.0.4
  initScript: scripts/elasticsearch_initial_data.yml
  env:
    - bootstrap.memory_lock: true
    - ES_JAVA_OPTS: -Xms512m -Xmx512m
```

**Connecting in tests** — use HTTPS and the container CA (Testcontainers sets `ELASTIC_PASSWORD` to `changeme` by default):

```kotlin
import org.fit4j.testcontainers.ElasticsearchConnectionProperties
import org.fit4j.testcontainers.ElasticsearchDataPopulator
import org.testcontainers.elasticsearch.ElasticsearchContainer

val container = elasticsearchDefinition.getContainer() as ElasticsearchContainer
val props = ElasticsearchConnectionProperties.fromElasticsearchContainer(container)
ElasticsearchDataPopulator(props).use { populator ->
    val client = populator.getElasticSearchClient()
    // ...
}
```

Exposed property: `fit4j.<containerName>.httpHostAddress` (e.g. `https://localhost:32768`).

If you previously pinned `elasticSearchVersion=8.15.5` and forced `elasticsearch-java` / `elasticsearch-rest-client` in Gradle, **remove those overrides** when upgrading FIT4J.

## gRPC client stubs in tests

`@GrpcClient` from net.devh is **not** available in spring-grpc 1.0. Use `@ImportGrpcClients` and `@Autowired`:

```kotlin
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.grpc.client.ImportGrpcClients

@ImportGrpcClients(target = "testGrpcService", types = [FooServiceGrpc.FooServiceBlockingStub::class])
@FIT
class MyGrpcFIT {

    @Autowired
    private lateinit var fooGrpcService: FooServiceGrpc.FooServiceBlockingStub

    @Test
    fun `calls service under test`() {
        // ...
    }
}
```

FIT4J's `GrpcContextCustomizer` wires the in-process mock server channel automatically:

- Channel name: **`testGrpcService`** (not `inProcess`)
- Property set at runtime: `spring.grpc.client.channel.testGrpcService.target=in-process:<random-name>`

You normally **do not** need extra `application-test` properties for FIT mock redirection. For production-style channel names in your service code, map them under `spring.grpc.client.channel.*` in your test profile.

FIT4J attaches the test execution-id metadata on spring-grpc client channels via `GrpcChannelBuilderCustomizer` (`fit4jGrpcExecutionIdChannelCustomizer` in `TestGrpcAutoConfiguration`). Use `@ImportGrpcClients` rather than raw `ManagedChannel` `@Bean` definitions; if you must keep `ManagedChannel` beans, point them at `in-process:${spring.grpc.server.inprocess.name}` and add `Fit4jGrpcClientExecutionIdInterceptor` yourself.

### Properties migration (`grpc.*` → `spring.grpc.*`)

| Boot 3 / net.devh | Boot 4.1 / Boot gRPC |
|-------------------|----------------------|
| `grpc.server.inProcessName` | `spring.grpc.server.inprocess.name` |
| `grpc.client.foo.address` | `spring.grpc.client.channel.foo.target` |
| `spring.grpc.client.channels.foo.address` (4.0) | `spring.grpc.client.channel.foo.target` (4.1) |

## HTTP / `TestRestTemplate`

### `TestRestTemplate` is automatic with a local test web server

`@FIT` conditionally enables `@AutoConfigureTestRestTemplate` when Spring Boot can provide a local test web server.
No extra annotation is needed for HTTP server tests. `MOCK`, `NONE`, and gRPC-only contexts without a local HTTP
server are excluded, avoiding the "No local test web server" error. User-defined `TestRestTemplate` beans are preserved.
Remove redundant `@AutoConfigureTestRestTemplate` annotations and their imports from `@FIT` test classes.
Tests using plain `@SpringBootTest` instead of `@FIT` still need Spring Boot's explicit opt-in.

```kotlin
import org.springframework.boot.resttestclient.TestRestTemplate

@FIT
class MyHttpFIT {

    @Autowired
    private lateinit var restTemplate: TestRestTemplate
    // ...
}
```

### Package moves (Boot 4)

| Boot 3 | Boot 4 |
|--------|--------|
| `org.springframework.boot.web.client.RestTemplateBuilder` | `org.springframework.boot.restclient.RestTemplateBuilder` |
| `org.springframework.boot.test.web.client.TestRestTemplate` | `org.springframework.boot.resttestclient.TestRestTemplate` |
| `org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureTestRestTemplate` | `org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate` |

### `@FIT` and `webEnvironment`

`@FIT` defaults to `webEnvironment = RANDOM_PORT` (embedded server). Use `@FIT(webEnvironment = SpringBootTest.WebEnvironment.MOCK)` for `MockMvc`-style tests without a real port.

## Jackson 3 (FIT4J default)

FIT4J **0.1.5+** depends on **Jackson 3** via `spring-boot-jackson` and `tools.jackson.module:jackson-module-kotlin`. Spring Boot 4 auto-configures a `tools.jackson.databind.json.JsonMapper` bean for FIT tests.

### Breaking API change

| Before | After |
|--------|-------|
| `jsonHelper.objectMapper` | `jsonHelper.jsonMapper` (`tools.jackson.databind.json.JsonMapper`) |

### Consumer test dependencies

Align your FIT test classpath with Jackson 3:

```kotlin
testImplementation("org.springframework.boot:spring-boot-jackson")
testImplementation("tools.jackson.module:jackson-module-kotlin")
```

Remove `spring.http.converters.preferred-json-mapper=jackson2` from test `application.properties` (Boot 4 defaults to Jackson 3).

If your service still needs Jackson 2 for legacy code, add **`spring-boot-jackson2`** alongside Jackson 3 (see Boot 4 migration guide).

## Jackson 3 vs Kotlin data classes

Boot 4 uses **Jackson 3** for HTTP message conversion by default. Kotlin `data class` DTOs used with `RestTemplate` / `RestClient` work when **`tools.jackson.module:jackson-module-kotlin`** is on the test classpath (FIT4J brings this transitively).

If deserialization still fails:

1. Add **`spring-boot-jackson2`** and **`jackson-module-kotlin`** and configure Jackson 2 for your clients (legacy stack), or
2. Use **JavaBean-style** mutable classes (`var` properties + no-arg constructor), or
3. Set `spring.jackson.use-jackson2-defaults=true` to align Jackson 3 serialization defaults with Boot 3 behavior.

See [`fit4j-examples/example-rest`](../fit4j-examples/example-rest/) for a working Boot 4 example.

## Running `fit4j-examples` locally

Examples use a **composite Gradle build** (`includeBuild("..")`) so they always resolve the local FIT4J sources. You do not need `publishToMavenLocal` for day-to-day example development:

```bash
cd fit4j-examples
./gradlew test
```

## Further reading

- [README.md](../README.md) — user guide (updated for Boot 4)
- [fit4j-examples/README.md](../fit4j-examples/README.md) — runnable samples
- [index.html](../index.html) — Fit4j Wiki (design companion)
