# Changelog

All notable changes to Spring Config Reporter. Versions follow [semantic versioning](https://semver.org/).

## 1.0.0 (unreleased)

First release.

### Added
- Auto-configured tracking of which configuration properties are read, through `@ConfigurationProperties` binding, `@Value`, `Environment.getProperty(..)` and Spring Boot itself.
- Origin of each value (file and line, environment variable, command line) and the lower-precedence values it overrides.
- Comparison with the value packaged on the classpath and with in-code defaults (field initializers, `@DefaultValue`, `@Value("${key:default}")`, `spring-configuration-metadata.json`).
- Startup log report (`config-reporter.log.mode`: `OFF`, `SUMMARY`, `CHANGES`, `FULL`).
- `configusage` actuator endpoint with a live report.
- Masking of sensitive values (`config-reporter.show-values`).
- `unbound` status for properties under a `@ConfigurationProperties` prefix that match no property of the bean.
- `inactive` status for properties declared by a `@ConfigurationProperties` class that was not bound in this run, with the classes listed below the table.
- Properties injected with `@Value` into a created bean count as used (`REFERENCED`), also when the lookup bypasses tracking.
