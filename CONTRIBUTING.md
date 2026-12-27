# Contributing to FIT4J

Thank you for your interest in contributing to FIT4J! This document provides guidelines and instructions for contributing.

## Code of Conduct

By participating in this project, you agree to maintain a respectful and inclusive environment for all contributors.

## How Can I Contribute?

### Reporting Bugs

For suspected vulnerabilities, follow the private reporting instructions in [SECURITY.md](SECURITY.md).

If you find a bug, please create an issue with:
- A clear, descriptive title
- Steps to reproduce the bug
- Expected behavior
- Actual behavior
- Environment details (Java version, Kotlin version, Spring Boot version, etc.)
- Any relevant logs or error messages

### Suggesting Enhancements

We welcome suggestions for improvements! Please create an issue with:
- A clear description of the enhancement
- Use cases or examples
- Potential implementation approach (if you have one)

### Pull Requests

1. **Fork the repository**
2. **Create a feature branch** from `main`:
   ```bash
   git checkout -b feature/your-feature-name
   ```
3. **Make your changes**:
   - Follow the existing code style
   - Add tests for new functionality
   - Update documentation as needed
   - Ensure all tests pass locally
4. **Commit your changes**:
   ```bash
   git commit -m "Add: description of your changes"
   ```
   Use clear, descriptive commit messages.
5. **Push to your fork**:
   ```bash
   git push origin feature/your-feature-name
   ```
6. **Open a Pull Request**:
   - Provide a clear description of the changes
   - Reference any related issues
   - Ensure CI checks pass

## Development Setup

### Getting Started

1. **Clone the repository**:
   ```bash
   git clone https://github.com/harezmi/fit4j.git
   cd fit4j
   ```

### Prerequisites

- **JDK 25** for building FIT4J (Gradle auto-provisions via the Foojay toolchain resolver if not installed locally)
- **Gradle 9.1.0** (use the checked-in wrapper)
- **Git**
- **Docker** (for Testcontainers-based tests)

FIT4J 1.x consumers need **JDK 17+** and **Spring Boot 4.1.x**. See the [requirements](README.md#compatibility--requirements) and [migration guide](docs/BOOT4_MIGRATION.md).

### Building the Project

```bash
./gradlew build
```

### Running Tests

```bash
./gradlew test
```

The default test runtime is JDK 25. To reproduce the minimum supported runtime used in CI:

```bash
./gradlew clean check -PtestJavaVersion=17
```

The full test suite and container-backed examples require a Docker-compatible runtime. See the
[host matrix and Docker resource requirements](COMPATIBILITY.md#host-operating-systems).

### Checking a release candidate

See the [release readiness plan](docs/maintainers/RELEASE_READINESS_PLAN.md) for the release checklist.

Run these commands from the repository root:

```bash
./gradlew clean releaseCheck
```

`releaseCheck` runs `check`, which covers the tests, API compatibility, artifact contents, publication metadata, and runtime SBOM.
`verifyExternalConsumers` uses Gradle and Maven to test the candidate from a local repository and requires
`mvn` on the PATH. `verifyExamples` runs the feature examples against that candidate.

Maintainers can verify the candidate signatures and checksums locally with
`./gradlew verifyReleaseArtifacts --no-configuration-cache`. Configure the signing key first using the
[publishing guide](docs/maintainers/PUBLISHING.md).

Review OSV findings for the candidate using the [supply-chain verification procedure](verification/supply-chain/README.md).

### Running Specific Tests

```bash
./gradlew test --tests "org.fit4j.*"
```

## Code Style

- Follow Kotlin coding conventions
- Use 4 spaces for indentation (not tabs)
- Follow existing code style patterns
- Use meaningful variable and function names
- Add KDoc comments for public APIs

## Testing Guidelines

- All new features should include tests
- Tests should be clear and focused
- Use descriptive test names (Kotlin backtick notation is welcome)
- Ensure tests are independent and can run in any order

## Documentation

See the [development notes](docs/development/README.md) for feature decisions and implementation plans.

- Update README.md if you add new features
- Add Javadoc/KDoc for public APIs
- Update examples if behavior changes
- Keep documentation clear and concise

## License

By contributing to FIT4J, you agree that your contributions will be licensed under the Apache License 2.0, the same license as the project.

## Questions?

If you have questions about contributing, please:
- Open an issue with the `question` label
- Check existing issues and discussions
- Review the documentation

Thank you for contributing to FIT4J! 🎉
