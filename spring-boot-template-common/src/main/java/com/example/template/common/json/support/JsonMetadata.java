package com.example.template.common.json.support;

import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.annotation.JsonFormat;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.annotation.JsonUsing;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves and caches project JSON annotations for a class.
 *
 * <p>Both adapters use this metadata: the fastjson2 bridge needs it to build
 * annotation-aware writers/readers, and the Jackson introspector uses it so an
 * annotation on a field is still honoured when Jackson introspects the getter or
 * setter for the same property.
 *
 * <p>Internal to the JSON component — not part of the public API.
 */
public final class JsonMetadata {

    private static final Map<Class<?>, JsonClassMeta> CACHE = new ConcurrentHashMap<>();

    /**
     * Converter instances for members {@link #CACHE} does not describe (a setter-only
     * property, for example). Keyed by converter type so an adapter that resolves a
     * converter outside the per-class metadata does not build a new one on every
     * introspection. Implementations are stateless by contract, so one instance per
     * type is enough.
     */
    private static final Map<Class<? extends JsonFieldSerializer<?>>, JsonFieldSerializer<?>>
            SHARED_SERIALIZERS = new ConcurrentHashMap<>();
    private static final Map<Class<? extends JsonFieldDeserializer<?>>, JsonFieldDeserializer<?>>
            SHARED_DESERIALIZERS = new ConcurrentHashMap<>();

    private JsonMetadata() {
    }

    public static JsonClassMeta get(Class<?> type) {
        return CACHE.computeIfAbsent(type, JsonMetadata::build);
    }

    public static void clearCache() {
        CACHE.clear();
        SHARED_SERIALIZERS.clear();
        SHARED_DESERIALIZERS.clear();
    }

    private static JsonClassMeta build(Class<?> type) {
        Map<String, FieldBuilder> builders = new LinkedHashMap<>();

        // Superclass fields first so subclass declarations can refine them.
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class;
             current = current.getSuperclass()) {
            hierarchy.add(0, current);
        }

