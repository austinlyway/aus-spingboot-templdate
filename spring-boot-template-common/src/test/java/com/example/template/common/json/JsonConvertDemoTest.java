package com.example.template.common.json;

import com.example.template.common.json.adapter.Fastjson2JsonAdapter;
import com.example.template.common.json.adapter.JacksonJsonAdapter;
import com.example.template.common.json.adapter.JsonAdapter;
import com.example.template.common.json.adapter.JsonException;
import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.annotation.JsonFormat;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.annotation.JsonUsing;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runnable end-to-end walkthrough for the JSON module.
 *
 * <p>Run it from an IDE or with Maven's test classpath:
 * <pre>
 * mvn -pl spring-boot-template-common test-compile dependency:build-classpath
 * java -cp "target/classes:target/test-classes:$(cat cp.txt)" \
 *      com.example.template.common.json.JsonConvertDemoTest
 * </pre>
 *
 * <p>The same suite is also exposed as a JUnit test, so it runs as part of
 * {@code mvn test} and contributes to coverage. Every scenario below is executed
 * once for Jackson and once for fastjson2, in order:
 * <ol>
 *   <li>simple JSON string ↔ {@code Map}</li>
 *   <li>plain object → JSON → object</li>
 *   <li>object with nested objects, lists, annotations</li>
 *   <li>{@code List<T>} → JSON → {@code List<T>}</li>
 *   <li>multi-level generic types ({@code List<Map<String, List<T>>>})</li>
 *   <li>records</li>
 *   <li>error handling</li>
 * </ol>
 */
