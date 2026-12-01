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
import org.springframework.boot.context.properties.source.ConfigurationPropertySource;
import org.springframework.boot.context.properties.source.TrackingConfigurationPropertySources;
import org.springframework.boot.origin.Origin;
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

    private final Map<String, Access> accesses = new ConcurrentHashMap<>();

    private final Map<String, Set<String>> valueReferences = new ConcurrentHashMap<>();

    private final Map<String, ValueDefault> valueDefaults = new ConcurrentHashMap<>();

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
        String name = property.getName().toString();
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

    void registerValueReference(String name, String location, @Nullable String defaultValue, @Nullable Class<?> type)
    {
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

    Map<String, Access> getAccesses()
    {
        return Collections.unmodifiableMap(this.accesses);
    }

    Map<String, Set<String>> getValueReferences()
    {
        return Collections.unmodifiableMap(this.valueReferences);
    }

    Map<String, ValueDefault> getValueDefaults()
    {
        return Collections.unmodifiableMap(this.valueDefaults);
    }

    /**
     * A default from a {@code @Value("${key:default}")} expression.
     *
     * @param value the default text
     * @param type the type of the injection point, or {@code null} if unknown
     */
    record ValueDefault(String value, @Nullable Class<?> type)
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
