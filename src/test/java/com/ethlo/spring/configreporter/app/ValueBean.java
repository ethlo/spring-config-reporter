package com.ethlo.spring.configreporter.app;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ValueBean
{
    @Value("${app.greeting:hello}")
    private String greeting;

    private final String other;

    public ValueBean(@Value("${app.other:${app.greeting:x}}") String other)
    {
        this.other = other;
    }

    public String getGreeting()
    {
        return this.greeting;
    }

    public String getOther()
    {
        return this.other;
    }
}
