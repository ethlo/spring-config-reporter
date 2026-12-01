package com.ethlo.spring.configreporter.app;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ValueBean
{
    @Value("${app.greeting:hello}")
    private String greeting;

    @Value("${app.path:/data/prod}")
    private String path;

    @Value("${app.region:eu}")
    private String region;

    @Value("${app.enabled:true}")
    private boolean enabled;

    private final String other;

    private String mode;

    public ValueBean(@Value("${app.other:${app.greeting:x}}") String other)
    {
        this.other = other;
    }

    @Autowired
    void configure(@Value("${app.mode:prod}") String mode)
    {
        this.mode = mode;
    }

    public String getGreeting()
    {
        return this.greeting;
    }

    public String getOther()
    {
        return this.other;
    }

    public String getPath()
    {
        return this.path;
    }

    public String getRegion()
    {
        return this.region;
    }

    public boolean isEnabled()
    {
        return this.enabled;
    }

    public String getMode()
    {
        return this.mode;
    }
}
