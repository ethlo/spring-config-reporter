package com.ethlo.spring.configreporter.app;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Lazy
@Component
public class LazyBean
{
    @Value("${app.lazy:lazy-default}")
    private String value;

    public String getValue()
    {
        return this.value;
    }
}
