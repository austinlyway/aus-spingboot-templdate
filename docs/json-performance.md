# JSON component — measured performance and memory behaviour

Everything in this document was produced by
`spring-boot-template-common/src/test/java/com/example/template/common/json/bench/JsonBench.java`,
which calls the production `JsonHelper` / annotation bridge (no mocks, no stubs).
Numbers are point measurements on one machine; treat them as relative
comparisons, not as a capacity guarantee.

## Environment

| Item | Value |
| --- | --- |
| CPU | Intel Core i9-14900K, 8 cores (benchmark uses up to 8 threads) |
| RAM | 15 GiB |
| OS | Ubuntu 26.04.1 LTS |
| JDK | Temurin 21.0.12.1+1, `-XX:+UseG1GC` |
| Jackson / fastjson2 | versions resolved by `spring-boot-template-common/pom.xml` |

Benchmark payloads (all with project annotations where noted):

| Shape | JSON size | Containers | Notes |
| --- | --- | --- | --- |
| `flat` | 76 B | 1 | 5 scalar fields |
| `record` | 37 B | 1 | Java record, `@JsonName` + `@JsonIgnore` + `@JsonFormat` |
| `user` | 149 B | 3 | `@JsonName`, `@JsonIgnore`, `@JsonUsing`, `@JsonFormat`, nested object, list |
| `map` | 205 B | 9 | `LinkedHashMap` graph |
| `nested` | 367 B | 14 | 2 orders × 4 items, `BigDecimal` |
| `large` | 19 157 B | 702 | 50 × `nested` |

## 1. Throughput and latency (8 threads, 4 s per cell, per-cell warmup)

`MATRIX adapter=<a> shape=<s> op=<o> threads=8 ... tps=... p50us=... p99us=...`
Before = original implementation, After = final implementation after the fixes in §12.

| Adapter | Shape | Op | Before (TPS) | After (TPS) | × | After p99 | After p99.9 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| jackson | flat | SERIALIZE | 28.93 M | 28.86 M | 1.00 | 0 µs | 1 µs |
| jackson | flat | DESERIALIZE | 13.36 M | 16.54 M | 1.24 | 1 µs | 2 µs |
| jackson | flat | ROUNDTRIP | 9.43 M | 10.40 M | 1.10 | 1 µs | 6 µs |
| jackson | user | SERIALIZE | 16.79 M | 17.36 M | 1.03 | 0 µs | 2 µs |
| jackson | user | DESERIALIZE | 7.44 M | 8.49 M | 1.14 | 1 µs | 7 µs |
| jackson | user | ROUNDTRIP | 4.76 M | 5.71 M | 1.20 | 2 µs | 9 µs |
| jackson | nested | SERIALIZE | 9.60 M | 11.96 M | 1.25 | 1 µs | 5 µs |
| jackson | nested | DESERIALIZE | 4.92 M | 5.71 M | 1.16 | 2 µs | 8 µs |
| jackson | nested | ROUNDTRIP | 3.14 M | 3.34 M | 1.06 | 4 µs | 15 µs |
| jackson | large | SERIALIZE | 0.233 M | 0.259 M | 1.11 | 52 µs | 203 µs |
| jackson | large | DESERIALIZE | 0.116 M | 0.126 M | 1.08 | 99 µs | 588 µs |
| jackson | large | ROUNDTRIP | 0.075 M | 0.087 M | 1.15 | 162 µs | 1 032 µs |
| jackson | map | SERIALIZE | 11.36 M | 14.42 M | 1.27 | 0 µs | 4 µs |
| jackson | map | DESERIALIZE | 5.94 M | 6.16 M | 1.04 | 2 µs | 9 µs |
| jackson | map | ROUNDTRIP | 3.95 M | 4.04 M | 1.02 | 3 µs | 11 µs |
| jackson | record | SERIALIZE | 32.81 M | 34.39 M | 1.05 | 0 µs | 1 µs |
| jackson | record | DESERIALIZE | 13.14 M | 14.95 M | 1.14 | 1 µs | 5 µs |
| jackson | record | ROUNDTRIP | 9.19 M | 10.52 M | 1.14 | 1 µs | 7 µs |
| fastjson2 | flat | SERIALIZE | 15.22 M | 37.72 M | 2.48 | 1 µs | 2 µs |
| fastjson2 | flat | DESERIALIZE | 50.95 M | 64.03 M | 1.26 | 0 µs | 0 µs |
| fastjson2 | flat | ROUNDTRIP | 13.38 M | 23.21 M | 1.73 | 1 µs | 3 µs |
| fastjson2 | user | SERIALIZE | 4.27 M | 11.23 M | 2.63 | 2 µs | 6 µs |
| fastjson2 | user | DESERIALIZE | 3.78 M | 6.85 M | 1.81 | 2 µs | 9 µs |
| fastjson2 | user | ROUNDTRIP | 1.92 M | 3.81 M | 1.98 | 4 µs | 14 µs |
| fastjson2 | nested | SERIALIZE | 0.832 M | 18.97 M | **22.81** | 1 µs | 2 µs |
| fastjson2 | nested | DESERIALIZE | 12.00 M | 19.25 M | 1.60 | 0 µs | 2 µs |
| fastjson2 | nested | ROUNDTRIP | 0.765 M | 7.38 M | **9.65** | 2 µs | 9 µs |
| fastjson2 | large | SERIALIZE | 0.016 M | 0.427 M | **26.80** | 28 µs | 86 µs |
| fastjson2 | large | DESERIALIZE | 0.394 M | 0.434 M | 1.10 | 33 µs | 144 µs |
| fastjson2 | large | ROUNDTRIP | 0.016 M | 0.189 M | **11.63** | 81 µs | 1 189 µs |
| fastjson2 | map | SERIALIZE | 10.55 M | 9.93 M | 0.94 | 1 µs | 7 µs |
| fastjson2 | map | DESERIALIZE | 7.96 M | 9.87 M | 1.24 | 1 µs | 8 µs |
| fastjson2 | map | ROUNDTRIP | 4.16 M | 4.67 M | 1.12 | 2 µs | 10 µs |
| fastjson2 | record | SERIALIZE | 8.00 M | 21.18 M | 2.65 | 1 µs | 3 µs |
| fastjson2 | record | DESERIALIZE | 7.23 M | 12.10 M | 1.67 | 1 µs | 7 µs |
| fastjson2 | record | ROUNDTRIP | 3.66 M | 8.11 M | 2.21 | 1 µs | 10 µs |

