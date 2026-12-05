package com.example.template.common.json;

import com.alibaba.fastjson2.JSONB;
import com.alibaba.fastjson2.JSONFactory;
import com.alibaba.fastjson2.JSONReader;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.reader.FieldReader;
import com.alibaba.fastjson2.reader.ObjectReader;
import com.alibaba.fastjson2.reader.ObjectReaderAdapter;
import com.alibaba.fastjson2.reader.ObjectReaderProvider;
import com.alibaba.fastjson2.writer.ObjectWriter;
import com.alibaba.fastjson2.writer.ObjectWriterAdapter;
import com.alibaba.fastjson2.writer.ObjectWriterProvider;
import com.example.template.common.json.adapter.Fastjson2JsonAdapter;
import com.example.template.common.json.adapter.JacksonJsonAdapter;
import com.example.template.common.json.adapter.JsonAdapter;
import com.example.template.common.json.adapter.JsonException;
import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.annotation.JsonFormat;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.annotation.JsonUsing;
import com.example.template.common.json.support.JsonClassMeta;
import com.example.template.common.json.support.JsonFieldMeta;
import com.example.template.common.json.support.JsonMetadata;
import com.example.template.common.json.support.JsonValueFormat;
import com.example.template.common.json.support.fastjson2.Fastjson2AnnotationSupport;
import com.example.template.common.json.support.jackson.JacksonJsonAnnotationIntrospector;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.AnnotationIntrospector;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.introspect.Annotated;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.StringWriter;
import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Branch-heavy tests that complete the JSON module's coverage. The public
 * conversion walkthrough lives in {@link JsonConvertDemoTest}; this class targets
 * the formatting matrix, facade internals, adapter failure paths, and annotation
 * metadata edge cases.
 */
class JsonConvertCoverageTest {

