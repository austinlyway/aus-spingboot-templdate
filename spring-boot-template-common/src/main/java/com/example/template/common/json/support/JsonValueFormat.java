package com.example.template.common.json.support;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;

/**
 * Formats and parses values for {@link com.example.template.common.json.annotation.JsonFormat}.
 *
 * <p>Jackson handles date/time formats natively, but number patterns need an
 * explicit serializer; fastjson2 needs the same logic for both. Keeping the
 * implementation here guarantees identical output across adapters.
 *
 * <p>Internal to the JSON component — not part of the public API.
 */
public final class JsonValueFormat {

    private JsonValueFormat() {
    }

    public static Object format(Object value, JsonFieldMeta meta) {
        return format(value, meta.getPattern(), meta.getTimezone(), meta.getLocale());
    }

    public static Object format(Object value, String pattern, String timezone, String locale) {
        if (value == null || pattern == null) {
            return value;
        }
        if (value instanceof TemporalAccessor temporal) {
            return formatTemporal(temporal, pattern, timezone, locale);
        }
        if (value instanceof Date date) {
            return formatDate(date, pattern, timezone, locale);
        }
        if (value instanceof Calendar calendar) {
            return formatDate(calendar.getTime(), pattern, timezone, locale);
        }
        if (value instanceof Number number) {
            return decimalFormat(pattern, locale).format(number);
        }
        return value;
    }

    public static Object parse(Object raw, Class<?> targetType, JsonFieldMeta meta) {
        return parse(raw, targetType, meta.getPattern(), meta.getTimezone(), meta.getLocale());
    }

    public static Object parse(Object raw, Class<?> targetType, String pattern, String timezone, String locale) {
        if (raw == null || pattern == null) {
            return raw;
        }
        if (targetType == null || targetType == Object.class) {
            return raw;
        }
        if (raw instanceof Number && isNumeric(targetType)) {
            return convertNumber((Number) raw, targetType);
        }
        if (!(raw instanceof String text)) {
            return raw;
        }
        if (targetType == String.class || targetType == CharSequence.class) {
            return text;
        }
        if (isDateTime(targetType)) {
            return parseDateTime(text, targetType, pattern, timezone, locale);
        }
        if (isNumeric(targetType)) {
            try {
                DecimalFormat format = decimalFormat(pattern, locale);
                format.setParseBigDecimal(true);
                Number number = format.parse(text);
                return convertNumber(number, targetType);
            } catch (ParseException e) {
                throw new IllegalArgumentException(
                        "Cannot parse '" + text + "' as " + targetType.getName()
                                + " with pattern " + pattern, e);
            }
        }
        return raw;
    }

    private static Object formatTemporal(TemporalAccessor value, String pattern,
                                         String timezone, String locale) {
        DateTimeFormatter formatter = formatter(pattern, locale);
        ZoneId zone = zone(timezone);

        if (value instanceof LocalDateTime dateTime) {
            return dateTime.format(formatter);
        }
        if (value instanceof LocalDate date) {
            return date.format(formatter);
        }
        if (value instanceof LocalTime time) {
            return time.format(formatter);
        }
        if (value instanceof OffsetDateTime dateTime) {
            return dateTime.atZoneSameInstant(zone).format(formatter);
        }
        if (value instanceof ZonedDateTime dateTime) {
            return dateTime.withZoneSameInstant(zone).format(formatter);
        }
        if (value instanceof Instant instant) {
            return formatter.withZone(zone).format(instant);
        }
        if (value instanceof OffsetTime time) {
            return time.format(formatter);
        }
        return formatter.format(value);
    }

    private static Object formatDate(Date value, String pattern, String timezone, String locale) {
        return formatter(pattern, locale).withZone(zone(timezone)).format(value.toInstant());
    }

