package com.example.template.common.json.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Overrides the JSON property name for a field, getter, or record component.
 *
 * <p>Both serialization and deserialization use the same name, so the value is
 * symmetrical. Property names that are not annotated keep their default Java
 * bean name.
 *
 * <p>Example:
 * <pre>
 * public class UserDto {
 *     &#64;JsonName("user_name")
 *     private String username;
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface JsonName {

    /** The JSON property name. */
    String value();
}