    @AfterEach
    void resetAdapter() {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    // ------------------------------------------------------------
    // JsonValueFormat: formatting matrix
    // ------------------------------------------------------------

    @Test
    @DisplayName("JsonValueFormat formats every supported value type")
    void formatMatrix() {
        assertEquals("2026-12-05 14:30:00",
                JsonValueFormat.format(date("2026-12-05T14:30:00Z"),
                        "yyyy-MM-dd HH:mm:ss", "UTC", "en-US"));
        assertEquals("2026-12-05 14:30:00",
                JsonValueFormat.format(calendar("2026-12-05T14:30:00Z"),
                        "yyyy-MM-dd HH:mm:ss", "UTC", "en-US"));

        assertEquals("2026-12-05", JsonValueFormat.format(
                LocalDate.of(2026, 12, 5), "yyyy-MM-dd", null, null));
        assertEquals("14:30:00", JsonValueFormat.format(
                LocalTime.of(14, 30), "HH:mm:ss", null, null));
        assertEquals("2026-12-05 14:30:00", JsonValueFormat.format(
                OffsetDateTime.of(2026, 12, 5, 14, 30, 0, 0, ZoneOffset.ofHours(8)),
                "yyyy-MM-dd HH:mm:ss", "GMT+8", null));
        assertEquals("2026-12-05 14:30:00", JsonValueFormat.format(
                ZonedDateTime.of(2026, 12, 5, 14, 30, 0, 0, ZoneId.of("Asia/Shanghai")),
                "yyyy-MM-dd HH:mm:ss", "Asia/Shanghai", null));
        assertEquals("2026-12-05 14:30:00", JsonValueFormat.format(
                Instant.parse("2026-12-05T14:30:00Z"),
                "yyyy-MM-dd HH:mm:ss", "UTC", null));
        assertEquals("14:30:00+08:00", JsonValueFormat.format(
                OffsetTime.of(14, 30, 0, 0, ZoneOffset.ofHours(8)),
                "HH:mm:ssXXX", null, null));

        // TemporalAccessor that is not one of the concrete types above.
        assertEquals("2026", JsonValueFormat.format(Year.of(2026), "yyyy", null, null));

        // Non-temporal fallback and null/empty pattern short-circuits.
        assertEquals("plain", JsonValueFormat.format("plain", "yyyy", null, null));
        assertNull(JsonValueFormat.format(null, "yyyy", null, null));
        assertEquals("plain", JsonValueFormat.format("plain", null, null, null));

        // Number with default and explicit locales.
        assertEquals("1,234.50", JsonValueFormat.format(new BigDecimal("1234.5"),
                "#,##0.00", null, null));
        assertEquals("1.234,50", JsonValueFormat.format(new BigDecimal("1234.5"),
                "#,##0.00", null, "de-DE"));

        // Invalid time zone falls back to the JVM default instead of failing.
        assertNotNull(JsonValueFormat.format(Instant.parse("2026-12-05T14:30:00Z"),
                "yyyy-MM-dd", "Not/AZone", null));
    }

    // ------------------------------------------------------------
    // JsonValueFormat: parsing matrix
    // ------------------------------------------------------------

    @Test
    @DisplayName("JsonValueFormat parses every supported date/time type")
    void parseDateTimeMatrix() {
        assertEquals(LocalDateTime.of(2026, 12, 5, 14, 30),
                JsonValueFormat.parse("2026-12-05 14:30:00", LocalDateTime.class,
                        "yyyy-MM-dd HH:mm:ss", null, null));
        assertEquals(LocalDate.of(2026, 12, 5),
                JsonValueFormat.parse("2026-12-05", LocalDate.class,
                        "yyyy-MM-dd", null, null));
        assertEquals(LocalTime.of(14, 30),
                JsonValueFormat.parse("14:30:00", LocalTime.class,
                        "HH:mm:ss", null, null));
        assertEquals(OffsetDateTime.of(2026, 12, 5, 14, 30, 0, 0, ZoneOffset.ofHours(8)),
                JsonValueFormat.parse("2026-12-05 14:30:00+08:00", OffsetDateTime.class,
                        "yyyy-MM-dd HH:mm:ssXXX", null, null));
        assertEquals(OffsetTime.of(14, 30, 0, 0, ZoneOffset.ofHours(8)),
                JsonValueFormat.parse("14:30:00+08:00", OffsetTime.class,
                        "HH:mm:ssXXX", null, null));
        assertEquals(ZonedDateTime.of(2026, 12, 5, 14, 30, 0, 0, ZoneOffset.ofHours(8)),
                JsonValueFormat.parse("2026-12-05T14:30:00+08:00", ZonedDateTime.class,
                        "yyyy-MM-dd'T'HH:mm:ssXXX", "Asia/Shanghai", null));
        assertEquals(Instant.parse("2026-12-05T14:30:00Z"),
                JsonValueFormat.parse("2026-12-05 14:30:00", Instant.class,
                        "yyyy-MM-dd HH:mm:ss", "UTC", null));
        assertEquals(Date.from(Instant.parse("2026-12-05T14:30:00Z")),
                JsonValueFormat.parse("2026-12-05 14:30:00", Date.class,
                        "yyyy-MM-dd HH:mm:ss", "UTC", null));
        assertEquals(date("2026-12-05T14:30:00Z"),
                ((Calendar) JsonValueFormat.parse("2026-12-05 14:30:00", Calendar.class,
                        "yyyy-MM-dd HH:mm:ss", "UTC", null)).getTime());
        assertEquals(Date.from(Instant.parse("2026-12-05T14:30:00Z")).getTime(),
                ((java.sql.Date) JsonValueFormat.parse("2026-12-05 14:30:00",
                        java.sql.Date.class, "yyyy-MM-dd HH:mm:ss", "UTC", null)).getTime());
        assertEquals(Date.from(Instant.parse("2026-12-05T14:30:00Z")).getTime(),
                ((java.sql.Time) JsonValueFormat.parse("2026-12-05 14:30:00",
                        java.sql.Time.class, "yyyy-MM-dd HH:mm:ss", "UTC", null)).getTime());
        assertEquals(Timestamp.from(Instant.parse("2026-12-05T14:30:00Z")),
                JsonValueFormat.parse("2026-12-05 14:30:00", Timestamp.class,
                        "yyyy-MM-dd HH:mm:ss", "UTC", null));

        // Unsupported subclasses of Date/Calendar fall through unchanged.
        assertEquals("anything", JsonValueFormat.parse("anything", CustomDate.class,
                "yyyy-MM-dd", null, null));
        assertEquals("anything", JsonValueFormat.parse("anything", CustomCalendar.class,
                "yyyy-MM-dd", null, null));

        assertThrows(IllegalArgumentException.class,
                () -> JsonValueFormat.parse("not-a-date", LocalDate.class,
                        "yyyy-MM-dd", null, null));
    }

    @Test
    @DisplayName("JsonValueFormat parses every supported number type")
    void parseNumberMatrix() {
        assertDecimalEquals(new BigDecimal("1234.50"),
                JsonValueFormat.parse("1,234.50", BigDecimal.class,
                        "#,##0.00", null, null));
        assertEquals(new BigInteger("1234"),
                JsonValueFormat.parse("1,234", BigInteger.class, "#,##0", null, null));
        assertEquals(1234, JsonValueFormat.parse("1,234", Integer.class, "#,##0", null, null));
        assertEquals(1234L, JsonValueFormat.parse("1,234", Long.class, "#,##0", null, null));
        assertEquals(1234.5d, JsonValueFormat.parse("1,234.5", Double.class,
                "#,##0.0", null, null));
        assertEquals(1234.5f, JsonValueFormat.parse("1,234.5", Float.class,
                "#,##0.0", null, null));
        assertEquals((short) 1234, JsonValueFormat.parse("1,234", Short.class,
                "#,##0", null, null));
        assertEquals((byte) 12, JsonValueFormat.parse("12", Byte.class,
                "0", null, null));
        assertInstanceOf(Number.class, JsonValueFormat.parse("1,234.5", Number.class,
                "#,##0.0", null, null));

        // Number-to-number conversion, including BigDecimal/BigInteger inputs.
        assertDecimalEquals(new BigDecimal("1.5"),
                JsonValueFormat.parse(new BigDecimal("1.5"), BigDecimal.class,
                        "#,##0.0", null, null));
        assertEquals(new BigInteger("1"),
                JsonValueFormat.parse(new BigDecimal("1.5"), BigInteger.class,
                        "#,##0.0", null, null));
        assertEquals(new BigInteger("12"),
                JsonValueFormat.parse(12.5d, BigInteger.class, "#,##0.0", null, null));
        assertDecimalEquals(new BigDecimal("12.5"),
                JsonValueFormat.parse(12.5d, BigDecimal.class, "#,##0.0", null, null));
        assertEquals(12, JsonValueFormat.parse(12.5d, Integer.class, "#,##0.0", null, null));
        assertEquals(12L, JsonValueFormat.parse(12.5d, Long.class, "#,##0.0", null, null));
        assertEquals(12.5d, JsonValueFormat.parse(12.5d, Double.class, "0.0", null, null));
        assertEquals(12.5f, JsonValueFormat.parse(12.5d, Float.class, "0.0", null, null));
        assertEquals((short) 12, JsonValueFormat.parse(12.5d, Short.class, "0", null, null));
        assertEquals((byte) 12, JsonValueFormat.parse(12.5d, Byte.class, "0", null, null));
        assertInstanceOf(Number.class, JsonValueFormat.parse(12.5d, Number.class,
                "0.0", null, null));

        // Non-string / non-numeric short-circuits.
        assertEquals(Boolean.TRUE, JsonValueFormat.parse(Boolean.TRUE, Integer.class,
                "0", null, null));
        assertEquals("1,234.50", JsonValueFormat.parse("1,234.50", String.class,
                "#,##0.00", null, null));
        assertEquals(Boolean.TRUE, JsonValueFormat.parse(Boolean.TRUE, Boolean.class,
                "x", null, null));
        assertNull(JsonValueFormat.parse(null, Integer.class, "0", null, null));
        assertEquals("x", JsonValueFormat.parse("x", Object.class, "0", null, null));
        assertEquals("x", JsonValueFormat.parse("x", null, "0", null, null));

        assertThrows(IllegalArgumentException.class,
                () -> JsonValueFormat.parse("not-a-number", Integer.class,
                        "0", null, null));
    }

    // ------------------------------------------------------------
    // Facade internals and adapters
    // ------------------------------------------------------------

    @Test
    @DisplayName("JsonHelper internals and adapters are fully exercised")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void facadeInternals() throws Exception {
        // Private constructor.
        Constructor<JsonHelper> constructor = JsonHelper.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        assertNotNull(constructor.newInstance());

        // ParameterizedTypeImpl helper and its equality/hash/toString contract.
        Method listOfClass = JsonHelper.class.getDeclaredMethod("listOf", Class.class);
        listOfClass.setAccessible(true);
        Type listType = (Type) listOfClass.invoke(null, TestUserDto.class);
        Type referenceType = new TypeReference<List<TestUserDto>>() {}.getType();
        assertEquals(referenceType, listType);
        assertEquals(referenceType.getTypeName(), listType.getTypeName());
        assertEquals(listType, listType);
        assertFalse(listType.equals("not-a-type"));
        assertEquals(listType.hashCode(), listType.hashCode());
        assertEquals(List.class, ((ParameterizedType) listType).getRawType());
        assertEquals(TestUserDto.class,
                ((ParameterizedType) listType).getActualTypeArguments()[0]);
        assertNull(((ParameterizedType) listType).getOwnerType());

        Class<?> impl = Class.forName(JsonHelper.class.getName() + "$ParameterizedTypeImpl");
        Constructor<?> implConstructor =
                impl.getDeclaredConstructor(Type.class, Type[].class);
        implConstructor.setAccessible(true);
        Type nested = new TypeReference<List<TestUserDto>>() {}.getType();
        ParameterizedType odd =
                (ParameterizedType) implConstructor.newInstance(nested,
                        new Type[] {TestUserDto.class, nested});
        assertTrue(odd.toString().contains("<"));
        assertTrue(odd.toString().contains(","));

        // Defensive lazy re-initialisation branch.
        Field adapterField = JsonHelper.class.getDeclaredField("adapter");
        adapterField.setAccessible(true);
        Object previous = adapterField.get(null);
        try {
            adapterField.set(null, null);
            assertEquals("jackson", JsonHelper.activeImplementation());
        } finally {
            adapterField.set(null, previous);
        }

        // JsonException constructors.
        assertEquals("boom", new JsonException("boom").getMessage());
        assertEquals("boom", new JsonException("boom", new RuntimeException()).getMessage());

        // JsonAdapter default toPrettyJson implementation.
        JsonAdapter minimal = new JsonAdapter() {
            @Override
            public String toJson(Object obj) {
                return "json";
            }

            @Override
            public <T> T fromJson(String json, Class<T> clazz) {
                return null;
            }

            @Override
            public <T> T fromJson(String json, TypeReference<T> typeReference) {
                return null;
            }

            @Override
            public <T> T fromJson(String json, Type type) {
                return null;
            }

            @Override
            public String name() {
                return "minimal";
            }
        };
        assertEquals("json", minimal.toPrettyJson(new Object()));
    }

    @Test
    @DisplayName("Adapter failure paths are wrapped as JsonException")
    void adapterFailurePaths() {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        assertThrows(JsonException.class, () -> JsonHelper.toJson(new ExplodingBean()));
        assertThrows(JsonException.class,
                () -> JsonHelper.toPrettyJson(new ExplodingBean()));
        assertThrows(JsonException.class,
                () -> JsonHelper.fromJson("{invalid", new TypeReference<Map<String, TestUserDto>>() {}.getType()));
        assertNotNull(new JacksonJsonAdapter().objectMapper());

        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        assertThrows(JsonException.class, () -> JsonHelper.toJson(new ExplodingBean()));
        assertThrows(JsonException.class,
                () -> JsonHelper.toPrettyJson(new ExplodingBean()));
        assertThrows(JsonException.class,
                () -> JsonHelper.fromJson("{invalid", new TypeReference<Map<String, TestUserDto>>() {}.getType()));
    }

    // ------------------------------------------------------------
    // TypeReference edge cases
    // ------------------------------------------------------------

    @Test
    @DisplayName("TypeReference rejects raw subclasses and handles simple types")
    @SuppressWarnings("rawtypes")
    void typeReferenceEdges() {
        assertThrows(IllegalArgumentException.class, RawTypeReference::new);
        assertEquals(TestUserDto.class, new TypeReference<TestUserDto>() {}.getRawType());
    }

    // ------------------------------------------------------------
    // Metadata and class/field metadata
    // ------------------------------------------------------------

    @Test
    @DisplayName("Metadata resolution covers static/void/boolean/capitalized members")
    void metadataEdges() throws Exception {
        JsonClassMeta meta = JsonMetadata.get(MetadataBean.class);
        assertNotNull(meta.getType());
        assertTrue(meta.hasConverters());
        assertNotNull(meta.byJsonName("external"));
        assertNotNull(meta.findByMember(null, null, "external"));
        assertNull(meta.findByMember(null, null, "missing"));

        JsonFieldMeta value = meta.byJavaName("value");
        assertNotNull(value.getField());
        assertNotNull(meta.byJavaName("active").getGetter());
        assertTrue(value.toString().contains("value"));

        assertEquals("URL", JsonMetadata.propertyName(MetadataBean.class.getMethod("getURL")));
        assertEquals("active", JsonMetadata.propertyName(MetadataBean.class.getMethod("isActive")));
        assertEquals("plain", JsonMetadata.propertyName(MetadataBean.class.getMethod("setPlain", String.class)));
        assertEquals("get", JsonMetadata.propertyName(MetadataBean.class.getMethod("get")));

        Method decapitalize = JsonMetadata.class.getDeclaredMethod("decapitalize", String.class);
        decapitalize.setAccessible(true);
        assertEquals("", decapitalize.invoke(null, ""));
        assertEquals("URL", decapitalize.invoke(null, "URL"));

        JsonMetadata.clearCache();
        assertNotNull(JsonMetadata.get(MetadataBean.class));

        assertNull(JsonMetadata.createSerializer(JsonFieldSerializer.None.class));
        assertNull(JsonMetadata.createDeserializer(JsonFieldDeserializer.None.class));
        assertThrows(IllegalStateException.class,
                () -> JsonMetadata.createSerializer(NoDefaultSerializer.class));
        assertThrows(IllegalStateException.class,
                () -> JsonMetadata.createDeserializer(NoDefaultDeserializer.class));
    }

    // ------------------------------------------------------------
    // Jackson introspector fallbacks
    // ------------------------------------------------------------

    @Test
    @DisplayName("Jackson introspector handles formats, fallbacks and private adapters")
    @SuppressWarnings("unchecked")
    void jacksonIntrospectorEdges() throws Exception {
        JacksonJsonAnnotationIntrospector introspector = new JacksonJsonAnnotationIntrospector();
        ObjectMapper mapper = new ObjectMapper();

        // timezone/locale branches + empty @JsonFormat (configured == false)
        Annotated when = mock(Annotated.class);
        when(when.getAnnotation(JsonFormat.class))
                .thenReturn(annotation(FormatBean.class, "when", JsonFormat.class));
        when(when.getType()).thenReturn(mapper.constructType(LocalDateTime.class));
        assertNotNull(introspector.findFormat(when));

        Annotated plain = mock(Annotated.class);
        when(plain.getAnnotation(JsonFormat.class))
                .thenReturn(annotation(FormatBean.class, "plain", JsonFormat.class));
        when(plain.getType()).thenReturn(mapper.constructType(String.class));
        assertNull(introspector.findFormat(plain));

        // Direct-accessor fallbacks (mock is neither AnnotatedField nor AnnotatedMethod).
        JsonUsing using = annotation(AnnotationHolder.class, "using", JsonUsing.class);
        JsonFormat numericFormat = annotation(AnnotationHolder.class, "numeric", JsonFormat.class);
        JsonName name = annotation(AnnotationHolder.class, "named", JsonName.class);

        Annotated usingAnnotated = mock(Annotated.class);
        when(usingAnnotated.getAnnotation(JsonUsing.class)).thenReturn(using);
        when(usingAnnotated.getAnnotation(JsonFormat.class)).thenReturn(null);
        assertNotNull(introspector.findSerializer(usingAnnotated));
        assertNotNull(introspector.findDeserializer(usingAnnotated));

        JavaType bigDecimal = mapper.getTypeFactory().constructType(BigDecimal.class);
        Annotated numericAnnotated = mock(Annotated.class);
        when(numericAnnotated.getAnnotation(JsonUsing.class)).thenReturn(null);
        when(numericAnnotated.getAnnotation(JsonFormat.class)).thenReturn(numericFormat);
        when(numericAnnotated.getType()).thenReturn(bigDecimal);
        assertNotNull(introspector.findSerializer(numericAnnotated));
        assertNotNull(introspector.findDeserializer(numericAnnotated));

        Annotated namedAnnotated = mock(Annotated.class);
        when(namedAnnotated.getAnnotation(JsonName.class)).thenReturn(name);
        PropertyName propertyName = introspector.findNameForSerialization(namedAnnotated);
        assertNotNull(propertyName);
        assertEquals("renamed", propertyName.getSimpleName());

        Annotated unnamed = mock(Annotated.class);
        when(unnamed.getAnnotation(JsonName.class)).thenReturn(null);
        assertNull(introspector.findNameForSerialization(unnamed));
        assertNull(introspector.findNameForDeserialization(unnamed));

        // rawClass() private branches.
        Method rawClass = JacksonJsonAnnotationIntrospector.class
                .getDeclaredMethod("rawClass", Type.class);
        rawClass.setAccessible(true);
        assertEquals(String.class, rawClass.invoke(null, String.class));
        assertEquals(List.class, rawClass.invoke(null,
                new TypeReference<List<String>>() {}.getType()));
        Type customType = new Type() {
            @Override
            public String getTypeName() {
                return "custom";
            }
        };
        assertEquals(Object.class, rawClass.invoke(null, customType));

        // Private serializer/deserializer adapters: null branches and failures.
        Class<?> serializerType = Class.forName(JacksonJsonAnnotationIntrospector.class.getName()
                + "$SerializerAdapter");
        Constructor<?> serializerConstructor =
                serializerType.getDeclaredConstructor(JsonFieldSerializer.class);
        serializerConstructor.setAccessible(true);
        JsonSerializer<Object> nullSerializer = (JsonSerializer<Object>) serializerConstructor
                .newInstance(new NullSerializer());
        assertEquals("null", write(nullSerializer, "value"));
        JsonSerializer<Object> throwingSerializer = (JsonSerializer<Object>) serializerConstructor
                .newInstance(new ThrowingSerializer());
        assertThrows(Exception.class, () -> write(throwingSerializer, "value"));

        Class<?> deserializerType = Class.forName(JacksonJsonAnnotationIntrospector.class.getName()
                + "$DeserializerAdapter");
        Constructor<?> deserializerConstructor =
                deserializerType.getDeclaredConstructor(JsonFieldDeserializer.class);
        deserializerConstructor.setAccessible(true);
        JsonDeserializer<Object> passThrough = (JsonDeserializer<Object>) deserializerConstructor
                .newInstance(new LowerCaseDeserializer());
        assertNull(read(passThrough, "null"));
        JsonDeserializer<Object> throwingDeserializer = (JsonDeserializer<Object>) deserializerConstructor
                .newInstance(new ThrowingDeserializer());
        assertThrows(Exception.class, () -> read(throwingDeserializer, "\"value\""));

        Class<?> numericSerializerType = Class.forName(JacksonJsonAnnotationIntrospector.class.getName()
                + "$NumericSerializer");
        Constructor<?> numericSerializerConstructor = numericSerializerType
                .getDeclaredConstructor(String.class, String.class, String.class);
        numericSerializerConstructor.setAccessible(true);
        JsonSerializer<Object> numericNull = (JsonSerializer<Object>) numericSerializerConstructor
                .newInstance("#,##0.00", null, null);
        assertEquals("null", write(numericNull, null));

        Class<?> numericDeserializerType = Class.forName(JacksonJsonAnnotationIntrospector.class.getName()
                + "$NumericDeserializer");
        Constructor<?> numericDeserializerConstructor = numericDeserializerType
                .getDeclaredConstructor(Class.class, String.class, String.class, String.class);
        numericDeserializerConstructor.setAccessible(true);
        JsonDeserializer<Object> numericDeserializer = (JsonDeserializer<Object>) numericDeserializerConstructor
                .newInstance(Integer.class, "#,##0", null, null);
        assertNull(read(numericDeserializer, "null"));
        assertThrows(Exception.class, () -> read(numericDeserializer, "\"not-a-number\""));
    }

    // ------------------------------------------------------------
    // fastjson2 discovery and wrapper paths
    // ------------------------------------------------------------

    @Test
    @DisplayName("fastjson2 discovery walks arrays, maps, optionals and generics")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void fastjson2DiscoveryEdges() {
        Fastjson2AnnotationSupport.prepareForSerialization(new JsonConvertDemoTest.User[] {
                JsonConvertDemoTest.User.builder().name("alice").build()});
        Fastjson2AnnotationSupport.prepareForSerialization(
                List.of(JsonConvertDemoTest.User.builder().name("alice").build()));
        Fastjson2AnnotationSupport.prepareForSerialization(
                Map.of("u", JsonConvertDemoTest.User.builder().name("alice").build()));
        Fastjson2AnnotationSupport.prepareForSerialization(Optional.of(
                JsonConvertDemoTest.User.builder().name("alice").build()));
        Fastjson2AnnotationSupport.prepareForSerialization(Optional.empty());
        Fastjson2AnnotationSupport.prepareForSerialization(new AtomicReference<>(
                JsonConvertDemoTest.User.builder().name("alice").build()));
        Fastjson2AnnotationSupport.prepareForSerialization(null);
        Fastjson2AnnotationSupport.prepareForSerialization("simple");
        Fastjson2AnnotationSupport.prepareForSerialization(new Date());
        SelfReferencing self = new SelfReferencing();
        self.setNext(self);
        Fastjson2AnnotationSupport.prepareForSerialization(self);

        Fastjson2AnnotationSupport.prepareForDeserialization(null);
        Fastjson2AnnotationSupport.prepareForDeserialization(int.class);
        Fastjson2AnnotationSupport.prepareForDeserialization(String.class);
        Fastjson2AnnotationSupport.prepareForDeserialization(
                JsonConvertDemoTest.User[].class);
        Fastjson2AnnotationSupport.prepareForDeserialization(
                new TypeReference<List<JsonConvertDemoTest.User>>() {}.getType());
        Fastjson2AnnotationSupport.prepareForDeserialization(
                new TypeReference<Box<JsonConvertDemoTest.User>>() {}.getType());
        Fastjson2AnnotationSupport.prepareForDeserialization(GenericBean.class);
        Fastjson2AnnotationSupport.prepareForDeserialization(GenericArrayBean.class);
    }

    @Test
    @DisplayName("fastjson2 wrapper handles nulls, JSONB, converters and failures")
    void fastjson2WrapperEdges() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        Fastjson2AnnotationSupport.prepareForSerialization(
                JsonConvertDemoTest.User.builder().name("alice").build());

        ObjectWriter<Object> writer = (ObjectWriter<Object>) JSONFactory
                .getDefaultObjectWriterProvider()
                .getObjectWriter(JsonConvertDemoTest.User.class);
        JSONWriter jsonWriter = JSONWriter.of();
        writer.write(jsonWriter, null, null, null, 0);
        assertEquals("null", jsonWriter.toString());
        writer.writeJSONB(JSONWriter.of(), null, null, null, 0);

        ObjectReader<Object> reader = (ObjectReader<Object>) JSONFactory
                .getDefaultObjectReaderProvider()
                .getObjectReader(JsonConvertDemoTest.User.class);
        assertNull(reader.readObject(JSONReader.of("null"), null, null, 0));

        byte[] bytes = JSONB.toBytes(JsonConvertDemoTest.User.builder().name("alice").build());
        assertNotNull(JSONB.parseObject(bytes, JsonConvertDemoTest.User.class));

        assertThrows(JsonException.class, () -> JsonHelper.toJson(new ThrowingSerializerBean()));
        assertThrows(JsonException.class, () -> JsonHelper.toJson(new ThrowingGetterBean()));
        assertThrows(JsonException.class, () -> JsonHelper.fromJson(
                "{\"value\":\"x\"}", ThrowingDeserializerBean.class));

        // Input using the Java property name when the field has @JsonName.
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        JsonConvertDemoTest.User user = JsonHelper.fromJson(
                "{\"name\":\"alice\"}", JsonConvertDemoTest.User.class);
        assertEquals("alice", user.getName());

        // Java-name fallback inside findValue when only the Java name is present.
        MixedStyle mixed = JsonHelper.fromJson(
                "{\"username\":\"alice\"}", MixedStyle.class);
        assertEquals("alice", mixed.getUsername());
    }

