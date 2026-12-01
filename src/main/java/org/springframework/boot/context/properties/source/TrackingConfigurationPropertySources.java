package org.springframework.boot.context.properties.source;

import java.util.Iterator;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.util.ConcurrentReferenceHashMap;

/**
 * Replaces the {@code configurationProperties} source that Spring Boot attaches to every
 * environment with one whose adapters report each successful property lookup.
 * <p>
 * Every {@code @ConfigurationProperties} binding, every {@code @Value} placeholder and
 * every {@code Environment.getProperty(..)} call in a Spring Boot application resolves
 * through this attached source, so wrapping it is enough to see real property usage,
 * including relaxed binding of environment variables. The class lives in Spring Boot's
 * package because the types it extends are package-private.
 * <p>
 * Internal API of spring-config-reporter. Not meant to be used directly.
 */
public final class TrackingConfigurationPropertySources
{
    private static final String ATTACHED_PROPERTY_SOURCE_NAME = "configurationProperties";

    private TrackingConfigurationPropertySources()
    {
    }

    /**
     * Install the tracking source into the environment, if not already installed.
     * @param environment the environment
     * @param listener receives every property that was found by a lookup
     * @return {@code true} if a new tracking source was installed
     */
    public static boolean install(ConfigurableEnvironment environment, Consumer<ConfigurationProperty> listener)
    {
        MutablePropertySources sources = environment.getPropertySources();
        PropertySource<?> attached = sources.get(ATTACHED_PROPERTY_SOURCE_NAME);
        if (attached instanceof ConfigurationPropertySourcesPropertySource
                && attached.getSource() instanceof TrackingSources tracking && tracking.isUsingSources(sources)
                && tracking.listener == listener)
        {
            return false;
        }
        ConfigurationPropertySourcesPropertySource replacement = new ConfigurationPropertySourcesPropertySource(
                ATTACHED_PROPERTY_SOURCE_NAME, new TrackingSources(sources, listener));
        sources.remove(ATTACHED_PROPERTY_SOURCE_NAME);
        sources.addFirst(replacement);
        return true;
    }

    /**
     * Whether the environment currently has a tracking source attached.
     * @param environment the environment
     * @return {@code true} if tracking is active
     */
    public static boolean isInstalled(ConfigurableEnvironment environment)
    {
        PropertySource<?> attached = environment.getPropertySources().get(ATTACHED_PROPERTY_SOURCE_NAME);
        return attached != null && attached.getSource() instanceof TrackingSources;
    }

    static final class TrackingSources extends SpringConfigurationPropertySources
    {
        private final Consumer<ConfigurationProperty> listener;

        private final Map<ConfigurationPropertySource, ConfigurationPropertySource> decorators = new ConcurrentReferenceHashMap<>(
                16, ConcurrentReferenceHashMap.ReferenceType.WEAK);

        TrackingSources(Iterable<PropertySource<?>> sources, Consumer<ConfigurationProperty> listener)
        {
            super(sources);
            this.listener = listener;
        }

        @Override
        public Iterator<ConfigurationPropertySource> iterator()
        {
            Iterator<ConfigurationPropertySource> delegate = super.iterator();
            return new Iterator<>()
            {
                @Override
                public boolean hasNext()
                {
                    return delegate.hasNext();
                }

                @Override
                public ConfigurationPropertySource next()
                {
                    return decorate(delegate.next());
                }

            };
        }

        private ConfigurationPropertySource decorate(ConfigurationPropertySource source)
        {
            return this.decorators.computeIfAbsent(source,
                    (s) -> (s instanceof IterableConfigurationPropertySource iterable)
                            ? new TrackingIterableSource(iterable, this.listener)
                            : new TrackingSource(s, this.listener));
        }
    }

    static class TrackingSource implements ConfigurationPropertySource, CachingConfigurationPropertySource
    {
        private final ConfigurationPropertySource delegate;

        private final Consumer<ConfigurationProperty> listener;

        TrackingSource(ConfigurationPropertySource delegate, Consumer<ConfigurationProperty> listener)
        {
            this.delegate = delegate;
            this.listener = listener;
        }

        @Override
        public @Nullable ConfigurationProperty getConfigurationProperty(ConfigurationPropertyName name)
        {
            ConfigurationProperty property = this.delegate.getConfigurationProperty(name);
            if (property != null)
            {
                try
                {
                    this.listener.accept(property);
                }
                catch (RuntimeException ex)
                {
                    // Never let reporting break property resolution
                }
            }
            return property;
        }

        @Override
        public ConfigurationPropertyState containsDescendantOf(ConfigurationPropertyName name)
        {
            return this.delegate.containsDescendantOf(name);
        }

        @Override
        public @Nullable Object getUnderlyingSource()
        {
            return this.delegate.getUnderlyingSource();
        }

        @Override
        public ConfigurationPropertyCaching getCaching()
        {
            ConfigurationPropertyCaching caching = CachingConfigurationPropertySource.find(this.delegate);
            return (caching != null) ? caching : NoOpCaching.INSTANCE;
        }

        ConfigurationPropertySource getDelegate()
        {
            return this.delegate;
        }

        @Override
        public String toString()
        {
            return this.delegate.toString();
        }
    }

    static final class TrackingIterableSource extends TrackingSource implements IterableConfigurationPropertySource
    {
        TrackingIterableSource(IterableConfigurationPropertySource delegate, Consumer<ConfigurationProperty> listener)
        {
            super(delegate, listener);
        }

        @Override
        public Stream<ConfigurationPropertyName> stream()
        {
            return ((IterableConfigurationPropertySource) getDelegate()).stream();
        }

        @Override
        public ConfigurationPropertyState containsDescendantOf(ConfigurationPropertyName name)
        {
            return getDelegate().containsDescendantOf(name);
        }
    }

    private static final class NoOpCaching implements ConfigurationPropertyCaching
    {
        static final NoOpCaching INSTANCE = new NoOpCaching();

        @Override
        public void enable()
        {
        }

        @Override
        public void disable()
        {
        }

        @Override
        public void setTimeToLive(java.time.Duration timeToLive)
        {
        }

        @Override
        public void clear()
        {
        }

        @Override
        public CacheOverride override()
        {
            return () -> {
            };
        }
    }
}
