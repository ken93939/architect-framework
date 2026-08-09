# Repository Guidelines

## Project Structure & Module Organization

This is a Kotlin 2.3/Spring Boot 4.1 application built with Gradle and Java 21. Production code lives under `src/main/kotlin/com/kenkwok/architect_framework/`; keep new classes within that base package and organize larger features into focused packages such as `controller`, `service`, `repository`, and `domain`. Runtime configuration belongs in `src/main/resources/application.properties`. Tests mirror the production package tree under `src/test/kotlin`. Generated output is written to `build/` and must not be committed.

## Build, Test, and Development Commands

Use the checked-in Gradle wrapper so contributors run the same Gradle version:

- `./gradlew bootRun` starts the application locally with Spring Boot DevTools.
- `./gradlew test` runs the JUnit 5 test suite.
- `./gradlew build` compiles, tests, and packages the application.
- `./gradlew clean` removes generated build artifacts.

On Windows, use `gradlew.bat` in place of `./gradlew`.

## Coding Style & Naming Conventions

Follow standard Kotlin conventions and the existing tab-based indentation. Use `PascalCase` for classes, `camelCase` for functions and properties, and lowercase package names. Prefer concise, immutable Kotlin (`val`, data classes, null-safe APIs) and constructor injection for Spring dependencies. Keep controllers thin, business logic in services, and persistence concerns in repositories. The compiler uses strict JSR-305 nullability; address nullability warnings rather than suppressing them. No standalone formatter or linter is currently configured, so match nearby code and use IDE Kotlin formatting.

## Testing Guidelines

Tests use JUnit 5, Kotlin Test, and Spring Boot test support. Name test classes after the subject, ending in `Tests` (for example, `OrderServiceTests`). Use descriptive backtick-style test function names when helpful. Prefer fast unit tests for isolated logic; use `@SpringBootTest` only when the full application context is required. Run `./gradlew test` before opening a pull request. No coverage threshold is currently enforced, but new behavior and bug fixes should include focused tests.

## Commit & Pull Request Guidelines

Git history is unavailable in this checkout, so use short, imperative commit subjects such as `Add order validation` or Conventional Commit prefixes such as `fix:` and `feat:` when appropriate. Keep commits focused. Pull requests should explain the change and rationale, list verification performed, and link related issues. Include screenshots or sample requests/responses for visible UI or API changes, and call out configuration or schema changes explicitly.

## Security & Configuration

Do not commit secrets, credentials, or machine-specific settings. Supply sensitive values through environment variables or an ignored local configuration file, and document any required variables in the pull request.
