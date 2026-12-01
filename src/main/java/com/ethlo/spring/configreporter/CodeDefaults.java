package com.ethlo.spring.configreporter;

import java.beans.PropertyDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataGroup;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataProperty;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataRepository;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataRepositoryJsonBuilder;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataSource;
import org.springframework.boot.context.properties.bind.BindConstructorProvider;
import org.springframework.boot.context.properties.bind.BindMethod;
import org.springframework.boot.context.properties.bind.DataObjectPropertyName;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.MethodParameter;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.util.ClassUtils;
import org.springframework.util.ObjectUtils;
import org.springframework.util.ReflectionUtils;

/**
 * Resolves in-code default values from three places: live introspection of
 * {@code @ConfigurationProperties} classes (field initializers and {@code @DefaultValue}),
 * {@code @Value("${key:default}")} expressions, and
 * {@code META-INF/spring-configuration-metadata.json} files on the classpath.
 */
final class CodeDefaults
{
    private static final int MAX_DEPTH = 6;

    private final Map<ConfigurationPropertyName, CodeDefault> defaults = new LinkedHashMap<>();

    private final Map<ConfigurationPropertyName, Deprecation> deprecations = new LinkedHashMap<>();

    private final Map<ConfigurationPropertyName, String> descriptions = new LinkedHashMap<>();

    private final Map<ConfigurationPropertyName, Declaration> declarations = new LinkedHashMap<>();

    private final ClassLoader classLoader;

    private CodeDefaults(ClassLoader classLoader)
    {
        this.classLoader = classLoader;
    }

    static CodeDefaults load(ClassLoader classLoader, Collection<ConfigUsageBeanPostProcessor.PropertiesClass> classes,
            Map<ConfigurationPropertyName, ConfigUsageTracker.ValueDefault> valueDefaults,
            Map<ConfigurationPropertyName, Set<String>> valueReferences)
    {
        CodeDefaults result = new CodeDefaults(classLoader);
        result.loadMetadata();
        valueDefaults.forEach((name, value) -> {
            Set<String> locations = valueReferences.getOrDefault(name, Collections.emptySet());
            String location = locations.isEmpty() ? "@Value" : locations.iterator().next();
            result.defaults.put(name, new CodeDefault(value.value(), location, value.type()));
        });
        for (ConfigUsageBeanPostProcessor.PropertiesClass propertiesClass : classes)
        {
            try
            {
                result.introspect(propertiesClass);
            }
            catch (RuntimeException | LinkageError ex)
            {
                // Best effort only
            }
        }
        return result;
    }

    @Nullable
    CodeDefault get(ConfigurationPropertyName name)
    {
        return this.defaults.get(name);
    }

    @Nullable
    Deprecation getDeprecation(ConfigurationPropertyName name)
    {
        return this.deprecations.get(name);
    }

    @Nullable
    String getDescription(ConfigurationPropertyName name)
    {
        return this.descriptions.get(name);
    }

    /**
     * The class that declares the property according to configuration metadata, if known.
     */
    @Nullable
    Declaration getDeclaration(ConfigurationPropertyName name)
    {
        return this.declarations.get(name);
    }

    private void loadMetadata()
    {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(this.classLoader);
        for (String pattern : new String[]{"classpath*:META-INF/spring-configuration-metadata.json",
                "classpath*:META-INF/additional-spring-configuration-metadata.json"})
        {
            Resource[] resources;
            try
            {
                resources = resolver.getResources(pattern);
            }
            catch (IOException ex)
            {
                continue;
            }
            for (Resource resource : resources)
            {
                try (InputStream in = resource.getInputStream())
                {
                    ConfigurationMetadataRepository repository = ConfigurationMetadataRepositoryJsonBuilder
                            .create(StandardCharsets.UTF_8)
                            .withJsonResource(in)
                            .build();
                    for (ConfigurationMetadataProperty property : repository.getAllProperties().values())
                    {
                        addMetadata(property);
                    }
                    addDeclarations(repository, location(resource));
                }
                catch (Exception ex)
                {
                    // Ignore unreadable metadata
                }
            }
        }
    }

    private void addDeclarations(ConfigurationMetadataRepository repository, @Nullable String location)
    {
        for (ConfigurationMetadataGroup group : repository.getAllGroups().values())
        {
            for (ConfigurationMetadataSource source : group.getSources().values())
            {
                if (source.getType() == null)
                {
                    continue;
                }
                for (String id : source.getProperties().keySet())
                {
                    ConfigurationPropertyName name = ConfigUsageTracker.toName(id);
                    if (name != null)
                    {
                        this.declarations.putIfAbsent(name, new Declaration(source.getType(), location));
                    }
                }
            }
        }
    }

