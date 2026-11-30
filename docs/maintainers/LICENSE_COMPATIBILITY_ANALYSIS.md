# License review procedure

License compatibility must be assessed against the resolved dependency graph of the release candidate, not a
hand-maintained list of dependency names.

For every release candidate:

1. Run `./gradlew verifyRuntimeSbom`.
2. Review `build/reports/sbom/bom.json`, including every direct and transitive component and every reported license.
3. Investigate missing, ambiguous, dual-licensed, copyleft or non-standard license declarations against the upstream
   project's authoritative license material.
4. Record the chosen license where alternatives are offered and any distribution obligations or required notices.
5. Retain the reviewed SBOM with the release evidence.

The automated task verifies inventory completeness and version stability. It does not make a legal compatibility
decision. In particular, LGPL/EPL/MPL components require an explicit release review based on how FIT4J distributes
and uses them. DynamoDB Local is deliberately excluded from the published runtime graph because its non-standard
license does not grant FIT4J redistribution or sublicensing rights.

Test-only dependencies and build plugins are not part of the published runtime graph. Review them separately when
their licenses impose obligations on source distribution or build outputs.

## 1.0.0-SNAPSHOT review (2026-11-30)

The resolved runtime SBOM contains 154 third-party components. Every component has license metadata. The dominant
declarations are Apache-2.0 (113 occurrences), MIT (18), and EPL-2.0 (13). BSD, 0BSD, CC0, MPL, public-domain,
LGPL, GPL-with-classpath-exception and other dual-license declarations also occur.

For dual-licensed components, FIT4J's intended selections are:

- Apache-2.0 for JNA and RocksDB JNI where offered;
- EPL-2.0 for Jakarta APIs and Parsson where offered;
- EPL-1.0 for H2 where offered;
- EPL-2.0 for Logback where offered.

`spotbugs-annotations` declares LGPL-2.1-only and is consumed as an unmodified external JAR; FIT4J does not copy or
shade it. `DynamoDBLocal` uses a non-standard, non-transferable and non-sublicensable license, so it was removed from
FIT4J's published runtime dependencies. FIT4J compiles against it without bundling it, and consumers who select
`@EmbeddedDynamoDB` must add the dependency themselves after reviewing and accepting the upstream terms. This record
is a technical inventory review, not legal advice.

Useful primary references:

- [Apache license compatibility](https://www.apache.org/legal/resolved.html)
- [SPDX license list](https://spdx.org/licenses/)
- [CycloneDX specification](https://cyclonedx.org/specification/overview/)
