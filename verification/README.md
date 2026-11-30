# Verification projects

This directory contains isolated builds that verify FIT4J as an external consumer would see it. They are kept
outside the main build and the feature examples so they cannot accidentally resolve FIT4J from project sources.

See the [integration test matrix](INTEGRATION_TEST_MATRIX.md) for feature and platform coverage.

## `consumers/`

Verifies the current local candidate before it is published. The Gradle fixtures consume Gradle module metadata;
the Maven fixture consumes only the generated POM. They cover Java 17, Kotlin, optional-dependency behavior, and
Spring context startup when the configured Docker endpoint is unavailable. They also verify that optional
integrations remain inactive when unselected and that FIT4J does not activate for an ordinary Spring Boot test.

```bash
./gradlew verifyExternalConsumers
```

## `published-snapshot/`

Smoke-checks a snapshot after publication by resolving it from the Maven Central Portal snapshot repository. It
does not use project sources, the candidate repository, or `mavenLocal()`.

```bash
./gradlew -p verification/published-snapshot verifySnapshot --refresh-dependencies
```

## `supply-chain/`

Documents vulnerability triage and contains the time-bounded OSV-Scanner exception policy. The SBOM itself is
generated from the resolved runtime graph and verified with:

```bash
./gradlew verifyRuntimeSbom
```
