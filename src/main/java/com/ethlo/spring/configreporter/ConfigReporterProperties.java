package com.ethlo.spring.configreporter;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.env.Environment;

/**
 * Settings for the configuration usage reporter.
 */
@ConfigurationProperties(prefix = ConfigReporterProperties.PREFIX)
public class ConfigReporterProperties
{
    static final String PREFIX = "config-reporter";

    /**
     * Whether property usage tracking and reporting is enabled.
     */
    private boolean enabled = true;

    private final Log log = new Log();

    /**
     * How property values are shown in the log and the actuator endpoint.
     */
    private ShowValues showValues = ShowValues.MASKED;

    /**
     * Extra key fragments (case-insensitive) whose values should be masked, in addition
     * to password, secret, key, token, credential(s) and vcap_services.
     */
    private List<String> additionalKeysToMask = new ArrayList<>();

    /**
     * Whether to list unused entries from system properties and environment variables.
     * These are usually noise; used ones are always listed.
     */
    private boolean includeSystemSources = false;

    /**
     * Property name prefixes that are consumed by Spring Boot while loading config data
     * (before tracking can start). They are reported as used.
     */
    private List<String> assumeUsedPrefixes = new ArrayList<>(List.of("spring.config.", "spring.profiles."));

    /**
     * Property name prefixes to leave out of the report entirely.
     */
    private List<String> excludePrefixes = new ArrayList<>();

    /**
     * Create settings with default values.
     */
    public ConfigReporterProperties()
    {
    }

    static boolean isEnabled(Environment environment)
    {
        return environment.getProperty(PREFIX + ".enabled", Boolean.class, Boolean.TRUE);
    }

    /**
     * Whether property usage tracking and reporting is enabled.
     *
     * @return {@code true} if enabled
     */
    public boolean isEnabled()
    {
        return this.enabled;
    }

    /**
     * Set whether property usage tracking and reporting is enabled.
     *
     * @param enabled {@code true} to enable
     */
    public void setEnabled(boolean enabled)
    {
        this.enabled = enabled;
    }

    /**
     * Settings for the startup log report.
     *
     * @return the log settings
     */
    public Log getLog()
    {
        return this.log;
    }

    /**
     * How property values are shown in the log and the actuator endpoint.
     *
     * @return the value display mode
     */
    public ShowValues getShowValues()
    {
        return this.showValues;
    }

    /**
     * Set how property values are shown in the log and the actuator endpoint.
     *
     * @param showValues the value display mode
     */
    public void setShowValues(ShowValues showValues)
    {
        this.showValues = showValues;
    }

    /**
     * Extra key fragments (case-insensitive) whose values are masked.
     *
     * @return the key fragments
     */
    public List<String> getAdditionalKeysToMask()
    {
        return this.additionalKeysToMask;
    }

    /**
     * Set extra key fragments (case-insensitive) whose values are masked.
     *
     * @param additionalKeysToMask the key fragments
     */
    public void setAdditionalKeysToMask(List<String> additionalKeysToMask)
    {
        this.additionalKeysToMask = additionalKeysToMask;
    }

    /**
     * Whether unused system properties and environment variables are listed.
     *
     * @return {@code true} to list them
     */
    public boolean isIncludeSystemSources()
    {
        return this.includeSystemSources;
    }

    /**
     * Set whether unused system properties and environment variables are listed.
     *
     * @param includeSystemSources {@code true} to list them
     */
    public void setIncludeSystemSources(boolean includeSystemSources)
    {
        this.includeSystemSources = includeSystemSources;
    }

    /**
     * Property name prefixes that are reported as used because Spring Boot consumes them
     * while loading config data, before tracking starts.
     *
     * @return the prefixes
     */
    public List<String> getAssumeUsedPrefixes()
    {
        return this.assumeUsedPrefixes;
    }

    /**
     * Set the property name prefixes that are reported as used.
     *
     * @param assumeUsedPrefixes the prefixes
     */
    public void setAssumeUsedPrefixes(List<String> assumeUsedPrefixes)
    {
        this.assumeUsedPrefixes = assumeUsedPrefixes;
    }

    /**
     * Property name prefixes left out of the report.
     *
     * @return the prefixes
     */
    public List<String> getExcludePrefixes()
    {
        return this.excludePrefixes;
    }

    /**
     * Set the property name prefixes left out of the report.
     *
     * @param excludePrefixes the prefixes
     */
    public void setExcludePrefixes(List<String> excludePrefixes)
    {
        this.excludePrefixes = excludePrefixes;
    }

    /**
     * Settings for the startup log report.
     */
    public static class Log
    {
        /**
         * Create log settings with default values.
         */
        public Log()
        {
        }

        /**
         * What to log once the application has started.
         */
        private LogMode mode = LogMode.CHANGES;

        /**
         * Maximum length of a value in the log before it is truncated.
         */
        private int maxValueLength = 40;

        /**
         * What to log once the application has started.
         *
         * @return the log mode
         */
        public LogMode getMode()
        {
            return this.mode;
        }

        /**
         * Set what to log once the application has started.
         *
         * @param mode the log mode
         */
        public void setMode(LogMode mode)
        {
            this.mode = mode;
        }

        /**
         * Maximum length of a value in the log before it is truncated.
         *
         * @return the maximum length
         */
        public int getMaxValueLength()
        {
            return this.maxValueLength;
        }

        /**
         * Set the maximum length of a value in the log before it is truncated.
         *
         * @param maxValueLength the maximum length
         */
        public void setMaxValueLength(int maxValueLength)
        {
            this.maxValueLength = maxValueLength;
        }
    }

    /**
     * What the startup log report contains.
     */
    public enum LogMode
    {
        /**
         * Log nothing.
         */
        OFF,

        /**
         * Log a one-line summary.
         */
        SUMMARY,

        /**
         * Log the summary plus a table with one line per property that needs attention: unused, deprecated,
         * different from the default, or set to its default value.
         */
        CHANGES,

        /**
         * Log the summary plus a table with one line per property.
         */
        FULL
    }

    /**
     * How property values are shown.
     */
    public enum ShowValues
    {
        /**
         * Never show values.
         */
        NEVER,

        /**
         * Show values, but mask those whose key looks sensitive.
         */
        MASKED,

        /**
         * Always show values. Use with care.
         */
        ALWAYS
    }
}
