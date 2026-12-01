package com.ethlo.spring.configreporter;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.context.properties.ConfigurationPropertiesBean;
import org.springframework.boot.context.properties.bind.BindMethod;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

/**
 * Collects the in-code side of configuration as beans are created: the
 * {@code @ConfigurationProperties} classes in use, and the property references and
 * defaults in {@code @Value("${key:default}")} expressions.
 */
class ConfigUsageBeanPostProcessor implements BeanPostProcessor, ApplicationContextAware, Ordered
{
    private final ConfigUsageTracker tracker;

    private final Set<Class<?>> scanned = ConcurrentHashMap.newKeySet();

    private final Set<PropertiesClass> propertiesClasses = ConcurrentHashMap.newKeySet();

    private @Nullable ApplicationContext applicationContext;

    ConfigUsageBeanPostProcessor(ConfigUsageTracker tracker)
    {
        this.tracker = tracker;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException
    {
        this.applicationContext = applicationContext;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException
    {
        Class<?> type = ClassUtils.getUserClass(bean);
        if (this.scanned.add(type))
        {
            try
            {
                scanValueAnnotations(type);
            }
            catch (RuntimeException | LinkageError ex)
            {
                // Best effort only
            }
        }
        if (this.applicationContext != null)
        {
            try
            {
                ConfigurationPropertiesBean propertiesBean = ConfigurationPropertiesBean.get(this.applicationContext,
                        bean, beanName);
                if (propertiesBean != null)
                {
                    Class<?> propertiesType = propertiesBean.asBindTarget().getType().resolve();
                    String prefix = propertiesBean.getAnnotation().prefix();
                    if (propertiesType != null)
                    {
                        this.propertiesClasses.add(new PropertiesClass(propertiesType, prefix,
                                propertiesBean.asBindTarget().getBindMethod()));
                    }
                }
            }
            catch (RuntimeException ex)
            {
                // Best effort only
            }
        }
        return bean;
    }

    Set<PropertiesClass> getPropertiesClasses()
    {
        return this.propertiesClasses;
    }

    private void scanValueAnnotations(Class<?> type)
    {
        if (type.getName().startsWith("org.springframework.") || type.getName().startsWith("java."))
        {
            return;
        }
        ReflectionUtils.doWithFields(type,
                (field) -> register(field, () -> new TypeDescriptor(field), type.getName() + "." + field.getName()));
        ReflectionUtils.doWithMethods(type, (method) -> {
            String location = type.getName() + "." + method.getName() + "()";
            register(method,
                    () -> (method.getParameterCount() == 1) ? new TypeDescriptor(new MethodParameter(method, 0)) : null,
                    location);
            for (Parameter parameter : method.getParameters())
            {
                register(parameter, () -> new TypeDescriptor(MethodParameter.forParameter(parameter)),
                        type.getName() + "." + method.getName() + "(" + parameter.getName() + ")");
            }
        });
        for (Constructor<?> constructor : type.getDeclaredConstructors())
        {
            for (Parameter parameter : constructor.getParameters())
            {
                register(parameter, () -> new TypeDescriptor(MethodParameter.forParameter(parameter)),
                        type.getName() + "(" + parameter.getName() + ")");
            }
        }
    }

    private void register(AnnotatedElement element, Supplier<@Nullable TypeDescriptor> type, String location)
    {
        Value value = AnnotatedElementUtils.findMergedAnnotation(element, Value.class);
        if (value == null)
        {
            return;
        }
        String expression = value.value();
        // The injection point type only applies when the whole expression is one placeholder
        boolean singlePlaceholder = expression.startsWith("${") && expression.endsWith("}")
                && expression.indexOf("${", 2) < 0;
        TypeDescriptor valueType = singlePlaceholder ? type.get() : null;
        PlaceholderParser.parse(expression,
                (key, defaultValue) -> this.tracker.registerValueReference(key, "@Value " + location, defaultValue,
                        valueType));
    }

    @Override
    public int getOrder()
    {
        return Ordered.LOWEST_PRECEDENCE;
    }

    record PropertiesClass(Class<?> type, String prefix, @Nullable BindMethod bindMethod)
    {
    }
}
