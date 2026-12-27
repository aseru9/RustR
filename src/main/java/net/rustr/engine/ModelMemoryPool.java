package net.rustr.engine;

import com.google.common.collect.ImmutableMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.rustr.compat.CompatRegistry;
import net.rustr.nativecore.RustBridge;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.RenderTypeGroup;
import org.joml.Vector3f;

public final class ModelMemoryPool {
    private static final boolean FERRITECORE_LOADED = CompatRegistry.isModLoaded("ferritecore");
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Map<Direction, List<BakedQuad>> EMPTY_FACES = buildEmptyFaces();

    private static final ConcurrentHashMap<VertexKey, int[]> VERTEX_POOL = new ConcurrentHashMap<>(4096);
    private static final ConcurrentHashMap<TransformsKey, ItemTransforms> TRANSFORMS_POOL = new ConcurrentHashMap<>(256);
    private static final ConcurrentHashMap<RenderType, ChunkRenderTypeSet> BLOCK_RT_POOL = new ConcurrentHashMap<>(16);
    private static final ConcurrentHashMap<RenderType, List<RenderType>> ITEM_RT_POOL = new ConcurrentHashMap<>(16);

    private static final int MAX_VERTEX_ENTRIES = 65536;
    private static final int MAX_TRANSFORM_ENTRIES = 2048;

    private ModelMemoryPool() {
    }

    public static boolean isFerriteCorePresent() {
        return FERRITECORE_LOADED;
    }

    public static void clearTransientPools() {
        VERTEX_POOL.clear();
        TRANSFORMS_POOL.clear();
    }

    public static int[] deduplicateVertices(int[] vertices) {
        if (FERRITECORE_LOADED || vertices == null || vertices.length == 0) {
            return vertices;
        }
        long h = RustBridge.hashIntArray(vertices);
        VertexKey key = new VertexKey(vertices, h);
        int[] existing = VERTEX_POOL.get(key);
        if (existing != null) {
            return existing;
        }
        if (VERTEX_POOL.size() >= MAX_VERTEX_ENTRIES) {
            return vertices;
        }
        int[] raced = VERTEX_POOL.putIfAbsent(key, vertices);
        return raced != null ? raced : vertices;
    }

    public static <T> List<T> compactList(List<T> list) {
        if (list == null) {
            return null;
        }
        int size = list.size();
        if (size == 0) {
            return List.of();
        }
        if (list.getClass().getName().startsWith("java.util.ImmutableCollections$")) {
            return list;
        }
        for (int i = 0; i < size; i++) {
            if (list.get(i) == null) {
                return list;
            }
        }
        if (size == 1) {
            return List.of(list.get(0));
        }
        if (size == 2) {
            return List.of(list.get(0), list.get(1));
        }
        return List.copyOf(list);
    }

    public static Map<Direction, List<BakedQuad>> compactCulledFaces(Map<Direction, List<BakedQuad>> map) {
        if (FERRITECORE_LOADED || map == null || map == EMPTY_FACES) {
            return map;
        }
        if (map.isEmpty()) {
            return Map.of();
        }
        boolean allEmpty = map.size() == DIRECTIONS.length;
        if (allEmpty) {
            for (Direction d : DIRECTIONS) {
                List<BakedQuad> q = map.get(d);
                if (q == null || !q.isEmpty()) {
                    allEmpty = false;
                    break;
                }
            }
        }
        if (allEmpty) {
            return EMPTY_FACES;
        }
        try {
            for (Direction d : DIRECTIONS) {
                List<BakedQuad> q = map.get(d);
                if (q != null) {
                    List<BakedQuad> c = compactList(q);
                    if (c != q) {
                        map.put(d, c);
                    }
                }
            }
        } catch (UnsupportedOperationException ignored) {
        }
        return map;
    }

    public static ItemTransforms internTransforms(ItemTransforms transforms) {
        if (transforms == null || transforms == ItemTransforms.NO_TRANSFORMS) {
            return transforms;
        }
        boolean hasModded = transforms.moddedTransforms != null && !transforms.moddedTransforms.isEmpty();
        if (!hasModded
            && transforms.thirdPersonLeftHand == ItemTransform.NO_TRANSFORM
            && transforms.thirdPersonRightHand == ItemTransform.NO_TRANSFORM
            && transforms.firstPersonLeftHand == ItemTransform.NO_TRANSFORM
            && transforms.firstPersonRightHand == ItemTransform.NO_TRANSFORM
            && transforms.head == ItemTransform.NO_TRANSFORM
            && transforms.gui == ItemTransform.NO_TRANSFORM
            && transforms.ground == ItemTransform.NO_TRANSFORM
            && transforms.fixed == ItemTransform.NO_TRANSFORM) {
            return ItemTransforms.NO_TRANSFORMS;
        }
        TransformsKey key = new TransformsKey(transforms);
        ItemTransforms existing = TRANSFORMS_POOL.get(key);
        if (existing != null) {
            return existing;
        }
        if (TRANSFORMS_POOL.size() >= MAX_TRANSFORM_ENTRIES) {
            return transforms;
        }
        ItemTransforms raced = TRANSFORMS_POOL.putIfAbsent(key, transforms);
        return raced != null ? raced : transforms;
    }

