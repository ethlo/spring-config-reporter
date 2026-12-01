package com.ethlo.spring.configreporter.app;

/**
 * Properties of a bean that is only created when {@code feature.switch=true}.
 */
public class SwitchedOffProperties
{
    /**
     * Retry count.
     */
    private int retries = 3;

    public int getRetries()
    {
        return this.retries;
    }

    public void setRetries(int retries)
    {
        this.retries = retries;
    }
}