Jackson is unchanged within run-to-run noise (±25 % on the fastest shapes, no
systematic direction). fastjson2 improved by 1.6–27× everywhere except `map`,
whose graph is genuinely dynamic — see §2 and §12.

## 2. Root cause: fastjson2 re-derived annotations on every call

`Fastjson2AnnotationSupport.prepareForSerialization` walked the whole runtime
object graph on **every** `toJson` call. Isolating that step (`OVERHEAD` /
`SCALE_PART` modes, 8 threads, 4 s):

| Shape | `prepareForSerialization` (TPS) | raw `JSON.toJSONString` (TPS) | `JsonHelper.toJson` (TPS) |
| --- | --- | --- | --- |
| user — original | 17.13 M | 6.33 M | 4.43 M |
| nested — original | 0.73 M | 18.54 M | 0.62 M |
| large — original | 0.013 M | 0.49 M | 0.013 M |
| nested — after field-plan cache | 17.30 M | 20.41 M | 7.32 M |
| large — after field-plan cache | 0.24 M | 0.52 M | 0.165 M |
| nested — after static-graph skip | **0 (skipped)** | 20.41 M | 19.0 M |
| large — after static-graph skip | **0 (skipped)** | 0.52 M | 0.43 M |

In the original implementation the discovery walk was 25× slower than the actual
serialization for `nested` and 36× slower for `large`. Three things caused it:

* `getDeclaredFields()` + `setAccessible(true)` for every node on every call;
* `registerClass(...)` re-resolving metadata and re-walking declared field types
  for classes that were already registered;
* the walk running at all for graphs that cannot reveal anything new.

### Fixes (details in §12)

* `VALUE_FIELDS`: per-class plan of instance fields, built once.
* `SETTLED_CLASSES`: a class is marked settled after its wrappers are registered
  and its declared field types are walked, so later calls are a set lookup.
