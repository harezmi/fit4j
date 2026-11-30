# Third-party dependency inventory

FIT4J is published as a single, batteries-included artifact. Its runtime dependency graph therefore includes the
libraries used by its Spring, HTTP, Kafka, Redis, Elasticsearch, database, gRPC and Testcontainers integrations.

The authoritative inventory is the CycloneDX SBOM generated from Gradle's resolved `runtimeClasspath`, after
version conflict resolution and dependency substitution:

```bash
./gradlew verifyRuntimeSbom
```

The report is written to `build/reports/sbom/bom.json`. It contains every resolved direct and transitive component,
its exact version, package URL, dependency relationships and license metadata. `verifyRuntimeSbom` fails if a
component lacks coordinates, a package URL or license metadata, or if the graph contains snapshot, dynamic or ranged
dependency versions. The task is also part of `check`.

This document is deliberately not a manually copied package list: such a list becomes stale whenever Gradle selects
a new transitive version. Review the generated SBOM for the exact release commit and retain it with the release
evidence.

Notable non-Apache license families currently present in the resolved runtime graph include BSD, MIT, EPL, MPL,
LGPL and public-domain components. Their presence is not by itself a legal
compatibility conclusion; release approval requires reviewing the exact generated inventory and the applicable
license terms.

DynamoDB Local is compile-only and is not part of FIT4J's published runtime graph or artifacts. Consumers choosing
embedded DynamoDB must obtain it separately and accept its upstream license; FIT4J grants no rights to that software.

Build plugins and test-only dependencies are outside this runtime inventory because they are not exposed to FIT4J
consumers. They may be audited separately from their own resolved configurations when needed.