    // ------------------------------------------------------------
    // Extra edge coverage
    // ------------------------------------------------------------

    @Test
    @DisplayName("facade equals/owner handling and generic metadata fallbacks")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void equalsAndFallbacks() throws Exception {
        Constructor<JsonHelper> constructor = JsonHelper.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        Method listOfClass = JsonHelper.class.getDeclaredMethod("listOf", Class.class);
        listOfClass.setAccessible(true);
        Type listType = (Type) listOfClass.invoke(null, TestUserDto.class);

        Type ownerType = new ParameterizedType() {
            @Override
            public Type[] getActualTypeArguments() {
                return new Type[] {TestUserDto.class};
            }

            @Override
            public Type getRawType() {
                return List.class;
            }

            @Override
            public Type getOwnerType() {
                return String.class;
            }
        };
        assertFalse(listType.equals(ownerType));

        JsonClassMeta meta = JsonMetadata.get(MetadataBean.class);
        assertNull(meta.findByMember(null, null, null));
        assertNotNull(JsonMetadata.get(SerialVersionFieldBean.class));

        assertEquals("42", JsonValueFormat.parse("42", Boolean.class, "0", null, null));
    }

    @Test
    @DisplayName("Jackson numeric serializer wraps formatting failures")
    void jacksonNumericFailure() {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        assertThrows(JsonException.class, () -> JsonHelper.toJson(new BadNumericBean()));
    }

