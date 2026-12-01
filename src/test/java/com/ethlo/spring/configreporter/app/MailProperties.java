package com.ethlo.spring.configreporter.app;

import java.net.InetAddress;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bound from keys written without dashes, and with an empty value for a non-text type.
 */
@ConfigurationProperties("mail")
public class MailProperties
{
    private String smtpHost;

    private long maxLifetime = 1800000;

    private InetAddress bindAddress;

    public String getSmtpHost()
    {
        return this.smtpHost;
    }

    public void setSmtpHost(String smtpHost)
    {
        this.smtpHost = smtpHost;
    }

    public long getMaxLifetime()
    {
        return this.maxLifetime;
    }

    public void setMaxLifetime(long maxLifetime)
    {
        this.maxLifetime = maxLifetime;
    }

    public InetAddress getBindAddress()
    {
        return this.bindAddress;
    }

    public void setBindAddress(InetAddress bindAddress)
    {
        this.bindAddress = bindAddress;
    }
}