* `STATIC_GRAPHS`: per-class verdict on whether walking a value can reveal
  anything new. For static graphs `prepareForSerialization` returns after one map
  lookup — no reflection and no identity `visited` set.
* `prepareForDeserialization` returns immediately for simple, JDK, or settled
  class types.

Runtime value inspection is **unchanged for graphs that need it**: interface,
abstract, raw-container, type-variable, wildcard and `Object` field types are
still walked on every call, so annotations on a runtime implementation are still
discovered. `Fastjson2DiscoveryCacheTest` pins that behaviour.

## 3. Allocation per operation (single thread, `alloc` mode)

| Shape | jackson round-trip | fastjson2 round-trip (original) | fastjson2 round-trip (final) | fastjson2 `prepare` only (original → final) |
| --- | --- | --- | --- | --- |
| flat | 1 480 B | 1 736 B | **584 B** | 976 B → **0 B** |
| record | 1 992 B | 6 080 B | **3 104 B** | 824 B → **0 B** |
| user | 2 917 B | 10 615 B | **4 678 B** | 1 576 B → **0 B** |
| map | 4 144 B | 3 376 B | 3 536 B | 416 B → 640 B |
| nested | 3 144 B | 7 464 B | **1 904 B** | 5 176 B → **0 B** |
| large | 86 200 B | 335 560 B | **76 912 B** | 258 176 B → **0 B** |

At 100 000 TPS on `large`, fastjson2 originally produced ≈ 33.6 GB/s of garbage;
it now produces ≈ 7.7 GB/s, which is *less* than Jackson's 8.6 GB/s for the same
payload. The `prepare` step allocates nothing for static graphs; `map` still
allocates because `Map<String, Object>` values must be inspected.

## 4. Thread scaling (`scale` mode, round-trip, 4 s per point)

| Adapter | Shape | 1 thread | 2 | 4 | 8 |
| --- | --- | --- | --- | --- | --- |
| jackson | nested | 0.446 M | 0.920 M | 1.720 M | 3.159 M |
| fastjson2 (original) | nested | 0.520 M | 0.708 M | 1.678 M | **0.582 M** |
| fastjson2 (after field-plan cache) | nested | 0.769 M | 1.545 M | 2.901 M | 5.243 M |
| fastjson2 (final) | nested | 1.289 M | 2.404 M | 5.043 M | **7.780 M** |

In the original implementation fastjson2 collapsed at 8 threads (4 → 8 threads
lost 65 % throughput). With the per-call walk removed it scales linearly (6.0× at
8 threads) and is now 2.5× faster than Jackson on this shape. Isolated `prepare`
and raw serialization both scaled linearly even before, so the collapse was
allocation/GC pressure from the walk, not a lock or a shared-state race.

## 5. Sustained load at 100 000 TPS (`sustain` / `sustainmix`, `-Xmx512m`)

Rate-limited to 100 000 ops/s, 8 worker threads, heap sampled every second.

| Adapter | Shape | Duration | Achieved | GC count | GC time | Heap after full GC | Errors |
| --- | --- | --- | --- | --- | --- | --- | --- |
| jackson | user | 120 s | 100 000 TPS (100 %) | 109 | 122 ms | 12 MB | none |
| fastjson2 | user (original) | 120 s | 100 000 TPS (100 %) | 412 | 383 ms | 15 MB | none |
| fastjson2 | user (final) | 120 s | 100 000 TPS (100 %) | **184** | **108 ms** | 15 MB | none |
| fastjson2 | nested (original) | 120 s | 100 000 TPS (100 %) | 282 | 262 ms | 14 MB | none |
| fastjson2 | nested (final) | 120 s | 100 000 TPS (100 %) | **77** | **66 ms** | 14 MB | none |
| jackson | large | 120 s | 76 517 TPS (76.5 %) | 2 705 | 2 787 ms | 12 MB | none |
| fastjson2 | large (original) | 90 s | 24 398 TPS (24.4 %) | 2 389 | 2 809 ms | 15 MB | none |
| fastjson2 | large (final) | 120 s | **100 000 TPS (100 %)** | 3 725 | 2 110 ms | 15 MB | none |
| jackson | 5 shapes mixed | 180 s | 100 000 TPS (100 %) | 158 | 194 ms | 12 MB | none |
| fastjson2 | 5 shapes mixed (original) | 180 s | 100 000 TPS (100 %) | 353 | 416 ms | 15 MB | none |
| fastjson2 | 5 shapes mixed (final) | 180 s | 100 000 TPS (100 %) | **168** | **130 ms** | 15 MB | none |