    // The jar file name, or null for a directory such as target/classes
    private static @Nullable String location(Resource resource)
    {
        try
        {
            String url = resource.getURL().toString();
            int separator = url.indexOf("!/");
            if (separator < 0)
            {
                return null;
            }
            String jar = url.substring(0, separator);
            return jar.substring(jar.lastIndexOf('/') + 1);
        }
        catch (IOException ex)
        {
            return null;
        }
    }

    private void addMetadata(ConfigurationMetadataProperty property)
    {
        ConfigurationPropertyName id = (property.getId() != null)
                ? ConfigUsageTracker.toName(property.getId())
                : null;
        if (id == null)
        {
            return;
        }
        Object defaultValue = property.getDefaultValue();
        if (defaultValue != null)
        {
            Class<?> type = resolveType(property.getType());
            this.defaults.putIfAbsent(id, new CodeDefault(defaultValue, "spring-configuration-metadata.json",
                    (type != null) ? TypeDescriptor.valueOf(type) : null));
        }
        if (property.getDescription() != null)
        {
            this.descriptions.putIfAbsent(id, property.getShortDescription());
        }
        if (property.isDeprecated())
        {
            org.springframework.boot.configurationmetadata.Deprecation deprecation = property.getDeprecation();
            this.deprecations.putIfAbsent(id,
                    new Deprecation((deprecation != null) ? deprecation.getReason() : null,
                            (deprecation != null) ? deprecation.getReplacement() : null,
                            (deprecation != null && deprecation.getLevel() != null)
                                    ? deprecation.getLevel().name().toLowerCase()
                                    : "warning"));
        }
    }

    private void introspect(ConfigUsageBeanPostProcessor.PropertiesClass propertiesClass)
    {
        String location = "@ConfigurationProperties " + propertiesClass.type().getName();
        if (propertiesClass.bindMethod() == BindMethod.VALUE_OBJECT)
        {
            introspectConstructor(propertiesClass.type(), propertiesClass.prefix(), location, 0);
        }
        else
        {
            Object instance = instantiate(propertiesClass.type());
            if (instance != null)
            {
                introspectBean(instance, propertiesClass.prefix(), location, 0,
                        Collections.newSetFromMap(new IdentityHashMap<>()));
            }
        }
    }

    private void introspectBean(Object instance, String prefix, String location, int depth, Set<Object> seen)
    {
        if (depth > MAX_DEPTH || !seen.add(instance))
        {
            return;
        }
        BeanWrapper wrapper = new BeanWrapperImpl(instance);
        for (PropertyDescriptor descriptor : wrapper.getPropertyDescriptors())
        {
            if (descriptor.getReadMethod() == null || "class".equals(descriptor.getName()))
            {
                continue;
            }
            Object value;
            try
            {
                value = wrapper.getPropertyValue(descriptor.getName());
            }
            catch (RuntimeException ex)
            {
                continue;
            }
            if (value == null)
            {
                continue;
            }
            String name = join(prefix, DataObjectPropertyName.toDashedForm(descriptor.getName()));
            ConfigurationPropertyName key = ConfigUsageTracker.toName(name);
            if (isLeaf(value))
            {
                if (key != null && !isEmptyContainer(value))
                {
                    this.defaults.put(key, new CodeDefault(value, location, typeOf(instance.getClass(), descriptor)));
                }
            }
            else if (!(value instanceof Map) && isApplicationType(value.getClass()))
            {
                introspectBean(value, name, location, depth + 1, seen);
            }
        }
    }

    private void introspectConstructor(Class<?> type, String prefix, String location, int depth)
    {
        if (depth > MAX_DEPTH)
        {
            return;
        }
        Constructor<?> constructor = BindConstructorProvider.DEFAULT.getBindConstructor(type, depth > 0);
        if (constructor == null)
        {
            return;
        }
        for (Parameter parameter : constructor.getParameters())
        {
            Name nameAnnotation = parameter.getAnnotation(Name.class);
            String simpleName = (nameAnnotation != null) ? nameAnnotation.value() : parameter.getName();
            String name = join(prefix, DataObjectPropertyName.toDashedForm(simpleName));
            DefaultValue defaultValue = parameter.getAnnotation(DefaultValue.class);
            ConfigurationPropertyName key = ConfigUsageTracker.toName(name);
            if (key != null && defaultValue != null && defaultValue.value().length > 0)
            {
                // The descriptor carries annotations such as @DurationUnit, which decide what a plain number means
                this.defaults.put(key, new CodeDefault(String.join(",", defaultValue.value()), location,
                        new TypeDescriptor(MethodParameter.forParameter(parameter))));
            }
            else if (!BeanUtils.isSimpleProperty(parameter.getType()) && isApplicationType(parameter.getType()))
            {
                introspectConstructor(parameter.getType(), name, location, depth + 1);
            }
        }
    }

