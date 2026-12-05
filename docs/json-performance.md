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
Before = previous implementation, After = current implementation (average of two runs).

| Adapter | Shape | Op | Before (TPS) | After (TPS) | ×  | After p99 | After p99.9 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| jackson | flat | SERIALIZE | 28.93 M | 30.02 M | 1.04 | 0 µs | 1 µs |
| jackson | flat | DESERIALIZE | 13.36 M | 15.04 M | 1.13 | 1 µs | 4.5 µs |
| jackson | flat | ROUNDTRIP | 9.43 M | 9.95 M | 1.05 | 1 µs | 7.5 µs |
| jackson | user | SERIALIZE | 16.79 M | 15.58 M | 0.93 | 0 µs | 4.5 µs |
| jackson | user | DESERIALIZE | 7.44 M | 7.62 M | 1.02 | 1 µs | 8.5 µs |
| jackson | user | ROUNDTRIP | 4.76 M | 4.83 M | 1.01 | 2.5 µs | 14.5 µs |
| jackson | nested | SERIALIZE | 9.60 M | 10.56 M | 1.10 | 1 µs | 7 µs |
| jackson | nested | DESERIALIZE | 4.92 M | 4.92 M | 1.00 | 2 µs | 13 µs |
| jackson | nested | ROUNDTRIP | 3.14 M | 2.85 M | 0.91 | 5 µs | 22 µs |
| jackson | large | SERIALIZE | 0.233 M | 0.231 M | 0.99 | 64 µs | 1 566 µs |
| jackson | large | DESERIALIZE | 0.116 M | 0.111 M | 0.96 | 164.5 µs | 2 048 µs |
| jackson | large | ROUNDTRIP | 0.075 M | 0.076 M | 1.01 | 338.5 µs | 2 048 µs |
| jackson | map | SERIALIZE | 11.36 M | 13.13 M | 1.16 | 0 µs | 5 µs |
| jackson | map | DESERIALIZE | 5.94 M | 5.78 M | 0.97 | 2 µs | 11 µs |
| jackson | map | ROUNDTRIP | 3.95 M | 3.66 M | 0.93 | 3 µs | 17 µs |
| jackson | record | SERIALIZE | 32.81 M | 32.57 M | 0.99 | 0 µs | 1 µs |
| jackson | record | DESERIALIZE | 13.14 M | 14.27 M | 1.09 | 1 µs | 5 µs |
| jackson | record | ROUNDTRIP | 9.19 M | 9.92 M | 1.08 | 1 µs | 7 µs |
| fastjson2 | flat | SERIALIZE | 15.22 M | 18.29 M | 1.20 | 1.5 µs | 3.5 µs |
| fastjson2 | flat | DESERIALIZE | 50.95 M | 62.68 M | 1.23 | 0 µs | 0 µs |
| fastjson2 | flat | ROUNDTRIP | 13.38 M | 17.33 M | 1.29 | 0.5 µs | 3.5 µs |
| fastjson2 | user | SERIALIZE | 4.27 M | 5.21 M | 1.22 | 3 µs | 17.5 µs |
| fastjson2 | user | DESERIALIZE | 3.78 M | 4.39 M | 1.16 | 2.5 µs | 15 µs |
| fastjson2 | user | ROUNDTRIP | 1.92 M | 2.17 M | 1.13 | 8 µs | 37 µs |
| fastjson2 | nested | SERIALIZE | 0.832 M | 7.39 M | **8.89** | 1 µs | 8.5 µs |
| fastjson2 | nested | DESERIALIZE | 12.00 M | 17.29 M | 1.44 | 0 µs | 3.5 µs |
| fastjson2 | nested | ROUNDTRIP | 0.765 M | 4.36 M | **5.70** | 3 µs | 16 µs |
| fastjson2 | large | SERIALIZE | 0.016 M | 0.137 M | **8.58** | 120.5 µs | 2 013 µs |
| fastjson2 | large | DESERIALIZE | 0.394 M | 0.405 M | 1.03 | 37.5 µs | 1 456 µs |
| fastjson2 | large | ROUNDTRIP | 0.016 M | 0.101 M | **6.20** | 192.5 µs | 2 048 µs |
| fastjson2 | map | SERIALIZE | 10.55 M | 9.54 M | 0.90 | 1.5 µs | 6.5 µs |
| fastjson2 | map | DESERIALIZE | 7.96 M | 8.82 M | 1.11 | 1 µs | 8.5 µs |
| fastjson2 | map | ROUNDTRIP | 4.16 M | 4.47 M | 1.07 | 2.5 µs | 12.5 µs |
| fastjson2 | record | SERIALIZE | 8.00 M | 9.60 M | 1.20 | 1.5 µs | 10 µs |
| fastjson2 | record | DESERIALIZE | 7.23 M | 7.28 M | 1.01 | 2 µs | 13 µs |
| fastjson2 | record | ROUNDTRIP | 3.66 M | 3.63 M | 0.99 | 5 µs | 26.5 µs |

