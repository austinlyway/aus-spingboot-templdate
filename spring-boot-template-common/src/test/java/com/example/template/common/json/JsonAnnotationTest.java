package com.example.template.common.json;

import com.example.template.common.json.adapter.Fastjson2JsonAdapter;
import com.example.template.common.json.adapter.JacksonJsonAdapter;
import com.example.template.common.json.adapter.JsonAdapter;
import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.annotation.JsonFormat;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.annotation.JsonUsing;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the project JSON annotations behave identically under both
 * supported adapters.
 */
class JsonAnnotationTest {

    @AfterEach
    void resetDefault() {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    @Test
    @DisplayName("Custom names, ignore, format, and converters work with Jackson")
    void jacksonAnnotations() {
        assertRoundTrip(new JacksonJsonAdapter());
    }

    @Test
    @DisplayName("Custom names, ignore, format, and converters work with fastjson2")
    void fastjson2Annotations() {
        assertRoundTrip(new Fastjson2JsonAdapter());
    }

    private void assertRoundTrip(JsonAdapter adapter) {
        JsonHelper.setAdapter(adapter);

        AnnotatedUser input = new AnnotatedUser(
                "alice",
                "secret",
                LocalDateTime.of(2026, 12, 5, 14, 30, 0),
                new BigDecimal("1234.5"),
                "AbC",
                "Al");

        String json = JsonHelper.toJson(input);

        assertTrue(json.contains("\"user_name\":\"alice\""), json);
        assertTrue(json.contains("\"display_name\":\"ALICE\""), json);
        assertFalse(json.contains("password"), json);
        assertFalse(json.contains("secret"), json);
        assertTrue(json.contains("\"createdAt\":\"2026-12-05 14:30:00\""), json);
        assertTrue(json.contains("\"amount\""), json);
        assertTrue(json.contains("1,234.50"), json);
        assertTrue(json.contains("\"code\":\"ABC\""), json);

        AnnotatedUser output = JsonHelper.fromJson(json, AnnotatedUser.class);

        assertEquals("alice", output.getUsername());
        assertNull(output.getPassword());
        assertEquals(input.getCreatedAt(), output.getCreatedAt());
        assertEquals(0, new BigDecimal("1234.50").compareTo(output.getAmount()));
        assertEquals("abc", output.getCode());
        assertEquals("Al", output.getNickname());
    }

    @Test
    @DisplayName("Lists of annotated objects round-trip with both adapters")
    void listRoundTrip() {
        assertListRoundTrip(new JacksonJsonAdapter());
        assertListRoundTrip(new Fastjson2JsonAdapter());
    }

    private void assertListRoundTrip(JsonAdapter adapter) {
        JsonHelper.setAdapter(adapter);
        List<AnnotatedUser> input = List.of(
                new AnnotatedUser("alice", "a", LocalDateTime.of(2026, 12, 5, 14, 30),
                        new BigDecimal("10.5"), "AbC", "Al"),
                new AnnotatedUser("bob", "b", LocalDateTime.of(2026, 12, 6, 9, 0),
                        new BigDecimal("20.25"), "DeF", "Bo"));

        String json = JsonHelper.toJson(input);
        List<AnnotatedUser> output = JsonHelper.toList(json, AnnotatedUser.class);

        assertEquals(2, output.size());
        assertEquals("alice", output.get(0).getUsername());
        assertEquals(0, new BigDecimal("20.25").compareTo(output.get(1).getAmount()));
        assertEquals("def", output.get(1).getCode());
    }

    @Test
    @DisplayName("Record components support the annotations")
    void recordComponents() {
        assertRecord(new JacksonJsonAdapter());
        assertRecord(new Fastjson2JsonAdapter());
    }

    private void assertRecord(JsonAdapter adapter) {
        JsonHelper.setAdapter(adapter);
        AnnotatedRecord input = new AnnotatedRecord(
                "alice", "secret", LocalDate.of(2026, 12, 5));

        String json = JsonHelper.toJson(input);
        assertTrue(json.contains("\"user_name\":\"alice\""), json);
        assertFalse(json.contains("password"), json);
        assertTrue(json.contains("\"birthday\":\"2026-12-05\""), json);

        AnnotatedRecord output = JsonHelper.fromJson(json, AnnotatedRecord.class);
        assertEquals("alice", output.username());
        assertNull(output.password());
        assertEquals(input.birthday(), output.birthday());
    }

    @Test
    @DisplayName("Nested annotated objects are handled recursively")
    void nestedObjects() {
        assertNested(new JacksonJsonAdapter());
        assertNested(new Fastjson2JsonAdapter());
    }

    private void assertNested(JsonAdapter adapter) {
        JsonHelper.setAdapter(adapter);
        AnnotatedUser user = new AnnotatedUser(
                "alice", "secret", LocalDateTime.of(2026, 12, 5, 14, 30),
                new BigDecimal("1.5"), "AbC", "Al");

        String json = JsonHelper.toJson(new Envelope(user));
        assertTrue(json.contains("\"payload\""), json);
        assertTrue(json.contains("\"user_name\":\"alice\""), json);

        Envelope output = JsonHelper.fromJson(json, Envelope.class);
        assertEquals("alice", output.getUser().getUsername());
        assertNull(output.getUser().getPassword());
        assertEquals("abc", output.getUser().getCode());
    }

    @Test
    @DisplayName("Jackson-style annotations keep working under fastjson2")
    void jacksonAnnotationsCompatibility() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        JacksonStyle input = new JacksonStyle("alice", "secret");

        String json = JsonHelper.toJson(input);
        assertTrue(json.contains("\"legacy_name\":\"alice\""), json);
        assertFalse(json.contains("secret"), json);

        JacksonStyle output = JsonHelper.fromJson(json, JacksonStyle.class);
        assertEquals("alice", output.getLegacyName());
        assertNull(output.getSecret());
    }

