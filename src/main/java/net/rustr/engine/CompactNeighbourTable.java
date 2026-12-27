package net.rustr.engine;

import com.google.common.collect.Table;
import com.google.common.collect.Tables;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.state.properties.Property;

public final class CompactNeighbourTable<S> implements Table<Property<?>, Comparable<?>, S> {
    private static final ConcurrentHashMap<LayoutKey, Layout> LAYOUT_POOL = new ConcurrentHashMap<>(512);
    private final Layout layout;
    private final Object[] states;

    private CompactNeighbourTable(Layout layout, Object[] states) {
        this.layout = layout;
        this.states = states;
    }

    public static <S> Table<Property<?>, Comparable<?>, S> compact(Table<Property<?>, Comparable<?>, S> source) {
        if (source == null || source.isEmpty() || source instanceof CompactNeighbourTable) {
            return source;
        }
        Set<Property<?>> rows = source.rowKeySet();
        int propCount = rows.size();
        if (propCount == 0) {
            return source;
        }
        Property<?>[] props = rows.toArray(new Property<?>[0]);
        Layout layout = LAYOUT_POOL.computeIfAbsent(new LayoutKey(props), ignored -> new Layout(props));
        Object[] flat = new Object[layout.totalSlots];
        for (int i = 0; i < propCount; i++) {
            Property<?> prop = layout.props[i];
            int base = layout.offsets[i];
            Comparable<?>[] vals = layout.propValues[i];
            Map<Comparable<?>, S> rowMap = source.row(prop);
            for (int j = 0; j < vals.length; j++) {
                flat[base + j] = rowMap.get(vals[j]);
            }
        }
        return new CompactNeighbourTable<>(layout, flat);
    }

    @Override
    @SuppressWarnings("unchecked")
    @Nullable
    public S get(@Nullable Object rowKey, @Nullable Object columnKey) {
        if (!(rowKey instanceof Property<?> prop) || columnKey == null) {
            return null;
        }
        int rowIdx = this.layout.indexOfProp(prop);
        if (rowIdx < 0) {
            return null;
        }
        int valIdx = this.layout.indexOfValue(rowIdx, columnKey);
        if (valIdx < 0) {
            return null;
        }
        return (S)this.states[this.layout.offsets[rowIdx] + valIdx];
    }

    @Override
    public boolean contains(@Nullable Object rowKey, @Nullable Object columnKey) {
        return get(rowKey, columnKey) != null;
    }

    @Override
    public boolean containsRow(@Nullable Object rowKey) {
        return rowKey instanceof Property<?> p && this.layout.indexOfProp(p) >= 0;
    }

