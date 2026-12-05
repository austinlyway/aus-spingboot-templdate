package com.example.template.common.json;

import com.example.template.common.json.adapter.Fastjson2JsonAdapter;
import com.example.template.common.json.adapter.JacksonJsonAdapter;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
