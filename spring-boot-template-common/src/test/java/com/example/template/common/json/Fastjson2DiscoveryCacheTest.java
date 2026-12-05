package com.example.template.common.json;

import com.example.template.common.json.adapter.Fastjson2JsonAdapter;
import com.example.template.common.json.adapter.JacksonJsonAdapter;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.support.fastjson2.Fastjson2AnnotationSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the fastjson2 annotation-discovery caches.
 *
 * <p>{@code Fastjson2AnnotationSupport} caches the per-class field plan and marks
 * classes as settled once their wrappers are registered. These tests pin the
 * behaviour that must survive that caching: annotations on runtime implementations
 * behind interface-typed fields are still discovered, discovery is re-evaluated on
 * every call, and repeated conversions stay stable.
 */
class Fastjson2DiscoveryCacheTest {

    @AfterEach
    void resetAdapter() {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    @Test
    @DisplayName("fastjson2 discovers annotations on runtime implementations of interface fields")
    void discoversAnnotatedRuntimeImplementation() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        Holder holder = new Holder();
        holder.value = new AnnotatedImpl();

        String json = JsonHelper.toJson(holder);
        assertEquals("{\"value\":{\"renamed\":\"a\"}}", json);
    }

    @Test
    @DisplayName("fastjson2 discovers annotations on elements of interface-typed lists")
    void discoversAnnotatedListElements() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        Holder holder = new Holder();
        holder.values = new ArrayList<>(List.of(new AnnotatedImpl(), new PlainImpl()));