    @Test
    @DisplayName("fastjson2 walks static fields and tolerates inaccessible superclasses")
    void fastjson2WalkEdges() {
        Fastjson2AnnotationSupport.prepareForSerialization(new StaticFieldBean());
        Fastjson2AnnotationSupport.prepareForSerialization(new CustomFuture());
    }

    @Test
    @DisplayName("fastjson2 registration removes non-adapter delegates and propagates failures")
    void fastjson2RegistrationFailureEdges() {
        ObjectWriterProvider writers = mock(ObjectWriterProvider.class);
        ObjectReaderProvider readers = mock(ObjectReaderProvider.class);
        try (MockedStatic<JSONFactory> factory = mockStatic(JSONFactory.class)) {
            factory.when(JSONFactory::getDefaultObjectWriterProvider).thenReturn(writers);
            factory.when(JSONFactory::getDefaultObjectReaderProvider).thenReturn(readers);

            when(writers.getObjectWriter(any(Class.class))).thenReturn(mock(ObjectWriter.class));
            when(readers.getObjectReader(any(Class.class))).thenReturn(mock(ObjectReader.class));
            Fastjson2AnnotationSupport.prepareForSerialization(new NonAdapterBean());

            when(writers.getObjectWriter(any(Class.class)))
                    .thenThrow(new IllegalStateException("writer"));
            assertThrows(IllegalStateException.class,
                    () -> Fastjson2AnnotationSupport.prepareForSerialization(new WriterThrowBean()));

            when(writers.getObjectWriter(any(Class.class))).thenReturn(mock(ObjectWriter.class));
            when(readers.getObjectReader(any(Class.class)))
                    .thenThrow(new IllegalStateException("reader"));
            assertThrows(IllegalStateException.class,
                    () -> Fastjson2AnnotationSupport.prepareForDeserialization(ReaderThrowBean.class));
        }
    }