Jackson is unchanged within run-to-run noise (±10 %). fastjson2 changed only where
the object graph is large — see §2.

## 2. Root cause: fastjson2 re-derived annotations on every call

`Fastjson2AnnotationSupport.prepareForSerialization` walked the whole runtime
object graph on **every** `toJson` call. Isolating that step (`OVERHEAD` /
`SCALE_PART` modes, 8 threads, 4 s):

| Shape | `prepareForSerialization` (TPS) | raw `JSON.toJSONString` (TPS) | `JsonHelper.toJson` (TPS) |
| --- | --- | --- | --- |
| user — before | 17.13 M | 6.33 M | 4.43 M |
| user — after | **47.04 M** | 6.71 M | 6.03 M |
| nested — before | 0.73 M | 18.54 M | 0.62 M |
| nested — after | **17.30 M** | 20.41 M | 7.32 M |
| large — before | 0.013 M | 0.49 M | 0.013 M |
| large — after | **0.24 M** | 0.52 M | 0.165 M |

Before the fix the discovery walk was 25× slower than the actual serialization for
`nested` and 36× slower for `large`. Two things caused it:

* `getDeclaredFields()` + `setAccessible(true)` for every node on every call;
* `registerClass(...)` re-resolving metadata and re-walking declared field types
  for classes that were already registered.

### Fix

* `VALUE_FIELDS`: per-class plan of instance fields, built once.
* `SETTLED_CLASSES`: a class is marked settled after its wrappers are registered
  and its declared field types are walked, so later calls are a set lookup.
* `prepareForDeserialization` returns immediately for simple, JDK, or settled
  class types.

Runtime value inspection is **unchanged**: every call still walks the actual
values, so annotations on a runtime implementation behind an interface-typed
field are still discovered. `Fastjson2DiscoveryCacheTest` pins that behaviour.

## 3. Allocation per operation (single thread, `alloc` mode)

| Shape | jackson round-trip | fastjson2 round-trip (before) | fastjson2 round-trip (after) | fastjson2 `prepare` only (before → after) |
| --- | --- | --- | --- | --- |
| flat | 1 479 B | 1 736 B | 1 048 B | 976 B → 464 B |
| record | 2 016 B | 6 080 B | 5 440 B | 824 B → 416 B |
| user | 2 927 B | 10 615 B | 8 880 B | 1 576 B → 480 B |
| map | 4 201 B | 3 376 B | 3 312 B | 416 B → 416 B |
| nested | 3 144 B | 7 464 B | 3 056 B | 5 176 B → 1 152 B |
| large | 86 200 B | 335 560 B | 133 312 B | 258 176 B → 56 400 B |

At 100 000 TPS on `large`, fastjson2 previously produced ≈ 33.6 GB/s of garbage;
it now produces ≈ 13.3 GB/s. The remaining `prepare` allocation for `large` is the
per-call identity `visited` set required for cycle safety.

## 4. Thread scaling (`scale` mode, round-trip, 4 s per point)

| Adapter | Shape | 1 thread | 2 | 4 | 8 |
| --- | --- | --- | --- | --- | --- |
| jackson | nested | 0.454 M | 0.929 M | 1.852 M | 3.000 M |
| fastjson2 (before) | nested | 0.520 M | 0.708 M | 1.678 M | **0.582 M** |
| fastjson2 (after) | nested | 0.769 M | 1.545 M | 2.901 M | **5.243 M** |

Before the fix fastjson2 collapsed at 8 threads (4 → 8 threads lost 65 %
throughput). With the per-call walk cost removed it scales linearly (6.8× at 8
threads). Isolated `prepare` and raw serialization both scaled linearly even
before, so the collapse was allocation/GC pressure from the walk, not a lock or a
shared-state race.

## 5. Sustained load at 100 000 TPS (`sustain` / `sustainmix`, `-Xmx512m`)

