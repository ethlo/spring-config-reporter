package com.ethlo.spring.configreporter;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.convert.ConversionService;
import org.springframework.util.unit.DataSize;

/**
 * Decides whether a configured value is equivalent to a default value, tolerating
 * different notations such as {@code 30s} vs {@code PT30S} or {@code 1024} vs {@code 1KB}.
 */
final class ValueComparator
{
    private static final ConversionService CONVERSION = ApplicationConversionService.getSharedInstance();

    private ValueComparator()
    {
    }

    static boolean isEquivalent(@Nullable Object configured, @Nullable Object defaultValue)
    {
        if (configured == null || defaultValue == null)
        {
            return configured == defaultValue;
        }
        String a = normalize(CodeDefaults.format(configured));
        String b = normalize(CodeDefaults.format(defaultValue));
        if (a.equals(b))
        {
            return true;
        }
        if (isTyped(defaultValue))
        {
            try
            {
                Object converted = CONVERSION.convert(configured, defaultValue.getClass());
                if (defaultValue.equals(converted))
                {
                    return true;
                }
            }
            catch (RuntimeException ex)
            {
                // Fall through to notation-based comparison
            }
        }
        return sameNumber(a, b) || sameDuration(a, b) || sameDataSize(a, b) || sameList(a, b);
    }

    private static boolean isTyped(Object value)
    {
        return !(value instanceof String) && !(value instanceof Collection) && !value.getClass().isArray();
    }

    private static String normalize(String value)
    {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean sameNumber(String a, String b)
    {
        try
        {
            return new BigDecimal(a).compareTo(new BigDecimal(b)) == 0;
        }
        catch (NumberFormatException ex)
        {
            return false;
        }
    }

    private static boolean sameDuration(String a, String b)
    {
        try
        {
            Duration da = DurationStyle.detectAndParse(a);
            Duration db = DurationStyle.detectAndParse(b);
            return da.equals(db) && (looksLikeDuration(a) || looksLikeDuration(b));
        }
        catch (RuntimeException ex)
        {
            return false;
        }
    }

    private static boolean looksLikeDuration(String value)
    {
        return !value.chars().allMatch(Character::isDigit);
    }

    private static boolean sameDataSize(String a, String b)
    {
        try
        {
            return DataSize.parse(a.toUpperCase(Locale.ROOT)).equals(DataSize.parse(b.toUpperCase(Locale.ROOT)))
                    && (looksLikeDuration(a) || looksLikeDuration(b));
        }
        catch (RuntimeException ex)
        {
            return false;
        }
    }

    private static boolean sameList(String a, String b)
    {
        if (!a.contains(",") && !b.contains(","))
        {
            return false;
        }
        return split(a).equals(split(b));
    }

    private static List<String> split(String value)
    {
        return Arrays.stream(value.split(",")).map(String::trim).toList();
    }
}
