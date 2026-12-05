package com.example.template.common.json.support;

import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Type;

/**
 * Immutable metadata for one JSON property.
 *
 * <p>Built by {@link JsonMetadata} from the annotations on a field, getter, or
 * record component and shared by both adapters. Internal to the JSON component —
 * not part of the public API.
 */
public final class JsonFieldMeta {

    private final String javaName;
    private final String jsonName;
    private final boolean ignored;
    private final String pattern;
    private final String timezone;
    private final String locale;
    private final JsonFieldSerializer<?> serializer;
    private final JsonFieldDeserializer<?> deserializer;
    private final Field field;
    private final Method getter;
    private final Type genericType;

    JsonFieldMeta(String javaName,
                  String jsonName,
                  boolean ignored,
                  String pattern,
                  String timezone,
                  String locale,
                  JsonFieldSerializer<?> serializer,
                  JsonFieldDeserializer<?> deserializer,
                  Field field,
                  Method getter,
                  Type genericType) {
        this.javaName = javaName;
        this.jsonName = jsonName == null || jsonName.isEmpty() ? javaName : jsonName;
        this.ignored = ignored;
        this.pattern = pattern;
        this.timezone = timezone;
        this.locale = locale;
        this.serializer = serializer;
        this.deserializer = deserializer;
        this.field = field;
        this.getter = getter;
        this.genericType = genericType;
    }

    public String getJavaName() {
        return javaName;
    }

    public String getJsonName() {
        return jsonName;
    }

    public boolean isIgnored() {
        return ignored;
    }

    public boolean hasNameOverride() {
        return !javaName.equals(jsonName);
    }

    public String getPattern() {
        return pattern;
    }

    public String getTimezone() {
        return timezone;
    }

    public String getLocale() {
        return locale;
    }

    public boolean hasFormat() {
        return pattern != null || timezone != null || locale != null;
    }

    public boolean hasSerializer() {
        return serializer != null;
    }

    public boolean hasDeserializer() {
        return deserializer != null;
    }

    public JsonFieldSerializer<?> getSerializer() {
        return serializer;
    }

    public JsonFieldDeserializer<?> getDeserializer() {
        return deserializer;
    }

    public Field getField() {
        return field;
    }

    public Method getGetter() {
        return getter;
    }

    public Type getGenericType() {
        return genericType;
    }

    /**
     * True when the fastjson2 adapter cannot express this property through its
     * plain field metadata and must use the annotation-aware wrapper.
     */
    public boolean requiresWrapper() {
        return ignored
                || hasNameOverride()
                || hasFormat()
                || hasSerializer()
                || hasDeserializer();
    }

    @Override
    public String toString() {
        return "JsonFieldMeta{" + javaName + " -> " + jsonName + '}';
    }
}
