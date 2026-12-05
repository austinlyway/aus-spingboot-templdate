package com.example.template.common.json.bench;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONFactory;
import com.example.template.common.json.JsonHelper;
import com.example.template.common.json.adapter.Fastjson2JsonAdapter;
import com.example.template.common.json.adapter.JacksonJsonAdapter;
import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.annotation.JsonFormat;
import com.example.template.common.json.annotation.JsonIgnore;
import com.example.template.common.json.annotation.JsonName;
import com.example.template.common.json.annotation.JsonUsing;
import com.example.template.common.json.support.JsonMetadata;
import com.example.template.common.json.support.fastjson2.Fastjson2AnnotationSupport;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.description.annotation.AnnotationDescription;
import net.bytebuddy.description.modifier.Visibility;

import java.lang.invoke.MethodHandles;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * Real load/latency/memory benchmark for the project JSON facade.
 *
 * <p>No mocking: all operations call the production {@link JsonHelper} /
 * annotation bridge. Results are printed as parseable lines.
 *
 * <p>Run it from the module directory after {@code mvn test-compile}:
 *
 * <pre>{@code
 * CP="target/classes:target/test-classes:$(mvn -q dependency:build-classpath -Dmdep.outputFile=/dev/stdout)"
 * java -Xms1g -Xmx1g -XX:+UseG1GC -cp "$CP" \
 *     com.example.template.common.json.bench.JsonBench matrix all 8 4
 * }</pre>
 *
 * <p>See {@code docs/json-performance.md} for the methodology and the measured
 * results this harness produced.
 */
public final class JsonBench {