Rate-limited to 100 000 ops/s, 8 worker threads, heap sampled every second.

| Adapter | Shape | Duration | Achieved | GC count | GC time | Heap after full GC | Errors |
| --- | --- | --- | --- | --- | --- | --- | --- |
| jackson | user | 120 s | 100 000 TPS (100 %) | 109 | 122 ms | 12 MB | none |
| fastjson2 | user | 120 s | 100 000 TPS (100 %) | 412 | 383 ms | 15 MB | none |
| fastjson2 | nested | 120 s | 100 000 TPS (100 %) | 282 | 262 ms | 14 MB | none |
| fastjson2 | nested (after fix) | 120 s | 100 000 TPS (100 %) | **93** | **93 ms** | 14 MB | none |
| jackson | large | 120 s | 76 517 TPS (76.5 %) | 2 705 | 2 787 ms | 12 MB | none |
| fastjson2 | large | 90 s | 24 398 TPS (24.4 %) | 2 389 | 2 809 ms | 15 MB | none |
| fastjson2 | large (after fix) | 120 s | **99 986 TPS (100 %)** | 4 065 | 4 032 ms | 15 MB | none |
| jackson | 5 shapes mixed | 180 s | 100 000 TPS (100 %) | 158 | 194 ms | 12 MB | none |
| fastjson2 | 5 shapes mixed | 180 s | 100 000 TPS (100 %) | 353 | 416 ms | 15 MB | none |
| fastjson2 | 5 shapes mixed (after fix) | 180 s | 100 000 TPS (100 %) | **260** | **285 ms** | 15 MB | none |

Memory conclusions supported by the samples:

* Heap usage is a sawtooth between ≈ 20 MB and ≈ 320 MB inside a 512 MB heap; the
  per-second samples show no upward trend over 120–180 s.
* After three forced full GCs the live set is 12–15 MB for every configuration,
  i.e. the component retains no per-request state.
* A 19 KB payload (`large`) cannot reach 100 000 TPS with Jackson on this machine
  (76.5 k). That is a payload-size limit, not a leak.
* GC time stays a small fraction of wall time: 0.1 %–3.4 % across all runs.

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
non-heap per class) and there is **no eviction**: `JsonMetadata.CACHE` and the
fastjson2 registration sets are static and unbounded. For a normal application
with a fixed set of DTOs this is bounded by the class count; for code that
generates classes at runtime (dynamic proxies, scripting, plugin loading) it grows
without limit and the generated classes can never be unloaded. Hot-path throughput
was unaffected after the caches were populated (Jackson 4.2 M TPS, fastjson2
1.9 M TPS round-trip on `user`, 8 threads).

## 7. Correctness under concurrency

* `verify` mode — 8 threads × 5 000 iterations per shape, output compared against
  the single-threaded canonical JSON: **0 mismatches, 0 errors** for all 6 shapes
  on both adapters.
* `coldstart` mode — 3 freshly created annotated types, each serialized by 8
  threads × 2 000 iterations on a brand-new fastjson2 adapter (lazy wrapper
  registration under contention): **0 errors, 0 mismatches**.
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

### 10.2 fastjson2 — the wrapper is expensive, and the cost depends on the type

`RAW(pre)` = no fastjson2 adapter exists in the JVM yet, so no annotation wrapper
is registered. `RAW(post)` = measured after adapters exist.

