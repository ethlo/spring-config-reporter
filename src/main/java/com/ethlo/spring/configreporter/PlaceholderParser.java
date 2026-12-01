package com.ethlo.spring.configreporter;

import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

/**
 * Minimal parser for {@code ${key:default}} placeholders, including nested ones.
 */
final class PlaceholderParser
{
    private PlaceholderParser()
    {
    }

    static void parse(@Nullable String text, BiConsumer<String, @Nullable String> consumer)
    {
        if (text == null)
        {
            return;
        }
        int index = 0;
        while ((index = text.indexOf("${", index)) >= 0)
        {
            int end = findEnd(text, index + 2);
            if (end < 0)
            {
                return;
            }
            String content = text.substring(index + 2, end);
            int separator = findSeparator(content);
            String key = (separator >= 0) ? content.substring(0, separator) : content;
            String defaultValue = (separator >= 0) ? content.substring(separator + 1) : null;
            if (!key.isBlank() && !key.contains("${"))
            {
                consumer.accept(key.trim(), defaultValue);
            }
            else
            {
                parse(key, consumer);
            }
            if (defaultValue != null && defaultValue.contains("${"))
            {
                parse(defaultValue, consumer);
            }
            index = end + 1;
        }
    }

    private static int findEnd(String text, int from)
    {
        int depth = 0;
        for (int i = from; i < text.length(); i++)
        {
            char c = text.charAt(i);
            if (c == '{' && i > 0 && text.charAt(i - 1) == '$')
            {
                depth++;
            }
            else if (c == '}')
            {
                if (depth == 0)
                {
                    return i;
                }
                depth--;
            }
        }
        return -1;
    }

    private static int findSeparator(String content)
    {
        int depth = 0;
        for (int i = 0; i < content.length(); i++)
        {
            char c = content.charAt(i);
            if (c == '{' && i > 0 && content.charAt(i - 1) == '$')
            {
                depth++;
            }
            else if (c == '}')
            {
                depth--;
            }
            else if (c == ':' && depth == 0)
            {
                return i;
            }
        }
        return -1;
    }
}