    // The field carries annotations such as @DurationUnit, which decide what a plain number means
    private static TypeDescriptor typeOf(Class<?> owner, PropertyDescriptor descriptor)
    {
        Field field = ReflectionUtils.findField(owner, descriptor.getName());
        if (field != null && field.getType() == descriptor.getPropertyType())
        {
            return new TypeDescriptor(field);
        }
        return TypeDescriptor.valueOf(descriptor.getPropertyType());
    }

    private @Nullable Class<?> resolveType(@Nullable String typeName)
    {
        if (typeName == null || typeName.isBlank())
        {
            return null;
        }
        int generic = typeName.indexOf('<');
        String raw = (generic >= 0) ? typeName.substring(0, generic) : typeName;
        try
        {
            return ClassUtils.forName(raw.trim(), this.classLoader);
        }
        catch (ClassNotFoundException | LinkageError | IllegalArgumentException ex)
        {
            return null;
        }
    }

    private static @Nullable Object instantiate(Class<?> type)
    {
        if (type.isInterface() || Modifier.isAbstract(type.getModifiers()))
        {
            return null;
        }
        try
        {
            Constructor<?> constructor = type.getDeclaredConstructor();
            return BeanUtils.instantiateClass(constructor);
        }
        catch (Exception | LinkageError ex)
        {
            return null;
        }
    }

    private static boolean isLeaf(Object value)
    {
        Class<?> type = value.getClass();
        return BeanUtils.isSimpleProperty(type) || value instanceof Collection || value.getClass().isArray()
                || value instanceof Map || type.isEnum() || type.getName().startsWith("java.")
                || type.getName().startsWith("org.springframework.util.unit.")
                || type.getName().startsWith("org.springframework.http.");
    }

    private static boolean isEmptyContainer(Object value)
    {
        if (value instanceof Map<?, ?> map)
        {
            return true; // map defaults are not reported per key
        }
        if (value instanceof Collection<?> collection)
        {
            return collection.isEmpty();
        }
        return value.getClass().isArray() && ObjectUtils.isEmpty(ObjectUtils.toObjectArray(value));
    }

    private static boolean isApplicationType(Class<?> type)
    {
        String name = type.getName();
        return !type.isPrimitive() && !name.startsWith("java.") && !name.startsWith("javax.")
                && !name.startsWith("jakarta.") && !ClassUtils.isPrimitiveOrWrapper(type);
    }

    private static String join(String prefix, String name)
    {
        String joined = (prefix == null || prefix.isEmpty()) ? name : prefix + "." + name;
        ConfigurationPropertyName canonical = ConfigurationPropertyName.ofIfValid(joined);
        return (canonical != null) ? canonical.toString() : joined;
    }

    private static String formatDuration(Duration duration)
    {
        // Largest unit that represents the duration exactly, in Spring Boot's simple notation
        for (ChronoUnit unit : new ChronoUnit[] { ChronoUnit.DAYS, ChronoUnit.HOURS, ChronoUnit.MINUTES,
                ChronoUnit.SECONDS, ChronoUnit.MILLIS })
        {
            Duration unitDuration = unit.getDuration();
            if (duration.toNanos() % unitDuration.toNanos() == 0)
            {
                return DurationStyle.SIMPLE.print(duration, unit);
            }
        }
        return DurationStyle.SIMPLE.print(duration);
    }

    static String format(@Nullable Object value)
    {
        if (value == null)
        {
            return "null";
        }
        if (value.getClass().isArray())
        {
            return java.util.Arrays.stream(ObjectUtils.toObjectArray(value))
                    .map(String::valueOf)
                    .collect(Collectors.joining(","));
        }
        if (value instanceof Duration duration)
        {
            return formatDuration(duration);
        }
        if (value instanceof Collection<?> collection)
        {
            return collection.stream().map(String::valueOf).collect(Collectors.joining(","));
        }
        return String.valueOf(value);
    }

    record CodeDefault(Object value, String source, @Nullable TypeDescriptor type)
    {
    }

    /**
     * Where configuration metadata says a property is declared.
     *
     * @param type the declaring {@code @ConfigurationProperties} type
     * @param location the jar that holds the metadata, or {@code null} for a directory
     */
    record Declaration(String type, @Nullable String location)
    {
    }

    record Deprecation(@Nullable String reason, @Nullable String replacement, String level)
    {
    }
}
