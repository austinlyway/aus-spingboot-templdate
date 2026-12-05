package com.example.template.common.mybatis;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field as the row last-modifier identifier.
 *
 * <p>When set, the {@link BaseMapper} populates this field automatically on insert
 * and on every update, with the value supplied by the {@link AuditorProvider}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface UpdatedBy {
}