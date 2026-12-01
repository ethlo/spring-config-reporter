package com.ethlo.spring.configreporter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.source.ConfigurationProperty;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.IterableConfigurationPropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;

import com.ethlo.spring.configreporter.ConfigUsageReport.DefaultStatus;
import com.ethlo.spring.configreporter.ConfigUsageReport.DefaultValue;
import com.ethlo.spring.configreporter.ConfigUsageReport.PropertyReport;
import com.ethlo.spring.configreporter.ConfigUsageReport.SourceValue;
import com.ethlo.spring.configreporter.ConfigUsageReport.Summary;
import com.ethlo.spring.configreporter.ConfigUsageReport.Usage;

/**
 * Builds a {@link ConfigUsageReport} from the environment, the tracker and the in-code
 * defaults.
 */
public class ConfigUsageReporter
{
    private static final String MASK = "******";

    private static final List<String> DEFAULT_KEYS_TO_MASK = List.of("password", "secret", "key", "token",
            "credential", "vcap_services", "sun.java.command");

    // user:password@ in any URI, anywhere in the value (also in comma-separated lists)
    private static final Pattern URI_USERINFO = Pattern
            .compile("([a-zA-Z][a-zA-Z0-9+.-]*://[^\\s:/@,;]*:)([^\\s@/,;]+)(@)");

    private final ConfigurableEnvironment environment;

    private final ConfigUsageTracker tracker;

    private final ConfigUsageBeanPostProcessor beanPostProcessor;

    private final ConfigReporterProperties properties;

    private volatile @Nullable CodeDefaults codeDefaults;

    private volatile @Nullable String codeDefaultsVersion;

    ConfigUsageReporter(ConfigurableEnvironment environment, ConfigUsageTracker tracker,
            ConfigUsageBeanPostProcessor beanPostProcessor, ConfigReporterProperties properties)
    {
        this.environment = environment;
        this.tracker = tracker;
        this.beanPostProcessor = beanPostProcessor;
        this.properties = properties;
    }

    /**
     * Generate a report reflecting all property access recorded so far.
     * @return the report
     */
    public ConfigUsageReport generate()
    {
        return this.tracker.withoutTracking(this::doGenerate);
    }

    private ConfigUsageReport doGenerate()
    {
        CodeDefaults defaults = getCodeDefaults();
        Map<String, ConfigUsageTracker.Access> accesses = this.tracker.getAccesses();
        Map<String, List<Entry>> loaded = collectProperties(accesses);
        List<PropertyReport> reports = new ArrayList<>();
        for (Map.Entry<String, List<Entry>> property : loaded.entrySet())
        {
            String name = property.getKey();
            if (isExcluded(name))
            {
                continue;
            }
            ConfigUsageTracker.Access access = accesses.get(name);
            Entry effective = property.getValue().get(0);
            Usage usage = usage(name, access);
            if (usage == Usage.NONE && effective.systemSource() && !this.properties.isIncludeSystemSources())
            {
                continue;
            }
            reports.add(buildReport(name, property.getValue(), access, usage, defaults));
        }
        reports.sort((a, b) -> a.name().compareTo(b.name()));
        return new ConfigUsageReport(Instant.now(), this.tracker.getStartupCompleted(), summarize(reports),
                propertySourceNames(), Collections.unmodifiableList(reports));
    }

    private PropertyReport buildReport(String name, List<Entry> entries, ConfigUsageTracker.@Nullable Access access,
            Usage usage, CodeDefaults defaults)
    {
        Entry effective = entries.get(0);
        Entry classpath = entries.stream().filter(Entry::classpath).findFirst().orElse(null);
        CodeDefaults.CodeDefault code = defaults.get(name);
        boolean effectiveIsClasspath = classpath == effective;
        DefaultValue classpathDefault = null;
        if (classpath != null)
        {
            classpathDefault = new DefaultValue(mask(name, classpath.resolved()),
                    (classpath.origin() != null) ? classpath.origin() : classpath.source(),
                    ValueComparator.isEquivalent(effective.resolved(), classpath.resolved(),
                            (code != null) ? code.type() : null));
        }
        DefaultValue codeDefault = (code != null)
                ? new DefaultValue(mask(name, code.value()), code.source(),
                        ValueComparator.isEquivalent(effective.resolved(), code.value(), code.type()))
                : null;
        DefaultStatus status = status(effectiveIsClasspath, classpathDefault, codeDefault);
        List<SourceValue> shadowed = entries.stream()
                .skip(1)
                .map((e) -> new SourceValue(e.source(), e.origin(), mask(name, e.value())))
                .toList();
        Set<String> references = this.tracker.getValueReferences().getOrDefault(name, Collections.emptySet());
        String rawValue = (effective.value() != effective.resolved()) ? mask(name, effective.value()) : null;
        return new PropertyReport(name, mask(name, effective.resolved()), rawValue, usage != Usage.NONE, usage,
                (access != null) ? access.count.get() : 0, effective.source(), effective.origin(), shadowed,
                classpathDefault, codeDefault, status, List.copyOf(references), defaults.getDeprecation(name),
                defaults.getDescription(name));
    }

