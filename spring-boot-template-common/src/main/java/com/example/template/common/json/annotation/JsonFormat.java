package com.example.template.common.json.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Customizes how a field is rendered in and parsed from JSON.
 *
 * <p>The same {@link #pattern()} is used for serialization and deserialization.
 * It applies to:
 * <ul>
 *   <li>Date/time values — e.g. {@code yyyy-MM-dd HH:mm:ss}</li>
 *   <li>Number values — e.g. {@code #,##0.00} (uses {@link java.text.DecimalFormat})</li>
 * </ul>
 *
 * <p>Example:
 * <pre>
 * public class OrderDto {
 *     &#64;JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
 *     private LocalDateTime createdAt;
 *
 *     &#64;JsonFormat(pattern = "#,##0.00")
 *     private BigDecimal amount;
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface JsonFormat {

    /**
     * Date/time pattern (e.g. {@code yyyy-MM-dd HH:mm:ss}) or
     * {@link java.text.DecimalFormat} pattern (e.g. {@code #,##0.00}).
     */
    String pattern() default "";

    /**
     * Time zone id used for date/time values, e.g. {@code GMT+8} or
     * {@code Asia/Shanghai}. Empty means the JVM default.
     */
    String timezone() default "";

    /**
     * Locale tag used for date/time and number formatting, e.g. {@code zh-CN}.
     * Empty means the JVM default.
     */
    String locale() default "";
}
