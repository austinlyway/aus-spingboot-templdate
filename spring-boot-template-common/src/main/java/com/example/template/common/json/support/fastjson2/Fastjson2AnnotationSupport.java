package com.example.template.common.json.support.fastjson2;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONFactory;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONReader;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.reader.FieldReader;
import com.alibaba.fastjson2.reader.ObjectReader;
import com.alibaba.fastjson2.reader.ObjectReaderAdapter;
import com.alibaba.fastjson2.reader.ObjectReaderProvider;
import com.alibaba.fastjson2.writer.FieldWriter;
import com.alibaba.fastjson2.writer.ObjectWriter;
import com.alibaba.fastjson2.writer.ObjectWriterAdapter;
import com.alibaba.fastjson2.writer.ObjectWriterProvider;
import com.example.template.common.json.annotation.JsonFieldDeserializer;
import com.example.template.common.json.annotation.JsonFieldSerializer;
import com.example.template.common.json.adapter.JsonException;
import com.example.template.common.json.support.JsonClassMeta;
import com.example.template.common.json.support.JsonFieldMeta;
import com.example.template.common.json.support.JsonMetadata;
import com.example.template.common.json.support.JsonValueFormat;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.net.URL;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Currency;
import java.util.Date;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * fastjson2 bridge for the project JSON annotations.
 *
 * <p>fastjson2 has no public annotation-introspector extension point for custom
 * annotations, so this class wraps the default writer/reader for annotated
 * classes. The wrapper applies names, ignore flags, formats, and custom
 * converters exactly once, then delegates the actual JSON I/O to fastjson2.
 *
 * <p>Internal to the JSON component — not part of the public API.
 */
public final class Fastjson2AnnotationSupport {

    private static final int MAX_DEPTH = 16;

    private static final Set<Class<?>> REGISTERED_WRITERS = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> REGISTERED_READERS = ConcurrentHashMap.newKeySet();

    /**
     * Classes whose annotation wrappers are registered and whose declared field
     * types have been walked. Discovery for such a class is a set lookup, so the
     * per-call walk no longer re-reads reflection metadata or re-walks types.
     */
    private static final Set<Class<?>> SETTLED_CLASSES = ConcurrentHashMap.newKeySet();

    /**
     * Per-class plan of instance fields that must be inspected at runtime,
     * built once instead of calling {@code getDeclaredFields()} on every call.
     */
    private static final Map<Class<?>, Field[]> VALUE_FIELDS = new ConcurrentHashMap<>();

    /**
     * Classes whose runtime graph cannot reveal anything new: the class is settled
     * and every declared field type in its closure is either settled or a value
     * type. Walking such a value is a no-op, so it is skipped entirely.
     */
    private static final Map<Class<?>, Boolean> STATIC_GRAPHS = new ConcurrentHashMap<>();

    private static volatile boolean jacksonAnnotationsEnabled;

    private Fastjson2AnnotationSupport() {
    }

    /**
     * Enables Jackson annotation compatibility once, so classes that already use
     * {@code @JsonProperty}/{@code @JsonIgnore} keep working after switching to
     * fastjson2.
     */
    public static void initialize() {
        if (!jacksonAnnotationsEnabled) {
            synchronized (Fastjson2AnnotationSupport.class) {
                if (!jacksonAnnotationsEnabled) {
                    JSONFactory.setUseJacksonAnnotation(true);
                    jacksonAnnotationsEnabled = true;
                }
            }
        }
    }

