# FIT4J 1.x Public API Surface

This classification is the review boundary for `verification/api/fit4j.api`. JVM `public` visibility is not by itself a
support promise; the compatibility baseline intentionally records only the API and SPI categories below.

## Stable application API

- `org.fit4j.Fit4J` and the HTTP/gRPC DSL types used by its registration blocks.
- `org.fit4j.annotation` test annotations and their defaults.
- Public fixture, request, response, trace, and tracker models in `org.fit4j.http`, `org.fit4j.grpc`,
  `org.fit4j.kafka`, `org.fit4j.mock`, and `org.fit4j.mock.declarative`.
- Database cleanup contracts and implementations in `org.fit4j.dbcleanup`.
- Embedded-service annotations and controls in `org.fit4j.dynamodb`, `org.fit4j.kafka`, `org.fit4j.postgres`,
  and `org.fit4j.redis`.
- Declarative container definitions, population models, and network-fault controls in
  `org.fit4j.testcontainers`.
- `JsonHelper` and `VerificationHelper`, which are documented for direct injection.

These APIs follow the deprecation and binary/source compatibility rules in `COMPATIBILITY.md`. Mutable test
state is scoped to one test execution and is not promised to support parallel tests in one JVM. Non-null Kotlin
parameters reject Java `null` according to Kotlin's generated runtime checks unless explicitly documented.

### Async execution testing

The 1.1 development build exposes ten types in `org.fit4j.async`. Their first release establishes the
compatibility contract. See the [usage guide](USER_GUIDE.md#testing-async-execution) and
[reviewed JVM signatures](../verification/api/fit4j.api).

| Type | Application-facing members |
|---|---|
| `@EnableFit4jAsync` | `executors` defaults to an empty array. Explicit names take precedence over the property. |
| `AsyncTestSupport` | `probe()`, `probe(Duration)`, `awaitCompletion()`, `awaitCompletion(Duration)`, `executionHistory()`, `taskDecorator()` |
| `AsyncProbe<T>` | `holdReturning(T)`, `holdThrowing(Throwable)`, `verifyFuture(Callable)`, `verifyFailure(Callable)`, `verifyFireAndForget(Runnable)` |
| `AsyncExecution<T>` | Read-only `result`, `caller`, `worker` |
| `AsyncFailure` | Read-only `cause`, `caller`, `worker` |
| `AsyncThreadInfo` | Read-only `id`, `name` |
| `AsyncTaskState` | `WAITING`, `RUNNING`, `COMPLETED`, `CANCELLED`, `REJECTED` |
| `AsyncTaskInfo` | Read-only `id`, `executorName`, `state`, nullable `worker` and `cancellationRequested` |
| `AsyncExecutionHistory` | Immutable snapshot list; `filterByExecutor`, `toString` diagnostic dump |
| `AwaitCompletionFailedException` | Unchecked failure from either `awaitCompletion` overload; inspect `cause` |

FIT4J supplies the support and probe interfaces for callers. They carry no extension SPI guarantee.
Custom implementations built against earlier development snapshots must implement both
`awaitCompletion` overloads and `executionHistory()` before use with this candidate.
Explicit waits throw `AwaitCompletionFailedException` on failure; inspect `cause` for the specific reason.
Both waits and `executionHistory()` require an active tracked FIT. The duration override applies to
one call. History returns an immutable `List<AsyncTaskInfo>` in registration order without waiting.
The worker is available after task entry. `COMPLETED` covers normal and exceptional exits.
Live task records and submission methods remain internal. See the [delivery and routing examples](USER_GUIDE.md#verify-a-fire-and-forget-result-in-a-fit).

## Stable extension SPI

- Mocking: `MockResponseProvider`, `MockResponseJsonBuilder`, `CallTrace`, `CallTraceFactory`, and
  `MockResponseFactory`.
- Declarative fixtures: `DeclarativeTestFixtureBuilder`, `JsonToMockResponseConverter`, `TestFixture`, and
  related predicate/group contracts.
- Protocol-specific response builders and documented HTTP/gRPC extension interfaces.
- Containers: `TestContainerDefinition`, `DataPopulatingTestContainerDefinition`, and
  `TestContainerDataPopulator`.
- Kafka serializer/deserializer and consumer-definition contracts intended for application customization.

SPI implementations are created and called by FIT4J/Spring. Implementations should be stateless or scoped to
one test execution and should propagate configuration failures rather than returning ambiguous partial state.

## Internal infrastructure

The following remain JVM-public where Spring discovery, proxying, reflection, or framework callbacks require
it, but are excluded from the compatibility baseline:

- `org.fit4j.async.internal`, including caller pools, executor proxies and tracking records,
- all `org.fit4j.autoconfigure`, `org.fit4j.context`, `org.fit4j.expression`, and `org.fit4j.scope` types;
- classpath scanners, registries, context/server dispatchers, bean post-processors, property-source factories,
  parsers, registrars, and definition providers listed in `apiValidation.ignoredClasses` in `build.gradle.kts`.

There is no experimental category for 1.0. A declaration must be added to one of the stable categories and to
the reviewed API dump before it becomes supported.
