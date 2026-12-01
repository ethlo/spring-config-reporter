package com.ethlo.spring.configreporter;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationPropertiesBindHandlerAdvisor;
import org.springframework.boot.context.properties.bind.AbstractBindHandler;
import org.springframework.boot.context.properties.bind.BindContext;
import org.springframework.boot.context.properties.bind.BindHandler;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.source.ConfigurationProperty;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;

/**
 * Records properties bound to {@code @ConfigurationProperties} beans. Spring Boot binds
 * those beans directly against the property sources rather than through the
 * environment, so this is tracked separately from environment lookups.
 */
class TrackingBindHandlerAdvisor implements ConfigurationPropertiesBindHandlerAdvisor
{
    private final ConfigUsageTracker tracker;

    TrackingBindHandlerAdvisor(ConfigUsageTracker tracker)
    {
        this.tracker = tracker;
    }

    @Override
    public BindHandler apply(BindHandler bindHandler)
    {
        return new AbstractBindHandler(bindHandler)
        {
            @Override
            public @Nullable Object onSuccess(ConfigurationPropertyName name, Bindable<?> target, BindContext context,
                    Object result)
            {
                ConfigurationProperty property = context.getConfigurationProperty();
                if (property != null)
                {
                    TrackingBindHandlerAdvisor.this.tracker.accept(property);
                }
                return super.onSuccess(name, target, context, result);
            }

        };
    }
}
