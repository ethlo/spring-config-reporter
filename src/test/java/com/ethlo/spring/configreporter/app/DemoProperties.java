package com.ethlo.spring.configreporter.app;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("demo")
public class DemoProperties
{
    private String name = "code-name";

    private Duration timeout = Duration.ofSeconds(30);

    private int count = 1;

    private final Nested nested = new Nested();

    public String getName()
    {
        return this.name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public Duration getTimeout()
    {
        return this.timeout;
    }

    public void setTimeout(Duration timeout)
    {
        this.timeout = timeout;
    }

    public int getCount()
    {
        return this.count;
    }

    public void setCount(int count)
    {
        this.count = count;
    }

    public Nested getNested()
    {
        return this.nested;
    }

    public static class Nested
    {
        private boolean flag;

        public boolean isFlag()
        {
            return this.flag;
        }

        public void setFlag(boolean flag)
        {
            this.flag = flag;
        }
    }
}