Memory conclusions supported by the samples:

* Heap usage is a sawtooth between ≈ 20 MB and ≈ 320 MB inside a 512 MB heap; the
  per-second samples show no upward trend over 120–180 s.
* After three forced full GCs the live set is 12–15 MB for every configuration,
  i.e. the component retains no per-request state.
* A 19 KB payload (`large`) cannot reach 100 000 TPS with Jackson on this machine
  (76.5 k). That is a payload-size limit, not a leak.
* GC time stays a small fraction of wall time: 0.05 %–2.3 % across all final runs.

## 6. Cache growth with distinct types (`manyTypes` mode)

2 000 dynamically generated classes, each serialized and deserialized with both
adapters:

| Distinct classes | metadata | writers | readers | settled | field plans | Heap | Non-heap |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 500 | 500 | 500 | 500 | 500 | 500 | 12 MB | 33 MB |
| 1 000 | 1 000 | 1 000 | 1 000 | 1 000 | 1 000 | 17 MB | 44 MB |
| 1 500 | 1 500 | 1 500 | 1 500 | 1 500 | 1 500 | 22 MB | 53 MB |
| 2 000 | 2 000 | 2 000 | 2 000 | 2 000 | 2 000 | 27 MB | 62 MB |

Retention is linear in the number of distinct classes (≈ 13.5 KB heap + ≈ 30 KB
non-heap per class) and there is **no eviction**: `JsonMetadata.CACHE`, the
fastjson2 registration sets, `SETTLED_CLASSES`, `VALUE_FIELDS` and
`STATIC_GRAPHS` are all static and unbounded. For a normal application with a
fixed set of DTOs this is bounded by the class count; for code that generates
classes at runtime (dynamic proxies, scripting, plugin loading) it grows without
limit and the generated classes can never be unloaded. Hot-path throughput was
unaffected after the caches were populated (Jackson 4.2 M TPS, fastjson2
1.9 M TPS round-trip on `user`, 8 threads).

## 7. Correctness under concurrency

* `verify` mode — 8 threads × 5 000 iterations per shape, output compared against
  the single-threaded canonical JSON: **0 mismatches, 0 errors** for all 6 shapes
  on both adapters (re-run after the fixes in §12 with the same result).
* `coldstart` mode — 3 freshly created annotated types, each serialized by 8
  threads × 2 000 iterations on a brand-new fastjson2 adapter (lazy wrapper
  registration under contention): **0 errors, 0 mismatches** (also re-run after
  the fixes).
* `Fastjson2DiscoveryCacheTest` pins the discovery semantics that the caching
  must not change: annotated runtime implementations behind interface fields,
  per-call re-evaluation of runtime types, cyclic graphs, and generic shapes.
* No deadlock, livelock, or exception occurred in any run.

## 8. Behavioural differences found while verifying (not performance issues)

### 8.1 `Map.class` targets

`JsonHelper.fromJson(json, Map.class)` returns:

| Adapter | Runtime type | Key order on re-serialization |
| --- | --- | --- |
| jackson | `java.util.LinkedHashMap` | preserved |
| fastjson2 | `java.util.HashMap` | **not preserved** |

Verified with `mapdiff` mode: fastjson2 re-serializes
`{"id":0,"name":"map-0",...}` as `{"address":{...},"name":"map-0",...}`.
Values are identical; only key order changes. fastjson2 2.0.47 has no
`JSONReader.Feature` for ordered maps, so code that depends on key order must
request `LinkedHashMap.class` explicitly (that target preserves order on both
adapters) or use a typed DTO.

### 8.2 Key order for POJOs differs between the two adapters

For the same DTO the two adapters emit the same values in a different order:
Jackson follows field declaration order, fastjson2 sorts keys alphabetically.

```
jackson   {"id":1,"timestamp":...,"name":"name-1","active":true,"score":1.25}
fastjson2 {"active":true,"id":1,"name":"name-1","score":1.25,"timestamp":...}
```

