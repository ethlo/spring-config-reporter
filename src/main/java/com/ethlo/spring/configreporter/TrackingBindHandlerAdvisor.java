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
            // onFinish rather than onSuccess: onSuccess is skipped when the value converts to null, which is the
            // case for an empty value bound to a non-text type, such as server.address=
            @Override
            public void onFinish(ConfigurationPropertyName name, Bindable<?> target, BindContext context,
                    @Nullable Object result) throws Exception
            {
                ConfigurationProperty property = context.getConfigurationProperty();
                // The context keeps the last property found, so check it belongs to this name
                if (property != null && property.getName().equals(name))
                {
                    TrackingBindHandlerAdvisor.this.tracker.accept(property);
                }
                super.onFinish(name, target, context, result);
            }

        };
    }
}