    @Override
    public boolean containsColumn(@Nullable Object columnKey) {
        if (columnKey == null) {
            return false;
        }
        for (int i = 0; i < this.layout.props.length; i++) {
            int valIdx = this.layout.indexOfValue(i, columnKey);
            if (valIdx >= 0 && this.states[this.layout.offsets[i] + valIdx] != null) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean containsValue(@Nullable Object value) {
        if (value == null) {
            return false;
        }
        for (Object s : this.states) {
            if (value.equals(s)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isEmpty() {
        return size() == 0;
    }

    @Override
    public int size() {
        int count = 0;
        for (Object s : this.states) {
            if (s != null) {
                count++;
            }
        }
        return count;
    }

    @Override
    public void clear() {
        throw new UnsupportedOperationException();
    }

    @Override
    public S put(Property<?> rowKey, Comparable<?> columnKey, S value) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void putAll(Table<? extends Property<?>, ? extends Comparable<?>, ? extends S> table) {
        throw new UnsupportedOperationException();
    }

    @Override
    public S remove(@Nullable Object rowKey, @Nullable Object columnKey) {
        throw new UnsupportedOperationException();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<Comparable<?>, S> row(Property<?> rowKey) {
        int rowIdx = this.layout.indexOfProp(rowKey);
        if (rowIdx < 0) {
            return Collections.emptyMap();
        }
        int base = this.layout.offsets[rowIdx];
        Comparable<?>[] vals = this.layout.propValues[rowIdx];
        Map<Comparable<?>, S> map = new LinkedHashMap<>(vals.length);
        for (int j = 0; j < vals.length; j++) {
            S s = (S)this.states[base + j];
            if (s != null) {
                map.put(vals[j], s);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    @Override
    public Map<Property<?>, S> column(Comparable<?> columnKey) {
        Map<Property<?>, S> map = new LinkedHashMap<>();
        for (int i = 0; i < this.layout.props.length; i++) {
            S s = get(this.layout.props[i], columnKey);
            if (s != null) {
                map.put(this.layout.props[i], s);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Set<Cell<Property<?>, Comparable<?>, S>> cellSet() {
        Set<Cell<Property<?>, Comparable<?>, S>> cells = new LinkedHashSet<>(this.states.length);
        for (int i = 0; i < this.layout.props.length; i++) {
            Property<?> prop = this.layout.props[i];
            int base = this.layout.offsets[i];
            Comparable<?>[] vals = this.layout.propValues[i];
            for (int j = 0; j < vals.length; j++) {
                S s = (S)this.states[base + j];
                if (s != null) {
                    cells.add(Tables.immutableCell(prop, vals[j], s));
                }
            }
        }
        return Collections.unmodifiableSet(cells);
    }

    @Override
    public Set<Property<?>> rowKeySet() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(this.layout.props)));
    }

    @Override
    public Set<Comparable<?>> columnKeySet() {
        Set<Comparable<?>> set = new LinkedHashSet<>();
        for (Comparable<?>[] arr : this.layout.propValues) {
            Collections.addAll(set, arr);
        }
        return Collections.unmodifiableSet(set);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Collection<S> values() {
        List<S> out = new ArrayList<>(this.states.length);
        for (Object s : this.states) {
            if (s != null) {
                out.add((S)s);
            }
        }
        return Collections.unmodifiableList(out);
    }

    @Override
    public Map<Property<?>, Map<Comparable<?>, S>> rowMap() {
        return new AbstractMap<>() {
            @Override
            public Set<Entry<Property<?>, Map<Comparable<?>, S>>> entrySet() {
                Set<Entry<Property<?>, Map<Comparable<?>, S>>> entries = new LinkedHashSet<>(layout.props.length);
                for (Property<?> p : layout.props) {
                    entries.add(new SimpleImmutableEntry<>(p, row(p)));
                }
                return Collections.unmodifiableSet(entries);
            }

            @Override
            public Map<Comparable<?>, S> get(Object key) {
                return key instanceof Property<?> p ? row(p) : null;
            }
        };
    }

    @Override
    public Map<Comparable<?>, Map<Property<?>, S>> columnMap() {
        Map<Comparable<?>, Map<Property<?>, S>> out = new LinkedHashMap<>();
        for (Comparable<?> col : columnKeySet()) {
            Map<Property<?>, S> m = column(col);
            if (!m.isEmpty()) {
                out.put(col, m);
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static final class Layout {
        final Property<?>[] props;
        final Comparable<?>[][] propValues;
        final int[] offsets;
        final int totalSlots;

        Layout(Property<?>[] props) {
            this.props = props;
            this.propValues = new Comparable<?>[props.length][];
            this.offsets = new int[props.length];
            int off = 0;
            for (int i = 0; i < props.length; i++) {
                Collection<?> possible = props[i].getPossibleValues();
                Comparable<?>[] arr = new Comparable<?>[possible.size()];
                int k = 0;
                for (Object v : possible) {
                    arr[k++] = (Comparable<?>)v;
                }
                this.propValues[i] = arr;
                this.offsets[i] = off;
                off += arr.length;
            }
            this.totalSlots = off;
        }

        int indexOfProp(Property<?> prop) {
            for (int i = 0; i < this.props.length; i++) {
                if (this.props[i] == prop) {
                    return i;
                }
            }
            for (int i = 0; i < this.props.length; i++) {
                if (this.props[i].equals(prop)) {
                    return i;
                }
            }
            return -1;
        }

        int indexOfValue(int rowIdx, Object val) {
            Comparable<?>[] vals = this.propValues[rowIdx];
            for (int j = 0; j < vals.length; j++) {
                if (vals[j] == val) {
                    return j;
                }
            }
            for (int j = 0; j < vals.length; j++) {
                if (vals[j].equals(val)) {
                    return j;
                }
            }
            return -1;
        }
    }

    private static final class LayoutKey {
        final Property<?>[] props;
        final int hash;

        LayoutKey(Property<?>[] props) {
            this.props = props;
            this.hash = Arrays.hashCode(props);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(Object obj) {
            return this == obj || (obj instanceof LayoutKey other && Arrays.equals(this.props, other.props));
        }
    }
}
