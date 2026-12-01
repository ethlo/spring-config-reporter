package com.ethlo.spring.configreporter;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Snapshot of configuration usage.
 *
 * @param generatedAt when the report was generated
 * @param startupCompleted when the application finished starting, or {@code null}
 * @param summary counts per category
 * @param propertySources property source names, highest precedence first
 * @param properties one entry per configuration property
 */
public record ConfigUsageReport(Instant generatedAt, @Nullable Instant startupCompleted, Summary summary,
        List<String> propertySources, List<PropertyReport> properties)
{
    /**
     * Counts per category.
     *
     * @param total properties in the report
     * @param used properties that were read
     * @param unused properties that were loaded but never read
     * @param differsFromDefault properties whose value differs from a known default
     * @param sameAsDefault properties explicitly set to their default value
     * @param noKnownDefault properties with no known default
     * @param deprecated deprecated properties that are set
     */
    public record Summary(int total, int used, int unused, int differsFromDefault, int sameAsDefault,
            int noKnownDefault, int deprecated)
    {
    }

    /**
     * Usage and provenance of one property.
     *
     * @param name canonical property name
     * @param value effective value with placeholders resolved, possibly masked
     * @param rawValue the value as written in the property source, if it differs from {@code value} because it
     *        contains placeholders, possibly masked
     * @param used whether the property was read
     * @param usage how usage was determined
     * @param accessCount how many successful lookups were recorded
     * @param source name of the property source the effective value comes from
     * @param origin file and line (or other origin) of the effective value
     * @param shadowed lower-precedence sources that also define the property
     * @param classpathDefault value packaged in a classpath resource, if any
     * @param codeDefault default defined in code, if any
     * @param status comparison of the effective value against the defaults
     * @param referencedBy {@code @Value} expressions that reference the property
     * @param deprecation deprecation details from metadata, if deprecated
     * @param description short description from metadata, if any
     * @param note explanation of the usage, for example which {@code @ConfigurationProperties} class ignores an
     *        unbound property, or {@code null}
     */
    public record PropertyReport(String name, @Nullable String value, @Nullable String rawValue, boolean used,
            Usage usage, long accessCount, @Nullable String source, @Nullable String origin,
            List<SourceValue> shadowed, @Nullable DefaultValue classpathDefault, @Nullable DefaultValue codeDefault,
            DefaultStatus status, List<String> referencedBy, CodeDefaults.@Nullable Deprecation deprecation,
            @Nullable String description, @Nullable String note)
    {
    }

    /**
     * A value defined in a lower-precedence property source.
     *
     * @param source the property source name
     * @param origin file and line (or other origin)
     * @param value the value, possibly masked
     */
    public record SourceValue(String source, @Nullable String origin, @Nullable String value)
    {
    }

    /**
     * A default value and whether the effective value matches it.
     *
     * @param value the default with placeholders resolved, possibly masked
     * @param rawValue the default as written, if it differs from {@code value} because it contains placeholders,
     *        possibly masked
     * @param source where the default comes from
     * @param matches whether the effective value is equivalent to the default
     */
    public record DefaultValue(@Nullable String value, @Nullable String rawValue, String source, boolean matches)
    {
    }

    /**
     * How the {@code used} flag was determined.
     */
    public enum Usage
    {
        /**
         * A lookup for the property was recorded.
         */
        ACCESSED,

        /**
         * A lookup was recorded only after startup completed.
         */
        ACCESSED_AFTER_STARTUP,

        /**
         * No lookup was recorded, but a bean that was created injects the property with
         * {@code @Value}. This covers lookups that bypass tracking, such as names that are
         * not in canonical form ({@code ${app.camelCase}}).
         */
        REFERENCED,

        /**
         * The property is consumed while Spring Boot loads config data, before tracking
         * starts.
         */
        ASSUMED,

        /**
         * No lookup was recorded, and the name is under the prefix of a
         * {@code @ConfigurationProperties} bean that has no matching property, so binding
         * ignored it. Usually a typo or a property that was removed from the code.
         */
        UNBOUND,

        /**
         * No lookup was recorded. Configuration metadata declares the property for a
         * {@code @ConfigurationProperties} class that was not bound in this run, for
         * example because its bean is conditional, lazy, or in a module that is not
         * active. It may be used where that code runs.
         */
        INACTIVE,

        /**
         * No lookup was recorded.
         */
        NONE
    }

    /**
     * Comparison of the effective value against the known defaults.
     */
    public enum DefaultStatus
    {
        /**
         * The value comes from a higher-precedence source and differs from the value
         * packaged on the classpath.
         */
        OVERRIDES_CLASSPATH_DEFAULT,

        /**
         * The value differs from the default defined in code.
         */
        DIFFERS_FROM_CODE_DEFAULT,

        /**
         * The value is equal to a known default, so the setting is redundant.
         */
        SAME_AS_DEFAULT,

        /**
         * The value is defined only on the classpath and there is no code default to
         * compare with.
         */
        CLASSPATH_ONLY,

        /**
         * No default is known.
         */
        NO_KNOWN_DEFAULT
    }
}
