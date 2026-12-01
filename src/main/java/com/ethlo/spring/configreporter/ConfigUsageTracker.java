package com.ethlo.spring.configreporter;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.source.ConfigurationProperty;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySource;
import org.springframework.boot.context.properties.source.TrackingConfigurationPropertySources;
import org.springframework.boot.origin.Origin;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

/**
 * Records which configuration properties have been read, and from which property source.
 * One tracker exists per {@link ConfigurableEnvironment}; it is stored in the
 * environment itself as an empty marker property source so it survives environment
 * conversion during startup.
 */
public final class ConfigUsageTracker implements Consumer<ConfigurationProperty>
{
    static final String MARKER_SOURCE_NAME = "configUsageTracker";

    // Keyed by ConfigurationPropertyName, whose equality ignores case and dashes, so smtpHost, smtp-host and
    // smtphost are the same property, as they are for the binder
    private final Map<ConfigurationPropertyName, Access> accesses = new ConcurrentHashMap<>();

    private final Map<ConfigurationPropertyName, Set<String>> valueReferences = new ConcurrentHashMap<>();

    private final Map<ConfigurationPropertyName, ValueDefault> valueDefaults = new ConcurrentHashMap<>();

    private final ThreadLocal<Boolean> suppressed = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private volatile @Nullable Instant startupCompleted;

    ConfigUsageTracker()
    {
    }

    /**
     * Return the tracker for the environment, creating and installing one if needed.
     * @param environment the environment
     * @return the tracker
     */
    public static ConfigUsageTracker getOrInstall(ConfigurableEnvironment environment)
    {
        ConfigUsageTracker tracker = find(environment);
        if (tracker == null)
        {
            tracker = new ConfigUsageTracker();
            environment.getPropertySources().addLast(new MarkerPropertySource(tracker));
        }
        TrackingConfigurationPropertySources.install(environment, tracker);
        return tracker;
    }

    static @Nullable ConfigUsageTracker find(ConfigurableEnvironment environment)
    {
        PropertySource<?> marker = environment.getPropertySources().get(MARKER_SOURCE_NAME);
        return (marker != null && marker.getSource() instanceof ConfigUsageTracker tracker) ? tracker : null;
    }

    @Override
    public void accept(ConfigurationProperty property)
    {
        if (this.suppressed.get())
        {
            return;
        }
        ConfigurationPropertyName name = property.getName();
        Access access = this.accesses.computeIfAbsent(name, (n) -> new Access(this.startupCompleted != null));
        access.count.incrementAndGet();
        ConfigurationPropertySource source = property.getSource();
        Object underlying = (source != null) ? source.getUnderlyingSource() : null;
        access.sourceName = (underlying instanceof PropertySource<?> ps) ? ps.getName() : String.valueOf(source);
        Origin origin = property.getOrigin();
        access.origin = (origin != null) ? origin.toString() : null;
        access.lastValue = property.getValue();
    }

    /**
     * Run the supplier without recording any property access.
     * @param <T> result type
     * @param supplier the code to run
     * @return the result
     */
    public <T> T withoutTracking(Supplier<T> supplier)
    {
        Boolean previous = this.suppressed.get();
        this.suppressed.set(Boolean.TRUE);
        try
        {
            return supplier.get();
        }
        finally
        {
            this.suppressed.set(previous);
        }
    }

    void registerValueReference(String key, String location, @Nullable String defaultValue,
            @Nullable TypeDescriptor type)
    {
        ConfigurationPropertyName name = toName(key);
        if (name == null)
        {
            return;
        }
        this.valueReferences.computeIfAbsent(name, (n) -> Collections.synchronizedSet(new LinkedHashSet<>()))
                .add(location);
        if (defaultValue != null)
        {
            this.valueDefaults.putIfAbsent(name, new ValueDefault(defaultValue, type));
        }
    }

    void markStartupCompleted()
    {
        if (this.startupCompleted == null)
        {
            this.startupCompleted = Instant.now();
        }
    }

    @Nullable
    Instant getStartupCompleted()
    {
        return this.startupCompleted;
    }

    /**
     * Convert a property name as written in code or configuration to a {@link ConfigurationPropertyName}, also when
     * it is not in canonical form, such as {@code app.camelCase} or {@code app.snake_case}.
     * @param name the name
     * @return the name, or {@code null} if it cannot be represented
     */
    static @Nullable ConfigurationPropertyName toName(String name)
    {
        ConfigurationPropertyName canonical = ConfigurationPropertyName.ofIfValid(name);
        if (canonical != null)
        {
            return canonical;
        }
        try
        {
            ConfigurationPropertyName adapted = ConfigurationPropertyName.adapt(name, '.');
            return adapted.isEmpty() ? null : adapted;
        }
        catch (RuntimeException ex)
        {
            return null;
        }
    }

    Map<ConfigurationPropertyName, Access> getAccesses()
    {
        return Collections.unmodifiableMap(this.accesses);
    }

    Map<ConfigurationPropertyName, Set<String>> getValueReferences()
    {
        return Collections.unmodifiableMap(this.valueReferences);
    }

    Map<ConfigurationPropertyName, ValueDefault> getValueDefaults()
    {
        return Collections.unmodifiableMap(this.valueDefaults);
    }

    /**
     * A default from a {@code @Value("${key:default}")} expression.
     *
     * @param value the default text
     * @param type the type of the injection point, including its annotations, or {@code null} if unknown
     */
    record ValueDefault(String value, @Nullable TypeDescriptor type)
    {
    }

    static final class Access
    {
        final AtomicLong count = new AtomicLong();

        final boolean firstAccessAfterStartup;

        volatile @Nullable String sourceName;

        volatile @Nullable String origin;

        volatile @Nullable Object lastValue;

        Access(boolean firstAccessAfterStartup)
        {
            this.firstAccessAfterStartup = firstAccessAfterStartup;
        }
    }

    /**
     * Empty property source used to carry the tracker inside the environment.
     */
    static final class MarkerPropertySource extends PropertySource<ConfigUsageTracker>
    {
        MarkerPropertySource(ConfigUsageTracker tracker)
        {
            super(MARKER_SOURCE_NAME, tracker);
        }

        @Override
        public @Nullable Object getProperty(String name)
        {
            return null;
        }
    }
}