Anything that hashes, signs, caches or diffs the JSON text must not assume the
two implementations are byte-identical.

### 8.3 `useJacksonAnnotation` default

`Fastjson2AnnotationSupport.initialize()` calls
`JSONFactory.setUseJacksonAnnotation(true)`. In fastjson2 2.0.47 that flag is
already `true` by default (verified in a fresh JVM), so the call is a no-op for
this version; the "raw fastjson2" baseline below therefore already includes
Jackson-annotation compatibility.

## 9. One-off JVM crash observed

One full `matrix all 8 4` run aborted with `SIGSEGV` inside the JVM:

```
Problematic frame: V  [libjvm.so+0x15725d8]
Current thread: ConcurrentGCThread "G1 Refine#0"
RIP=0x00000000000000ca  (SEGV_MAPERR)
```

The crash was in a G1 concurrent refinement thread, not in Java code; the last
JIT events before it were fastjson2 ASM writer generation
(`com.alibaba.fastjson2.internal.asm.*`, `OWG_25_3_Nested`). It did **not**
reproduce: 2 further full matrix runs, 3 nested-only runs, and all sustained runs
completed cleanly. The log is kept outside the repository
(`.temp/json-bench/hs_err_pid66496.log`). If it recurs, treat it as a
JVM/fastjson2 native-memory issue and capture `-XX:+HeapDumpOnOutOfMemoryError`
plus the hs_err file.

## 10. Cost of the wrapper itself (raw library vs adapter vs facade)

`wrap` / `wrapSeq` / `wrapAlloc` modes measure three layers that all run their own
code path:

| Layer | What runs |
| --- | --- |
| `RAW` | the library directly (`ObjectMapper` configured exactly like the adapter but without the project introspector; `JSON.toJSONString` / `JSON.parseObject`) |
| `ADAPTER` | `JacksonJsonAdapter` / `Fastjson2JsonAdapter` |
| `FACADE` | `JsonHelper.toJson` / `fromJson` (adds one volatile read + interface dispatch) |

8 threads, 2 s per cell, 2 s warmup, average of two runs.

### 10.1 Jackson — the wrapper is free

| Shape | Op | RAW | ADAPTER | FACADE | ADAPTER vs RAW |
| --- | --- | --- | --- | --- | --- |
| flat | SERIALIZE | 38.17 M | 36.79 M | 36.34 M | −3.6 % |
| flat | DESERIALIZE | 17.03 M | 15.97 M | 17.19 M | −6.2 % |
| flat | ROUNDTRIP | 11.39 M | 11.73 M | 11.45 M | +3.0 % |
| user | SERIALIZE | 17.33 M | 18.63 M | 17.41 M | +7.5 % |
| user | DESERIALIZE | 5.90 M | 7.86 M | 8.47 M | +33.3 % |
| user | ROUNDTRIP | 4.87 M | 5.23 M | 4.52 M | +7.4 % |
| nested | SERIALIZE | 11.60 M | 12.41 M | 12.50 M | +7.0 % |
| nested | DESERIALIZE | 5.17 M | 5.11 M | 5.29 M | −1.2 % |
| nested | ROUNDTRIP | 3.56 M | 3.64 M | 3.38 M | +2.2 % |
| large | SERIALIZE | 0.250 M | 0.274 M | 0.295 M | +9.2 % |
| large | DESERIALIZE | 0.135 M | 0.132 M | 0.119 M | −2.3 % |
| large | ROUNDTRIP | 0.087 M | 0.096 M | 0.097 M | +9.8 % |
| map | SERIALIZE | 14.61 M | 13.81 M | 14.44 M | −5.5 % |
| map | DESERIALIZE | 6.80 M | 6.59 M | 6.28 M | −3.0 % |
| map | ROUNDTRIP | 3.74 M | 4.08 M | 4.45 M | +9.1 % |
| record | SERIALIZE | 39.01 M | 36.60 M | 33.64 M | −6.2 % |
| record | DESERIALIZE | 13.67 M | 14.77 M | 13.66 M | +8.1 % |
| record | ROUNDTRIP | 9.13 M | 10.47 M | 10.74 M | +14.7 % |

