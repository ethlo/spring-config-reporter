package com.ethlo.spring.configreporter.app;

import java.time.Duration;

/**
 * Settings class that is bound under two different prefixes.
 */
public class ClientSettings
{
    private Duration timeout = Duration.ofSeconds(5);

    public Duration getTimeout()
    {
        return this.timeout;
    }

    public void setTimeout(Duration timeout)
    {
        this.timeout = timeout;
    }
}