    private static DefaultStatus status(boolean effectiveIsClasspath, @Nullable DefaultValue classpathDefault,
            @Nullable DefaultValue codeDefault)
    {
        if (classpathDefault != null && !effectiveIsClasspath && !classpathDefault.matches())
        {
            return DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT;
        }
        if (codeDefault != null)
        {
            return codeDefault.matches() ? DefaultStatus.SAME_AS_DEFAULT : DefaultStatus.DIFFERS_FROM_CODE_DEFAULT;
        }
        if (classpathDefault != null)
        {
            return effectiveIsClasspath ? DefaultStatus.CLASSPATH_ONLY : DefaultStatus.SAME_AS_DEFAULT;
        }
        return DefaultStatus.NO_KNOWN_DEFAULT;
    }

    private Usage usage(String name, ConfigUsageTracker.@Nullable Access access)
    {
        if (access != null)
        {
            return access.firstAccessAfterStartup ? Usage.ACCESSED_AFTER_STARTUP : Usage.ACCESSED;
        }
        for (String prefix : this.properties.getAssumeUsedPrefixes())
        {
            if (name.startsWith(prefix))
            {
                return Usage.ASSUMED;
            }
        }
        return Usage.NONE;
    }

    private boolean isExcluded(String name)
    {
        if (name.startsWith(ConfigReporterProperties.PREFIX + "."))
        {
            return false;
        }
        return this.properties.getExcludePrefixes().stream().anyMatch(name::startsWith);
    }

    private Map<String, List<Entry>> collectProperties(Map<String, ConfigUsageTracker.Access> accesses)
    {
        List<SourceInfo> sources = new ArrayList<>();
        Map<String, ConfigurationPropertyName> names = new LinkedHashMap<>();
        for (ConfigurationPropertySource source : ConfigurationPropertySources
                .from(this.environment.getPropertySources()))
        {
            Object underlying = source.getUnderlyingSource();
            String sourceName = (underlying instanceof PropertySource<?> ps) ? ps.getName() : String.valueOf(source);
            if (ConfigUsageTracker.MARKER_SOURCE_NAME.equals(sourceName))
            {
                continue;
            }
            sources.add(new SourceInfo(source, sourceName, isClasspathSource(sourceName), isSystemSource(sourceName)));
            if (source instanceof IterableConfigurationPropertySource iterable)
            {
                try
                {
                    iterable.stream().forEach((name) -> names.putIfAbsent(name.toString(), name));
                }
                catch (RuntimeException ex)
                {
                    // Skip sources that cannot be enumerated
                }
            }
        }
        for (String accessed : accesses.keySet())
        {
            if (!names.containsKey(accessed))
            {
                ConfigurationPropertyName name = ConfigurationPropertyName.ofIfValid(accessed);
                if (name != null)
                {
                    names.put(accessed, name);
                }
            }
        }
        // Resolve every name against all sources in precedence order, including sources that cannot be
        // enumerated, so the first entry is always the effective value
        Map<String, List<Entry>> result = new LinkedHashMap<>();
        for (Map.Entry<String, ConfigurationPropertyName> name : names.entrySet())
        {
            List<Entry> entries = new ArrayList<>();
            for (SourceInfo source : sources)
            {
                ConfigurationProperty property;
                try
                {
                    property = source.source().getConfigurationProperty(name.getValue());
                }
                catch (RuntimeException ex)
                {
                    continue;
                }
                if (property != null)
                {
                    entries.add(new Entry(source.name(),
                            (property.getOrigin() != null) ? property.getOrigin().toString() : null,
                            property.getValue(), resolve(property.getValue()), source.classpath(),
                            source.system()));
                }
            }
            if (entries.isEmpty())
            {
                ConfigUsageTracker.Access access = accesses.get(name.getKey());
                if (access == null)
                {
                    continue;
                }
                entries.add(new Entry(String.valueOf(access.sourceName), access.origin, access.lastValue,
                        resolve(access.lastValue), false, isSystemSource(access.sourceName)));
            }
            result.put(name.getKey(), entries);
        }
        return result;
    }