    @Test
    @DisplayName("fastjson2 wrapper delegates for empty writer/reader metadata")
    @SuppressWarnings("unchecked")
    void fastjson2EmptyDelegates() throws Exception {
        JsonClassMeta meta = JsonMetadata.get(ExtraGetterBean.class);

        ObjectWriterAdapter writerDelegate = mock(ObjectWriterAdapter.class);
        when(writerDelegate.getFieldWriters()).thenReturn(List.of());
        Class<?> writerType = Class.forName(Fastjson2AnnotationSupport.class.getName()
                + "$AnnotatedObjectWriter");
        Constructor<?> writerConstructor =
                writerType.getDeclaredConstructor(ObjectWriterAdapter.class, JsonClassMeta.class);
        writerConstructor.setAccessible(true);
        ObjectWriter<Object> writer =
                (ObjectWriter<Object>) writerConstructor.newInstance(writerDelegate, meta);
        writer.write(JSONWriter.of(), new Object(), null, null, 0);
        verify(writerDelegate).write(any(), any(), any(), any(), anyLong());
        Method writeValue = writerType.getDeclaredMethod(
                "writeValue", JsonFieldMeta.class, Object.class);
        writeValue.setAccessible(true);
        assertEquals("x", writeValue.invoke(writer, null, "x"));

        ObjectReaderAdapter readerDelegate = mock(ObjectReaderAdapter.class);
        when(readerDelegate.getFieldReaders()).thenReturn(new FieldReader[0]);
        when(readerDelegate.readObject(any(), any(), any(), anyLong())).thenReturn("empty");
        Class<?> readerType = Class.forName(Fastjson2AnnotationSupport.class.getName()
                + "$AnnotatedObjectReader");
        Constructor<?> readerConstructor =
                readerType.getDeclaredConstructor(ObjectReaderAdapter.class, JsonClassMeta.class);
        readerConstructor.setAccessible(true);
        ObjectReader<Object> reader =
                (ObjectReader<Object>) readerConstructor.newInstance(readerDelegate, meta);
        assertEquals("empty", reader.readObject(JSONReader.of("{}"), null, null, 0));
        Method readValue = readerType.getDeclaredMethod(
                "readValue", JsonFieldMeta.class, Object.class, Class.class);
        readValue.setAccessible(true);
        assertEquals("x", readValue.invoke(reader, null, "x", String.class));
    }