    private static Object parseDateTime(String text, Class<?> targetType, String pattern,
                                        String timezone, String locale) {
        DateTimeFormatter formatter = formatter(pattern, locale);
        ZoneId zone = zone(timezone);
        try {
            if (targetType == LocalDateTime.class) {
                return LocalDateTime.parse(text, formatter);
            }
            if (targetType == LocalDate.class) {
                return LocalDate.parse(text, formatter);
            }
            if (targetType == LocalTime.class) {
                return LocalTime.parse(text, formatter);
            }
            if (targetType == OffsetDateTime.class) {
                return OffsetDateTime.parse(text, formatter);
            }
            if (targetType == ZonedDateTime.class) {
                return ZonedDateTime.parse(text, formatter);
            }
            if (targetType == OffsetTime.class) {
                return OffsetTime.parse(text, formatter);
            }
            if (targetType == Instant.class) {
                return formatter.withZone(zone).parse(text, Instant::from);
            }
            if (targetType == Date.class) {
                return Date.from(formatter.withZone(zone).parse(text, Instant::from));
            }
            if (targetType == Calendar.class) {
                return GregorianCalendar.from(formatter.withZone(zone).parse(text, ZonedDateTime::from));
            }
            if (targetType == java.sql.Date.class) {
                return new java.sql.Date(Date.from(
                        formatter.withZone(zone).parse(text, Instant::from)).getTime());
            }
            if (targetType == java.sql.Time.class) {
                return new java.sql.Time(Date.from(
                        formatter.withZone(zone).parse(text, Instant::from)).getTime());
            }
            if (targetType == java.sql.Timestamp.class) {
                return java.sql.Timestamp.from(formatter.withZone(zone).parse(text, Instant::from));
            }
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "Cannot parse '" + text + "' as " + targetType.getName()
                            + " with pattern " + pattern, e);
        }
        return text;
    }

    private static Object convertNumber(Number number, Class<?> targetType) {
        if (targetType == BigDecimal.class) {
            return number instanceof BigDecimal decimal
                    ? decimal
                    : new BigDecimal(number.toString());
        }
        if (targetType == BigInteger.class) {
            return number instanceof BigDecimal decimal
                    ? decimal.toBigInteger()
                    : new BigDecimal(number.toString()).toBigInteger();
        }
        if (targetType == Integer.class || targetType == int.class) {
            return number.intValue();
        }
        if (targetType == Long.class || targetType == long.class) {
            return number.longValue();
        }
        if (targetType == Double.class || targetType == double.class) {
            return number.doubleValue();
        }
        if (targetType == Float.class || targetType == float.class) {
            return number.floatValue();
        }
        if (targetType == Short.class || targetType == short.class) {
            return number.shortValue();
        }
        if (targetType == Byte.class || targetType == byte.class) {
            return number.byteValue();
        }
        return number;
    }

    private static DateTimeFormatter formatter(String pattern, String locale) {
        return DateTimeFormatter.ofPattern(pattern, locale(locale));
    }

    private static DecimalFormat decimalFormat(String pattern, String locale) {
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale(locale)));
    }

    private static Locale locale(String locale) {
        if (locale == null || locale.isEmpty()) {
            return Locale.getDefault();
        }
        return Locale.forLanguageTag(locale);
    }

    private static ZoneId zone(String timezone) {
        if (timezone == null || timezone.isEmpty()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(timezone);
        } catch (RuntimeException ignored) {
            return ZoneId.systemDefault();
        }
    }

    private static boolean isDateTime(Class<?> type) {
        return LocalDateTime.class.isAssignableFrom(type)
                || LocalDate.class.isAssignableFrom(type)
                || LocalTime.class.isAssignableFrom(type)
                || OffsetDateTime.class.isAssignableFrom(type)
                || ZonedDateTime.class.isAssignableFrom(type)
                || OffsetTime.class.isAssignableFrom(type)
                || Instant.class.isAssignableFrom(type)
                || Date.class.isAssignableFrom(type)
                || Calendar.class.isAssignableFrom(type);
    }

    private static boolean isNumeric(Class<?> type) {
        return type == BigDecimal.class
                || type == BigInteger.class
                || type == Integer.class || type == int.class
                || type == Long.class || type == long.class
                || type == Double.class || type == double.class
                || type == Float.class || type == float.class
                || type == Short.class || type == short.class
                || type == Byte.class || type == byte.class
                || type == Number.class;
    }
}
