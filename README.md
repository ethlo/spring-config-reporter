# Spring Config Reporter
[![Maven Central](https://img.shields.io/maven-central/v/com.ethlo.spring/spring-config-reporter.svg)](https://search.maven.org/artifact/com.ethlo.spring/spring-config-reporter)
[![License](https://img.shields.io/github/license/ethlo/spring-config-reporter)](LICENSE)
[![Build](https://github.com/ethlo/spring-config-reporter/actions/workflows/build.yml/badge.svg)](https://github.com/ethlo/spring-config-reporter/actions/workflows/build.yml)

Drop-in Spring Boot 4.x library that tells you, for every configuration property your application loads:

* **Is it used?** Whether anything actually read it: `@ConfigurationProperties` binding, `@Value`, `Environment.getProperty(..)`, or Spring Boot itself.
* **Where does it come from?** The property source and origin (file and line, environment variable name, command-line argument), plus any lower-precedence sources it overrides.
* **Is it different from the default?** Compared with the value packaged in classpath `application.properties`/`.yml`, and with the default defined in code (field initializers and `@DefaultValue` on `@ConfigurationProperties` classes, `@Value("${key:default}")`, and `spring-configuration-metadata.json`).

No code or annotations needed: add the dependency and it activates through Spring Boot auto-configuration.

## Maven artifact

```xml
<dependency>
    <groupId>com.ethlo.spring</groupId>
    <artifactId>spring-config-reporter</artifactId>
    <version>1.0.0</version>
</dependency>
```

### Startup log

When the application is ready, a summary line and a table are logged at `INFO` (logger `com.ethlo.spring.configreporter.ConfigUsageReporter`). The default mode, `CHANGES`, lists the properties that need attention, grouped by status:

```
Config report: 1 unbound, 1 unused, 2 differ from default, 1 redundant (23 checked)
+-----------+--------------------+----------+----------------+---------------------------+
| Status    | Property           | Value    | Default        | Source                    |
+-----------+--------------------+----------+----------------+---------------------------+
| unbound   | demo.typo-property | oops     |                | application.properties:8  |
+-----------+--------------------+----------+----------------+---------------------------+
| unused    | orphan.setting     | x        |                | application.properties:31 |
+-----------+--------------------+----------+----------------+---------------------------+
| differs   | demo.count         | 5        | 1              | env DEMO_COUNT            |
| differs   | demo.name          | cli-name | classpath-name | --demo.name               |
+-----------+--------------------+----------+----------------+---------------------------+
| redundant | demo.timeout       | 30s      | 30s            | application.properties:5  |
+-----------+--------------------+----------+----------------+---------------------------+
```

| Status | Meaning |
|---|---|
| `unbound` | Under the prefix of a `@ConfigurationProperties` bean that has no matching property, and not read in any other way. Binding ignores it, so it is a typo or a property removed from the code. The safest to delete. |
| `unused` | Loaded but not read during startup, and nothing on the classpath declares it: an obsolete setting, one for a library that is no longer on the classpath, or one that is only read later or read directly with `System.getenv`/`System.getProperty`. |
| `inactive` | Not read, and configuration metadata declares it for a `@ConfigurationProperties` class that was not bound in this run, for example because its bean is conditional or lazy. Below the table, the log names these classes. It may be needed where that feature is switched on, so check before deleting. |
| `deprecated` | Used, and marked deprecated in the configuration metadata. The Default column names the replacement. |
| `differs` | Differs from the default: the classpath value if the setting overrides one, otherwise the code default. |
| `redundant` | Set to its default value, so the setting can be removed. |

Names are matched the way Spring Boot binds them, so `common.smtphost` in a file counts as used when it binds to a `smtpHost` field. A default that contains placeholders is shown as written, such as `${db.name}`, and compared after resolving. Long values that only differ near the end are cut around the first difference.

With `DEBUG` logging for `com.ethlo.spring.configreporter`, a detailed report is logged as well, with every property, all defaults, and the values each setting overrides.

### Actuator endpoint

If Spring Boot Actuator is on the classpath, a `configusage` endpoint gives a live JSON report (including properties first read after startup):

```properties
management.endpoints.web.exposure.include=configusage
```

* `GET /actuator/configusage` returns the full report
* `GET /actuator/configusage/{name}` returns one property, for example `/actuator/configusage/server.port`

The endpoint can expose configuration values, so secure it like the `env` endpoint.

## Configuration

| Property | Default | Description |
|---|---|---|
| `config-reporter.enabled` | `true` | Turn tracking and reporting off entirely. |
| `config-reporter.log.mode` | `CHANGES` | `OFF`, `SUMMARY` (summary line only), `CHANGES` (summary and a table of the properties that need attention) or `FULL` (summary and a table of every property). |
| `config-reporter.log.max-value-length` | `40` | Truncate long values in the log. |
| `config-reporter.show-values` | `MASKED` | `NEVER`, `MASKED` (keys containing password, secret, key, token, credential, vcap_services; and passwords in URIs) or `ALWAYS`. |
| `config-reporter.additional-keys-to-mask` | | Extra key fragments to mask. |
| `config-reporter.include-system-sources` | `false` | Also list unused system properties and environment variables. Used ones are always listed. |
| `config-reporter.assume-used-prefixes` | `spring.config.`, `spring.profiles.` | Keys consumed while Spring Boot loads config data, before tracking starts. Reported as used. |
| `config-reporter.exclude-prefixes` | | Keys to leave out of the report. |

## Report statuses

| Status | Meaning |
|---|---|
| `OVERRIDES_CLASSPATH_DEFAULT` | The value comes from a higher-precedence source (env, command line, external file...) and differs from what is packaged on the classpath. |
| `DIFFERS_FROM_CODE_DEFAULT` | The value differs from the default defined in code. |
| `SAME_AS_DEFAULT` | The value equals a known default, so the setting is redundant. Text settings must match exactly. For typed settings (numbers, booleans, durations, data sizes, enums) equivalent notations count as equal, such as `30s` and `PT30S` or `TRUE` and `true`. |
| `CLASSPATH_ONLY` | Set only in a classpath file, with no code default to compare with. |
| `NO_KNOWN_DEFAULT` | No default is known. |

## How it works

* An `EnvironmentPostProcessor` and an `ApplicationContextInitializer` replace the `configurationProperties` source that Spring Boot attaches to the environment with a tracking version. Every `@Value` placeholder, `Environment.getProperty(..)` and `Binder.get(environment)` lookup in a Boot application resolves through that source, so this sees real usage, including relaxed binding of environment variables such as `SERVER_PORT` to `server.port`. Because the types involved are package-private, one small class lives in Spring Boot's `org.springframework.boot.context.properties.source` package.
* A `ConfigurationPropertiesBindHandlerAdvisor` records properties bound to `@ConfigurationProperties` beans (Boot binds those directly against the property sources).
* A `BeanPostProcessor` collects `@Value` references and defaults, and the `@ConfigurationProperties` classes in use. Code defaults come from a fresh instance of each JavaBean-style class, or `@DefaultValue` on constructor-bound classes.
* Reading values for the report itself is never counted as usage.
* Placeholders such as `${TIMEOUT:30s}` are resolved before values are compared. The report shows the resolved value, and the value as written as `rawValue`.

## Limitations

* Usage in the startup log covers startup only. Properties read lazily (for example on the first request) show as unused there, and as `ACCESSED_AFTER_STARTUP` in the endpoint.
* Properties read during config data loading (`spring.config.*`, `spring.profiles.*`) are read before tracking can start, so they are assumed used.
* Lookups with names that are not in canonical form, such as `@Value("${MY_ENV_VAR}")`, bypass the tracked source. When such a `@Value` belongs to a bean that was created, the property still counts as used (`REFERENCED`); other such lookups are not seen.
* Code that reads a `PropertySource` directly instead of through the `Environment`, or reads environment variables and system properties with `System.getenv`/`System.getProperty`, is not seen. Third-party libraries that read their own `-D` settings are the most common case.
* A plain number given for a `Duration` default in metadata has no unit. Defaults from `@DefaultValue` and fields honour `@DurationUnit`, `@DataSizeUnit` and `@PeriodUnit`.
* Defaults of map-typed properties are not compared per key, and indexed list entries (`my.list[0]`) are not compared with a list default.
* Relies on the classpath (not the module path), as Spring Boot applications normally run.

## Building

```
mvn verify
```

Requires Java 17 or later. Built against Spring Boot 4.0.x and tested on 4.0 and 4.2.

## Releasing

Push a tag `vX.Y.Z`. The release workflow sets the version from the tag, signs and publishes to Maven Central, and updates the version in this README. See [CHANGELOG.md](CHANGELOG.md).