    private @Nullable Object resolve(@Nullable Object value)
    {
        if (value instanceof String text && text.contains("${"))
        {
            try
            {
                return this.environment.resolvePlaceholders(text);
            }
            catch (RuntimeException ex)
            {
                return value;
            }
        }
        return value;
    }

    private List<String> propertySourceNames()
    {
        List<String> names = new ArrayList<>();
        for (PropertySource<?> source : this.environment.getPropertySources())
        {
            String name = source.getName();
            if (!"configurationProperties".equals(name) && !ConfigUsageTracker.MARKER_SOURCE_NAME.equals(name))
            {
                names.add(name);
            }
        }
        return names;
    }

    private static boolean isClasspathSource(String sourceName)
    {
        return sourceName.contains("class path resource [");
    }

    private static boolean isSystemSource(@Nullable String sourceName)
    {
        return sourceName != null && (sourceName.equals(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)
                || sourceName.equals(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME)
                || sourceName.endsWith("-" + StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)
                || sourceName.equals("applicationInfo") || sourceName.equals("server.ports"));
    }

    private CodeDefaults getCodeDefaults()
    {
        // Lazily created beans can add @ConfigurationProperties classes and @Value defaults at any time
        String version = this.beanPostProcessor.getPropertiesClasses().size() + "/"
                + this.tracker.getValueDefaults().size();
        CodeDefaults defaults = this.codeDefaults;
        if (defaults == null || !version.equals(this.codeDefaultsVersion))
        {
            ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
            if (classLoader == null)
            {
                classLoader = ConfigUsageReporter.class.getClassLoader();
            }
            defaults = CodeDefaults.load(classLoader, this.beanPostProcessor.getPropertiesClasses(),
                    this.tracker.getValueDefaults(), this.tracker.getValueReferences());
            this.codeDefaults = defaults;
            this.codeDefaultsVersion = version;
        }
        return defaults;
    }

    private @Nullable String mask(String name, @Nullable Object value)
    {
        if (value == null)
        {
            return null;
        }
        String text = CodeDefaults.format(value);
        switch (this.properties.getShowValues())
        {
            case NEVER :
                return MASK;
            case ALWAYS :
                return text;
            default :
                String lower = name.toLowerCase(Locale.ROOT);
                boolean sensitive = DEFAULT_KEYS_TO_MASK.stream().anyMatch(lower::contains)
                        || this.properties.getAdditionalKeysToMask()
                                .stream()
                                .anyMatch((k) -> lower.contains(k.toLowerCase(Locale.ROOT)));
                if (sensitive)
                {
                    return MASK;
                }
                return URI_USERINFO.matcher(text).replaceAll("$1" + MASK + "$3");
        }
    }

    private static Summary summarize(List<PropertyReport> reports)
    {
        int used = 0;
        int differs = 0;
        int same = 0;
        int none = 0;
        int deprecated = 0;
        for (PropertyReport report : reports)
        {
            used += report.used() ? 1 : 0;
            deprecated += (report.deprecation() != null) ? 1 : 0;
            switch (report.status())
            {
                case OVERRIDES_CLASSPATH_DEFAULT, DIFFERS_FROM_CODE_DEFAULT -> differs++;
                case SAME_AS_DEFAULT -> same++;
                default -> none++;
            }
        }
        return new Summary(reports.size(), used, reports.size() - used, differs, same, none, deprecated);
    }

    private record SourceInfo(ConfigurationPropertySource source, String name, boolean classpath, boolean system)
    {
    }

    private record Entry(String source, @Nullable String origin, @Nullable Object value, @Nullable Object resolved,
            boolean classpath, boolean systemSource)
    {
    }
}
