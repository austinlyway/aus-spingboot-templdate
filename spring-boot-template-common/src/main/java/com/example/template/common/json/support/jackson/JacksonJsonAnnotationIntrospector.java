package com.example.template.common.json.support.jackson;

import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.annotation.JsonFormat;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.annotation.JsonUsing;
import com.example.template.common.json.support.JsonFieldMeta;
import com.example.template.common.json.support.JsonMetadata;
import com.example.template.common.json.support.JsonValueFormat;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.introspect.Annotated;
import com.fasterxml.jackson.databind.introspect.AnnotatedField;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.AnnotatedMethod;
import com.fasterxml.jackson.databind.introspect.NopAnnotationIntrospector;

import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Translates the project JSON annotations into Jackson's annotation model.
 *
 * <p>It is paired with Jackson's default introspector, so native Jackson
 * annotations continue to work. Project annotations take precedence.
 *
 * <p>The resolver deliberately consults {@link JsonMetadata} instead of only the
 * annotated member passed by Jackson: Jackson may hand us a setter for
 * deserialization while the annotation sits on the field.
 *
 * <p>Internal to the JSON component — not part of the public API.
 */
public final class JacksonJsonAnnotationIntrospector extends NopAnnotationIntrospector {

    @Override
    public PropertyName findNameForSerialization(Annotated annotated) {
        JsonFieldMeta meta = fieldMeta(annotated);
        if (meta != null && meta.hasNameOverride()) {
            return PropertyName.construct(meta.getJsonName());
        }
        return directJsonName(annotated);
    }

    @Override
    public PropertyName findNameForDeserialization(Annotated annotated) {
        JsonFieldMeta meta = fieldMeta(annotated);
        if (meta != null && meta.hasNameOverride()) {
            return PropertyName.construct(meta.getJsonName());
        }
        return directJsonName(annotated);
    }

    @Override
    public boolean hasIgnoreMarker(AnnotatedMember member) {
        JsonFieldMeta meta = fieldMeta(member);
        if (meta != null && meta.isIgnored()) {
            return true;
        }
        return member.hasAnnotation(JsonIgnore.class);
    }

    @Override
    public com.fasterxml.jackson.annotation.JsonFormat.Value findFormat(Annotated annotated) {
        JsonFieldMeta meta = fieldMeta(annotated);
        if (isNumeric(meta, annotated)) {
            // Number patterns are applied by NumericSerializer/NumericDeserializer so
            // the output is identical under Jackson and fastjson2.
            return null;
        }

        String pattern;
        String timezone;
        String locale;
        if (meta != null) {
            if (!meta.hasFormat()) {
                return null;
            }
            pattern = meta.getPattern();
            timezone = meta.getTimezone();
            locale = meta.getLocale();
        } else {
            JsonFormat format = annotated.getAnnotation(JsonFormat.class);
            if (format == null) {
                return null;
            }
            pattern = nonEmpty(format.pattern());
            timezone = nonEmpty(format.timezone());
            locale = nonEmpty(format.locale());
        }

        com.fasterxml.jackson.annotation.JsonFormat.Value value =
                com.fasterxml.jackson.annotation.JsonFormat.Value.empty();
        boolean configured = false;
        if (pattern != null) {
            value = value.withPattern(pattern);
            configured = true;
        }
        if (timezone != null) {
            value = value.withTimeZone(TimeZone.getTimeZone(timezone));
            configured = true;
        }
        if (locale != null) {
            value = value.withLocale(Locale.forLanguageTag(locale));
            configured = true;
        }
        return configured ? value : null;
    }

    @Override
    public Object findSerializer(Annotated annotated) {
        JsonFieldMeta meta = fieldMeta(annotated);
        if (meta != null) {
            if (meta.hasSerializer()) {
                return new SerializerAdapter(meta.getSerializer());
            }
            if (meta.hasFormat() && isNumeric(meta)) {
                return new NumericSerializer(meta.getPattern(), meta.getTimezone(), meta.getLocale());
            }
        }

        // Fallback for annotations placed directly on an accessor Jackson passes in.
        JsonUsing using = annotated.getAnnotation(JsonUsing.class);
        if (using != null && using.serializer() != JsonFieldSerializer.None.class) {
            JsonFieldSerializer<?> serializer = JsonMetadata.createSerializer(using.serializer());
            return serializer == null ? null : new SerializerAdapter(serializer);
        }
        JsonFormat format = annotated.getAnnotation(JsonFormat.class);
        if (meta == null && format != null && !format.pattern().isEmpty()
                && isNumeric(annotated)) {
            return new NumericSerializer(format.pattern(), format.timezone(), format.locale());
        }
        return null;
    }