public final class JsonConvertDemoTest {

    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 5, 14, 30, 0);

    private JsonConvertDemoTest() {
    }

    public static void main(String[] args) {
        runAll();
    }

    @Test
    void runAllConversions() {
        runAll();
    }

    /**
     * Executes every scenario against every adapter, failing fast on the first mismatch.
     */
    public static void runAll() {
        for (JsonAdapter adapter : List.of(new JacksonJsonAdapter(), new Fastjson2JsonAdapter())) {
            JsonHelper.setAdapter(adapter);
            String label = "[" + adapter.name() + "] ";

            run(label + "simple JSON string → Map", JsonConvertDemoTest::simpleJsonString, adapter);
            run(label + "Map → JSON string → Map", JsonConvertDemoTest::mapRoundTrip, adapter);
            run(label + "object → JSON → object", JsonConvertDemoTest::simpleObjectRoundTrip, adapter);
            run(label + "nested object/list → JSON → object", JsonConvertDemoTest::nestedObjectRoundTrip, adapter);
            run(label + "List<T> → JSON → List<T>", JsonConvertDemoTest::listRoundTrip, adapter);
            run(label + "multi-level List<Map<String, List<T>>>", JsonConvertDemoTest::multiLevelGeneric, adapter);
            run(label + "fromJson(Type) with captured generic", JsonConvertDemoTest::rawTypeRoundTrip, adapter);
            run(label + "toList(TypeReference) with generic element", JsonConvertDemoTest::complexListElement, adapter);
            run(label + "record components", JsonConvertDemoTest::recordRoundTrip, adapter);
            run(label + "pretty JSON", JsonConvertDemoTest::prettyJson, adapter);
            run(label + "null and empty values", JsonConvertDemoTest::nullAndEmpty, adapter);
            run(label + "scalar values", JsonConvertDemoTest::scalars, adapter);
            run(label + "invalid JSON fails as JsonException", JsonConvertDemoTest::invalidJson, adapter);
        }

        run("facade: null/unknown adapter handling", JsonConvertDemoTest::facadeErrors, null);
        run("facade: default implementation lookup", JsonConvertDemoTest::defaultLookup, null);

        JsonHelper.setAdapter(new JacksonJsonAdapter());
        System.out.println("All JSON conversion scenarios passed.");
    }

    // ------------------------------------------------------------
    // Scenarios
    // ------------------------------------------------------------

    private static void simpleJsonString(JsonAdapter ignored) {
        String json = "{\"name\":\"alice\",\"age\":30,\"active\":true}";
        Map<?, ?> map = JsonHelper.fromJson(json, Map.class);
        assertEquals("alice", map.get("name"));
        assertEquals(30, ((Number) map.get("age")).intValue());
        assertEquals(Boolean.TRUE, map.get("active"));
    }

    private static void mapRoundTrip(JsonAdapter ignored) {
        Map<String, Object> input = Map.of("name", "bob", "age", 42);
        String json = JsonHelper.toJson(input);
        Map<?, ?> output = JsonHelper.fromJson(json, Map.class);
        assertEquals("bob", output.get("name"));
        assertEquals(42, ((Number) output.get("age")).intValue());
    }

    private static void simpleObjectRoundTrip(JsonAdapter ignored) {
        User input = User.builder()
                .id(1L)
                .name("alice")
                .password("secret")
                .code("AbC")
                .createdAt(CREATED_AT)
                .build();

        String json = JsonHelper.toJson(input);
        assertTrue(json.contains("\"user_name\":\"alice\""), json);
        assertFalse(json.contains("secret"), json);
        assertTrue(json.contains("\"createdAt\":\"2026-12-05 14:30:00\""), json);
        assertTrue(json.contains("\"code\":\"ABC\""), json);

        User output = JsonHelper.fromJson(json, User.class);
        assertEquals(1L, output.getId());
        assertEquals("alice", output.getName());
        assertNull(output.getPassword());
        assertEquals("abc", output.getCode());
        assertEquals(CREATED_AT, output.getCreatedAt());
    }

    private static void nestedObjectRoundTrip(JsonAdapter ignored) {
        User input = sampleUser();

        String json = JsonHelper.toJson(input);
        assertTrue(json.contains("\"address\""), json);
        assertTrue(json.contains("\"orders\""), json);
        assertTrue(json.contains("\"items\""), json);
        assertTrue(json.contains("1,234.50"), json);

        User output = JsonHelper.fromJson(json, User.class);
        assertEquals("Hangzhou", output.getAddress().getCity());
        assertEquals(1, output.getOrders().size());
        assertEquals("SKU-1", output.getOrders().get(0).getItems().get(0).getSku());
        assertEquals(0, new BigDecimal("1234.50")
                .compareTo(output.getOrders().get(0).getAmount()));
        assertEquals(List.of("vip", "new"), output.getTags());
    }

    private static void listRoundTrip(JsonAdapter ignored) {
        List<User> input = List.of(sampleUser(), sampleUser());

        String json = JsonHelper.toJson(input);
        List<User> output = JsonHelper.toList(json, User.class);

        assertEquals(2, output.size());
        assertInstanceOf(User.class, output.get(0));
        assertEquals("alice", output.get(0).getName());
        assertEquals("Hangzhou", output.get(1).getAddress().getCity());
    }

    private static void multiLevelGeneric(JsonAdapter ignored) {
        String json = """
                [
                  {
                    "members": [
                      {"id": 1, "user_name": "alice", "address": {"city": "Hangzhou"}},
                      {"id": 2, "user_name": "bob", "address": {"city": "Shanghai"}}
                    ]
                  }
                ]
                """;

        TypeReference<List<Map<String, List<User>>>> type = new TypeReference<>() {};
        List<Map<String, List<User>>> groups = JsonHelper.fromJson(json, type);

        assertEquals(1, groups.size());
        List<User> members = groups.get(0).get("members");
        assertEquals(2, members.size());
        assertEquals("alice", members.get(0).getName());
        assertEquals("Shanghai", members.get(1).getAddress().getCity());
    }

    private static void rawTypeRoundTrip(JsonAdapter ignored) {
        String json = "[{\"id\":1,\"user_name\":\"alice\"},{\"id\":2,\"user_name\":\"bob\"}]";
        TypeReference<List<User>> reference = new TypeReference<>() {};

        List<User> users = JsonHelper.fromJson(json, reference.getType());

        assertEquals(2, users.size());
        assertEquals("alice", users.get(0).getName());
        assertEquals(List.class, reference.getRawType());
    }

    private static void complexListElement(JsonAdapter ignored) {
        String json = """
                [
                  {"u": {"id": 1, "user_name": "alice"}},
                  {"u": {"id": 2, "user_name": "bob"}}
                ]
                """;

        TypeReference<Map<String, User>> element = new TypeReference<>() {};
        List<Map<String, User>> rows = JsonHelper.toList(json, element);

        assertEquals(2, rows.size());
        assertEquals("alice", rows.get(0).get("u").getName());
        assertEquals(2L, rows.get(1).get("u").getId());
    }

    private static void recordRoundTrip(JsonAdapter ignored) {
        UserRecord input = new UserRecord("alice", "secret", LocalDate.of(1990, 1, 2));

        String json = JsonHelper.toJson(input);
        assertTrue(json.contains("\"user_name\":\"alice\""), json);
        assertFalse(json.contains("secret"), json);
        assertTrue(json.contains("\"birthday\":\"1990-01-02\""), json);

        UserRecord output = JsonHelper.fromJson(json, UserRecord.class);
        assertEquals("alice", output.name());
        assertNull(output.password());
        assertEquals(input.birthday(), output.birthday());
    }

    private static void prettyJson(JsonAdapter ignored) {
        String pretty = JsonHelper.toPrettyJson(sampleUser());
        assertTrue(pretty.contains("\n"), pretty);
        assertTrue(pretty.contains("\"user_name\""), pretty);
    }

    private static void nullAndEmpty(JsonAdapter ignored) {
        assertEquals("null", JsonHelper.toJson(null));
        assertNull(JsonHelper.fromJson("null", User.class));

        User empty = JsonHelper.fromJson("{}", User.class);
        assertNotNull(empty);
        assertNull(empty.getName());

        assertTrue(JsonHelper.toList("[]", User.class).isEmpty());
        assertTrue(JsonHelper.fromJson("[]", new TypeReference<List<User>>() {}).isEmpty());
    }

    private static void scalars(JsonAdapter ignored) {
        assertEquals(123, JsonHelper.fromJson("123", Integer.class));
        assertEquals(Boolean.TRUE, JsonHelper.fromJson("true", Boolean.class));
        assertEquals("text", JsonHelper.fromJson("\"text\"", String.class));

        List<Integer> numbers = JsonHelper.toList("[1,2,3]", Integer.class);
        assertEquals(List.of(1, 2, 3), numbers);

        int[] array = JsonHelper.fromJson("[4,5,6]", int[].class);
        assertEquals(3, array.length);
        assertEquals(5, array[1]);
    }

    private static void invalidJson(JsonAdapter ignored) {
        assertThrows(JsonException.class, () -> JsonHelper.fromJson("{invalid", User.class));
    }

    private static void facadeErrors(JsonAdapter ignored) {
        assertThrows(IllegalArgumentException.class, () -> JsonHelper.setAdapter(null));
        assertThrows(IllegalArgumentException.class, () -> JsonHelper.setAdapterByName("bogus"));
        assertThrows(IllegalArgumentException.class,
                () -> JsonHelper.toList("[]", (Class<?>) null));
        assertThrows(IllegalArgumentException.class,
                () -> JsonHelper.toList("[]", (TypeReference<?>) null));
        assertThrows(IllegalArgumentException.class,
                () -> JsonHelper.fromJson("[]", (TypeReference<?>) null));
    }

    private static void defaultLookup(JsonAdapter ignored) {
        JsonHelper.setAdapterByName(null);
        assertEquals("jackson", JsonHelper.activeImplementation());

        JsonHelper.setAdapterByName("");
        assertEquals("jackson", JsonHelper.activeImplementation());

        JsonHelper.setAdapterByName(" JACKSON ");
        assertEquals("jackson", JsonHelper.activeImplementation());

        JsonHelper.setAdapterByName("fastjson2");
        assertEquals("fastjson2", JsonHelper.activeImplementation());
    }

    // ------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------

    private static void run(String name, Scenario scenario, JsonAdapter adapter) {
        try {
            scenario.run(adapter);
            System.out.println("PASS  " + name);
        } catch (RuntimeException | AssertionError e) {
            System.err.println("FAIL  " + name + " -> " + e);
            throw e;
        }
    }

    @FunctionalInterface
    private interface Scenario {
        void run(JsonAdapter adapter);
    }

    private static User sampleUser() {
        Item item = Item.builder().sku("SKU-1").quantity(2).build();
        Order order = Order.builder()
                .orderNo("ORD-1")
                .amount(new BigDecimal("1234.50"))
                .items(List.of(item))
                .build();
        Address address = Address.builder().city("Hangzhou").street("West Lake").build();
        return User.builder()
                .id(1L)
                .name("alice")
                .password("secret")
                .code("AbC")
                .createdAt(CREATED_AT)
                .address(address)
                .tags(List.of("vip", "new"))
                .orders(List.of(order))
                .build();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class User {
        private Long id;

        @JsonName("user_name")
        private String name;

        @JsonIgnore
        private String password;

        @JsonUsing(serializer = UpperCaseSerializer.class,
                deserializer = LowerCaseDeserializer.class)
        private String code;

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createdAt;

        private Address address;
        private List<String> tags;
        private List<Order> orders;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Address {
        private String city;
        private String street;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Order {
        private String orderNo;

        @JsonFormat(pattern = "#,##0.00")
        private BigDecimal amount;

        private List<Item> items;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private String sku;
        private int quantity;
    }

    public record UserRecord(
            @JsonName("user_name") String name,
            @JsonIgnore String password,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate birthday) {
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