Differences are in both directions and within run-to-run noise (±10 %); allocation
per operation is **byte-for-byte identical** between RAW, ADAPTER and FACADE for
every non-annotated shape (`flat` 664/664/664 B, `large` 19 920 B serialize,
`nested` 3 144 B round-trip). The project introspector only participates in
Jackson's serializer/deserializer construction, which Jackson caches. `user`
deserialization is *faster* wrapped, because the wrapped input JSON has fewer
fields (the ignored field is absent) — inputs differ, so that cell is not
apples-to-apples.

### 10.2 fastjson2 — the wrapper cost, before and after the fixes in §12

Cross-block comparisons in `wrap` mode are distorted by JIT warm-up order (the
"raw before any adapter exists" block runs in a cold JVM), so the layered numbers
below come from `wrapSeq`, which interleaves the layers for one shape/op:
`raw (no adapter exists)` → `adapter` → `raw (after registration)` → `facade` →
`adapter again` → `raw again`, 2 s warm-up + 2 s measurement each, 8 threads.

Serialization (TPS):

| Shape | raw (no adapter) | adapter | raw (after registration) | facade | adapter again | raw again |
| --- | --- | --- | --- | --- | --- | --- |
| flat | 37.0 M | 49.1 M | 48.1 M | 59.7 M | 38.3 M | 50.4 M |
| nested | 16.8 M | 18.6 M | 16.4 M | 21.2 M | 16.3 M | 21.3 M |
| large | 0.537 M | 0.457 M | 0.500 M | 0.517 M | 0.503 M | 0.527 M |
| map | 18.0 M | 11.4 M | 17.0 M | 12.1 M | 12.8 M | 16.9 M |
| user | 37.1 M | 12.3 M | 12.0 M | 13.2 M | 12.6 M | 12.5 M |
| record | 48.0 M | 19.8 M | 27.9 M | 26.4 M | 29.1 M | 21.4 M |

Deserialization (TPS):

| Shape | raw (no adapter) | adapter | raw (after registration) | facade | adapter again | raw again |
| --- | --- | --- | --- | --- | --- | --- |
| nested | 17.2 M | 15.7 M | 17.4 M | 18.6 M | 17.3 M | 18.5 M |
| large | 0.379 M | 0.343 M | 0.419 M | 0.406 M | 0.445 M | 0.410 M |
| user | 32.0 M | 7.2 M | 7.7 M | 7.0 M | 6.5 M | 5.3 M |
| record | 28.8 M | 11.9 M | 12.2 M | 12.4 M | 11.6 M | 12.6 M |

Reading:

* **Non-annotated shapes (`flat`, `nested`, `large`)**: the adapter now runs at
  raw-library speed in both directions — the differences are within the ±20 %
  noise of these very fast operations. Before the fixes in §12 the same cells were
  40–69 % slower on serialization.
* **`map`**: still ≈ 30 % slower on serialization. `Map<String, Object>` values
  can be any class, so the graph stays dynamic and is still inspected per call.
* **Annotated shapes (`user`, `record`)**: serialization is 2.3–2.6× faster than
  before the fixes but still 59–67 % below a pristine raw call; deserialization is
  59–77 % below. `raw (after registration)` collapses to the wrapped cost, because
  wrapper registration is **global**: once any fastjson2 adapter has serialized the
  type, even a direct `JSON.toJSONString` / `JSON.parseObject` call pays the
  wrapper and emits the annotated form.

Allocation per operation (single thread, `wrapAlloc`; `RAW` for annotated shapes
is measured after registration, so it already includes the wrapper):

| Shape | Op | fastjson2 RAW | ADAPTER before | ADAPTER final | Δ final |
| --- | --- | --- | --- | --- | --- |
| flat | SERIALIZE | 280 B | 744 B | 280 B | **+0** |
| nested | SERIALIZE | 568 B | 1 720 B | 568 B | **+0** |
| large | SERIALIZE | 19 360 B | 40 496 B | 19 360 B | **+0** |
| record | SERIALIZE | 848 B | 2 315 B | 848 B | **+0** |
| user | SERIALIZE | 1 584 B | 4 320 B | 1 584 B | **+0** |
| map | SERIALIZE | 408 B | 824 B | 958 B | +550 |
| user | DESERIALIZE | 3 561 B | 4 536 B | 3 440 B | −121 |
| record | DESERIALIZE | 2 605 B | 3 088 B | 2 480 B | −125 |
| large | DESERIALIZE | 57 552 B | 57 552 B | 57 552 B | +0 |