        String json = JsonHelper.toJson(holder);
        assertTrue(json.contains("\"renamed\":\"a\""), json);
        assertTrue(json.contains("\"plain\":\"b\""), json);
    }

    @Test
    @DisplayName("fastjson2 re-evaluates runtime types on every call instead of caching them")
    void reEvaluatesRuntimeTypesPerCall() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        Holder holder = new Holder();
        holder.value = new PlainImpl();
        assertEquals("{\"value\":{\"plain\":\"b\"}}", JsonHelper.toJson(holder));

        // Same holder class, different runtime implementation: the cached field plan
        // must still lead to a fresh discovery pass.
        holder.value = new AnnotatedImpl();
        assertEquals("{\"value\":{\"renamed\":\"a\"}}", JsonHelper.toJson(holder));

        holder.value = new PlainImpl();
        assertEquals("{\"value\":{\"plain\":\"b\"}}", JsonHelper.toJson(holder));
    }

    @Test
    @DisplayName("fastjson2 repeated conversions of the same graph stay stable")
    void repeatedConversionsAreStable() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        Holder holder = new Holder();
        holder.value = new AnnotatedImpl();
        holder.values = new ArrayList<>(List.of(new AnnotatedImpl()));

        String first = JsonHelper.toJson(holder);
        for (int i = 0; i < 100; i++) {
            assertEquals(first, JsonHelper.toJson(holder));
        }
        assertEquals(first, JsonHelper.toJson(holder));
    }

    @Test
    @DisplayName("both adapters agree on cached discovery results")
    void adaptersAgree() {
        Holder holder = new Holder();
        holder.value = new AnnotatedImpl();
        holder.values = new ArrayList<>(List.of(new PlainImpl()));

        JsonHelper.setAdapter(new JacksonJsonAdapter());
        String jackson = JsonHelper.toJson(holder);
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());
        String fastjson2 = JsonHelper.toJson(holder);

        assertEquals(jackson, fastjson2);
    }

    public interface Value {
    }

    public static class AnnotatedImpl implements Value {
        @JsonName("renamed")
        public String name = "a";
        @JsonIgnore
        public String hidden = "x";
    }

    public static class PlainImpl implements Value {
        @JsonName("plain")
        public String name = "b";
    }

    public static class Holder {
        public Value value;
        public List<Value> values;
    }

    // ------------------------------------------------------------
    // Static-graph analysis: shapes that must keep walking, and shapes that must not
    // ------------------------------------------------------------

    @Test
    @DisplayName("fastjson2 keeps walking graphs whose field types are only known at runtime")
    void walksDynamicGraphs() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        DynamicHolder holder = new DynamicHolder();
        holder.object = new AnnotatedImpl();
        holder.raw = List.of(new AnnotatedImpl());
        holder.generic = new Box<>(new AnnotatedImpl());
        holder.array = new AnnotatedImpl[] {new AnnotatedImpl()};
        holder.wildcard = List.of(new AnnotatedImpl());
        GenericHolder<Value> genericHolder = new GenericHolder<>();
        genericHolder.value = new AnnotatedImpl();
        genericHolder.array = new AnnotatedImpl[] {new AnnotatedImpl()};
        holder.genericHolder = genericHolder;

        // The second call re-analyses the now settled classes, which is the path that
        // decides whether the graph can be skipped.
        for (int i = 0; i < 2; i++) {
            String json = JsonHelper.toJson(holder);
            assertTrue(json.contains("\"renamed\":\"a\""), json);
            // Every dynamic slot must have been discovered, so the annotated name
            // appears once per slot.
            assertEquals(7, json.split("\"renamed\"", -1).length - 1, json);
        }
    }

    @Test
    @DisplayName("fastjson2 skips walking graphs whose field types are fully known")
    void skipsStaticGraphs() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        StaticHolder holder = new StaticHolder();
        holder.nested = new PlainImpl();
        holder.list = List.of(new PlainImpl());
        holder.array = new PlainImpl[] {new PlainImpl()};

        for (int i = 0; i < 2; i++) {
            String json = JsonHelper.toJson(holder);
            assertEquals(3, json.split("\"plain\"", -1).length - 1, json);
        }
    }

    @Test
    @DisplayName("fastjson2 re-walks a settled class whose field type is not settled yet")
    @SuppressWarnings("unchecked")
    void reWalksWhenFieldTypeIsUnsettled() throws Exception {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        Field settledField = Fastjson2AnnotationSupport.class
                .getDeclaredField("SETTLED_CLASSES");
        settledField.setAccessible(true);
        Set<Class<?>> settled = (Set<Class<?>>) settledField.get(null);
        settled.add(UnsettledOwner.class);

        UnsettledOwner owner = new UnsettledOwner();
        owner.inner = new UnsettledInner();
        assertDoesNotThrow(() -> JsonHelper.toJson(owner));
        // The inner class must still be discovered and registered by the walk.
        assertEquals("{\"renamed\":\"a\"}", JsonHelper.toJson(owner.inner));
    }

    public static class UnsettledOwner {
        public UnsettledInner inner;
    }

    public static class UnsettledInner {
        @JsonName("renamed")
        public String name = "a";
    }

    @Test
    @DisplayName("fastjson2 tolerates cyclic graphs behind dynamic fields")
    void walksCyclicDynamicGraphs() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        Cycle cycle = new Cycle();
        cycle.self = cycle;
        cycle.value = new AnnotatedImpl();

        // The walk must terminate; fastjson2 itself cannot serialize a cycle.
        assertDoesNotThrow(() -> Fastjson2AnnotationSupport.prepareForSerialization(cycle));
        assertEquals("{\"renamed\":\"a\"}", JsonHelper.toJson(cycle.value));
    }

    @Test
    @DisplayName("fastjson2 skips JDK values that cannot hold annotated classes")
    void skipsOpaqueJdkValues() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        // A non-container JDK type: nothing to discover.
        assertNotNull(JsonHelper.toJson(new java.util.Random(1L)));
        // Containers are still inspected.
        assertTrue(JsonHelper.toJson(List.of(new AnnotatedImpl())).contains("\"renamed\":\"a\""));
        assertTrue(JsonHelper.toJson(java.util.Map.of("k", new AnnotatedImpl()))
                .contains("\"renamed\":\"a\""));
        assertTrue(JsonHelper.toJson(java.util.Optional.of(new AnnotatedImpl()))
                .contains("\"renamed\":\"a\""));
        assertTrue(JsonHelper.toJson(new java.util.concurrent.atomic.AtomicReference<>(
                new AnnotatedImpl())).contains("\"renamed\":\"a\""));
    }

    @Test
    @DisplayName("fastjson2 analyses generic raw types and generic array fields")
    void analysesGenericShapes() {
        JsonHelper.setAdapter(new Fastjson2JsonAdapter());

        BoxHolder boxHolder = new BoxHolder();
        boxHolder.box = new Box<>(new PlainImpl());
        ArrayHolder<Value> arrayHolder = new ArrayHolder<>();
        arrayHolder.array = new AnnotatedImpl[] {new AnnotatedImpl()};
        ParameterizedHolder parameterizedHolder = new ParameterizedHolder();
        parameterizedHolder.first = new PlainImpl();
        parameterizedHolder.values = List.of(new AnnotatedImpl());

        for (int i = 0; i < 2; i++) {
            assertTrue(JsonHelper.toJson(boxHolder).contains("\"plain\":\"b\""));
            assertTrue(JsonHelper.toJson(arrayHolder).contains("\"renamed\":\"a\""));
            String json = JsonHelper.toJson(parameterizedHolder);
            assertTrue(json.contains("\"renamed\":\"a\""), json);
        }
    }

    public static class ParameterizedHolder {
        public PlainImpl first;
        public List<Value> values;
    }

    public static class BoxHolder {
        public Box<PlainImpl> box;
    }

    public static class ArrayHolder<T> {
        public T[] array;
    }

    public static class DynamicHolder {
        public Object object;
        @SuppressWarnings("rawtypes")
        public List raw;
        public Box<Value> generic;
        public Value[] array;
        public List<? extends Value> wildcard;
        public GenericHolder<Value> genericHolder;
    }

    public static class GenericHolder<T> {
        public T value;
        public T[] array;
    }

    public static class StaticHolder {
        public PlainImpl nested;
        public List<PlainImpl> list;
        public PlainImpl[] array;
        public int count = 1;
        public boolean flag = true;
    }

    public static class Box<T> {
        public T value;

        Box(T value) {
            this.value = value;
        }
    }

    public static class Cycle implements Value {
        public Value self;
        public Value value;
    }
}
