package com.ethlo.spring.configreporter.app;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.convert.DurationUnit;

@ConfigurationProperties("rec")
public record RecordProperties(@DefaultValue("42") int size, String label,
        @DefaultValue("3600") @DurationUnit(ChronoUnit.SECONDS) Duration ttl)
{
}