### 10.3 Verdict

* **Jackson (the default adapter): wrapping is free.** No measurable throughput
  cost, no extra allocation, and the facade adds one volatile read. Using
  `JsonHelper` instead of a raw `ObjectMapper` is justified.
* **fastjson2, non-annotated types: now free as well** (see §12). Serialization
  and deserialization run at raw-library speed with zero extra allocation; only
  graphs whose field types are genuinely open (`Map<String, Object>`, interface
  fields, raw containers, type variables) are still inspected per call, which
  costs ≈ 30 % on `map` serialization.
* **fastjson2, annotated types: 1.5–3× slower on write and 2.4–4.3× slower on
  read** than a pristine raw call. The remaining cost is the annotation bridge
  itself: the reader has to normalize every field before binding, and the writer
  has to apply renames, ignores, formats and custom serializers per field. Both
  directions improved 1.6–2.6× with the fixes in §12.
* **Mixing raw fastjson2 with the facade is not a workaround**: registration is
  global, so a raw call becomes both slower and semantically different (it starts
  emitting the annotated form) once the adapter has touched that type.

## 11. Caveats

* Single machine, single JVM, no network or database in the loop.
* `matrix`/`scale`/`wrap` throughput figures are best-case (fully warmed,
  in-process); they are not end-to-end service capacity.
* Latency percentiles come from a coarse histogram (1 µs resolution below 2 ms,
  2 ms buckets above), sampled every 8th operation.
* `p99.9` values at or near 2 048 µs mean "at or above the top bucket", not an
  exact value.
* The `-Xmx512m` sustained runs are deliberately tight; production heap sizing
  changes GC frequency, not the retention numbers.
* Layer comparisons for annotated shapes are not apples-to-apples: the raw layer
  produces different JSON (see §8 and `wrapCheck`), so those cells measure the
  price of the annotation feature rather than pure overhead.
* Short windows (2 s per cell) leave roughly ±10 % run-to-run noise on the
  fastest shapes; the interleaved `wrapSeq` mode is the reliable way to compare
  two layers.

## 12. Fixes applied after these measurements

Three changes were made to `Fastjson2AnnotationSupport` in response to §10:

1. **Skip the per-call walk for static graphs.** `STATIC_GRAPHS` caches, per
   class, whether walking a value of that class can reveal anything new: the
   class must be settled and every declared field type in its closure must be a
   value type or a settled static class. For such classes
   `prepareForSerialization` returns after one map lookup — no reflection, no
   identity `visited` set. Graphs with interface, abstract, raw-container,
   type-variable, wildcard or `Object` field types are still walked, so
   annotations on runtime implementations are still discovered
   (`Fastjson2DiscoveryCacheTest` pins this).
2. **Writer without the intermediate map.** `AnnotatedObjectWriter` resolves the
   project metadata and the output name once per field at construction time and
   writes `startObject` / `writeName` / `writeColon` / `writeAny` / `endObject`
   directly, instead of building a `LinkedHashMap` per object. The JSONB path
   omits the colon.
3. **Reader without the text round trip.** `AnnotatedObjectReader` binds the
   normalized values with `delegate.createInstance(map, features)` instead of
   serializing them to text and re-parsing. Delegates that cannot be built from
   a map fall back to the previous text path (remembered per wrapper).

Two defects found while implementing the analysis are worth recording:

* The static-graph analysis recursed into a fresh `visiting` set per level, so a
  cyclic type graph caused a `StackOverflowError`. The set is now threaded
  through the whole analysis.
* Primitive classes report the `abstract` modifier, so every DTO with an
  `int`/`long`/`boolean` field was classified as dynamic and the fast path never
  engaged. Primitives are now handled before the abstract check.

Result: fastjson2 serialization of non-annotated graphs now matches the raw
library in both throughput and allocation (§10.2), annotated serialization is
2.3–2.6× faster than before, and annotated reading no longer re-encodes and
re-parses JSON.


