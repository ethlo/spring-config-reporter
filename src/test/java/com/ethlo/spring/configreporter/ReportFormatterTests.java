package com.ethlo.spring.configreporter;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReportFormatterTests
{
    private static final String CLASSPATH_SOURCE =
            "Config resource 'class path resource [application.properties]' via location 'optional:classpath:/'";

    @Test
    void classpathResource()
    {
        assertThat(ReportFormatter.shortSource("class path resource [application.properties] - 4:11", CLASSPATH_SOURCE))
                .isEqualTo("application.properties:4");
    }

    @Test
    void classpathResourceInsideJar()
    {
        assertThat(ReportFormatter.shortSource("class path resource [application.properties] from demoapp-1.jar - 2:9",
                CLASSPATH_SOURCE)).isEqualTo("application.properties:2");
    }

    @Test
    void fileResource()
    {
        assertThat(ReportFormatter.shortSource("file [/opt/app/config/application.yml] - 12:5",
                "Config resource 'file [/opt/app/config/application.yml]' via location 'optional:file:./config/'"))
                .isEqualTo("application.yml:12");
    }

    @Test
    void sourceNameWithoutOrigin()
    {
        assertThat(ReportFormatter.shortSource(null, CLASSPATH_SOURCE)).isEqualTo("application.properties");
    }

    @Test
    void environmentVariable()
    {
        assertThat(ReportFormatter.shortSource("System Environment Property \"SERVER_PORT\"", "systemEnvironment"))
                .isEqualTo("env SERVER_PORT");
    }

    @Test
    void commandLineAndSystemProperty()
    {
        assertThat(ReportFormatter.shortSource("\"server.port\" from property source \"commandLineArgs\"",
                "commandLineArgs")).isEqualTo("--server.port");
        assertThat(ReportFormatter.shortSource("\"server.port\" from property source \"systemProperties\"",
                "systemProperties")).isEqualTo("-Dserver.port");
    }
}
