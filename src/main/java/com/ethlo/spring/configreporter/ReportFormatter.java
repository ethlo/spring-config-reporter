package com.ethlo.spring.configreporter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
                "Config usage: %d properties, %d used, %d unused, %d differ from default, %d set to default, %d deprecated",
                s.total(), s.used(), s.unused(), s.differsFromDefault(), s.sameAsDefault(), s.deprecated());
    }

    /**
     * Summary plus one line per property that needs attention: unused, deprecated, different from the default, or
     * set to its default value.
     */
    String changes(ConfigUsageReport report)
    {
        return table(report, (p) -> !"used".equals(label(p)));
    }

    /**
     * Summary plus one line per property.
     */
    String all(ConfigUsageReport report)
    {
        return table(report, (p) -> true);
    }

    private String table(ConfigUsageReport report, Predicate<PropertyReport> filter)
    {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] { "STATUS", "PROPERTY", "VALUE", "NOTE", "SOURCE" });
        report.properties()
                .stream()
                .filter(filter)
                .sorted(Comparator.comparingInt((PropertyReport p) -> ORDER.indexOf(label(p)))
                        .thenComparing(PropertyReport::name))
                .forEach((p) -> rows.add(new String[] { label(p), p.name(), truncate(p.value()), note(p),
                        shortSource(p.origin(), p.source()) }));
        StringBuilder out = new StringBuilder(summary(report));
        if (rows.size() > 1)
        {
            int[] widths = new int[5];
            for (String[] row : rows)
            {
                for (int i = 0; i < row.length; i++)
                {
                    widths[i] = Math.max(widths[i], row[i].length());
                }
            }
            for (String[] row : rows)
            {
                StringBuilder line = new StringBuilder("  ");
                for (int i = 0; i < row.length; i++)
                {
                    line.append(row[i]);
                    if (i < row.length - 1)
                    {
                        line.append(" ".repeat(widths[i] - row[i].length() + 2));
                    }
                }
                out.append(System.lineSeparator()).append(line.toString().stripTrailing());
            }
            out.append(System.lineSeparator())
                    .append("  (unused = not read during startup. Details: DEBUG logging for ")
                    .append(ConfigUsageReporter.class.getPackageName())
                    .append(" or /actuator/configusage)");
        }
        return out.toString();
    }

    private static final List<String> ORDER = List.of("unused", "deprecated", "differs", "redundant", "used");

    static String label(PropertyReport p)
    {
        if (!p.used())
        {
            return "unused";
        }
        if (p.deprecation() != null)
        {
            return "deprecated";
        }
        return switch (p.status())
        {
            case OVERRIDES_CLASSPATH_DEFAULT, DIFFERS_FROM_CODE_DEFAULT -> "differs";
            case SAME_AS_DEFAULT -> "redundant";
            default -> "used";
        };
    }

    private String note(PropertyReport p)
    {
        if (p.deprecation() != null && p.deprecation().replacement() != null)
        {
            return "replaced by " + p.deprecation().replacement();
        }
        if (p.status() == DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT && p.classpathDefault() != null)
        {
            return "default " + truncate(p.classpathDefault().value());
        }
        if (p.status() == DefaultStatus.DIFFERS_FROM_CODE_DEFAULT && p.codeDefault() != null)
        {
            return "default " + truncate(p.codeDefault().value());
        }
        return "";
    }

    private static final Pattern RESOURCE_ORIGIN = Pattern
            .compile("^(?:class path resource|file|URL) \\[(.+?)\\](?: - (\\d+):\\d+)?$");

    private static final Pattern NAMED_ORIGIN = Pattern
            .compile("^(?:System Environment Property )?\"([^\"]+)\"(?: from property source \"([^\"]+)\")?$");

    /**
     * Shorten an origin such as {@code class path resource [application.properties] - 4:11} to
     * {@code application.properties:4}, and an environment variable origin to {@code env DEMO_COUNT}.
     */
    static String shortSource(@Nullable String origin, @Nullable String source)
    {
        if (origin != null)
        {
            Matcher resource = RESOURCE_ORIGIN.matcher(origin);
            if (resource.matches())
            {
                String file = resource.group(1);
                int slash = file.lastIndexOf('/');
                file = (slash >= 0 && !origin.startsWith("class path")) ? file.substring(slash + 1) : file;
                return (resource.group(2) != null) ? file + ":" + resource.group(2) : file;
            }
            Matcher named = NAMED_ORIGIN.matcher(origin);
            if (named.matches())
            {
                String sourceName = (named.group(2) != null) ? named.group(2) : source;
                return describeSource(sourceName, named.group(1));
            }
        }
        return (source != null) ? describeSource(source, null) : "unknown";
    }

    private static String describeSource(@Nullable String sourceName, @Nullable String key)
    {
        if (sourceName == null)
        {
            return (key != null) ? key : "unknown";
        }
        if (sourceName.endsWith("systemEnvironment"))
        {
            return (key != null) ? "env " + key : "env";
        }
        if (sourceName.equals("systemProperties"))
        {
            return (key != null) ? "-D" + key : "system property";
        }
        if (sourceName.equals("commandLineArgs"))
        {
            return (key != null) ? "--" + key : "command line";
        }
        return sourceName;
    }

    /**
     * Multi-line description of each property that needs attention, with all defaults and overridden values.
     */
    String details(ConfigUsageReport report)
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
