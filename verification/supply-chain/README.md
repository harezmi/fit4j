# Supply-chain verification

`./gradlew verifyRuntimeSbom` resolves FIT4J's `runtimeClasspath`, generates
`build/reports/sbom/bom.json`, and verifies that the CycloneDX inventory has complete coordinates, package URLs,
licenses and dependency relationships. It also rejects snapshot, dynamic and ranged dependency versions.

The `Supply chain` GitHub Actions workflow uploads this exact SBOM as release evidence and scans it with OSV-Scanner.
Scanner findings are published to GitHub code scanning but do not fail the workflow until they have been reviewed.
Before releasing, maintainers must triage every finding for affected-version accuracy, reachability and actual
exposure.

An accepted exception must be added to `osv-scanner.toml` with:

- the advisory ID;
- a concrete reachability or exposure rationale;
- the responsible maintainer in the reason;
- a mandatory `effectiveUntil` date.

Expired exceptions become active findings again. Broad package-level ignores and exceptions without an expiry date
are not permitted. The release decision and reviewed SBOM should be retained with the release evidence.

`./gradlew verifyReleaseSignatures` builds the Maven publication, creates detached ASCII-armored signatures for its
main JAR, sources JAR, Javadoc JAR, POM and Gradle module metadata, and verifies each signature with GnuPG. This task
is intentionally not part of `check`, because it requires the maintainer's private signing key.

`./gradlew verifyReleaseArtifacts` additionally generates and verifies SHA-256 and SHA-512 checksum sidecars for
the five publication files and their signatures. Run it on the final release commit before uploading to Central.
