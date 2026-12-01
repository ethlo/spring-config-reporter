package com.ethlo.spring.configreporter;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import com.ethlo.spring.configreporter.ConfigUsageReport.DefaultStatus;
import com.ethlo.spring.configreporter.ConfigUsageReport.PropertyReport;
import com.ethlo.spring.configreporter.ConfigUsageReport.Usage;
import com.ethlo.spring.configreporter.app.LazyBean;
import com.ethlo.spring.configreporter.app.TestApplication;
import com.ethlo.spring.configreporter.app.ValueBean;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class ConfigUsageReporterIntegrationTests
{
    private ConfigurableApplicationContext context;

    private ConfigUsageReport report;

    @BeforeEach
    void start()
    {
        StandardEnvironment environment = new StandardEnvironment();
        // Simulates an environment variable; the name suffix enables relaxed env binding
        environment.getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource("test-systemEnvironment",
                        Map.of("DEMO_COUNT", "5", "UNRELATED_VARIABLE", "x")));
        // A higher-precedence source that cannot be enumerated
        environment.getPropertySources().addFirst(new PropertySource<Object>("custom-non-enumerable", new Object())
        {
            @Override
            public Object getProperty(String name)
            {
                return "app.region".equals(name) ? "custom-region" : null;
            }
        });
        SpringApplication application = new SpringApplication(TestApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setEnvironment(environment);
        this.context = application.run("--demo.name=cli-name", "--config-reporter.log.mode=CHANGES");
        this.report = this.context.getBean(ConfigUsageReporter.class).generate();
    }

    @AfterEach
    void stop()
    {
        this.context.close();
    }

    @Test
    void commandLineOverridesClasspathAndCodeDefault()
    {
        PropertyReport name = property("demo.name");
        assertThat(name.value()).isEqualTo("cli-name");
        assertThat(name.used()).isTrue();
        assertThat(name.source()).isEqualTo("commandLineArgs");
        assertThat(name.status()).isEqualTo(DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT);
        assertThat(name.classpathDefault().value()).isEqualTo("classpath-name");
        assertThat(name.classpathDefault().source()).contains("application.properties").contains("4:11");
        assertThat(name.codeDefault().value()).isEqualTo("code-name");
        assertThat(name.codeDefault().source()).contains("DemoProperties");
        assertThat(name.shadowed()).singleElement().satisfies((s) -> assertThat(s.value()).isEqualTo("classpath-name"));
    }

    @Test
    void environmentVariableIsTrackedThroughRelaxedBinding()
    {
        PropertyReport count = property("demo.count");
        assertThat(count.value()).isEqualTo("5");
        assertThat(count.used()).isTrue();
        assertThat(count.source()).isEqualTo("test-systemEnvironment");
        assertThat(count.origin()).contains("DEMO_COUNT");
        assertThat(count.status()).isEqualTo(DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT);
        assertThat(count.codeDefault().value()).isEqualTo("1");
    }

    @Test
    void unusedEnvironmentVariablesAreHiddenByDefault()
    {
        assertThat(this.report.properties()).noneMatch((p) -> p.name().equals("unrelated.variable"));
    }

    @Test
    void equivalentNotationCountsAsDefault()
    {
        PropertyReport timeout = property("demo.timeout");
        assertThat(timeout.used()).isTrue();
        assertThat(timeout.status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
        assertThat(timeout.codeDefault().value()).isEqualTo("30s");
    }

    @Test
    void placeholdersAreResolvedBeforeComparing()
    {
        PropertyReport timeout = property("demo.timeout");
        assertThat(timeout.value()).isEqualTo("30s");
        assertThat(timeout.rawValue()).isEqualTo("${DEMO_TIMEOUT_UNSET:30s}");
        assertThat(property("demo.name").rawValue()).isNull();
    }

    @Test
    void nestedPropertyDiffersFromCodeDefault()
    {
        PropertyReport flag = property("demo.nested.flag");
        assertThat(flag.used()).isTrue();
        assertThat(flag.status()).isEqualTo(DefaultStatus.DIFFERS_FROM_CODE_DEFAULT);
        assertThat(flag.codeDefault().value()).isEqualTo("false");
    }

    @Test
    void constructorBoundDefaultValue()
    {
        PropertyReport size = property("rec.size");
        assertThat(size.used()).isTrue();
        assertThat(size.status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
        assertThat(property("rec.label").status()).isEqualTo(DefaultStatus.CLASSPATH_ONLY);
    }

    @Test
    void valueAnnotationUsageAndDefault()
    {
        assertThat(this.context.getBean(ValueBean.class).getOther()).isEqualTo("hello");
        PropertyReport greeting = property("app.greeting");
        assertThat(greeting.used()).isTrue();
        assertThat(greeting.status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
        assertThat(greeting.codeDefault().source()).contains("@Value").contains("ValueBean");
        assertThat(greeting.referencedBy()).hasSize(2);
    }

    @Test
    void unusedPropertyIsReported()
    {
        PropertyReport typo = property("demo.typo-property");
        assertThat(typo.used()).isFalse();
        assertThat(typo.usage()).isEqualTo(Usage.NONE);
        assertThat(this.report.summary().unused()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void springBootInternalsReadBeforeContextRefreshAreTracked()
    {
        assertThat(property("spring.main.banner-mode").used()).isTrue();
        PropertyReport startupInfo = property("spring.main.log-startup-info");
        assertThat(startupInfo.used()).isTrue();
        assertThat(startupInfo.codeDefault().source()).isEqualTo("spring-configuration-metadata.json");
        assertThat(startupInfo.status()).isEqualTo(DefaultStatus.DIFFERS_FROM_CODE_DEFAULT);
        assertThat(property("spring.application.name").used()).isTrue();
    }

    @Test
    void credentialsInEveryUriAreMasked()
    {
        assertThat(property("demo.urls").value())
                .isEqualTo("https://alice:******@one.example,https://bob:******@two.example");
    }

    @Test
    void textSettingsAreComparedExactly()
    {
        PropertyReport path = property("app.path");
        assertThat(path.codeDefault().value()).isEqualTo("/data/prod");
        assertThat(path.status()).isEqualTo(DefaultStatus.DIFFERS_FROM_CODE_DEFAULT);
    }

    @Test
    void typedSettingsAcceptEquivalentNotation()
    {
        PropertyReport enabled = property("app.enabled");
        assertThat(enabled.codeDefault().value()).isEqualTo("true");
        assertThat(enabled.status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
    }

    @Test
    void higherPrecedenceNonEnumerableSourceWins()
    {
        PropertyReport region = property("app.region");
        assertThat(region.value()).isEqualTo("custom-region");
        assertThat(region.source()).isEqualTo("custom-non-enumerable");
        assertThat(region.shadowed()).singleElement()
                .satisfies((s) -> assertThat(s.value()).isEqualTo("classpath-region"));
        assertThat(region.status()).isEqualTo(DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT);
    }

    @Test
    void valueOnMethodParameterIsScanned()
    {
        PropertyReport mode = property("app.mode");
        assertThat(mode.used()).isTrue();
        assertThat(mode.codeDefault().source()).contains("ValueBean.configure(");
        assertThat(mode.status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
    }

    @Test
    void sameClassBoundUnderTwoPrefixes()
    {
        assertThat(property("client-a.timeout").status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
        PropertyReport clientB = property("client-b.timeout");
        assertThat(clientB.codeDefault().value()).isEqualTo("5s");
        assertThat(clientB.status()).isEqualTo(DefaultStatus.DIFFERS_FROM_CODE_DEFAULT);
    }

    @Test
    void defaultsOfLazyBeansAreDiscoveredAfterStartup()
    {
        assertThat(property("app.lazy").codeDefault()).isNull();
        assertThat(this.context.getBean(LazyBean.class).getValue()).isEqualTo("lazy-default");
        PropertyReport lazy = this.context.getBean(ConfigUsageReporter.class)
                .generate()
                .properties()
                .stream()
                .filter((p) -> p.name().equals("app.lazy"))
                .findFirst()
                .orElseThrow();
        assertThat(lazy.usage()).isEqualTo(Usage.ACCESSED_AFTER_STARTUP);
        assertThat(lazy.codeDefault().source()).contains("LazyBean");
        assertThat(lazy.status()).isEqualTo(DefaultStatus.SAME_AS_DEFAULT);
    }

    @Test
    void sensitiveValuesAreMasked()
    {
        assertThat(property("demo.password").value()).isEqualTo("******");
        assertThat(property("demo.url").value()).isEqualTo("https://user:******@example.com/path");
    }

    @Test
    void accessAfterStartupIsTracked()
    {
        assertThat(property("late.prop").used()).isFalse();
        assertThat(this.context.getEnvironment().getProperty("late.prop")).isEqualTo("later");
        ConfigUsageReport later = this.context.getBean(ConfigUsageReporter.class).generate();
        PropertyReport late = later.properties().stream().filter((p) -> p.name().equals("late.prop")).findFirst()
                .orElseThrow();
        assertThat(late.usage()).isEqualTo(Usage.ACCESSED_AFTER_STARTUP);
    }

    @Test
    void generatingReportDoesNotCountAsUsage()
    {
        this.context.getBean(ConfigUsageReporter.class).generate();
        assertThat(this.context.getBean(ConfigUsageReporter.class).generate().properties().stream()
                .filter((p) -> p.name().equals("demo.typo-property"))
                .findFirst()
                .orElseThrow()
                .used()).isFalse();
    }

    @Test
    void startupLogContainsReport(CapturedOutput output)
    {
        assertThat(output).contains("Config report: 6 unused, 7 differ from default, 7 redundant (23 checked)")
                .containsPattern("\\| Status +\\| Property +\\| Value +\\| Default +\\| Source +\\|")
                .containsPattern("\\| unused +\\| demo\\.typo-property +\\| oops +\\| +\\| application\\.properties:8 +\\|")
                .containsPattern("\\| differs +\\| demo\\.count +\\| 5 +\\| 1 +\\| env DEMO_COUNT +\\|")
                .containsPattern("\\| differs +\\| demo\\.name +\\| cli-name +\\| classpath-name +\\| --demo\\.name +\\|")
                .containsPattern("\\| redundant +\\| demo\\.timeout +\\| 30s +\\| 30s +\\| application\\.properties:5 +\\|")
                .doesNotContain("| used ");
    }

    private PropertyReport property(String name)
    {
        return this.report.properties()
                .stream()
                .filter((p) -> p.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No property " + name + " in " + this.report.properties()
                        .stream()
                        .map(PropertyReport::name)
                        .toList()));
    }
}
