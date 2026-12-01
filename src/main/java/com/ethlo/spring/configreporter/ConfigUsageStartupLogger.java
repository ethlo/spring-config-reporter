package com.ethlo.spring.configreporter;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;

/**
 * Logs the configuration usage report once the application is ready.
 */
class ConfigUsageStartupLogger implements ApplicationListener<ApplicationReadyEvent>
{
    private static final Log logger = LogFactory.getLog(ConfigUsageReporter.class);

    private final ConfigUsageReporter reporter;

    private final ConfigUsageTracker tracker;

    private final ConfigReporterProperties properties;

    ConfigUsageStartupLogger(ConfigUsageReporter reporter, ConfigUsageTracker tracker,
            ConfigReporterProperties properties)
    {
        this.reporter = reporter;
        this.tracker = tracker;
        this.properties = properties;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event)
    {
        if (this.tracker.getStartupCompleted() != null)
        {
            return; // Already reported, e.g. by a parent context sharing the environment
        }
        ConfigReporterProperties.LogMode mode = this.properties.getLog().getMode();
        if (mode != ConfigReporterProperties.LogMode.OFF && logger.isInfoEnabled())
        {
            try
            {
                ConfigUsageReport report = this.reporter.generate();
                ReportFormatter formatter = new ReportFormatter(this.properties.getLog().getMaxValueLength());
                String text = switch (mode)
                {
                    case SUMMARY -> formatter.summary(report);
                    case FULL -> formatter.all(report);
                    default -> formatter.changes(report);
                };
                logger.info(text);
                if (logger.isDebugEnabled())
                {
                    logger.debug(formatter.details(report));
                }
            }
            catch (RuntimeException ex)
            {
                logger.warn("Could not create configuration usage report", ex);
            }
        }
        this.tracker.markStartupCompleted();
    }
}
