# Testing asynchronous payment notifications

Two execution shells delegate to the same synchronous [business core](src/main/kotlin/org/fit4j/examples/async/PaymentNotificationProcessor.kt).
The [annotated service](src/main/kotlin/org/fit4j/examples/async/AsyncPaymentNotificationService.kt)
uses Spring's `@Async` proxy. The [programmatic service](src/main/kotlin/org/fit4j/examples/async/ExecutorBasedPaymentNotificationService.kt)
submits work directly to the same [Spring executor](src/main/kotlin/org/fit4j/examples/async/AsyncConfiguration.kt).

The [shared contract](src/test/kotlin/org/fit4j/examples/async/AsyncPaymentNotificationContract.kt)
uses `@IT` and `@EnableFit4jAsync`. Each subclass injects a real shell. Mockito supplies the processor
so the test can hold the worker inside the business core.

- `verifyFuture` checks that the caller returns a pending future while the worker is held.
  After release, the test checks the worker name, result identity and payment ID.
- `verifyFailure` checks that the original exception reaches the caller through the future.
- The [fire-and-forget tests](src/test/kotlin/org/fit4j/examples/async/FireAndForgetPaymentNotificationIT.kt)
  use `verifyFireAndForget` to check caller return. A separate future records the worker name after
  release because the shell returns no completion handle.

From the FIT4J repository root, publish the local candidate and run this example.

```bash
./gradlew publishMavenPublicationToCandidateRepository
./examples/gradlew -p examples :example-async:test
```

Run `./gradlew verifyExamples` to include every example. See the [async guide](../../docs/USER_GUIDE.md#testing-async-execution)
for executor discovery, timeouts and FIT task tracking.