    @Test
    @DisplayName("Jackson names survive on a class that also uses project annotations")
    void mixedAnnotationStyles() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        MixedStyle input = new MixedStyle("alice", "ada");

        String json = JsonHelper.toJson(input);
        assertTrue(json.contains("\"user_name\":\"alice\""), json);
        assertTrue(json.contains("\"legacy_nick\":\"ada\""), json);

        MixedStyle output = JsonHelper.fromJson(json, MixedStyle.class);
        assertEquals("alice", output.getUsername());
        assertEquals("ada", output.getLegacyNick());
    }

    @Test
    @DisplayName("Number patterns apply to primitive numeric fields")
    void primitiveNumbers() {
        assertPrimitiveNumbers(new JacksonJsonAdapter());
        assertPrimitiveNumbers(new Fastjson2JsonAdapter());
    }

    private void assertPrimitiveNumbers(JsonAdapter adapter) {
        JsonHelper.setAdapter(adapter);
        String json = JsonHelper.toJson(new PrimitiveNumber(1234.5));
        assertTrue(json.contains("\"value\":\"1,234.50\""), json);

        PrimitiveNumber output = JsonHelper.fromJson(json, PrimitiveNumber.class);
        assertEquals(1234.5, output.getValue(), 0.0001);
    }

    @Test
    @DisplayName("Null fields round-trip under both adapters")
    void nullFields() {
        assertNullFields(new JacksonJsonAdapter());
        assertNullFields(new Fastjson2JsonAdapter());
    }

    private void assertNullFields(JsonAdapter adapter) {
        JsonHelper.setAdapter(adapter);

        String json = JsonHelper.toJson(new AnnotatedUser(null, null, null, null, null, null));
        AnnotatedUser roundTripped = JsonHelper.fromJson(json, AnnotatedUser.class);
        assertNull(roundTripped.getUsername());
        assertNull(roundTripped.getPassword());
        assertNull(roundTripped.getCreatedAt());
        assertNull(roundTripped.getAmount());

        AnnotatedUser empty = JsonHelper.fromJson("{}", AnnotatedUser.class);
        assertNull(empty.getUsername());
        assertNull(empty.getPassword());
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    static class AnnotatedUser {
        @JsonName("user_name")
        private String username;

        @JsonIgnore
        private String password;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createdAt;

        @JsonFormat(pattern = "#,##0.00")
        private BigDecimal amount;

        @JsonUsing(serializer = UpperCaseSerializer.class,
                deserializer = LowerCaseDeserializer.class)
        private String code;

        private String nickname;

        @JsonName("display_name")
        public String getDisplayName() {
            return username == null ? null : username.toUpperCase(Locale.ROOT);
        }
    }

    record AnnotatedRecord(
            @JsonName("user_name") String username,
            @JsonIgnore String password,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate birthday) {
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    static class Envelope {
        @JsonName("payload")
        private AnnotatedUser user;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    static class PrimitiveNumber {
        @JsonFormat(pattern = "#,##0.00")
        private double value;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    static class MixedStyle {
        @JsonName("user_name")
        private String username;

        @JsonProperty("legacy_nick")
        private String legacyNick;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    static class JacksonStyle {
        @JsonProperty("legacy_name")
        private String legacyName;

        @com.fasterxml.jackson.annotation.JsonIgnore
        private String secret;
    }

    public static class UpperCaseSerializer implements JsonFieldSerializer<String> {
        @Override
        public Object serialize(String value) {
            return value == null ? null : value.toUpperCase(Locale.ROOT);
        }
    }

    public static class LowerCaseDeserializer implements JsonFieldDeserializer<String> {
        @Override
        public String deserialize(Object value) {
            return value == null ? null : value.toString().toLowerCase(Locale.ROOT);
        }
    }
}
