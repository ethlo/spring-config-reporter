package com.ethlo.spring.configreporter;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ethlo.spring.configreporter.ConfigUsageReport.DefaultStatus;
import com.ethlo.spring.configreporter.ConfigUsageReport.DefaultValue;
import com.ethlo.spring.configreporter.ConfigUsageReport.PropertyReport;
import com.ethlo.spring.configreporter.ConfigUsageReport.Usage;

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

    @Test
    void longValuesThatDifferAfterTheCutAreCutAtTheDifference()
    {
        String table = format(report("spring.datasource.url", "jdbc:mariadb://localhost:32769/ssp_1796130095_abc",
                new DefaultValue("jdbc:mariadb://localhost:32769/ssp_1796130095_xyz", null, "file", false)));
        assertThat(table).contains("| ...796130095_abc |").contains("| ...796130095_xyz |");
    }

    @Test
    void emptyValuesAreQuoted()
    {
        String table = format(report("sso.base-url", "https://a.example",
                new DefaultValue("", null, "file", false)));
        assertThat(table).containsPattern("\\| https://a\\.example +\\| \"\" +\\|");
    }

    @Test
    void longSourcesAreCutAtTheStart()
    {
        PropertyReport property = new PropertyReport("app.mode", "prod", null, false, Usage.NONE, 0, "custom",
                "class path resource [config/some/deeply/nested/directory/application-very-long-name.yaml] - 3:5",
                List.of(), null, null, DefaultStatus.NO_KNOWN_DEFAULT, List.of(), null, null, null);
        assertThat(format(property)).contains("| ...ory/application-very-long-name.yaml:3 |");
    }

    private static PropertyReport report(String name, String value, DefaultValue classpathDefault)
    {
        return new PropertyReport(name, value, null, true, Usage.ACCESSED, 1, "custom", null, List.of(),
                classpathDefault, null, DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT, List.of(), null, null, null);
    }

    private static String format(PropertyReport property)
    {
        ConfigUsageReport report = new ConfigUsageReport(Instant.now(), null,
                new ConfigUsageReport.Summary(1, 1, 0, 1, 0, 0, 0), List.of(), List.of(property));
        return new ReportFormatter(20).changes(report);
    }
}
