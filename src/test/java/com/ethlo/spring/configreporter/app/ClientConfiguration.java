package com.ethlo.spring.configreporter.app;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ClientConfiguration
{
    @Bean
    @ConfigurationProperties("client-a")
    ClientSettings clientA()
    {
        return new ClientSettings();
    }

    @Bean
    @ConfigurationProperties("client-b")
    ClientSettings clientB()
    {
        return new ClientSettings();
    }
}
