# FIT4J

FIT4J helps you write functional integration tests for Spring Boot services. Use `@FIT` to exercise your service with HTTP and gRPC mocks, declarative fixtures, Kafka, or embedded and container-backed infrastructure.

## Compatibility & Requirements

FIT4J 1.x targets Spring Boot 4.1.x and Java 17 or newer. Container-backed tests require a Docker-compatible runtime. See the [compatibility contract](COMPATIBILITY.md) for platform and dependency support.

## Add the Library Dependency

### From Maven Central

Use Maven Central for released versions and add the snapshot repository below for the version shown here if it ends in `-SNAPSHOT`. FIT4J 1.0 targets **Spring Boot 4.1.x** and requires **Java 17 or newer**. The repository uses the Gradle 9.1.0 wrapper.

**Gradle (Kotlin DSL):**
<!--fit4jVersion-->
```kotlin
dependencies {
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.0"))
    testImplementation("io.github.harezmi:fit4j:1.1.0-SNAPSHOT")
}
```
<!--/fit4jVersion-->

**gRPC is optional.** Add `spring-boot-starter-grpc-server` + `spring-boot-starter-grpc-client` + `io.grpc:grpc-inprocess` on the test classpath only when you write gRPC FITs (see [BOOT4_MIGRATION.md](docs/BOOT4_MIGRATION.md#gRPC-optional--only-for-grpc-fit-tests)).

**Gradle (Groovy DSL):**
<!--fit4jVersion-->
```groovy
dependencies {
    testImplementation platform('org.springframework.boot:spring-boot-dependencies:4.1.0')
    testImplementation 'io.github.harezmi:fit4j:1.1.0-SNAPSHOT'
}
```
<!--/fit4jVersion-->

> FIT4J 1.x publishes explicit versions for its direct dependencies and does not export the Boot BOM. Keep the
> platform declaration above so your application owns dependency alignment. gRPC starters remain optional and
> must be added only for gRPC FITs.

**Maven:**
<!--fit4jVersion-->
```xml
<dependency>
    <groupId>io.github.harezmi</groupId>
    <artifactId>fit4j</artifactId>
    <version>1.1.0-SNAPSHOT</version>
    <scope>test</scope>
</dependency>
```
<!--/fit4jVersion-->

### Snapshot Versions

To use SNAPSHOT versions, add the Central Portal snapshots repository (`mavenCentral()` alone does not resolve snapshots):

**Gradle:**
```kotlin
repositories {
    mavenCentral()
    maven {
        name = "centralPortalSnapshots"
        url = uri("https://central.sonatype.com/repository/maven-snapshots/")
        mavenContent {
            snapshotsOnly()
        }
    }
}
```

**Maven:**
```xml
<repositories>
    <repository>
        <id>central-portal-snapshots</id>
        <url>https://central.sonatype.com/repository/maven-snapshots/</url>
        <snapshots>
            <enabled>true</enabled>
        </snapshots>
        <releases>
            <enabled>false</enabled>
        </releases>
    </repository>
</repositories>
```

### From Maven Local (for development)

If you're developing FIT4J locally, install it to your local Maven repository:

```bash
cd /path/to/fit4j
./gradlew publishToMavenLocal
```

Then use it in your projects without any additional repository configuration.

## Write your first test

Place the test where Spring Boot can discover your application configuration:

```kotlin
import org.fit4j.annotation.FIT
import org.junit.jupiter.api.Test

@FIT
class ApplicationTest {
    @Test
    fun contextLoads() {
        // Arrange fixtures, call your service, and assert the result here.
    }
}
```

Run it with `./gradlew test` or `mvn test`.

## Testing async execution

From 1.1, add `@EnableFit4jAsync` to an `@IT` or `@FIT` to test an asynchronous shell with a fake business core.
A probe holds the core while it checks that the shell returns control on a separate thread with the future still pending.
For fire-and-forget calls, it checks that the caller returns while the core is held.
In a FIT, use `async.awaitCompletion()` before checking a background task's business effect.
Use `async.executionHistory()` to inspect submissions to selected Spring executors.
Async support is off by default.

See the [async guide](docs/USER_GUIDE.md#testing-async-execution), the [payment notification example](examples/example-async/README.md) and runnable
[Java](verification/consumers/gradle/java-consumer/src/test/java/example/AsyncJavaConsumerTest.java) and
[Kotlin](verification/consumers/gradle/kotlin-consumer/src/test/kotlin/example/AsyncKotlinConsumerTest.kt) tests.

## Documentation

- [User guide](docs/USER_GUIDE.md) covers fixtures, mock APIs, embedded services, Testcontainers, and configuration properties.
- [Operational limits](#operational-limits)
- [Architecture](docs/ARCHITECTURE.md) describes context setup, execution state, and lifecycle.
- [Examples](examples/README.md) and [Spring Boot migration guide](docs/BOOT4_MIGRATION.md)
- [Changelog](CHANGELOG.md), [support policy](COMPATIBILITY.md#support-policy), [security policy](SECURITY.md), and [contributing](CONTRIBUTING.md)

## Operational limits

Run FIT4J tests sequentially within each JVM. See the [operational limits in the user guide](docs/USER_GUIDE.md#operational-limits) for parallel forks, fixed ports, native services, and database cleanup.

FIT4J is licensed under [Apache 2.0](LICENSE). See the [third-party license notice](LICENSE-THIRD-PARTY.md) for the resolved dependency inventory procedure.