        for (Class<?> current : hierarchy) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isSynthetic()
                        || Modifier.isStatic(field.getModifiers())
                        || "serialVersionUID".equals(field.getName())) {
                    continue;
                }
                FieldBuilder builder = builders.computeIfAbsent(field.getName(), FieldBuilder::new);
                if (builder.field == null) {
                    builder.field = field;
                }
                if (builder.genericType == null) {
                    builder.genericType = field.getGenericType();
                }
                merge(builder, field);
            }

            for (Method method : current.getDeclaredMethods()) {
                if (method.isSynthetic()
                        || method.isBridge()
                        || Modifier.isStatic(method.getModifiers())
                        || !isGetter(method)) {
                    continue;
                }
                String property = propertyName(method);
                FieldBuilder builder = builders.computeIfAbsent(property, FieldBuilder::new);
                if (builder.getter == null) {
                    builder.getter = method;
                }
                if (builder.genericType == null) {
                    builder.genericType = method.getGenericReturnType();
                }
                merge(builder, method);
            }
        }

        if (type.isRecord()) {
            RecordComponent[] components = type.getRecordComponents();
            if (components != null) {
                for (RecordComponent component : components) {
                    FieldBuilder builder =
                            builders.computeIfAbsent(component.getName(), FieldBuilder::new);
                    builder.genericType = component.getGenericType();
                    merge(builder, component);
                }
            }
        }

        List<JsonFieldMeta> fields = new ArrayList<>(builders.size());
        for (FieldBuilder builder : builders.values()) {
            fields.add(builder.build());
        }
        return new JsonClassMeta(type, fields);
    }

    private static boolean isGetter(Method method) {
        if (method.getParameterCount() != 0) {
            return false;
        }
        Class<?> returnType = method.getReturnType();
        if (returnType == void.class || returnType == Void.class || "getClass".equals(method.getName())) {
            return false;
        }
        String name = method.getName();
        if (name.startsWith("get") && name.length() > 3) {
            return true;
        }
        return name.startsWith("is") && name.length() > 2
                && (returnType == boolean.class || returnType == Boolean.class);
    }

    /**
     * Derives the Java bean property name from a getter/setter method.
     */
    public static String propertyName(Method method) {
        String name = method.getName();
        if (name.startsWith("get") && name.length() > 3) {
            return decapitalize(name.substring(3));
        }
        if (name.startsWith("is") && name.length() > 2) {
            return decapitalize(name.substring(2));
        }
        if (name.startsWith("set") && name.length() > 3) {
            return decapitalize(name.substring(3));
        }
        return name;
    }

    private static String decapitalize(String name) {
        if (name.isEmpty()) {
            return name;
        }
        if (name.length() > 1
                && Character.isUpperCase(name.charAt(0))
                && Character.isUpperCase(name.charAt(1))) {
            return name;
        }
        return Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }

    private static void merge(FieldBuilder builder, AnnotatedElement element) {
        merge(builder,
                element.getAnnotation(JsonName.class),
                element.getAnnotation(JsonIgnore.class),
                element.getAnnotation(JsonFormat.class),
                element.getAnnotation(JsonUsing.class));
    }

    private static void merge(FieldBuilder builder, RecordComponent component) {
        merge(builder,
                component.getAnnotation(JsonName.class),
                component.getAnnotation(JsonIgnore.class),
                component.getAnnotation(JsonFormat.class),
                component.getAnnotation(JsonUsing.class));
    }

    private static void merge(FieldBuilder builder,
                              JsonName name,
                              JsonIgnore ignore,
                              JsonFormat format,
                              JsonUsing using) {
        if (name != null && builder.jsonName == null && !name.value().isEmpty()) {
            builder.jsonName = name.value();
        }
        if (ignore != null) {
            builder.ignored = true;
        }
        if (format != null) {
            if (builder.pattern == null) {
                builder.pattern = nonEmpty(format.pattern());
            }
            if (builder.timezone == null) {
                builder.timezone = nonEmpty(format.timezone());
            }
            if (builder.locale == null) {
                builder.locale = nonEmpty(format.locale());
            }
        }
        if (using != null) {
            if (builder.serializer == null) {
                builder.serializer = createSerializer(using.serializer());
            }
            if (builder.deserializer == null) {
                builder.deserializer = createDeserializer(using.deserializer());
            }
        }
    }

    private static String nonEmpty(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    public static JsonFieldSerializer<?> createSerializer(
            Class<? extends JsonFieldSerializer<?>> type) {
        if (type == JsonFieldSerializer.None.class) {
            return null;
        }
        try {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (JsonFieldSerializer<?>) constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "@JsonUsing serializer " + type.getName()
                            + " must have an accessible no-argument constructor", e);
        }
    }

    /**
     * Returns the shared serializer instance for {@code type}, creating it on first use.
     *
     * <p>Unlike {@link #createSerializer(Class)} this caches by converter type, so
     * adapters that resolve a converter outside {@link #get(Class)} reuse one instance
     * instead of allocating a new one per introspection.
     */
    public static JsonFieldSerializer<?> sharedSerializer(
            Class<? extends JsonFieldSerializer<?>> type) {
        if (type == JsonFieldSerializer.None.class) {
            return null;
        }
        return SHARED_SERIALIZERS.computeIfAbsent(type, JsonMetadata::createSerializer);
    }

    public static JsonFieldDeserializer<?> createDeserializer(
            Class<? extends JsonFieldDeserializer<?>> type) {
        if (type == JsonFieldDeserializer.None.class) {
            return null;
        }
        try {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (JsonFieldDeserializer<?>) constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "@JsonUsing deserializer " + type.getName()
                            + " must have an accessible no-argument constructor", e);
        }
    }

    /**
     * Returns the shared deserializer instance for {@code type}, creating it on first
     * use. See {@link #sharedSerializer(Class)}.
     */
    public static JsonFieldDeserializer<?> sharedDeserializer(
            Class<? extends JsonFieldDeserializer<?>> type) {
        if (type == JsonFieldDeserializer.None.class) {
            return null;
        }
        return SHARED_DESERIALIZERS.computeIfAbsent(type, JsonMetadata::createDeserializer);
    }

    private static final class FieldBuilder {
        private final String javaName;
        private String jsonName;
        private boolean ignored;
        private String pattern;
        private String timezone;
        private String locale;
        private JsonFieldSerializer<?> serializer;
        private JsonFieldDeserializer<?> deserializer;
        private Field field;
        private Method getter;
        private Type genericType;

        private FieldBuilder(String javaName) {
            this.javaName = javaName;
        }

        private JsonFieldMeta build() {
            return new JsonFieldMeta(javaName, jsonName, ignored, pattern, timezone, locale,
                    serializer, deserializer, field, getter, genericType);
        }
    }
}
