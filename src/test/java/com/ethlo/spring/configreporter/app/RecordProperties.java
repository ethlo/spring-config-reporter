package com.ethlo.spring.configreporter.app;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("rec")
public record RecordProperties(@DefaultValue("42") int size, String label) {
}
