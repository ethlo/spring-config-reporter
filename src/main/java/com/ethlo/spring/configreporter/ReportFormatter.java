package com.ethlo.spring.configreporter;

import java.util.List;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import com.ethlo.spring.configreporter.ConfigUsageReport.DefaultStatus;
import com.ethlo.spring.configreporter.ConfigUsageReport.PropertyReport;
import com.ethlo.spring.configreporter.ConfigUsageReport.Summary;

/**
 * Renders a {@link ConfigUsageReport} as human-readable text for the log.
 */
final class ReportFormatter
{
    private final int maxValueLength;

    ReportFormatter(int maxValueLength)
    {
        this.maxValueLength = Math.max(maxValueLength, 10);
    }

    String summary(ConfigUsageReport report)
    {
        Summary s = report.summary();
        return String.format(
                "Configuration usage: %d properties, %d used, %d unused, %d differ from default, %d set to their default value, %d without known default, %d deprecated",
                s.total(), s.used(), s.unused(), s.differsFromDefault(), s.sameAsDefault(), s.noKnownDefault(),
                s.deprecated());
    }

    String changes(ConfigUsageReport report)
    {
        StringBuilder out = new StringBuilder(summary(report));
        section(out, report, "UNUSED - loaded but never read (typo, obsolete, or only read later at runtime)",
                (p) -> !p.used(), false);
        section(out, report, "DIFFERS FROM DEFAULT",
                (p) -> p.used() && (p.status() == DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT
                        || p.status() == DefaultStatus.DIFFERS_FROM_CODE_DEFAULT),
                true);
        section(out, report, "SAME AS DEFAULT - setting is redundant",
                (p) -> p.used() && p.status() == DefaultStatus.SAME_AS_DEFAULT, true);
        section(out, report, "DEPRECATED", (p) -> p.deprecation() != null, false);
        out.append(System.lineSeparator())
                .append("  (Usage is measured at startup. Properties read later show up in the 'configusage' actuator endpoint.)");
        return out.toString();
    }

    String full(ConfigUsageReport report)
    {
        StringBuilder out = new StringBuilder(summary(report));
        out.append(System.lineSeparator()).append("Property sources, highest precedence first:");
        for (String source : report.propertySources())
        {
            out.append(System.lineSeparator()).append("  - ").append(source);
        }
        section(out, report, "ALL PROPERTIES", (p) -> true, true);
        return out.toString();
    }

    private void section(StringBuilder out, ConfigUsageReport report, String title, Predicate<PropertyReport> filter,
            boolean withDefaults)
    {
        List<PropertyReport> selected = report.properties().stream().filter(filter).toList();
        if (selected.isEmpty())
        {
            return;
        }
        String nl = System.lineSeparator();
        out.append(nl).append(nl).append(title).append(" (").append(selected.size()).append("):");
        for (PropertyReport p : selected)
        {
            out.append(nl).append("  ").append(p.name()).append(" = ").append(truncate(p.value()));
            if (p.rawValue() != null)
            {
                out.append("  (written as ").append(truncate(p.rawValue())).append(")");
            }
            out.append(nl).append("      from: ").append(location(p.origin(), p.source()));
            out.append(nl).append("      used: ").append(p.usage().name().toLowerCase().replace('_', ' '));
            if (p.accessCount() > 0)
            {
                out.append(" (").append(p.accessCount()).append(" lookups)");
            }
            if (p.used() && (withDefaults || p.status() != DefaultStatus.NO_KNOWN_DEFAULT))
            {
                out.append(", ").append(p.status().name().toLowerCase().replace('_', ' '));
            }
            if (p.classpathDefault() != null && !p.classpathDefault().source().equals(p.origin()))
            {
                out.append(nl)
                        .append("      classpath default: ")
                        .append(truncate(p.classpathDefault().value()))
                        .append(" (")
                        .append(p.classpathDefault().source())
                        .append(")");
            }
            if (p.codeDefault() != null)
            {
                out.append(nl)
                        .append("      code default: ")
                        .append(truncate(p.codeDefault().value()))
                        .append(" (")
                        .append(p.codeDefault().source())
                        .append(")");
            }
            List<ConfigUsageReport.SourceValue> overridden = p.shadowed()
                    .stream()
                    .filter((s) -> p.classpathDefault() == null || s.origin() == null
                            || !s.origin().equals(p.classpathDefault().source()))
                    .toList();
            if (!overridden.isEmpty())
            {
                out.append(nl).append("      overrides: ");
                out.append(String.join("; ",
                        overridden
                                .stream()
                                .map((s) -> truncate(s.value()) + " (" + location(s.origin(), s.source()) + ")")
                                .toList()));
            }
            if (p.deprecation() != null)
            {
                out.append(nl).append("      deprecated");
                if (p.deprecation().replacement() != null)
                {
                    out.append(", use ").append(p.deprecation().replacement());
                }
                if (p.deprecation().reason() != null)
                {
                    out.append(": ").append(p.deprecation().reason());
                }
            }
        }
    }

    private static String location(@Nullable String origin, @Nullable String source)
    {
        if (origin != null)
        {
            return origin;
        }
        return (source != null) ? source : "unknown";
    }

    private String truncate(@Nullable String value)
    {
        if (value == null)
        {
            return "null";
        }
        String single = value.replace("\r", "\\r").replace("\n", "\\n");
        return (single.length() <= this.maxValueLength)
                ? single
                : single.substring(0, this.maxValueLength - 3) + "...";
    }
}