    /**
     * Registers annotation-aware writers for the runtime object graph.
     */
    public static void prepareForSerialization(Object value) {
        if (value == null) {
            return;
        }
        if (isStaticGraph(value.getClass())) {
            return;
        }
        walkValue(value, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    /**
     * Registers annotation-aware readers for the declared type graph.
     */
    public static void prepareForDeserialization(Type type) {
        if (type instanceof Class<?> clazz
                && (isSimple(clazz) || isJdkClass(clazz) || SETTLED_CLASSES.contains(clazz))) {
            return;
        }
        walkType(type, new HashSet<>());
    }

    // ------------------------------------------------------------
    // Type graph discovery
    // ------------------------------------------------------------

    private static void walkValue(Object value, Set<Object> visited, int depth) {
        if (value == null || depth > MAX_DEPTH) {
            return;
        }
        Class<?> clazz = value.getClass();
        if (isStaticGraph(clazz)) {
            return;
        }
        if (clazz.isArray()) {
            walkType(clazz.getComponentType(), new HashSet<>());
            int length = Array.getLength(value);
            for (int i = 0; i < length; i++) {
                walkValue(Array.get(value, i), visited, depth + 1);
            }
            return;
        }
        if (value instanceof Collection<?> collection) {
            for (Object element : collection) {
                walkValue(element, visited, depth + 1);
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            for (Object element : map.values()) {
                walkValue(element, visited, depth + 1);
            }
            return;
        }
        if (value instanceof Optional<?> optional) {
            optional.ifPresent(element -> walkValue(element, visited, depth + 1));
            return;
        }
        if (value instanceof AtomicReference<?> reference) {
            walkValue(reference.get(), visited, depth + 1);
            return;
        }
        if (!visited.add(value)) {
            return;
        }

        registerClass(clazz, new HashSet<>());

        // Walk actual field values too, so interface/abstract-typed fields whose
        // runtime implementation is annotated are discovered as well.
        for (Field field : valueFields(clazz)) {
            try {
                walkValue(field.get(value), visited, depth + 1);
            } catch (RuntimeException | IllegalAccessException ignored) {
                // Best-effort discovery only; serialization itself will surface real errors.
            }
        }
    }

    /**
     * Instance fields of {@code clazz} (including inherited ones), cached per class
     * so the per-call walk does not re-read reflection metadata. Fields that cannot
     * be opened (for example private fields of JDK classes) are kept: reading them
     * fails with {@link IllegalAccessException}, which the walk ignores.
     */
    private static Field[] valueFields(Class<?> clazz) {
        Field[] cached = VALUE_FIELDS.get(clazz);
        if (cached != null) {
            return cached;
        }
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = clazz; current != null && current != Object.class;
             current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.trySetAccessible();
                fields.add(field);
            }
        }
        Field[] plan = fields.toArray(new Field[0]);
        VALUE_FIELDS.putIfAbsent(clazz, plan);
        return plan;
    }

    // ------------------------------------------------------------
    // Static graph analysis
    // ------------------------------------------------------------

    /**
     * Whether walking a value of {@code clazz} can be skipped entirely.
     *
     * <p>True when the class is settled and every declared field type in its
     * closure is either a value type or a class that is itself settled and static.
     * Runtime discovery is still required — and still performed — when a field is
     * declared as an interface, an abstract class, a raw container, a type
     * variable, a wildcard or {@code Object}, because the runtime implementation
     * behind it may carry project annotations.
     */
    private static boolean isStaticGraph(Class<?> clazz) {
        Boolean cached = STATIC_GRAPHS.get(clazz);
        if (cached != null) {
            return cached;
        }
        if (!clazz.isPrimitive() && !isSimple(clazz) && !isJdkClass(clazz)
                && !SETTLED_CLASSES.contains(clazz)) {
            // Not cached: the walk below settles the class, after which it can be
            // analysed and cached as static.
            return false;
        }
        boolean verdict = analyseClass(clazz, new HashSet<>());
        STATIC_GRAPHS.put(clazz, verdict);
        return verdict;
    }

    private static boolean analyseClass(Class<?> clazz, Set<Class<?>> visiting) {
        if (clazz.isPrimitive() || isSimple(clazz)) {
            return true;
        }
        if (isJdkClass(clazz)) {
            return !isOpaqueContainer(clazz);
        }
        if (!SETTLED_CLASSES.contains(clazz)) {
            return false;
        }
        if (!visiting.add(clazz)) {
            return true;
        }
        for (JsonFieldMeta field : JsonMetadata.get(clazz).getFields()) {
            if (!isStaticType(field.getGenericType(), visiting)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isStaticType(Type type, Set<Class<?>> visiting) {
        if (type instanceof Class<?> clazz) {
            if (clazz.isArray()) {
                return isStaticType(clazz.getComponentType(), visiting);
            }
            // Primitive classes report the abstract modifier, so they must be
            // handled before the abstract check.
            if (clazz.isPrimitive()) {
                return true;
            }
            if (clazz == Object.class || clazz.isInterface()
                    || Modifier.isAbstract(clazz.getModifiers())) {
                return false;
            }
            return analyseClass(clazz, visiting);
        }
        if (type instanceof ParameterizedType parameterized) {
            for (Type argument : parameterized.getActualTypeArguments()) {
                if (!isStaticType(argument, visiting)) {
                    return false;
                }
            }
            Type rawType = parameterized.getRawType();
            if (rawType instanceof Class<?> rawClass && !isSimple(rawClass)
                    && !isJdkClass(rawClass)) {
                return analyseClass(rawClass, visiting);
            }
            return true;
        }
        if (type instanceof GenericArrayType array) {
            return isStaticType(array.getGenericComponentType(), visiting);
        }
        // TypeVariable, WildcardType and anything unknown: the runtime type may differ.
        return false;
    }

    /**
     * JDK types whose elements or values are only known at runtime, so the walk
     * must inspect them.
     */
    private static boolean isOpaqueContainer(Class<?> clazz) {
        return clazz.isArray()
                || Collection.class.isAssignableFrom(clazz)
                || Map.class.isAssignableFrom(clazz)
                || clazz == Optional.class
                || clazz == AtomicReference.class;
    }

    private static void registerClass(Class<?> clazz, Set<Class<?>> visiting) {
        if (clazz == null || clazz.isPrimitive() || isSimple(clazz) || isJdkClass(clazz)) {
            return;
        }
        if (SETTLED_CLASSES.contains(clazz)) {
            return;
        }
        if (!visiting.add(clazz)) {
            return;
        }
        JsonClassMeta meta = JsonMetadata.get(clazz);
        if (meta.isAnnotated()) {
            registerWrapper(clazz, meta);
        }
        for (JsonFieldMeta field : meta.getFields()) {
            walkType(field.getGenericType(), visiting);
        }
        SETTLED_CLASSES.add(clazz);
    }

    private static void walkType(Type type, Set<Class<?>> visiting) {
        if (type instanceof Class<?> clazz) {
            if (clazz.isArray()) {
                walkType(clazz.getComponentType(), visiting);
            } else {
                registerClass(clazz, visiting);
            }
            return;
        }
        if (type instanceof ParameterizedType parameterized) {
            for (Type argument : parameterized.getActualTypeArguments()) {
                walkType(argument, visiting);
            }
            Type rawType = parameterized.getRawType();
            if (rawType instanceof Class<?> rawClass
                    && !Collection.class.isAssignableFrom(rawClass)
                    && !Map.class.isAssignableFrom(rawClass)
                    && rawClass != Optional.class) {
                registerClass(rawClass, visiting);
            }
            return;
        }
        if (type instanceof WildcardType wildcard) {
            for (Type bound : wildcard.getUpperBounds()) {
                walkType(bound, visiting);
            }
            for (Type bound : wildcard.getLowerBounds()) {
                walkType(bound, visiting);
            }
            return;
        }
        if (type instanceof TypeVariable<?> variable) {
            for (Type bound : variable.getBounds()) {
                walkType(bound, visiting);
            }
            return;
        }
        if (type instanceof GenericArrayType array) {
            walkType(array.getGenericComponentType(), visiting);
        }
    }

    private static boolean isSimple(Class<?> clazz) {
        return clazz.isPrimitive()
                || clazz.isEnum()
                || clazz == String.class
                || CharSequence.class.isAssignableFrom(clazz)
                || Number.class.isAssignableFrom(clazz)
                || clazz == Boolean.class
                || clazz == Character.class
                || clazz == BigDecimal.class
                || clazz == BigInteger.class
                || Date.class.isAssignableFrom(clazz)
                || Calendar.class.isAssignableFrom(clazz)
                || TemporalAccessor.class.isAssignableFrom(clazz)
                || clazz == UUID.class
                || clazz == Locale.class
                || clazz == Currency.class
                || clazz == Class.class
                || clazz == URI.class
                || clazz == URL.class;
    }

    private static boolean isJdkClass(Class<?> clazz) {
        String name = clazz.getName();
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jakarta.")
                || name.startsWith("sun.")
                || name.startsWith("com.sun.")
                || name.startsWith("com.alibaba.fastjson2.");
    }

    // ------------------------------------------------------------
    // Wrapper registration
    // ------------------------------------------------------------

    @SuppressWarnings("rawtypes")
    private static void registerWrapper(Class<?> clazz, JsonClassMeta meta) {
        if (REGISTERED_WRITERS.add(clazz)) {
            try {
                ObjectWriterProvider provider = JSONFactory.getDefaultObjectWriterProvider();
                ObjectWriter delegate = provider.getObjectWriter(clazz);
                if (delegate instanceof ObjectWriterAdapter adapter) {
                    provider.register(clazz, new AnnotatedObjectWriter(adapter, meta));
                } else {
                    REGISTERED_WRITERS.remove(clazz);
                }
            } catch (RuntimeException e) {
                REGISTERED_WRITERS.remove(clazz);
                throw e;
            }
        }

        if (REGISTERED_READERS.add(clazz)) {
            try {
                ObjectReaderProvider provider = JSONFactory.getDefaultObjectReaderProvider();
                ObjectReader delegate = provider.getObjectReader(clazz);
                if (delegate instanceof ObjectReaderAdapter adapter) {
                    provider.register(clazz, new AnnotatedObjectReader(adapter, meta));
                } else {
                    REGISTERED_READERS.remove(clazz);
                }
            } catch (RuntimeException e) {
                REGISTERED_READERS.remove(clazz);
                throw e;
            }
        }
    }

    // ------------------------------------------------------------
    // Writer
    // ------------------------------------------------------------

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final class AnnotatedObjectWriter implements ObjectWriter<Object> {

        private final ObjectWriterAdapter delegate;
        private final JsonClassMeta meta;
        private final FieldWriter[] writers;
        private final String[] keys;
        private final JsonFieldMeta[] metas;

        private AnnotatedObjectWriter(ObjectWriterAdapter delegate, JsonClassMeta meta) {
            this.delegate = delegate;
            this.meta = meta;
            List<FieldWriter> fieldWriters = delegate.getFieldWriters();
            if (fieldWriters == null || fieldWriters.isEmpty()) {
                this.writers = new FieldWriter[0];
                this.keys = new String[0];
                this.metas = new JsonFieldMeta[0];
                return;
            }
            // Resolve the project metadata and the output name once per field instead
            // of on every write.
            this.writers = fieldWriters.toArray(new FieldWriter[0]);
            this.keys = new String[writers.length];
            this.metas = new JsonFieldMeta[writers.length];
            for (int i = 0; i < writers.length; i++) {
                FieldWriter fieldWriter = writers[i];
                JsonFieldMeta fieldMeta = meta.findByMember(
                        fieldWriter.field, fieldWriter.method, fieldWriter.fieldName);
                metas[i] = fieldMeta;
                // Keep the name fastjson2 computed (which already includes Jackson
                // annotations) unless the project annotation overrides it.
                keys[i] = fieldMeta != null && fieldMeta.hasNameOverride()
                        ? fieldMeta.getJsonName()
                        : fieldWriter.fieldName;
            }
        }

        @Override
        public void write(JSONWriter writer, Object object, Object fieldName,
                          Type fieldType, long features) {
            writeFields(writer, object, fieldName, fieldType, features, true);
        }

        @Override
        public void writeJSONB(JSONWriter writer, Object object, Object fieldName,
                               Type fieldType, long features) {
            // JSONB has no colon separator between a name and its value.
            writeFields(writer, object, fieldName, fieldType, features, false);
        }

        private void writeFields(JSONWriter writer, Object object, Object fieldName,
                                 Type fieldType, long features, boolean colon) {
            if (object == null) {
                writer.writeNull();
                return;
            }
            if (writers.length == 0) {
                delegate.write(writer, object, fieldName, fieldType, features);
                return;
            }

            writer.startObject();
            for (int i = 0; i < writers.length; i++) {
                JsonFieldMeta fieldMeta = metas[i];
                if (fieldMeta != null && fieldMeta.isIgnored()) {
                    continue;
                }
                Object value;
                try {
                    value = writers[i].getFieldValue(object);
                } catch (RuntimeException e) {
                    throw new JSONException("Cannot read JSON field '" + keys[i] + "'", e);
                }
                prepareForSerialization(value);
                writer.writeName(keys[i]);
                if (colon) {
                    writer.writeColon();
                }
                writer.writeAny(writeValue(fieldMeta, value));
            }
            writer.endObject();
        }

        @SuppressWarnings("unchecked")
        private Object writeValue(JsonFieldMeta meta, Object value) {
            if (meta == null) {
                return value;
            }
            if (meta.hasSerializer()) {
                try {
                    return ((JsonFieldSerializer<Object>) meta.getSerializer()).serialize(value);
                } catch (RuntimeException e) {
                    throw new JsonException("@JsonUsing serializer failed for field '"
                            + meta.getJavaName() + "'", e);
                }
            }
            return JsonValueFormat.format(value, meta);
        }
    }

    // ------------------------------------------------------------
    // Reader
    // ------------------------------------------------------------

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final class AnnotatedObjectReader implements ObjectReader<Object> {

        private final ObjectReaderAdapter delegate;
        private final JsonClassMeta meta;
        private final FieldReader[] readers;
        private final JsonFieldMeta[] metas;
        private final String[] inputKeys;
        private final Set<String> handledKeys;
        private volatile boolean mapBinding = true;

        private AnnotatedObjectReader(ObjectReaderAdapter delegate, JsonClassMeta meta) {
            this.delegate = delegate;
            this.meta = meta;
            FieldReader[] fieldReaders = delegate.getFieldReaders();
            if (fieldReaders == null || fieldReaders.length == 0) {
                this.readers = new FieldReader[0];
                this.metas = new JsonFieldMeta[0];
                this.inputKeys = new String[0];
                this.handledKeys = Set.of();
                return;
            }
            this.readers = fieldReaders;
            this.metas = new JsonFieldMeta[readers.length];
            this.inputKeys = new String[readers.length];
            // The set of input keys this reader consumes is fixed per class, so it is
            // built once instead of on every read.
            Set<String> handled = new HashSet<>();
            for (int i = 0; i < readers.length; i++) {
                FieldReader fieldReader = readers[i];
                JsonFieldMeta fieldMeta = meta.findByMember(
                        fieldReader.field, fieldReader.method, fieldReader.fieldName);
                metas[i] = fieldMeta;
                inputKeys[i] = fieldMeta != null && fieldMeta.hasNameOverride()
                        ? fieldMeta.getJsonName()
                        : fieldReader.fieldName;
                if (fieldMeta != null) {
                    handled.add(fieldMeta.getJsonName());
                    handled.add(fieldMeta.getJavaName());
                }
                handled.add(fieldReader.fieldName);
            }
            this.handledKeys = handled;
        }

        @Override
        public Object readObject(JSONReader reader, Type fieldType, Object fieldName, long features) {
            if (readers.length == 0) {
                return delegate.readObject(reader, fieldType, fieldName, features);
            }

            JSONObject json = reader.read(JSONObject.class);
            if (json == null) {
                return null;
            }

            Map<String, Object> normalized = new LinkedHashMap<>();

            for (int i = 0; i < readers.length; i++) {
                FieldReader fieldReader = readers[i];
                JsonFieldMeta fieldMeta = metas[i];
                if (fieldMeta != null && fieldMeta.isIgnored()) {
                    continue;
                }

                Object raw = findValue(json, inputKeys[i], fieldMeta, fieldReader.fieldName);
                if (raw == NOT_FOUND) {
                    continue;
                }
                normalized.put(fieldReader.fieldName,
                        readValue(fieldMeta, raw, fieldReader.fieldClass));
            }

            // Preserve unknown/extra properties for @JsonAnySetter-style handling.
            for (Map.Entry<String, Object> entry : json.entrySet()) {
                if (!handledKeys.contains(entry.getKey())) {
                    normalized.put(entry.getKey(), entry.getValue());
                }
            }

            // Bind the normalized values directly; going through JSON text would
            // re-encode and re-parse every field on every call. Some delegates cannot
            // be built from a map, in which case the text path is used instead.
            if (mapBinding) {
                try {
                    return delegate.createInstance(normalized, features);
                } catch (UnsupportedOperationException e) {
                    mapBinding = false;
                }
            }
            String jsonText = JSON.toJSONString(normalized);
            return delegate.readObject(JSONReader.of(jsonText), fieldType, fieldName, features);
        }

        @Override
        public Object readJSONBObject(JSONReader reader, Type fieldType, Object fieldName,
                                      long features) {
            return readObject(reader, fieldType, fieldName, features);
        }

        @SuppressWarnings("unchecked")
        private Object readValue(JsonFieldMeta meta, Object raw, Class<?> targetType) {
            if (meta == null) {
                return raw;
            }
            if (meta.hasDeserializer()) {
                try {
                    return ((JsonFieldDeserializer<Object>) meta.getDeserializer()).deserialize(raw);
                } catch (RuntimeException e) {
                    throw new JsonException("@JsonUsing deserializer failed for field '"
                            + meta.getJavaName() + "'", e);
                }
            }
            return JsonValueFormat.parse(raw, targetType, meta);
        }

        private Object findValue(JSONObject json, String inputKey,
                                 JsonFieldMeta meta, String delegateKey) {
            if (json.containsKey(inputKey)) {
                return json.get(inputKey);
            }
            if (meta != null && !inputKey.equals(meta.getJavaName())
                    && json.containsKey(meta.getJavaName())) {
                return json.get(meta.getJavaName());
            }
            if (!inputKey.equals(delegateKey) && json.containsKey(delegateKey)) {
                return json.get(delegateKey);
            }
            return NOT_FOUND;
        }
    }

    private static final Object NOT_FOUND = new Object();
}
