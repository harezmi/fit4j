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
decision. In particular, the DynamoDB Local License Agreement and any LGPL/EPL/MPL components require an explicit
release review based on how FIT4J distributes and uses them.

Test-only dependencies and build plugins are not part of the published runtime graph. Review them separately when
their licenses impose obligations on source distribution or build outputs.

Useful primary references:

- [Apache license compatibility](https://www.apache.org/legal/resolved.html)
- [SPDX license list](https://spdx.org/licenses/)
- [CycloneDX specification](https://cyclonedx.org/specification/overview/)
