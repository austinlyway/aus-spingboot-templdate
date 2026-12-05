package com.example.template.common.json.annotation;

/**
 * Library-agnostic serializer for a single JSON field.
 *
 * <p>Implementations are referenced by {@link JsonUsing#serializer()} and must
 * provide a public no-argument constructor. They should be stateless because the
 * same instance is reused for every value of the annotated property.
 *
 * <p>Example:
 * <pre>
 * public class MoneySerializer implements JsonFieldSerializer&lt;BigDecimal&gt; {
 *     &#64;Override
 *     public Object serialize(BigDecimal value) {
 *         return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
 *     }
 * }
 * </pre>
 *
 * @param <T> the field type
 */
public interface JsonFieldSerializer<T> {

    /**
     * Converts the field value into a JSON-compatible value (String, Number,
     * Boolean, Map, List, or a POJO that the active JSON library can serialize).
     */
    Object serialize(T value);

    /** Marker used as the annotation default — never instantiated. */
    interface None extends JsonFieldSerializer<Object> {
    }
}