    public static ChunkRenderTypeSet internBlockRenderTypes(ChunkRenderTypeSet current, RenderTypeGroup group) {
        if (current == null || group == null || group.isEmpty() || group.block() == null) {
            return current;
        }
        return BLOCK_RT_POOL.computeIfAbsent(group.block(), ignored -> current);
    }

    public static List<RenderType> internItemRenderTypes(List<RenderType> current, RenderType key) {
        if (current == null || key == null || current.size() != 1) {
            return current;
        }
        return ITEM_RT_POOL.computeIfAbsent(key, ignored -> List.of(current.get(0)));
    }

    private static Map<Direction, List<BakedQuad>> buildEmptyFaces() {
        EnumMap<Direction, List<BakedQuad>> map = new EnumMap<>(Direction.class);
        for (Direction d : DIRECTIONS) {
            map.put(d, List.of());
        }
        return Collections.unmodifiableMap(map);
    }

    private static boolean sameVec(Vector3f a, Vector3f b) {
        return Float.floatToRawIntBits(a.x) == Float.floatToRawIntBits(b.x)
            && Float.floatToRawIntBits(a.y) == Float.floatToRawIntBits(b.y)
            && Float.floatToRawIntBits(a.z) == Float.floatToRawIntBits(b.z);
    }

    private static int hashVec(int h, Vector3f v) {
        h = 31 * h + Float.floatToRawIntBits(v.x);
        h = 31 * h + Float.floatToRawIntBits(v.y);
        return 31 * h + Float.floatToRawIntBits(v.z);
    }

    private static boolean sameTransform(ItemTransform a, ItemTransform b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null || a == ItemTransform.NO_TRANSFORM || b == ItemTransform.NO_TRANSFORM) {
            return false;
        }
        return sameVec(a.rotation, b.rotation)
            && sameVec(a.translation, b.translation)
            && sameVec(a.scale, b.scale)
            && sameVec(a.rightRotation, b.rightRotation);
    }

    private static int hashTransform(ItemTransform t) {
        if (t == null) {
            return 0;
        }
        if (t == ItemTransform.NO_TRANSFORM) {
            return 0x5A5A5A5A;
        }
        int h = hashVec(1, t.rotation);
        h = hashVec(h, t.translation);
        h = hashVec(h, t.scale);
        return hashVec(h, t.rightRotation);
    }

    private static final class VertexKey {
        final int[] data;
        final long fullHash;
        final int hash32;

        VertexKey(int[] data, long fullHash) {
            this.data = data;
            this.fullHash = fullHash;
            this.hash32 = (int)(fullHash ^ (fullHash >>> 32));
        }

        @Override
        public int hashCode() {
            return this.hash32;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof VertexKey other)) {
                return false;
            }
            return this.fullHash == other.fullHash && Arrays.equals(this.data, other.data);
        }
    }

    private static final class TransformsKey {
        final ItemTransforms ref;
        final ImmutableMap<?, ?> modded;
        final int hash;

        TransformsKey(ItemTransforms src) {
            this.ref = src;
            this.modded = src.moddedTransforms != null && !src.moddedTransforms.isEmpty() ? src.moddedTransforms : ImmutableMap.of();
            int h = hashTransform(src.thirdPersonLeftHand);
            h = 31 * h + hashTransform(src.thirdPersonRightHand);
            h = 31 * h + hashTransform(src.firstPersonLeftHand);
            h = 31 * h + hashTransform(src.firstPersonRightHand);
            h = 31 * h + hashTransform(src.head);
            h = 31 * h + hashTransform(src.gui);
            h = 31 * h + hashTransform(src.ground);
            h = 31 * h + hashTransform(src.fixed);
            h = 31 * h + this.modded.size();
            this.hash = h;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof TransformsKey other)) {
                return false;
            }
            ItemTransforms a = this.ref;
            ItemTransforms b = other.ref;
            if (!sameTransform(a.thirdPersonLeftHand, b.thirdPersonLeftHand)
                || !sameTransform(a.thirdPersonRightHand, b.thirdPersonRightHand)
                || !sameTransform(a.firstPersonLeftHand, b.firstPersonLeftHand)
                || !sameTransform(a.firstPersonRightHand, b.firstPersonRightHand)
                || !sameTransform(a.head, b.head)
                || !sameTransform(a.gui, b.gui)
                || !sameTransform(a.ground, b.ground)
                || !sameTransform(a.fixed, b.fixed)) {
                return false;
            }
            if (this.modded.size() != other.modded.size()) {
                return false;
            }
            for (Map.Entry<?, ?> e : this.modded.entrySet()) {
                Object bv = other.modded.get(e.getKey());
                Object av = e.getValue();
                if (av instanceof ItemTransform ta && bv instanceof ItemTransform tb) {
                    if (!sameTransform(ta, tb)) {
                        return false;
                    }
                } else if (!Objects.equals(av, bv)) {
                    return false;
                }
            }
            return true;
        }
    }
}
