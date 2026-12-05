package com.example.template.common.json.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Applies a custom serializer and/or deserializer to a single JSON property.
 *
 * <p>This is intentionally library-agnostic: implementations only depend on
 * {@link JsonFieldSerializer} / {@link JsonFieldDeserializer}, never on Jackson
 * or fastjson2 types. Both adapters honour the same annotation.
 *
 * <p>Example:
 * <pre>
 * public class UserDto {
 *     &#64;JsonUsing(serializer = UpperCaseSerializer.class,
 *                deserializer = LowerCaseDeserializer.class)
 *     private String code;
 * }
 * </pre>
 *
 * <p>For simple date/number formatting prefer {@link JsonFormat}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface JsonUsing {

    /** Custom serializer for this property; defaults to "not set". */
    Class<? extends JsonFieldSerializer<?>> serializer() default JsonFieldSerializer.None.class;

    /** Custom deserializer for this property; defaults to "not set". */
    Class<? extends JsonFieldDeserializer<?>> deserializer() default JsonFieldDeserializer.None.class;
}
