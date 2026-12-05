package com.example.template.common.json.annotation;

/**
 * Library-agnostic deserializer for a single JSON field.
 *
 * <p>Implementations are referenced by {@link JsonUsing#deserializer()} and must
 * provide a public no-argument constructor. They should be stateless because the
 * same instance is reused for every value of the annotated property.
 *
 * <p>The {@code value} passed in is the raw JSON value produced by the active
 * library: usually String, Number, Boolean, Map, List, or {@code null}.
 *
 * @param <T> the field type
 */
public interface JsonFieldDeserializer<T> {

    /** Converts a raw JSON value into the field type. */
    T deserialize(Object value);

    /** Marker used as the annotation default — never instantiated. */
    interface None extends JsonFieldDeserializer<Object> {
    }
}