| Shape | Op | RAW(pre) | RAW(post) | ADAPTER | FACADE | ADAPTER vs RAW(pre) |
| --- | --- | --- | --- | --- | --- | --- |
| flat | SERIALIZE | 40.32 M | 59.09 M | 23.14 M | 28.91 M | −42.6 % |
| flat | DESERIALIZE | 75.74 M | 69.64 M | 64.38 M | 63.75 M | −15.0 % |
| flat | ROUNDTRIP | 33.50 M | 36.34 M | 18.65 M | 19.33 M | −44.3 % |
| user | SERIALIZE | 30.72 M | 32.57 M | 6.23 M | 6.01 M | −79.7 % |
| user | DESERIALIZE | 36.89 M | 4.76 M | 4.76 M | 4.81 M | −87.1 % |
| user | ROUNDTRIP | 17.02 M | 2.74 M | 2.49 M | 2.83 M | −85.3 % |
| nested | SERIALIZE | 17.59 M | 17.61 M | 8.13 M | 6.91 M | −53.8 % |
| nested | DESERIALIZE | 21.31 M | 19.97 M | 18.37 M | 18.19 M | −13.8 % |
| nested | ROUNDTRIP | 7.71 M | 8.09 M | 4.57 M | 4.85 M | −40.7 % |
| large | SERIALIZE | 0.479 M | 0.490 M | 0.149 M | 0.156 M | −68.8 % |
| large | DESERIALIZE | 0.459 M | 0.445 M | 0.462 M | 0.452 M | +0.8 % |
| large | ROUNDTRIP | 0.248 M | 0.225 M | 0.120 M | 0.108 M | −51.7 % |
| map | SERIALIZE | 18.84 M | 16.94 M | 11.40 M | 12.44 M | −39.5 % |
| map | DESERIALIZE | 10.17 M | 10.00 M | 9.39 M | 9.44 M | −7.7 % |
| map | ROUNDTRIP | 6.04 M | 5.23 M | 5.17 M | 5.32 M | −14.4 % |
| record | SERIALIZE | 55.98 M | 52.65 M | 10.45 M | 11.78 M | −81.3 % |
| record | DESERIALIZE | 33.69 M | 7.53 M | 7.98 M | 8.26 M | −76.3 % |
| record | ROUNDTRIP | 18.79 M | 5.78 M | 4.46 M | 3.78 M | −76.3 % |

Reading of the `RAW(post)` column: for **non-annotated** shapes nothing is
registered, so `RAW(post) ≈ RAW(pre)` (the gap on `flat` serialize is JIT/ordering
noise, both runs agree: 40.1–40.6 M pre vs 56.2–62.0 M post). For **annotated**
shapes (`user`, `record`) `RAW(post)` collapses to the wrapped cost, because
wrapper registration is **global**: once any fastjson2 adapter has serialized the
type, even a direct `JSON.toJSONString` call pays the wrapper.

`wrapSeq` interleaves the layers for one shape/op to remove ordering effects
(2 s each, 8 threads):

```
user   SERIALIZE:  raw(no adapter) 33.9 M | adapter 5.18 M | raw(after registration) 6.83 M
                   | facade 5.81 M | adapter 6.24 M | raw 6.21 M
nested SERIALIZE:  raw 18.2 M | adapter 7.36 M | raw 16.8 M | facade 7.21 M
                   | adapter 5.76 M | raw 19.9 M
```

Allocation per operation (single thread, `wrapAlloc`):

| Shape | Op | jackson RAW/ADAPTER/FACADE | fastjson2 RAW | fastjson2 ADAPTER | Δ |
| --- | --- | --- | --- | --- | --- |
| flat | SERIALIZE | 664 / 664 / 664 | 280 | 744 | +464 |
| nested | SERIALIZE | 1 032 / 1 032 / 1 032 | 568 | 1 720 | +1 152 |
| large | SERIALIZE | 19 920 / 19 920 / 19 920 | 19 360 | 40 496 | +21 136 |
| map | SERIALIZE | 776 / 776 / 776 | 408 | 824 | +416 |
| nested | DESERIALIZE | 2 112 / 2 112 / 2 112 | 1 336 | 1 336 | 0 |
| large | DESERIALIZE | 66 280 / 66 280 / 66 280 | 57 552 | 57 552 | 0 |
| large | ROUNDTRIP | 86 200 / 86 200 / 86 200 | 76 912 | 98 048 | +21 136 |

The extra fastjson2 bytes are entirely the per-call `prepareForSerialization`
walk (identity `visited` set plus traversal); deserialization adds nothing.

### 10.3 Verdict

* **Jackson (the default adapter): wrapping is free.** No measurable throughput
  cost, no extra allocation, and the facade adds one volatile read. Using
  `JsonHelper` instead of a raw `ObjectMapper` is justified.
* **fastjson2, non-annotated types: deserialization is fine (−0 % to −16 %,
  zero extra allocation); serialization is not (−40 % to −69 %, up to +21 KB of
  garbage per call).** The cause is the per-call object-graph walk, not the
  annotations.
* **fastjson2, annotated types: −76 % to −87 % in both directions.** This is the
  cost of the annotation bridge design itself, not of the walk:
  `AnnotatedObjectWriter` builds a `LinkedHashMap` per object and re-runs
  `prepareForSerialization` for every field value (the outer walk already
  covered them), and `AnnotatedObjectReader` reads into a `JSONObject`,
  normalizes it, serializes it back to text and re-parses it.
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

