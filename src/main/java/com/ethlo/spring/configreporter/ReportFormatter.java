package com.ethlo.spring.configreporter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
        Map<String, Long> counts = report.properties()
                .stream()
                .collect(Collectors.groupingBy(ReportFormatter::label, Collectors.counting()));
        StringBuilder out = new StringBuilder("Config report: ");
        String separator = "";
        for (Group group : GROUPS)
        {
            long count = counts.getOrDefault(group.label(), 0L);
            if (count > 0 && !"used".equals(group.label()))
            {
                out.append(separator).append(count).append(' ').append(group.summary());
                separator = ", ";
            }
        }
        if (separator.isEmpty())
        {
            out.append("nothing to report");
        }
        return out.append(" (").append(report.properties().size()).append(" checked)").toString();
    }

    /**
     * Summary plus the properties that need attention, grouped by status: unused, deprecated, different from the
     * default, and set to the default value.
     */
    String changes(ConfigUsageReport report)
    {
        return grouped(report, false);
    }

    /**
     * Summary plus every property, grouped by status.
     */
    String all(ConfigUsageReport report)
    {
        return grouped(report, true);
    }

    private String grouped(ConfigUsageReport report, boolean includeUsed)
    {
        String[] header = { "Status", "Property", "Value", "Default", "Source" };
        List<List<String[]>> sections = new ArrayList<>();
        for (Group group : GROUPS)
        {
            if ("used".equals(group.label()) && !includeUsed)
            {
                continue;
            }
            List<String[]> rows = report.properties()
                    .stream()
                    .filter((p) -> group.label().equals(label(p)))
                    .map((p) -> {
                        String[] cells = valueAndDefault(p);
                        return new String[] { group.label(), p.name(), cells[0], cells[1],
                                truncateStart(shortSource(p.origin(), p.source()), MAX_SOURCE_LENGTH) };
                    })
                    .toList();
            if (!rows.isEmpty())
            {
                sections.add(rows);
            }
        }
        StringBuilder out = new StringBuilder(summary(report));
        if (sections.isEmpty())
        {
            return out.toString();
        }
        int[] widths = new int[header.length];
        for (int i = 0; i < header.length; i++)
        {
            widths[i] = header[i].length();
        }
        for (List<String[]> rows : sections)
        {
            for (String[] row : rows)
            {
                for (int i = 0; i < row.length; i++)
                {
                    widths[i] = Math.max(widths[i], row[i].length());
                }
            }
        }
        String rule = rule(widths);
        String nl = System.lineSeparator();
        out.append(nl).append(rule).append(nl).append(row(header, widths)).append(nl).append(rule);
        for (List<String[]> rows : sections)
        {
            for (String[] row : rows)
            {
                out.append(nl).append(row(row, widths));
            }
            out.append(nl).append(rule);
        }
        appendInactiveOwners(out, report);
        return out.toString();
    }

    // Names the classes behind inactive rows, so it is clear which feature or module they belong to
    private static void appendInactiveOwners(StringBuilder out, ConfigUsageReport report)
    {
        Map<String, Long> owners = report.properties()
                .stream()
                .filter((p) -> p.usage() == ConfigUsageReport.Usage.INACTIVE && p.note() != null)
                .collect(Collectors.groupingBy((p) -> INACTIVE_NOTE.matcher(p.note()).replaceAll("$1"),
                        TreeMap::new, Collectors.counting()));
        if (owners.isEmpty())
        {
            return;
        }
        String nl = System.lineSeparator();
        out.append(nl).append("Inactive: declared by classes that were not bound in this run:");
        owners.forEach((owner, count) -> out.append(nl)
                .append("  ")
                .append(owner)
                .append(" (")
                .append(count)
                .append((count == 1) ? " property)" : " properties)"));
    }

    private static String rule(int[] widths)
    {
        StringBuilder line = new StringBuilder("+");
        for (int width : widths)
        {
            line.append("-".repeat(width + 2)).append('+');
        }
        return line.toString();
    }

    private static String row(String[] cells, int[] widths)
    {
        StringBuilder line = new StringBuilder("|");
        for (int i = 0; i < cells.length; i++)
        {
            line.append(' ').append(cells[i]).append(" ".repeat(widths[i] - cells[i].length())).append(" |");
        }
        return line.toString();
    }

    /**
     * The value and default cells. When both are too long and only differ after the cut, both are cut around the
     * first difference instead, so the cells never look identical for different values.
     */
    private String[] valueAndDefault(PropertyReport p)
    {
        String value = display(p.value());
        String defaultValue = defaultText(p);
        if (defaultValue == null)
        {
            return new String[] { truncate(value), "" };
        }
        if (!value.equals(defaultValue) && truncate(value).equals(truncate(defaultValue)))
        {
            int diff = 0;
            while (diff < value.length() && diff < defaultValue.length()
                    && value.charAt(diff) == defaultValue.charAt(diff))
            {
                diff++;
            }
            int start = Math.max(0, diff - 10);
            return new String[] { "..." + truncate(value.substring(start)),
                    "..." + truncate(defaultValue.substring(start)) };
        }
        return new String[] { truncate(value), truncate(defaultValue) };
    }

    private static @Nullable String defaultText(PropertyReport p)
    {
        if (p.deprecation() != null && p.deprecation().replacement() != null)
        {
            return "use " + p.deprecation().replacement();
        }
        if (p.status() == DefaultStatus.OVERRIDES_CLASSPATH_DEFAULT && p.classpathDefault() != null)
        {
            return classpathText(p.classpathDefault());
        }
        if (p.codeDefault() != null)
        {
            return display(p.codeDefault().value());
        }
        if (p.classpathDefault() != null && !p.classpathDefault().source().equals(p.origin()))
        {
            return classpathText(p.classpathDefault());
        }
        return null;
    }

    // A default with placeholders is shown as written, for example ${db.name}, since the resolved text can come
    // from the same source as the value it is compared with
    private static String classpathText(ConfigUsageReport.DefaultValue defaultValue)
    {
        return display((defaultValue.rawValue() != null) ? defaultValue.rawValue() : defaultValue.value());
    }

    private static String display(@Nullable String value)
    {
        if (value == null)
        {
            return "null";
        }
        return value.isEmpty() ? "\"\"" : value;
    }

    private record Group(String label, String summary)
    {
    }

    private static final int MAX_SOURCE_LENGTH = 40;

    private static final Pattern INACTIVE_NOTE = Pattern.compile("^Declared by (.+), which was not bound in this run$");

    private static final List<Group> GROUPS = List.of(new Group("unbound", "unbound"),
            new Group("unused", "unused"),
            new Group("inactive", "inactive"),
            new Group("deprecated", "deprecated"),
            new Group("differs", "differ from default"),
            new Group("redundant", "redundant"),
            new Group("used", "used"));

    static String label(PropertyReport p)
    {
        if (!p.used())
        {
            return switch (p.usage())
            {
                case UNBOUND -> "unbound";
                case INACTIVE -> "inactive";
                default -> "unused";
            };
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

    private static final Pattern RESOURCE_ORIGIN = Pattern
            .compile("^(?:class path resource|file|URL|ServletContext resource) \\[(.+?)\\]"
                    + "(?: from \\S+)?(?: - (\\d+):\\d+)?$");

    private static final Pattern BRACKETED_RESOURCE = Pattern.compile("\\[([^\\]]+)\\]");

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
        // For example: Config resource 'class path resource [application.properties]' via location '...'
        Matcher resource = BRACKETED_RESOURCE.matcher(sourceName);
        if (resource.find())
        {
            return resource.group(1);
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
            if (p.note() != null)
            {
                out.append(" (").append(p.note()).append(")");
            }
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
                        .append(truncate(classpathText(p.classpathDefault())))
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

    private static String truncateStart(String value, int maxLength)
    {
        return (value.length() <= maxLength) ? value : "..." + value.substring(value.length() - maxLength + 3);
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