    @Test
    @DisplayName("fastjson2 wrapper covers getter failures and null metadata values")
    void fastjson2WrapperMetadataEdges() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        assertThrows(JsonException.class, () -> JsonHelper.toJson(new GetterOnlyThrowBean()));

        String json = JsonHelper.toJson(new ExtraGetterBean());
        assertTrue(json.contains("\"extra\":\"x\""), json);

        SetterOnlyBean bean = JsonHelper.fromJson(
                "{\"value\":\"v\",\"extra\":\"e\"}", SetterOnlyBean.class);
        assertEquals("v", bean.getValue());
        assertEquals("e", bean.getExtra());

        DualNameBean dual = JsonHelper.fromJson("{\"theirs\":\"x\"}", DualNameBean.class);
        assertEquals("x", dual.getValue());
    }

    // ------------------------------------------------------------
    // Helpers and fixtures
    // ------------------------------------------------------------

    private static <A extends Annotation> A annotation(
            Class<?> type, String fieldName, Class<A> annotationType) {
        try {
            return type.getDeclaredField(fieldName).getAnnotation(annotationType);
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String write(JsonSerializer<Object> serializer, Object value) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        StringWriter out = new StringWriter();
        com.fasterxml.jackson.core.JsonGenerator generator = mapper.getFactory().createGenerator(out);
        SerializerProvider provider = mapper.getSerializerProvider();
        serializer.serialize(value, generator, provider);
        generator.close();
        return out.toString();
    }

    private static Object read(JsonDeserializer<Object> deserializer, String json) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonParser parser = mapper.getFactory().createParser(json);
        parser.nextToken();
        return deserializer.deserialize(parser, mapper.getDeserializationContext());
    }

    private static Date date(String instant) {
        return Date.from(Instant.parse(instant));
    }

    private static Calendar calendar(String instant) {
        GregorianCalendar calendar = new GregorianCalendar();
        calendar.setTime(date(instant));
        return calendar;
    }

    private static void assertDecimalEquals(BigDecimal expected, Object actual) {
        assertInstanceOf(BigDecimal.class, actual);
        assertEquals(0, expected.compareTo((BigDecimal) actual));
    }

    @Data
    @NoArgsConstructor
    public static class ExplodingBean {
        public String getValue() {
            throw new IllegalStateException("boom");
        }
    }

    @Data
    @NoArgsConstructor
    public static class ThrowingSerializerBean {
        @JsonName("renamed")
        @JsonUsing(serializer = ThrowingSerializer.class)
        private String value = "x";
    }

    @Data
    @NoArgsConstructor
    public static class ThrowingGetterBean {
        @JsonName("renamed")
        private String value = "x";

        public String getBoom() {
            throw new IllegalStateException("boom");
        }
    }

    @Data
    @NoArgsConstructor
    public static class ThrowingDeserializerBean {
        @JsonUsing(deserializer = ThrowingDeserializer.class)
        private String value;
    }

    @Data
    @NoArgsConstructor
    public static class FormatBean {
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai", locale = "zh-CN")
        private LocalDateTime when;

        @JsonFormat
        private String plain;
    }

    @Data
    @NoArgsConstructor
    public static class AnnotationHolder {
        @JsonUsing(serializer = NullSerializer.class, deserializer = LowerCaseDeserializer.class)
        private String using;

        @JsonFormat(pattern = "#,##0.00")
        private BigDecimal numeric;

        @JsonName("renamed")
        private String named;
    }

    @Data
    @NoArgsConstructor
    public static class MixedStyle {
        @JsonName("user_name")
        private String username;

        @com.fasterxml.jackson.annotation.JsonProperty("legacy_nick")
        private String legacyNick;
    }

    @Data
    public static class MetadataBean {
        private static final long serialVersionUID = 1L;
        private static int counter;

        @JsonName("external")
        private String value;

        @JsonUsing(serializer = NullSerializer.class, deserializer = LowerCaseDeserializer.class)
        private String converted;

        private boolean active;

        public boolean isActive() {
            return active;
        }

        public void getIgnored() {
            // getter-shaped but void: must be skipped
        }

        public Void getNothing() {
            return null;
        }

        public String getURL() {
            return null;
        }

        public String get() {
            return null;
        }

        public Boolean isEnabled() {
            return Boolean.TRUE;
        }

        public String isText() {
            return "text";
        }

        public boolean is() {
            return true;
        }

        public void setPlain(String plain) {
        }
    }

    @Data
    @NoArgsConstructor
    public static class SerialVersionFieldBean {
        private long serialVersionUID;
        private String value;
    }

    @Data
    @NoArgsConstructor
    public static class BadNumericBean {
        @JsonFormat(pattern = "#,##0.00.00")
        private BigDecimal amount = BigDecimal.ONE;
    }

    @Data
    @NoArgsConstructor
    public static class StaticFieldBean {
        private static final String CONSTANT = "constant";

        @JsonName("renamed")
        private String value;
    }

    public static class CustomFuture extends CompletableFuture<String> {
    }

    @Data
    @NoArgsConstructor
    public static class NonAdapterBean {
        @JsonName("renamed")
        private String value;
    }

    @Data
    @NoArgsConstructor
    public static class WriterThrowBean {
        @JsonName("renamed")
        private String value;
    }

    @Data
    @NoArgsConstructor
    public static class ReaderThrowBean {
        @JsonName("renamed")
        private String value;
    }

    @Data
    @NoArgsConstructor
    public static class ExtraGetterBean {
        @JsonName("renamed")
        private String value = "v";

        public String getExtra() {
            return "x";
        }
    }

    @Data
    @NoArgsConstructor
    public static class GetterOnlyThrowBean {
        @JsonName("renamed")
        private String value = "v";

        public String getBoom() {
            throw new IllegalStateException("boom");
        }
    }

    @Data
    @NoArgsConstructor
    public static class SetterOnlyBean {
        @JsonName("renamed")
        private String value;
        private String extra;

        public void setExtra(String extra) {
            this.extra = extra;
        }
    }

    @Data
    @NoArgsConstructor
    public static class DualNameBean {
        @JsonName("ours")
        @com.fasterxml.jackson.annotation.JsonProperty("theirs")
        private String value;
    }

    @Data
    public static class SelfReferencing {
        private SelfReferencing next;
    }

    @Data
    public static class Box<T> {
        private T value;
    }

    @Data
    public static class GenericBean<T> {
        private T value;
        private List<? extends T> upper;
        private List<? super T> lower;
    }

    @Data
    public static class GenericArrayBean<T> {
        private T[] values;
    }

    @SuppressWarnings("rawtypes")
    public static class RawTypeReference extends TypeReference {
    }

    public static class CustomDate extends Date {
    }

    public static class CustomCalendar extends GregorianCalendar {
    }

    public static class NullSerializer implements JsonFieldSerializer<String> {
        @Override
        public Object serialize(String value) {
            return null;
        }
    }

    public static class ThrowingSerializer implements JsonFieldSerializer<String> {
        @Override
        public Object serialize(String value) {
            throw new IllegalStateException("serializer failed");
        }
    }

    public static class LowerCaseDeserializer implements JsonFieldDeserializer<String> {
        @Override
        public String deserialize(Object value) {
            return value == null ? null : value.toString().toLowerCase(Locale.ROOT);
        }
    }

    public static class ThrowingDeserializer implements JsonFieldDeserializer<String> {
        @Override
        public String deserialize(Object value) {
            throw new IllegalStateException("deserializer failed");
        }
    }

    public static class NoDefaultSerializer implements JsonFieldSerializer<String> {
        public NoDefaultSerializer(int ignored) {
        }

        @Override
        public Object serialize(String value) {
            return value;
        }
    }

    public static class NoDefaultDeserializer implements JsonFieldDeserializer<String> {
        public NoDefaultDeserializer(int ignored) {
        }

        @Override
        public String deserialize(Object value) {
            return value == null ? null : value.toString();
        }
    }
}
