package com.example.template.common.json.support;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable metadata for one class, used by both adapters to apply project JSON
 * annotations without exposing library-specific types in user code.
 *
 * <p>Internal to the JSON component — not part of the public API.
 */
public final class JsonClassMeta {

    private final Class<?> type;
    private final List<JsonFieldMeta> fields;
    private final Map<String, JsonFieldMeta> byJavaName;
    private final Map<String, JsonFieldMeta> byJsonName;
    private final boolean annotated;
    private final boolean hasConverters;

    JsonClassMeta(Class<?> type, List<JsonFieldMeta> fields) {
        this.type = type;
        this.fields = List.copyOf(fields);

        Map<String, JsonFieldMeta> byJavaName = new LinkedHashMap<>();
        Map<String, JsonFieldMeta> byJsonName = new LinkedHashMap<>();
        boolean annotated = false;
        boolean hasConverters = false;
        for (JsonFieldMeta field : fields) {
            byJavaName.put(field.getJavaName(), field);
            byJsonName.put(field.getJsonName(), field);
            annotated |= field.requiresWrapper();
            hasConverters |= field.hasSerializer() || field.hasDeserializer();
        }
        this.byJavaName = Collections.unmodifiableMap(byJavaName);
        this.byJsonName = Collections.unmodifiableMap(byJsonName);
        this.annotated = annotated;
        this.hasConverters = hasConverters;
    }

    public Class<?> getType() {
        return type;
    }

    public List<JsonFieldMeta> getFields() {
        return fields;
    }

    public boolean isAnnotated() {
        return annotated;
    }

    public boolean hasConverters() {
        return hasConverters;
    }

    public JsonFieldMeta byJavaName(String name) {
        return byJavaName.get(name);
    }

    public JsonFieldMeta byJsonName(String name) {
        return byJsonName.get(name);
    }

    /**
     * Finds metadata for the physical member exposed by fastjson2's
     * {@code FieldWriter}/{@code FieldReader}.
     */
    public JsonFieldMeta findByMember(Field field, Method method, String fallbackName) {
        if (field != null) {
            JsonFieldMeta meta = byJavaName.get(field.getName());
            if (meta != null) {
                return meta;
            }
        }
        if (method != null) {
            JsonFieldMeta meta = byJavaName.get(JsonMetadata.propertyName(method));
            if (meta != null) {
                return meta;
            }
        }
        if (fallbackName != null) {
            JsonFieldMeta meta = byJavaName.get(fallbackName);
            if (meta == null) {
                meta = byJsonName.get(fallbackName);
            }
            return meta;
        }
        return null;
    }
}
