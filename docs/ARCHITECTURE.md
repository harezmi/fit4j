# FIT4J architecture

This document describes the implementation. See the [compatibility contract](../COMPATIBILITY.md) for supported API and configuration.

## Spring test context

`@FIT` and `@IT` are entry points into Spring Boot testing. Spring discovers FIT4J context customizer factories through
[`spring.factories`](../src/main/resources/META-INF/spring.factories). The factories examine the test annotations and available classes to select infrastructure such as embedded services, HTTP and gRPC mocks, and Testcontainers. Context customizers can register beans or expose endpoint properties before the context is refreshed.

FIT4J auto-configurations are discovered through [`AutoConfiguration.imports`](../src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports). Their conditions select features for the active test and the available classpath. A plain Spring Boot test can keep FIT4J on the classpath without activating its test infrastructure.

## Test lifecycle and execution state

1. Spring loads or reuses the configured application context.
2. In a `@FIT`, [`Fit4JTestExtension`](../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) drives the JUnit method lifecycle. FIT4J registers execution state and makes it available to the test and its request handlers.
3. Fixture definitions and programmatic training determine mock responses. Test code can inspect tracked calls and messages when verifying its assertions. See the [user guide](USER_GUIDE.md) for fixture resolution and response precedence.
4. A tracked `@FIT` waits for pending tasks before verifying failed calls.
5. Method teardown releases the execution state. Resources tied to the Spring context follow its lifecycle and can outlive a single test method when the context is cached.

[`Fit4jTestExecutionRegistry`](../src/main/kotlin/org/fit4j/context/Fit4jTestExecutionRegistry.kt) associates a test execution ID with its state. HTTP and gRPC interceptors and Kafka producer and listener integration carry that ID across worker boundaries. Spring MVC async dispatch also restores the execution ID where supported. [`TestScope`](../src/main/kotlin/org/fit4j/scope/TestScope.kt) uses the ID to resolve per-test beans.

Execution IDs isolate tracked state. Context-scoped servers, brokers, and databases can still be shared. Keep tests sequential within a JVM and follow the [concurrency rules](../COMPATIBILITY.md#concurrency-and-process-model) when running multiple forks.

## Async probe coordination

[DefaultAsyncProbe](../src/main/kotlin/org/fit4j/async/internal/DefaultAsyncProbe.kt) invokes the real shell
through a dedicated Spring caller executor. A fake or mock supplies the business core.
The caller can return before the worker starts. The probe accepts either event order.

```mermaid
sequenceDiagram
    participant T as Test thread
    participant C as Caller thread
    participant W as Application worker
    T->>C: Invoke shell
    C->>W: Submit work
    par Caller returns
        C-->>T: Return future or finish invocation
    and Worker enters core
        W-->>T: Signal entry and wait for release
    end
    T->>T: Check distinct threads and pending future if applicable
    T->>W: Release core even on verification failure
    opt Future verification
        W-->>T: Observe completion through the shell future
    end
```

See the [probe examples](USER_GUIDE.md#verify-a-future-returning-shell) for the application-facing contract.

## Tracked FIT finalization

[AsyncExecutorPostProcessor](../src/main/kotlin/org/fit4j/async/internal/AsyncExecutorPostProcessor.kt)
instruments selected Spring executors. [AsyncTaskTracker](../src/main/kotlin/org/fit4j/async/internal/AsyncTaskTracker.kt)
accounts for work at submission, including [nested tasks](../src/test/kotlin/org/fit4j/async/AsyncFinalizationFIT.kt#L41).
This lifecycle also applies to tasks submitted without a probe.

```mermaid
flowchart TD
    A[Test returns] --> C[Finalize once]
    B[Test throws] --> C
    C --> D[Wait for pending tasks including child tasks]
    D -->|Drained| E[Verify failed calls]
    D -->|Timeout| F[Report pending tasks]
    E --> G[Preserve primary failure and suppress later errors]
    F --> E
    G --> H[Run user teardown]
    H --> I[Remove execution state and dispose scope]
    I --> J[Run database cleanup if enabled]
```
