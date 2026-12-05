package com.example.template.common.json.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Excludes a field, getter, or record component from JSON serialization and
 * deserialization.
 *
 * <p>Example:
 * <pre>
 * public class UserDto {
 *     &#64;JsonIgnore
 *     private String password;
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface JsonIgnore {
}