    private static final int HIST = 4096;
    private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0, 0);

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "help" : args[0];
        switch (mode) {
            case "matrix" -> matrix(args.length > 1 ? args[1] : "all",
                    args.length > 2 ? Integer.parseInt(args[2]) : 8,
                    args.length > 3 ? Integer.parseInt(args[3]) : 4);
            case "overhead" -> overhead();
            case "sustain" -> sustain(args[1], args[2],
                    Integer.parseInt(args[3]), Integer.parseInt(args[4]));
            case "sustainmix" -> sustainMix(args[1],
                    Integer.parseInt(args[2]), Integer.parseInt(args[3]));
            case "coldstart" -> coldStart();
            case "scale" -> scale(args.length > 1 ? args[1] : "user");
            case "scaleParts" -> scaleParts(args.length > 1 ? args[1] : "nested");
            case "alloc" -> alloc();
            case "sizes" -> sizes();
            case "verify" -> verify();
            case "mapdiff" -> mapDiff();
            case "wrap" -> wrap(args.length > 1 ? args[1] : "all",
                    args.length > 2 ? Integer.parseInt(args[2]) : 8,
                    args.length > 3 ? Integer.parseInt(args[3]) : 4);
            case "wrapAlloc" -> wrapAlloc(args.length > 1 ? args[1] : "all");
            case "wrapSeq" -> wrapSeq(args[1], args[2],
                    Integer.parseInt(args[3]), Integer.parseInt(args[4]));
            case "wrapCheck" -> wrapCheck();
            case "manyTypes" -> manyTypes(
                    args.length > 1 ? Integer.parseInt(args[1]) : 2000,
                    args.length > 2 ? Integer.parseInt(args[2]) : 500);
            default -> System.out.println(
                    "Usage: matrix [shape|all] [threads] [seconds] | overhead | "
                            + "sustain <adapter> <shape> <seconds> <targetTps> | "
                            + "sustainmix <adapter> <seconds> <targetTps> | coldstart | "
                            + "scale <shape> | scaleParts <shape> | alloc | sizes | verify | "
                            + "mapdiff | manyTypes [total] [batch] | "
                            + "wrap [shape|all] [threads] [seconds] | wrapAlloc [shape|all] | wrapCheck");
        }
    }

    // ------------------------------------------------------------
    // Matrix: adapter x shape x operation at fixed thread count
    // ------------------------------------------------------------

    private static void matrix(String shapeFilter, int threads, int seconds) throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (Case c : cases) {
            c.json = JsonHelper.toJson(c.pool[0]);
        }
        // Global JIT warmup.
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        runPhase(cases.get(1), Op.ROUNDTRIP, 2, 3, true);

        String[] adapters = {"jackson", "fastjson2"};
        for (String adapter : adapters) {
            JsonHelper.setAdapterByName(adapter);
            for (Case c : cases) {
                if (!shapeFilter.equals("all") && !c.name.equals(shapeFilter)) {
                    continue;
                }
                for (Op op : Op.values()) {
                    // Per-case JIT/lazy-registration warmup, not measured.
                    runPhase(c, op, threads, 2, false);
                    Stats s = runPhase(c, op, threads, seconds, true);
                    line("MATRIX", adapter, c.name, op.name(), threads, s);
                }
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void scale(String shapeName) throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (Case c : cases) {
            c.json = JsonHelper.toJson(c.pool[0]);
        }
        Case c = cases.stream().filter(x -> x.name.equals(shapeName)).findFirst().orElseThrow();
        for (String adapter : new String[] {"jackson", "fastjson2"}) {
            JsonHelper.setAdapterByName(adapter);
            for (int threads : new int[] {1, 2, 4, 8}) {
                Stats s = runPhase(c, Op.ROUNDTRIP, threads, 4, true);
                line("SCALE", adapter, c.name, "ROUNDTRIP", threads, s);
            }
        }
    }

    private static void scaleParts(String shapeName) throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (Case c : cases) {
            c.json = JsonHelper.toJson(c.pool[0]);
        }
        Case c = cases.stream().filter(x -> x.name.equals(shapeName)).findFirst().orElseThrow();
        JsonHelper.setAdapterByName("fastjson2");
        for (Object o : c.pool) JsonHelper.toJson(o);
        Object fixed = c.pool[0];
        for (int threads : new int[] {1, 2, 4, 8}) {
            Stats p = runTask("prepare-" + c.name,
                    () -> Fastjson2AnnotationSupport.prepareForSerialization(fixed), threads, 4);
            Stats r = runTask("raw-" + c.name, () -> JSON.toJSONString(fixed), threads, 4);
            Stats f = runTask("full-" + c.name, () -> JsonHelper.toJson(fixed), threads, 4);
            line3("SCALE_PART", "fastjson2", c.name, "prepare", threads, p);
            line3("SCALE_PART", "fastjson2", c.name, "raw", threads, r);
            line3("SCALE_PART", "fastjson2", c.name, "full", threads, f);
        }
    }

    private static void mapDiff() throws Exception {
        for (String adapter : new String[] {"jackson", "fastjson2"}) {
            JsonHelper.setAdapterByName(adapter);
            @SuppressWarnings("unchecked")
            Map<String, Object> original = (Map<String, Object>) map(0);
            String first = JsonHelper.toJson(original);
            Object back = JsonHelper.fromJson(first, Map.class);
            String second = JsonHelper.toJson(back);
            System.out.println("MAPDIFF adapter=" + adapter);
            System.out.println("  first =" + first);
            System.out.println("  second=" + second);
            System.out.println("  equal =" + first.equals(second));
            System.out.println("  backClass=" + back.getClass().getName()
                    + " idType=" + ((Map<?, ?>) back).get("id").getClass().getName());
            Object ordered = com.alibaba.fastjson2.JSON.parseObject(first,
                    java.util.LinkedHashMap.class);
            String orderedJson = JsonHelper.toJson(ordered);
            System.out.println("  linkedHashMapTarget equal =" + first.equals(orderedJson)
                    + " class=" + ordered.getClass().getName());
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void verify() throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (String adapter : new String[] {"jackson", "fastjson2"}) {
            JsonHelper.setAdapterByName(adapter);
            for (Case c : cases) {
                // Canonical, single-threaded output for every pooled instance.
                String[] expected = new String[c.pool.length];
                for (int i = 0; i < c.pool.length; i++) {
                    expected[i] = JsonHelper.toJson(c.pool[i]);
                    Object back = JsonHelper.fromJson(expected[i], c.type);
                    String again = JsonHelper.toJson(back);
                    if (!expected[i].equals(again)) {
                        System.out.println("VERIFY adapter=" + adapter + " shape=" + c.name
                                + " mode=stable-roundtrip MISMATCH index=" + i);
                    }
                }
                int threads = 8;
                int iterations = 5000;
                java.util.concurrent.atomic.AtomicInteger mismatches =
                        new java.util.concurrent.atomic.AtomicInteger();
                java.util.concurrent.atomic.AtomicReference<Throwable> failure =
                        new java.util.concurrent.atomic.AtomicReference<>();
                CountDownLatch go = new CountDownLatch(1);
                Thread[] ts = new Thread[threads];
                for (int t = 0; t < threads; t++) {
                    final int start = t;
                    ts[t] = new Thread(() -> {
                        try {
                            go.await();
                            for (int k = 0; k < iterations; k++) {
                                int idx = Math.floorMod(start + k, c.pool.length);
                                String json = JsonHelper.toJson(c.pool[idx]);
                                if (!expected[idx].equals(json)) mismatches.incrementAndGet();
                                Object back = JsonHelper.fromJson(json, c.type);
                                if (back == null) mismatches.incrementAndGet();
                            }
                        } catch (Throwable e) {
                            failure.compareAndSet(null, e);
                        }
                    }, "verify-" + t);
                    ts[t].start();
                }
                go.countDown();
                for (Thread t : ts) t.join();
                System.out.println("VERIFY adapter=" + adapter + " shape=" + c.name
                        + " threads=" + threads + " perThread=" + iterations
                        + " mismatches=" + mismatches.get()
                        + " errors=" + (failure.get() == null ? "none" : failure.get()));
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    // ------------------------------------------------------------
    // Wrapping overhead: raw library vs adapter vs JsonHelper facade
    // ------------------------------------------------------------

    /**
     * Baseline "unwrapped" Jackson: identical feature configuration to
     * {@link JacksonJsonAdapter} but without the project annotation introspector.
     */
    private static ObjectMapper rawJacksonMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        mapper.registerModule(new JavaTimeModule());
        return mapper;
    }

    private static String rawJacksonToJson(ObjectMapper mapper, Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object rawJacksonFromJson(ObjectMapper mapper, String json, Class<?> type) {
        try {
            return mapper.readValue(json, type);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private enum Layer { RAW, ADAPTER, FACADE }

    /** Serialize/deserialize pair for one layer, so every layer runs its own code path. */
    private record LayerOps(java.util.function.Function<Object, String> ser,
                            java.util.function.BiFunction<String, Class<?>, Object> de) {
    }

    private static LayerOps rawJacksonOps(ObjectMapper mapper) {
        return new LayerOps(o -> rawJacksonToJson(mapper, o),
                (json, type) -> rawJacksonFromJson(mapper, json, type));
    }

    private static LayerOps jacksonAdapterOps(JacksonJsonAdapter adapter) {
        return new LayerOps(adapter::toJson, adapter::fromJson);
    }

    private static LayerOps fastjson2AdapterOps(Fastjson2JsonAdapter adapter) {
        return new LayerOps(adapter::toJson, adapter::fromJson);
    }

    private static LayerOps rawFastjson2Ops() {
        return new LayerOps(JSON::toJSONString, JSON::parseObject);
    }

    private static LayerOps facadeOps() {
        return new LayerOps(JsonHelper::toJson, JsonHelper::fromJson);
    }

    private static Stats measureOps(String label, LayerOps ops, Case c, Op op,
                                    int threads, int seconds) throws Exception {
        Object fixed = c.pool[0];
        // Each layer deserializes the JSON it produces itself.
        String input = ops.ser().apply(fixed);
        Supplier<Object> task = switch (op) {
            case SERIALIZE -> () -> ops.ser().apply(fixed);
            case DESERIALIZE -> () -> ops.de().apply(input, c.type);
            default -> () -> ops.de().apply(ops.ser().apply(fixed), c.type);
        };
        runValue("warmup", task, threads, 2);
        return runValue(label, task, threads, seconds);
    }

    private static void wrap(String shapeFilter, int threads, int seconds) throws Exception {
        List<Case> cases = cases();
        List<Case> selected = new ArrayList<>();
        for (Case c : cases) {
            if (shapeFilter.equals("all") || c.name.equals(shapeFilter)) {
                selected.add(c);
            }
        }

        System.out.println("# wrap: raw library vs project adapter vs JsonHelper facade"
                + " (threads=" + threads + ", seconds=" + seconds + ")");
        System.out.println("# fastjson2 useJacksonAnnotation at start = " + jacksonAnnotationFlag());

        // --- 1. fastjson2 raw, before any fastjson2 adapter exists in this JVM.
        for (Case c : selected) {
            for (Op op : Op.values()) {
                Stats raw = measureOps("f2-raw-pre", rawFastjson2Ops(), c, op, threads, seconds);
                printWrap("fastjson2", c.name, op, Layer.RAW, raw, raw, "pre");
            }
        }

        ObjectMapper rawJackson = rawJacksonMapper();
        JacksonJsonAdapter jacksonAdapter = new JacksonJsonAdapter();
        Fastjson2JsonAdapter fastjson2Adapter = new Fastjson2JsonAdapter();
        System.out.println("# fastjson2 useJacksonAnnotation after adapters = "
                + jacksonAnnotationFlag());

        // --- 2. Jackson: raw mapper vs adapter vs facade.
        for (Case c : selected) {
            for (Op op : Op.values()) {
                Stats raw = measureOps("j-raw", rawJacksonOps(rawJackson), c, op, threads, seconds);
                printWrap("jackson", c.name, op, Layer.RAW, raw, raw, "");
                Stats adapter = measureOps("j-adapter", jacksonAdapterOps(jacksonAdapter),
                        c, op, threads, seconds);
                printWrap("jackson", c.name, op, Layer.ADAPTER, adapter, raw, "");
                JsonHelper.setAdapter(jacksonAdapter);
                Stats facade = measureOps("j-facade", facadeOps(), c, op, threads, seconds);
                printWrap("jackson", c.name, op, Layer.FACADE, facade, raw, "");
            }
        }

        // --- 3. fastjson2: raw (wrappers may now be registered) vs adapter vs facade.
        for (Case c : selected) {
            for (Op op : Op.values()) {
                Stats raw = measureOps("f2-raw-post", rawFastjson2Ops(), c, op, threads, seconds);
                printWrap("fastjson2", c.name, op, Layer.RAW, raw, raw, "post");
                Stats adapter = measureOps("f2-adapter", fastjson2AdapterOps(fastjson2Adapter),
                        c, op, threads, seconds);
                printWrap("fastjson2", c.name, op, Layer.ADAPTER, adapter, raw, "");
                JsonHelper.setAdapter(fastjson2Adapter);
                Stats facade = measureOps("f2-facade", facadeOps(), c, op, threads, seconds);
                printWrap("fastjson2", c.name, op, Layer.FACADE, facade, raw, "");
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    /**
     * Ordered sequence for one shape/op, to separate "layer cost" from
     * "state changed by an earlier layer" (wrapper registration is global).
     */
    private static void wrapSeq(String shape, String opName, int threads, int seconds)
            throws Exception {
        Case c = cases().stream().filter(x -> x.name.equals(shape)).findFirst().orElseThrow();
        Op op = Op.valueOf(opName);
        Object fixed = c.pool[0];
        System.out.println("# wrapSeq shape=" + shape + " op=" + op
                + " threads=" + threads + " seconds=" + seconds);

        step("1 raw (no adapter exists)", rawFastjson2Ops(), c, op, threads, seconds, fixed);
        Fastjson2JsonAdapter adapter = new Fastjson2JsonAdapter();
        step("2 adapter", fastjson2AdapterOps(adapter), c, op, threads, seconds, fixed);
        step("3 raw (after registration)", rawFastjson2Ops(), c, op, threads, seconds, fixed);
        JsonHelper.setAdapter(adapter);
        step("4 facade", facadeOps(), c, op, threads, seconds, fixed);
        step("5 adapter again", fastjson2AdapterOps(adapter), c, op, threads, seconds, fixed);
        step("6 raw again", rawFastjson2Ops(), c, op, threads, seconds, fixed);
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void step(String label, LayerOps ops, Case c, Op op, int threads, int seconds,
                             Object fixed) throws Exception {
        String sample = ops.ser().apply(fixed);
        Stats s = measureOps(label, ops, c, op, threads, seconds);
        System.out.printf(Locale.ROOT,
                "WRAPSEQ step=%s tps=%.0f p50us=%d p99us=%d sample=%s%n",
                label, s.tps(), s.percentile(0.50), s.percentile(0.99), sample);
    }

    private static void printWrap(String lib, String shape, Op op, Layer layer,
                                  Stats stats, Stats raw, String tag) {
        double vsRaw = 100.0 * (stats.tps() - raw.tps()) / raw.tps();
        System.out.printf(Locale.ROOT,
                "WRAP lib=%s shape=%s op=%s layer=%s tag=%s tps=%.0f vsRawPct=%+.1f "
                        + "p50us=%d p90us=%d p99us=%d p999us=%d maxus=%d%n",
                lib, shape, op, layer, tag.isEmpty() ? "-" : tag, stats.tps(), vsRaw,
                stats.percentile(0.50), stats.percentile(0.90), stats.percentile(0.99),
                stats.percentile(0.999), stats.max());
    }

    private static String jacksonAnnotationFlag() {
        try {
            return String.valueOf(JSONFactory.class
                    .getMethod("isUseJacksonAnnotation").invoke(null));
        } catch (ReflectiveOperationException e) {
            return "unknown";
        }
    }

    private static void wrapAlloc(String shapeFilter) throws Exception {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (!(bean instanceof com.sun.management.ThreadMXBean sun)) {
            System.out.println("ALLOC unsupported");
            return;
        }
        List<Case> cases = cases();
        ObjectMapper rawJackson = rawJacksonMapper();
        JacksonJsonAdapter jacksonAdapter = new JacksonJsonAdapter();
        Fastjson2JsonAdapter fastjson2Adapter = new Fastjson2JsonAdapter();
        System.out.println("# allocated bytes per operation, single thread, by layer");
        for (Case c : cases) {
            if (!shapeFilter.equals("all") && !c.name.equals(shapeFilter)) {
                continue;
            }
            Object fixed = c.pool[0];
            // Each layer deserializes the JSON it would itself produce.
            String rawJacksonJson = rawJacksonToJson(rawJackson, fixed);
            String wrappedJacksonJson = jacksonAdapter.toJson(fixed);
            JsonHelper.setAdapter(jacksonAdapter);
            String facadeJacksonJson = JsonHelper.toJson(fixed);
            String rawFastjson2Json = JSON.toJSONString(fixed);
            String wrappedFastjson2Json = fastjson2Adapter.toJson(fixed);
            JsonHelper.setAdapter(fastjson2Adapter);
            String facadeFastjson2Json = JsonHelper.toJson(fixed);

            for (Op op : Op.values()) {
                allocLine(sun, "jackson", Layer.RAW, c, op,
                        () -> switch (op) {
                            case SERIALIZE -> rawJacksonToJson(rawJackson, fixed);
                            case DESERIALIZE -> rawJacksonFromJson(rawJackson,
                                    rawJacksonJson, c.type);
                            default -> rawJacksonFromJson(rawJackson,
                                    rawJacksonToJson(rawJackson, fixed), c.type);
                        });
                allocLine(sun, "jackson", Layer.ADAPTER, c, op,
                        () -> switch (op) {
                            case SERIALIZE -> jacksonAdapter.toJson(fixed);
                            case DESERIALIZE -> jacksonAdapter.fromJson(
                                    wrappedJacksonJson, c.type);
                            default -> jacksonAdapter.fromJson(
                                    jacksonAdapter.toJson(fixed), c.type);
                        });
                JsonHelper.setAdapter(jacksonAdapter);
                allocLine(sun, "jackson", Layer.FACADE, c, op,
                        () -> switch (op) {
                            case SERIALIZE -> JsonHelper.toJson(fixed);
                            case DESERIALIZE -> JsonHelper.fromJson(
                                    facadeJacksonJson, c.type);
                            default -> JsonHelper.fromJson(JsonHelper.toJson(fixed), c.type);
                        });
                allocLine(sun, "fastjson2", Layer.RAW, c, op,
                        () -> switch (op) {
                            case SERIALIZE -> JSON.toJSONString(fixed);
                            case DESERIALIZE -> JSON.parseObject(rawFastjson2Json, c.type);
                            default -> JSON.parseObject(JSON.toJSONString(fixed), c.type);
                        });
                allocLine(sun, "fastjson2", Layer.ADAPTER, c, op,
                        () -> switch (op) {
                            case SERIALIZE -> fastjson2Adapter.toJson(fixed);
                            case DESERIALIZE -> fastjson2Adapter.fromJson(
                                    wrappedFastjson2Json, c.type);
                            default -> fastjson2Adapter.fromJson(
                                    fastjson2Adapter.toJson(fixed), c.type);
                        });
                JsonHelper.setAdapter(fastjson2Adapter);
                allocLine(sun, "fastjson2", Layer.FACADE, c, op,
                        () -> switch (op) {
                            case SERIALIZE -> JsonHelper.toJson(fixed);
                            case DESERIALIZE -> JsonHelper.fromJson(
                                    facadeFastjson2Json, c.type);
                            default -> JsonHelper.fromJson(JsonHelper.toJson(fixed), c.type);
                        });
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void allocLine(com.sun.management.ThreadMXBean sun, String lib, Layer layer,
                                  Case c, Op op, Supplier<Object> task) {
        for (int i = 0; i < 20000; i++) {
            task.get();
        }
        int n = 20000;
        long before = sun.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < n; i++) {
            task.get();
        }
        long after = sun.getCurrentThreadAllocatedBytes();
        System.out.printf(Locale.ROOT,
                "WRAPALLOC lib=%s shape=%s op=%s layer=%s bytesPerOp=%.0f%n",
                lib, c.name, op, layer, (after - before) / (double) n);
    }

    private static void wrapCheck() {
        List<Case> cases = cases();
        ObjectMapper rawJackson = rawJacksonMapper();
        JacksonJsonAdapter jacksonAdapter = new JacksonJsonAdapter();
        Fastjson2JsonAdapter fastjson2Adapter = new Fastjson2JsonAdapter();
        System.out.println("# raw vs wrapped output equality (shape[0])");
        for (Case c : cases) {
            Object fixed = c.pool[0];
            String rawJ = rawJacksonToJson(rawJackson, fixed);
            String wrapJ = jacksonAdapter.toJson(fixed);
            JsonHelper.setAdapter(jacksonAdapter);
            String facadeJ = JsonHelper.toJson(fixed);
            String rawF = JSON.toJSONString(fixed);
            String wrapF = fastjson2Adapter.toJson(fixed);
            JsonHelper.setAdapter(fastjson2Adapter);
            String facadeF = JsonHelper.toJson(fixed);
            System.out.printf(Locale.ROOT,
                    "WRAPCHECK shape=%s jackson[raw==adapter:%s adapter==facade:%s] "
                            + "fastjson2[raw==adapter:%s adapter==facade:%s] "
                            + "jacksonAdapter==fastjson2Adapter:%s%n",
                    c.name, rawJ.equals(wrapJ), wrapJ.equals(facadeJ),
                    rawF.equals(wrapF), wrapF.equals(facadeF), wrapJ.equals(wrapF));
            if (!rawJ.equals(wrapJ)) {
                System.out.println("  jackson   raw    =" + rawJ);
                System.out.println("  jackson   wrapped=" + wrapJ);
            }
            if (!rawF.equals(wrapF)) {
                System.out.println("  fastjson2 raw    =" + rawF);
                System.out.println("  fastjson2 wrapped=" + wrapF);
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void sizes() throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        System.out.println("# JSON payload sizes of the benchmark shapes");
        for (String adapter : new String[] {"jackson", "fastjson2"}) {
            JsonHelper.setAdapterByName(adapter);
            for (Case c : cases) {
                String json = JsonHelper.toJson(c.pool[0]);
                int nodes = 0;
                for (int i = 0; i < json.length(); i++) {
                    char ch = json.charAt(i);
                    if (ch == '{' || ch == '[') nodes++;
                }
                System.out.printf(Locale.ROOT,
                        "SIZE adapter=%s shape=%s jsonBytes=%d containers=%d%n",
                        adapter, c.name, json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
                        nodes);
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void alloc() throws Exception {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (!(bean instanceof com.sun.management.ThreadMXBean sun)) {
            System.out.println("ALLOC unsupported");
            return;
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (Case c : cases) {
            c.json = JsonHelper.toJson(c.pool[0]);
        }
        System.out.println("# allocated bytes per operation (single thread)");
        for (String adapter : new String[] {"jackson", "fastjson2"}) {
            JsonHelper.setAdapterByName(adapter);
            for (Case c : cases) {
                Object fixed = c.pool[0];
                // warm up
                for (int i = 0; i < 20000; i++) {
                    JsonHelper.toJson(fixed);
                    JsonHelper.fromJson(c.json, c.type);
                }
                int n = 20000;
                long a = sun.getCurrentThreadAllocatedBytes();
                for (int i = 0; i < n; i++) {
                    String s = JsonHelper.toJson(fixed);
                    JsonHelper.fromJson(s, c.type);
                }
                long b = sun.getCurrentThreadAllocatedBytes();
                System.out.printf(Locale.ROOT,
                        "ALLOC adapter=%s shape=%s op=roundtrip bytesPerOp=%.0f%n",
                        adapter, c.name, (b - a) / (double) n);

                if (adapter.equals("fastjson2")) {
                    for (int i = 0; i < 20000; i++) {
                        Fastjson2AnnotationSupport.prepareForSerialization(fixed);
                    }
                    long p1 = sun.getCurrentThreadAllocatedBytes();
                    for (int i = 0; i < n; i++) {
                        Fastjson2AnnotationSupport.prepareForSerialization(fixed);
                    }
                    long p2 = sun.getCurrentThreadAllocatedBytes();
                    System.out.printf(Locale.ROOT,
                            "ALLOC adapter=fastjson2 shape=%s op=prepareOnly bytesPerOp=%.0f%n",
                            c.name, (p2 - p1) / (double) n);
                }
            }
        }
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void manyTypes(int total, int batch) throws Exception {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        com.example.template.common.json.adapter.JacksonJsonAdapter jackson =
                new JacksonJsonAdapter();
        com.example.template.common.json.adapter.Fastjson2JsonAdapter fastjson2 =
                new com.example.template.common.json.adapter.Fastjson2JsonAdapter();
        MemoryMXBean mem = ManagementFactory.getMemoryMXBean();

        System.out.println("MANYTYPES_START total=" + total + " batch=" + batch
                + " " + memLine(mem) + " caches=" + cacheSizes());
        for (int i = 0; i < total; i++) {
            byte[] bytes = new ByteBuddy()
                    .subclass(Object.class)
                    .name("com.example.template.common.json.bench.Dyn"
                            + String.format(Locale.ROOT, "%05d", i))
                    .defineField("value", String.class, Visibility.PUBLIC)
                    .annotateField(AnnotationDescription.Builder.ofType(JsonName.class)
                            .define("value", "v").build())
                    .make()
                    .getBytes();
            Class<?> type = lookup.defineClass(bytes);
            Object instance = type.getDeclaredConstructor().newInstance();
            type.getField("value").set(instance, "value-" + i);

            JsonHelper.setAdapter(jackson);
            String json = JsonHelper.toJson(instance);
            Object back = JsonHelper.fromJson(json, type);

            JsonHelper.setAdapter(fastjson2);
            String json2 = JsonHelper.toJson(instance);
            Object back2 = JsonHelper.fromJson(json2, type);

            if (back == null || back2 == null) {
                throw new IllegalStateException("Deserialization returned null for " + type);
            }
            if ((i + 1) % batch == 0) {
                System.gc();
                Thread.sleep(200);
                System.out.println("MANYTYPES n=" + (i + 1) + " " + memLine(mem)
                        + " caches=" + cacheSizes());
            }
        }
        System.gc();
        Thread.sleep(500);
        System.out.println("MANYTYPES_END " + memLine(mem) + " caches=" + cacheSizes());

        // Hot-path stability check after the type population grew.
        JsonHelper.setAdapter(jackson);
        Case user = cases().get(1);
        user.json = JsonHelper.toJson(user.pool[0]);
        Stats jacksonStats = runPhase(user, Op.ROUNDTRIP, 8, 3, true);
        line("POST_TYPES", "jackson", "user", "ROUNDTRIP", 8, jacksonStats);
        JsonHelper.setAdapter(fastjson2);
        Stats f2Stats = runPhase(user, Op.ROUNDTRIP, 8, 3, true);
        line("POST_TYPES", "fastjson2", "user", "ROUNDTRIP", 8, f2Stats);
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static String memLine(MemoryMXBean mem) {
        long heap = mem.getHeapMemoryUsage().getUsed() >> 20;
        long nonHeap = mem.getNonHeapMemoryUsage().getUsed() >> 20;
        return "heapMB=" + heap + " nonHeapMB=" + nonHeap;
    }

    // ------------------------------------------------------------
    // Overhead: isolate fastjson2 per-call graph walk, and toList type build
    // ------------------------------------------------------------
    private static void overhead() throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (Case c : cases) {
            c.json = JsonHelper.toJson(c.pool[0]);
        }
        Case user = cases.stream().filter(x -> x.name.equals("user")).findFirst().orElseThrow();
        Case nested = cases.stream().filter(x -> x.name.equals("nested")).findFirst().orElseThrow();
        Case big = cases.stream().filter(x -> x.name.equals("large")).findFirst().orElseThrow();

        System.out.println("# fastjson2 per-call annotation-discovery cost (8 threads, 4s each)");
        JsonHelper.setAdapterByName("fastjson2");
        for (Case c : new Case[] {user, nested, big}) {
            // Ensure wrappers are registered before measuring.
            for (Object o : c.pool) JsonHelper.toJson(o);
            int idx = 0;
            Object fixed = c.pool[0];
            Stats prepare = runTask("prepare-" + c.name,
                    () -> Fastjson2AnnotationSupport.prepareForSerialization(fixed), 8, 4);
            Stats raw = runTask("raw-json-" + c.name,
                    () -> JSON.toJSONString(fixed), 8, 4);
            Stats full = runTask("helper-" + c.name,
                    () -> JsonHelper.toJson(fixed), 8, 4);
            line2("OVERHEAD", "fastjson2", c.name, "prepare", prepare);
            line2("OVERHEAD", "fastjson2", c.name, "raw", raw);
            line2("OVERHEAD", "fastjson2", c.name, "full", full);
        }

        System.out.println("# Jackson toList vs fromJson type construction (8 threads, 4s each)");
        JsonHelper.setAdapterByName("jackson");
        String json = JsonHelper.toJson(user.pool);
        Stats from = runTask("jackson-fromJson", () -> JsonHelper.fromJson(json,
                new com.example.template.common.json.TypeReference<List<User>>() {}), 8, 4);
        Stats list = runTask("jackson-toList", () -> JsonHelper.toList(json, User.class), 8, 4);
        line2("OVERHEAD", "jackson", "userList", "fromJson-TypeRef", from);
        line2("OVERHEAD", "jackson", "userList", "toList-Class", list);

        JsonHelper.setAdapterByName("fastjson2");
        Stats fFrom = runTask("fastjson2-fromJson", () -> JsonHelper.fromJson(json,
                new com.example.template.common.json.TypeReference<List<User>>() {}), 8, 4);
        Stats fList = runTask("fastjson2-toList", () -> JsonHelper.toList(json, User.class), 8, 4);
        line2("OVERHEAD", "fastjson2", "userList", "fromJson-TypeRef", fFrom);
        line2("OVERHEAD", "fastjson2", "userList", "toList-Class", fList);

        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    // ------------------------------------------------------------
    // Sustained rate-limited run with memory sampling
    // ------------------------------------------------------------

    private static void sustain(String adapter, String shape, int seconds, int targetTps)
            throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        for (Case c : cases) {
            c.json = JsonHelper.toJson(c.pool[0]);
        }
        Case c = cases.stream().filter(x -> x.name.equals(shape)).findFirst().orElseThrow();
        JsonHelper.setAdapterByName(adapter);
        // Warm up (also performs lazy wrapper registration away from the measured window).
        runPhase(c, Op.ROUNDTRIP, 8, 4, false);

        System.out.println("SUSTAIN_START adapter=" + adapter + " shape=" + shape
                + " seconds=" + seconds + " targetTps=" + targetTps
                + " heapMaxMB=" + (Runtime.getRuntime().maxMemory() >> 20)
                + " caches=" + cacheSizes());

        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        List<GarbageCollectorMXBean> gcs = ManagementFactory.getGarbageCollectorMXBeans();
        long gcCount0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
        long gcTime0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
        long used0 = memory.getHeapMemoryUsage().getUsed();

        Sampler sampler = new Sampler(seconds, memory, gcs);
        Thread samplerThread = new Thread(sampler, "heap-sampler");
        samplerThread.setDaemon(true);
        samplerThread.start();

        long start = System.nanoTime();
        long end = start + seconds * 1_000_000_000L;
        long intervalNanos = 1_000_000_000L / Math.max(1, targetTps);
        AtomicLong seq = new AtomicLong();
        AtomicLong ops = new AtomicLong();
        AtomicLong sink = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        Thread[] workers = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            final int id = t;
            workers[t] = new Thread(() -> {
                int idx = id;
                int n = c.pool.length;
                long local = 0;
                long localSink = 0;
                long lastCheck = start;
                ready.countDown();
                try {
                    go.await();
                    while (true) {
                        long now = System.nanoTime();
                        if (now - lastCheck > 1_000_000_000L) {
                            lastCheck = now;
                            if (now >= end) break;
                        }
                        long ticket = seq.getAndIncrement();
                        long due = start + ticket * intervalNanos;
                        long wait = due - System.nanoTime();
                        if (wait > 0) {
                            LockSupport.parkNanos(wait);
                        }
                        Object input = c.pool[(idx++) % n];
                        String s = JsonHelper.toJson(input);
                        Object r = JsonHelper.fromJson(s, c.type);
                        localSink += (r == null ? 0 : r.hashCode());
                        local++;
                        if (System.nanoTime() >= end) break;
                    }
                    ops.addAndGet(local);
                    sink.addAndGet(localSink);
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                }
            }, "sustain-" + t);
            workers[t].start();
        }
        ready.await();
        go.countDown();
        for (Thread w : workers) w.join();
        long elapsed = System.nanoTime() - start;
        sampler.stop = true;
        samplerThread.join(3000);

        if (failure.get() != null) {
            failure.get().printStackTrace(System.out);
        }

        long gcCount1 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
        long gcTime1 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
        long used1 = memory.getHeapMemoryUsage().getUsed();

        // Force a couple of GCs to get a stable post-run live-set estimate.
        for (int i = 0; i < 3; i++) {
            System.gc();
            Thread.sleep(300);
        }
        long usedAfterGc = memory.getHeapMemoryUsage().getUsed();

        double tps = ops.get() / (elapsed / 1e9);
        System.out.printf(Locale.ROOT,
                "SUSTAIN_END adapter=%s shape=%s ops=%d elapsed=%.2fs tps=%.0f "
                        + "targetTps=%d achievedPct=%.1f gcCount=%d gcTimeMs=%d "
                        + "heapUsedStartMB=%d heapUsedEndMB=%d heapUsedAfterGcMB=%d "
                        + "heapMaxMB=%d errors=%s caches=%s sink=%d%n",
                adapter, shape, ops.get(), elapsed / 1e9, tps, targetTps,
                100.0 * tps / targetTps,
                gcCount1 - gcCount0, gcTime1 - gcTime0,
                used0 >> 20, used1 >> 20, usedAfterGc >> 20,
                Runtime.getRuntime().maxMemory() >> 20,
                failure.get() == null ? "none" : failure.get().getClass().getSimpleName(),
                cacheSizes(), sink.get());
        System.out.println("SAMPLES " + sampler.samples);
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static void sustainMix(String adapter, int seconds, int targetTps)
            throws Exception {
        JsonHelper.setAdapter(new JacksonJsonAdapter());
        List<Case> cases = cases();
        List<Slot> slots = new ArrayList<>();
        for (Case c : cases) {
            if (c.name.equals("large")) {
                // The 50x-nested payload cannot reach 100k TPS; it is measured separately.
                continue;
            }
            for (Object o : c.pool) {
                slots.add(new Slot(o, c.type, JsonHelper.toJson(o)));
            }
        }
        JsonHelper.setAdapterByName(adapter);
        // Warm every type so registration is outside the measured window.
        for (Slot slot : slots) {
            String s = JsonHelper.toJson(slot.obj);
            JsonHelper.fromJson(s, slot.type);
        }

        System.out.println("MIX_START adapter=" + adapter + " seconds=" + seconds
                + " targetTps=" + targetTps + " types=" + cases.size()
                + " instances=" + slots.size() + " heapMaxMB="
                + (Runtime.getRuntime().maxMemory() >> 20) + " caches=" + cacheSizes());

        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        List<GarbageCollectorMXBean> gcs = ManagementFactory.getGarbageCollectorMXBeans();
        long gcCount0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
        long gcTime0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
        long used0 = memory.getHeapMemoryUsage().getUsed();
        Sampler sampler = new Sampler(seconds, memory, gcs);
        Thread samplerThread = new Thread(sampler, "heap-sampler");
        samplerThread.setDaemon(true);
        samplerThread.start();

        long start = System.nanoTime();
        long end = start + seconds * 1_000_000_000L;
        long intervalNanos = 1_000_000_000L / Math.max(1, targetTps);
        AtomicLong seq = new AtomicLong();
        AtomicLong ops = new AtomicLong();
        AtomicLong sink = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        Thread[] workers = new Thread[threads];
        int size = slots.size();
        for (int t = 0; t < threads; t++) {
            final int id = t;
            workers[t] = new Thread(() -> {
                int idx = id;
                long local = 0;
                long localSink = 0;
                long lastCheck = start;
                ready.countDown();
                try {
                    go.await();
                    while (true) {
                        long now = System.nanoTime();
                        if (now - lastCheck > 1_000_000_000L) {
                            lastCheck = now;
                            if (now >= end) break;
                        }
                        long ticket = seq.getAndIncrement();
                        long due = start + ticket * intervalNanos;
                        long wait = due - System.nanoTime();
                        if (wait > 0) LockSupport.parkNanos(wait);
                        Slot slot = slots.get(Math.floorMod(idx++, size));
                        String s = JsonHelper.toJson(slot.obj);
                        Object r = JsonHelper.fromJson(s, slot.type);
                        localSink += r == null ? 0 : r.hashCode();
                        local++;
                        if (System.nanoTime() >= end) break;
                    }
                    ops.addAndGet(local);
                    sink.addAndGet(localSink);
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                }
            }, "mix-" + t);
            workers[t].start();
        }
        ready.await();
        go.countDown();
        for (Thread w : workers) w.join();
        long elapsed = System.nanoTime() - start;
        sampler.stop = true;
        samplerThread.join(3000);
        if (failure.get() != null) failure.get().printStackTrace(System.out);

        long gcCount1 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
        long gcTime1 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
        long used1 = memory.getHeapMemoryUsage().getUsed();
        for (int i = 0; i < 3; i++) {
            System.gc();
            Thread.sleep(300);
        }
        long usedAfterGc = memory.getHeapMemoryUsage().getUsed();
        double tps = ops.get() / (elapsed / 1e9);
        System.out.printf(Locale.ROOT,
                "MIX_END adapter=%s ops=%d elapsed=%.2fs tps=%.0f targetTps=%d achievedPct=%.1f "
                        + "gcCount=%d gcTimeMs=%d heapUsedStartMB=%d heapUsedEndMB=%d "
                        + "heapUsedAfterGcMB=%d heapMaxMB=%d errors=%s caches=%s sink=%d%n",
                adapter, ops.get(), elapsed / 1e9, tps, targetTps, 100.0 * tps / targetTps,
                gcCount1 - gcCount0, gcTime1 - gcTime0, used0 >> 20, used1 >> 20,
                usedAfterGc >> 20, Runtime.getRuntime().maxMemory() >> 20,
                failure.get() == null ? "none" : failure.get().getClass().getSimpleName(),
                cacheSizes(), sink.get());
        System.out.println("SAMPLES " + sampler.samples);
        JsonHelper.setAdapter(new JacksonJsonAdapter());
    }

    private static final class Slot {
        final Object obj;
        final Class<?> type;
        final String json;

        Slot(Object obj, Class<?> type, String json) {
            this.obj = obj;
            this.type = type;
            this.json = json;
        }
    }

    private static final class Sampler implements Runnable {
        final int seconds;
        final MemoryMXBean memory;
        final List<GarbageCollectorMXBean> gcs;
        final StringBuilder samples = new StringBuilder();
        volatile boolean stop;

        Sampler(int seconds, MemoryMXBean memory, List<GarbageCollectorMXBean> gcs) {
            this.seconds = seconds;
            this.memory = memory;
            this.gcs = gcs;
        }

        @Override
        public void run() {
            long start = System.nanoTime();
            long lastGc = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
            while (!stop) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
                long used = memory.getHeapMemoryUsage().getUsed() >> 20;
                long gc = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
                long t = (System.nanoTime() - start) / 1_000_000_000L;
                samples.append(t).append('s').append('=').append(used).append("MB/gc+")
                        .append(gc - lastGc).append(' ');
                lastGc = gc;
            }
        }
    }

    // ------------------------------------------------------------
    // Concurrent cold start (lazy wrapper registration under contention)
    // ------------------------------------------------------------

    private static void coldStart() throws Exception {
        int errors = 0;
        String[] expected = new String[3];
        for (int round = 0; round < 3; round++) {
            JsonHelper.setAdapterByName("fastjson2");
            Object value = switch (round) {
                case 0 -> new ColdOne();
                case 1 -> new ColdTwo();
                default -> new ColdThree();
            };
            String expectedJson = JsonHelper.toJson(value);
            JsonHelper.setAdapter(new JacksonJsonAdapter());
            expected[round] = expectedJson;

            // Fresh fastjson2 adapter: no warm coding/registration.
            JsonHelper.setAdapterByName("fastjson2");
            int threads = 8;
            CountDownLatch go = new CountDownLatch(1);
            AtomicReference<Throwable> failure = new AtomicReference<>();
            AtomicReference<String> mismatch = new AtomicReference<>();
            Thread[] ts = new Thread[threads];
            for (int t = 0; t < threads; t++) {
                ts[t] = new Thread(() -> {
                    try {
                        go.await();
                        for (int i = 0; i < 2000; i++) {
                            String json = JsonHelper.toJson(value);
                            if (!expectedJson.equals(json) && mismatch.get() == null) {
                                mismatch.set(json);
                            }
                        }
                    } catch (Throwable e) {
                        failure.compareAndSet(null, e);
                    }
                });
                ts[t].start();
            }
            go.countDown();
            for (Thread t : ts) t.join();
            if (failure.get() != null) {
                errors++;
                System.out.println("COLDSTART round=" + round + " ERROR "
                        + failure.get());
            }
            if (mismatch.get() != null) {
                errors++;
                System.out.println("COLDSTART round=" + round + " MISMATCH " + mismatch.get());
            }
            System.out.println("COLDSTART round=" + round + " class="
                    + value.getClass().getSimpleName() + " errors=" + errors);
        }
        System.out.println("COLDSTART totalErrors=" + errors);
    }

    // ------------------------------------------------------------
    // Measurement primitives
    // ------------------------------------------------------------

    private enum Op { SERIALIZE, DESERIALIZE, ROUNDTRIP }

    private static Stats runPhase(Case c, Op op, int threads, int seconds, boolean print)
            throws InterruptedException {
        Stats s = measure(c, op, threads, seconds);
        if (print) {
            // Caller prints.
        }
        return s;
    }

    private static Stats measure(Case c, Op op, int threads, int seconds)
            throws InterruptedException {
        long start = System.nanoTime();
        long end = start + seconds * 1_000_000_000L;
        Worker[] workers = new Worker[threads];
        Thread[] ts = new Thread[threads];
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int t = 0; t < threads; t++) {
            Worker w = new Worker(c, op, end, t, ready, go, failure);
            workers[t] = w;
            ts[t] = new Thread(w, "bench-" + t);
            ts[t].start();
        }
        ready.await();
        go.countDown();
        for (Thread t : ts) t.join();
        long elapsed = System.nanoTime() - start;
        if (failure.get() != null) {
            throw new RuntimeException(failure.get());
        }
        long ops = 0;
        long[] hist = new long[HIST];
        long sink = 0;
        for (Worker w : workers) {
            ops += w.ops;
            sink += w.sink;
            for (int i = 0; i < HIST; i++) hist[i] += w.hist[i];
        }
        return new Stats(ops, elapsed, hist, sink, failure.get());
    }

    private static final class Worker implements Runnable {
        final Case c;
        final Op op;
        final long end;
        final int id;
        final CountDownLatch ready;
        final CountDownLatch go;
        final AtomicReference<Throwable> failure;
        volatile long ops;
        volatile long sink;
        final long[] hist = new long[HIST];

        Worker(Case c, Op op, long end, int id, CountDownLatch ready, CountDownLatch go,
               AtomicReference<Throwable> failure) {
            this.c = c;
            this.op = op;
            this.end = end;
            this.id = id;
            this.ready = ready;
            this.go = go;
            this.failure = failure;
        }

        @Override
        public void run() {
            int idx = id;
            int n = c.pool.length;
            long local = 0;
            long localSink = 0;
            ready.countDown();
            try {
                go.await();
                while (true) {
                    for (int k = 0; k < 32; k++) {
                        Object input = c.pool[Math.floorMod(idx++, n)];
                        long t0 = System.nanoTime();
                        Object result;
                        switch (op) {
                            case SERIALIZE -> result = JsonHelper.toJson(input);
                            case DESERIALIZE -> result = JsonHelper.fromJson(c.json, c.type);
                            default -> {
                                String json = JsonHelper.toJson(input);
                                result = JsonHelper.fromJson(json, c.type);
                            }
                        }
                        long dt = System.nanoTime() - t0;
                        if ((local & 7) == 0) {
                            hist[bucket(dt)]++;
                        }
                        localSink += result == null ? 0 : result.hashCode();
                        local++;
                    }
                    if (System.nanoTime() >= end) break;
                }
            } catch (Throwable e) {
                failure.compareAndSet(null, e);
            }
            ops = local;
            sink = localSink;
        }
    }

    private static Stats runTask(String name, Runnable task, int threads, int seconds)
            throws InterruptedException {
        long start = System.nanoTime();
        long end = start + seconds * 1_000_000_000L;
        TaskWorker[] workers = new TaskWorker[threads];
        Thread[] ts = new Thread[threads];
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int t = 0; t < threads; t++) {
            TaskWorker w = new TaskWorker(task, end, t, ready, go, failure);
            workers[t] = w;
            ts[t] = new Thread(w, name + "-" + t);
            ts[t].start();
        }
        ready.await();
        go.countDown();
        for (Thread t : ts) t.join();
        long elapsed = System.nanoTime() - start;
        if (failure.get() != null) throw new RuntimeException(failure.get());
        long ops = 0;
        long[] hist = new long[HIST];
        long sink = 0;
        for (TaskWorker w : workers) {
            ops += w.ops;
            sink += w.sink;
            for (int i = 0; i < HIST; i++) hist[i] += w.hist[i];
        }
        return new Stats(ops, elapsed, hist, sink, null);
    }

    private static final class TaskWorker implements Runnable {
        final Runnable task;
        final long end;
        final int id;
        final CountDownLatch ready;
        final CountDownLatch go;
        final AtomicReference<Throwable> failure;
        volatile long ops;
        volatile long sink;
        final long[] hist = new long[HIST];

        TaskWorker(Runnable task, long end, int id, CountDownLatch ready, CountDownLatch go,
                   AtomicReference<Throwable> failure) {
            this.task = task;
            this.end = end;
            this.id = id;
            this.ready = ready;
            this.go = go;
            this.failure = failure;
        }

        @Override
        public void run() {
            long local = 0;
            long localSink = 0;
            ready.countDown();
            try {
                go.await();
                while (true) {
                    for (int k = 0; k < 32; k++) {
                        long t0 = System.nanoTime();
                        task.run();
                        long dt = System.nanoTime() - t0;
                        if ((local & 7) == 0) hist[bucket(dt)]++;
                        localSink += id;
                        local++;
                    }
                    if (System.nanoTime() >= end) break;
                }
            } catch (Throwable e) {
                failure.compareAndSet(null, e);
            }
            ops = local;
            sink = localSink;
        }
    }

    private static Stats runValue(String name, Supplier<Object> task, int threads, int seconds)
            throws InterruptedException {
        long start = System.nanoTime();
        long end = start + seconds * 1_000_000_000L;
        ValueWorker[] workers = new ValueWorker[threads];
        Thread[] ts = new Thread[threads];
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int t = 0; t < threads; t++) {
            ValueWorker w = new ValueWorker(task, end, t, ready, go, failure);
            workers[t] = w;
            ts[t] = new Thread(w, name + "-" + t);
            ts[t].start();
        }
        ready.await();
        go.countDown();
        for (Thread t : ts) t.join();
        long elapsed = System.nanoTime() - start;
        if (failure.get() != null) throw new RuntimeException(failure.get());
        long ops = 0;
        long[] hist = new long[HIST];
        long sink = 0;
        for (ValueWorker w : workers) {
            ops += w.ops;
            sink += w.sink;
            for (int i = 0; i < HIST; i++) hist[i] += w.hist[i];
        }
        return new Stats(ops, elapsed, hist, sink, null);
    }

    private static final class ValueWorker implements Runnable {
        final Supplier<Object> task;
        final long end;
        final int id;
        final CountDownLatch ready;
        final CountDownLatch go;
        final AtomicReference<Throwable> failure;
        volatile long ops;
        volatile long sink;
        final long[] hist = new long[HIST];

        ValueWorker(Supplier<Object> task, long end, int id, CountDownLatch ready,
                    CountDownLatch go, AtomicReference<Throwable> failure) {
            this.task = task;
            this.end = end;
            this.id = id;
            this.ready = ready;
            this.go = go;
            this.failure = failure;
        }

        @Override
        public void run() {
            long local = 0;
            long localSink = 0;
            ready.countDown();
            try {
                go.await();
                while (true) {
                    for (int k = 0; k < 32; k++) {
                        long t0 = System.nanoTime();
                        Object result = task.get();
                        long dt = System.nanoTime() - t0;
                        if ((local & 7) == 0) hist[bucket(dt)]++;
                        localSink += result == null ? 0 : result.hashCode();
                        local++;
                    }
                    if (System.nanoTime() >= end) break;
                }
            } catch (Throwable e) {
                failure.compareAndSet(null, e);
            }
            ops = local;
            sink = localSink;
        }
    }

    private static final class Stats {
        final long ops;
        final long elapsedNanos;
        final long[] hist;
        final long sink;
        final Throwable failure;

        Stats(long ops, long elapsedNanos, long[] hist, long sink, Throwable failure) {
            this.ops = ops;
            this.elapsedNanos = elapsedNanos;
            this.hist = hist;
            this.sink = sink;
            this.failure = failure;
        }

        double tps() {
            return ops / (elapsedNanos / 1e9);
        }

        long percentile(double p) {
            long total = 0;
            for (long v : hist) total += v;
            if (total == 0) return 0;
            long target = (long) Math.ceil(p * total);
            long cum = 0;
            for (int i = 0; i < hist.length; i++) {
                cum += hist[i];
                if (cum >= target) return bucketLowerUs(i);
            }
            return bucketLowerUs(hist.length - 1);
        }

        long max() {
            for (int i = hist.length - 1; i >= 0; i--) {
                if (hist[i] > 0) return bucketLowerUs(i);
            }
            return 0;
        }
    }

    private static void line(String tag, String adapter, String shape, String op,
                             int threads, Stats s) {
        System.out.printf(Locale.ROOT,
                "%s adapter=%s shape=%s op=%s threads=%d ops=%d tps=%.0f "
                        + "p50us=%d p90us=%d p99us=%d p999us=%d maxus=%d errors=%s%n",
                tag, adapter, shape, op, threads, s.ops, s.tps(),
                s.percentile(0.50), s.percentile(0.90), s.percentile(0.99),
                s.percentile(0.999), s.max(), s.failure == null ? "none" : s.failure);
    }

    private static void line2(String tag, String adapter, String shape, String op, Stats s) {
        System.out.printf(Locale.ROOT,
                "%s adapter=%s shape=%s op=%s ops=%d tps=%.0f "
                        + "p50us=%d p90us=%d p99us=%d p999us=%d maxus=%d%n",
                tag, adapter, shape, op, s.ops, s.tps(),
                s.percentile(0.50), s.percentile(0.90), s.percentile(0.99),
                s.percentile(0.999), s.max());
    }

    private static void line3(String tag, String adapter, String shape, String op,
                              int threads, Stats s) {
        System.out.printf(Locale.ROOT,
                "%s adapter=%s shape=%s op=%s threads=%d ops=%d tps=%.0f "
                        + "p50us=%d p90us=%d p99us=%d p999us=%d maxus=%d%n",
                tag, adapter, shape, op, threads, s.ops, s.tps(),
                s.percentile(0.50), s.percentile(0.90), s.percentile(0.99),
                s.percentile(0.999), s.max());
    }

    private static int bucket(long nanos) {
        long us = nanos / 1000;
        if (us < 2048) return (int) us;
        return (int) Math.min(2048 + (us >> 11), HIST - 1);
    }

    private static long bucketLowerUs(int index) {
        if (index < 2048) return index;
        return (long) (index - 2048) << 11;
    }

    // ------------------------------------------------------------
    // Cache introspection
    // ------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static String cacheSizes() {
        try {
            Field cacheField = JsonMetadata.class.getDeclaredField("CACHE");
            cacheField.setAccessible(true);
            Map<Class<?>, ?> cache = (Map<Class<?>, ?>) cacheField.get(null);
            Field w = Fastjson2AnnotationSupport.class.getDeclaredField("REGISTERED_WRITERS");
            Field r = Fastjson2AnnotationSupport.class.getDeclaredField("REGISTERED_READERS");
            Field s = Fastjson2AnnotationSupport.class.getDeclaredField("SETTLED_CLASSES");
            Field v = Fastjson2AnnotationSupport.class.getDeclaredField("VALUE_FIELDS");
            w.setAccessible(true);
            r.setAccessible(true);
            s.setAccessible(true);
            v.setAccessible(true);
            return "metadata=" + cache.size()
                    + ",writers=" + ((java.util.Set<?>) w.get(null)).size()
                    + ",readers=" + ((java.util.Set<?>) r.get(null)).size()
                    + ",settled=" + ((java.util.Set<?>) s.get(null)).size()
                    + ",valueFieldPlans=" + ((Map<?, ?>) v.get(null)).size();
        } catch (ReflectiveOperationException e) {
            return "unknown";
        }
    }

    // ------------------------------------------------------------
    // Shapes
    // ------------------------------------------------------------

    private static final int POOL = 128;

    private static List<Case> cases() {
        List<Case> list = new ArrayList<>();
        list.add(new Case("flat", Flat.class, pool(JsonBench::flat)));
        list.add(new Case("user", User.class, pool(JsonBench::user)));
        list.add(new Case("nested", Nested.class, pool(JsonBench::nested)));
        list.add(new Case("large", Large.class, pool(JsonBench::large)));
        list.add(new Case("map", Map.class, pool(JsonBench::map)));
        list.add(new Case("record", Rec.class, pool(JsonBench::rec)));
        return list;
    }

    private static Object[] pool(IntFunction<Object> factory) {
        Object[] pool = new Object[POOL];
        for (int i = 0; i < POOL; i++) pool[i] = factory.apply(i);
        return pool;
    }

    private static Flat flat(int i) {
        Flat f = new Flat();
        f.id = i;
        f.timestamp = 1767225600000L + i;
        f.name = "name-" + i;
        f.active = (i & 1) == 0;
        f.score = i * 1.25;
        return f;
    }

    private static User user(int i) {
        User u = new User();
        u.id = i;
        u.name = "user-" + i;
        u.password = "secret-" + i;
        u.code = "Code" + i;
        u.createdAt = BASE.plusSeconds(i);
        Address a = new Address();
        a.city = "city-" + (i % 7);
        a.street = "street-" + i;
        u.address = a;
        u.tags = List.of("tag" + (i % 3), "tag" + (i % 5));
        return u;
    }

    private static Nested nested(int i) {
        Nested n = new Nested();
        n.id = i;
        n.name = "nested-" + i;
        Order o1 = order(i * 2);
        Order o2 = order(i * 2 + 1);
        n.orders = List.of(o1, o2);
        return n;
    }

    private static Order order(int i) {
        Order o = new Order();
        o.orderNo = "ORD-" + i;
        o.amount = new BigDecimal("1234.50").add(BigDecimal.valueOf(i));
        List<Item> items = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            Item it = new Item();
            it.sku = "SKU-" + (i * 10 + k);
            it.quantity = k + 1;
            items.add(it);
        }
        o.items = items;
        return o;
    }

    private static Large large(int i) {
        Large l = new Large();
        l.batchId = "batch-" + i;
        List<Nested> list = new ArrayList<>();
        for (int k = 0; k < 50; k++) list.add(nested(i * 100 + k));
        l.items = list;
        return l;
    }

    private static Map<String, Object> map(int i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i);
        m.put("name", "map-" + i);
        m.put("active", (i & 1) == 0);
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("city", "city-" + (i % 7));
        inner.put("tags", List.of("a", "b", "c"));
        m.put("address", inner);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int k = 0; k < 5; k++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("k", k);
            row.put("v", "value-" + k);
            rows.add(row);
        }
        m.put("rows", rows);
        return m;
    }

    private static Rec rec(int i) {
        return new Rec("rec-" + i, "secret-" + i, LocalDate.of(1990, 1, 1).plusDays(i));
    }

    private static final class Case {
        final String name;
        final Class<?> type;
        final Object[] pool;
        volatile String json;

        Case(String name, Class<?> type, Object[] pool) {
            this.name = name;
            this.type = type;
            this.pool = pool;
        }
    }

    public static class Flat {
        public int id;
        public long timestamp;
        public String name;
        public boolean active;
        public double score;
    }

    public static class User {
        public long id;
        @JsonName("user_name")
        public String name;
        @JsonIgnore
        public String password;
        @JsonUsing(serializer = Upper.class, deserializer = Lower.class)
        public String code;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        public LocalDateTime createdAt;
        public Address address;
        public List<String> tags;
    }

    public static class Address {
        public String city;
        public String street;
    }

    public static class Nested {
        public long id;
        public String name;
        public List<Order> orders;
    }

    public static class Order {
        public String orderNo;
        public BigDecimal amount;
        public List<Item> items;
    }

    public static class Item {
        public String sku;
        public int quantity;
    }

    public static class Large {
        public String batchId;
        public List<Nested> items;
    }

    public record Rec(
            @JsonName("n") String name,
            @JsonIgnore String secret,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate birthday) {
    }

    public static class Upper implements JsonFieldSerializer<String> {
        @Override
        public Object serialize(String value) {
            return value == null ? null : value.toUpperCase(Locale.ROOT);
        }
    }

    public static class Lower implements JsonFieldDeserializer<String> {
        @Override
        public String deserialize(Object value) {
            return value == null ? null : value.toString().toLowerCase(Locale.ROOT);
        }
    }

    // Fresh types for concurrent cold-start registration tests.
    public static class ColdOne {
        @JsonName("v1")
        public String value = "one";
    }

    public static class ColdTwo {
        @JsonFormat(pattern = "#,##0.00")
        public BigDecimal amount = new BigDecimal("12.34");
    }

    public static class ColdThree {
        @JsonUsing(serializer = Upper.class, deserializer = Lower.class)
        public String code = "abc";
    }
}
