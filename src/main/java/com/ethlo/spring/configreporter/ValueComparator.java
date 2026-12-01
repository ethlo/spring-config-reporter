package com.ethlo.spring.configreporter;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.core.convert.ConversionService;
import org.springframework.util.ClassUtils;

/**
 * Decides whether a configured value is equivalent to a default value.
 * <p>
 * Values are equal if their text is identical. Different notations, such as {@code 30s} and {@code PT30S} or
 * {@code TRUE} and {@code true}, only count as equal when the target type of the property is known and both values
 * convert to the same value of that type. Text settings are always compared exactly.
 */
final class ValueComparator
{
    private static final ConversionService CONVERSION = ApplicationConversionService.getSharedInstance();

    private ValueComparator()
    {
    }

    /**
     * Compare a configured value with a default.
     * @param configured the configured value
     * @param defaultValue the default value
     * @param type the target type of the property, or {@code null} if unknown
     * @return {@code true} if the values are equivalent
     */
    static boolean isEquivalent(@Nullable Object configured, @Nullable Object defaultValue, @Nullable Class<?> type)
    {
        if (configured == null || defaultValue == null)
        {
            return configured == defaultValue;
        }
        String a = CodeDefaults.format(configured);
        String b = CodeDefaults.format(defaultValue);
        if (a.equals(b))
        {
            return true;
        }
        Class<?> target = targetType(defaultValue, type);
        if (target == null || CharSequence.class.isAssignableFrom(target) || target == Object.class)
        {
            return false;
        }
        if (target.isArray() || Collection.class.isAssignableFrom(target))
        {
            return split(a).equals(split(b));
        }
        try
        {
            Object convertedConfigured = CONVERSION.convert(configured, target);
            Object convertedDefault = CONVERSION.convert(defaultValue, target);
            return convertedConfigured != null && convertedDefault != null
                    && (convertedConfigured.equals(convertedDefault) || compareEqual(convertedConfigured,
                            convertedDefault));
        }
        catch (RuntimeException ex)
        {
            return false;
        }
    }

    private static @Nullable Class<?> targetType(Object defaultValue, @Nullable Class<?> type)
    {
        if (type != null)
        {
            return ClassUtils.resolvePrimitiveIfNecessary(type);
        }
        if (defaultValue instanceof String || defaultValue instanceof Collection || defaultValue.getClass().isArray())
        {
            return null;
        }
        return defaultValue.getClass();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static boolean compareEqual(Object a, Object b)
    {
        return a instanceof Comparable comparable && a.getClass() == b.getClass() && comparable.compareTo(b) == 0;
    }

    private static List<String> split(String value)
    {
        return Arrays.stream(value.split(",")).map(String::trim).toList();
    }
}