    @Override
    public Object findDeserializer(Annotated annotated) {
        JsonFieldMeta meta = fieldMeta(annotated);
        if (meta != null) {
            if (meta.hasDeserializer()) {
                return new DeserializerAdapter(meta.getDeserializer());
            }
            if (meta.hasFormat() && isNumeric(meta)) {
                return new NumericDeserializer(rawClass(meta.getGenericType()),
                        meta.getPattern(), meta.getTimezone(), meta.getLocale());
            }
        }

        // Fallback for annotations placed directly on an accessor Jackson passes in.
        JsonUsing using = annotated.getAnnotation(JsonUsing.class);
        if (using != null && using.deserializer() != JsonFieldDeserializer.None.class) {
            JsonFieldDeserializer<?> deserializer = JsonMetadata.createDeserializer(using.deserializer());
            return deserializer == null ? null : new DeserializerAdapter(deserializer);
        }
        JsonFormat format = annotated.getAnnotation(JsonFormat.class);
        if (meta == null && format != null && !format.pattern().isEmpty()
                && isNumeric(annotated)) {
            return new NumericDeserializer(annotated.getType().getRawClass(),
                    format.pattern(), format.timezone(), format.locale());
        }
        return null;
    }

    private static PropertyName directJsonName(Annotated annotated) {
        JsonName name = annotated.getAnnotation(JsonName.class);
        if (name == null || name.value().isEmpty()) {
            return null;
        }
        return PropertyName.construct(name.value());
    }

    private static JsonFieldMeta fieldMeta(Annotated annotated) {
        if (!(annotated instanceof AnnotatedMember member)) {
            return null;
        }
        Class<?> owner = member.getDeclaringClass();
        String property = null;
        if (annotated instanceof AnnotatedField field) {
            property = field.getAnnotated().getName();
        } else if (annotated instanceof AnnotatedMethod method) {
            property = JsonMetadata.propertyName(method.getAnnotated());
        }
        if (property == null) {
            return null;
        }
        return JsonMetadata.get(owner).byJavaName(property);
    }

    private static boolean isNumeric(JsonFieldMeta meta) {
        return meta != null && isNumericType(rawClass(meta.getGenericType()));
    }

    private static boolean isNumeric(JsonFieldMeta meta, Annotated annotated) {
        if (meta != null) {
            return isNumeric(meta);
        }
        return isNumeric(annotated);
    }

    private static boolean isNumeric(Annotated annotated) {
        return isNumericType(annotated.getType().getRawClass());
    }

    private static boolean isNumericType(Class<?> type) {
        return Number.class.isAssignableFrom(type)
                || type == int.class || type == long.class || type == double.class
                || type == float.class || type == short.class || type == byte.class;
    }

    private static Class<?> rawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterized
                && parameterized.getRawType() instanceof Class<?> clazz) {
            return clazz;
        }
        return Object.class;
    }

    private static String nonEmpty(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    @SuppressWarnings("unchecked")
    private static final class SerializerAdapter extends JsonSerializer<Object> {

        private final JsonFieldSerializer<Object> serializer;

        private SerializerAdapter(JsonFieldSerializer<?> serializer) {
            this.serializer = (JsonFieldSerializer<Object>) serializer;
        }

        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider serializers)
                throws IOException {
            try {
                Object converted = serializer.serialize(value);
                if (converted == null) {
                    generator.writeNull();
                } else {
                    generator.writeObject(converted);
                }
            } catch (RuntimeException e) {
                throw new IOException("@JsonUsing serializer failed", e);
            }
        }
    }

    private static final class NumericSerializer extends JsonSerializer<Object> {

        private final String pattern;
        private final String timezone;
        private final String locale;

        private NumericSerializer(String pattern, String timezone, String locale) {
            this.pattern = pattern;
            this.timezone = timezone;
            this.locale = locale;
        }

        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider serializers)
                throws IOException {
            try {
                Object converted = JsonValueFormat.format(value, pattern, timezone, locale);
                if (converted == null) {
                    generator.writeNull();
                } else {
                    generator.writeObject(converted);
                }
            } catch (RuntimeException e) {
                throw new IOException("@JsonFormat number serialization failed", e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static final class DeserializerAdapter extends JsonDeserializer<Object> {

        private final JsonFieldDeserializer<Object> deserializer;

        private DeserializerAdapter(JsonFieldDeserializer<?> deserializer) {
            this.deserializer = (JsonFieldDeserializer<Object>) deserializer;
        }

        @Override
        public Object deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() == JsonToken.VALUE_NULL) {
                return null;
            }
            Object raw = parser.readValueAs(Object.class);
            try {
                return deserializer.deserialize(raw);
            } catch (RuntimeException e) {
                throw new IOException("@JsonUsing deserializer failed", e);
            }
        }
    }

    private static final class NumericDeserializer extends JsonDeserializer<Object> {

        private final Class<?> targetType;
        private final String pattern;
        private final String timezone;
        private final String locale;

        private NumericDeserializer(Class<?> targetType, String pattern,
                                    String timezone, String locale) {
            this.targetType = targetType;
            this.pattern = pattern;
            this.timezone = timezone;
            this.locale = locale;
        }

        @Override
        public Object deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken() == JsonToken.VALUE_NULL) {
                return null;
            }
            Object raw = parser.readValueAs(Object.class);
            try {
                return JsonValueFormat.parse(raw, targetType, pattern, timezone, locale);
            } catch (RuntimeException e) {
                throw new IOException("@JsonFormat number deserialization failed", e);
            }
        }
    }
}
