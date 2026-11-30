# FIT4J architecture

This document describes the implementation. See the [compatibility contract](../COMPATIBILITY.md) for supported API and configuration.

## Spring test context

`@FIT` and `@IT` are entry points into Spring Boot testing. Spring discovers FIT4J context customizer factories through
[`spring.factories`](../src/main/resources/META-INF/spring.factories). The factories examine the test annotations and available classes to select infrastructure such as embedded services, HTTP and gRPC mocks, and Testcontainers. Context customizers can register beans or expose endpoint properties before the context is refreshed.

FIT4J auto-configurations are discovered through [`AutoConfiguration.imports`](../src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports). Their conditions select features for the active test and the available classpath. A plain Spring Boot test can keep FIT4J on the classpath without activating its test infrastructure.

## Test lifecycle and execution state

1. Spring loads or reuses the configured application context.
2. [`Fit4JTestExtension`](../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) drives the JUnit method lifecycle. FIT4J registers execution state and makes it available to the test and its request handlers.
3. Fixture definitions and programmatic training determine mock responses. Test code can inspect tracked calls and messages when verifying its assertions. See the [user guide](USER_GUIDE.md) for fixture resolution and response precedence.
4. Method teardown releases the execution state. Resources tied to the Spring context follow its lifecycle and can outlive a single test method when the context is cached.

[`Fit4jTestExecutionRegistry`](../src/main/kotlin/org/fit4j/context/Fit4jTestExecutionRegistry.kt) associates a test execution ID with its state. HTTP and gRPC interceptors and Kafka producer and listener integration carry that ID across worker boundaries. Spring MVC async dispatch also restores the execution ID where supported. [`TestScope`](../src/main/kotlin/org/fit4j/scope/TestScope.kt) uses the ID to resolve per-test beans.

Execution IDs isolate tracked state. Context-scoped servers, brokers, and databases can still be shared. Keep tests sequential within a JVM and follow the [concurrency rules](../COMPATIBILITY.md#concurrency-and-process-model) when running multiple forks.
