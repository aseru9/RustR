package net.rustr.engine;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import net.rustr.ClientConfig;

public final class JeiParallelSearchBridge {
    private static volatile boolean initialized = false;
    private static volatile boolean available = false;
    private static Field parserField;
    private static Field searchablesField;
    private static Method getPrefixInfoMethod;
    private static Method createSearchableMethod;
    private static Method updateCombinedMethod;
    private static Method tokenPrefixInfoMethod;
    private static Method prefixGetModeMethod;

    private JeiParallelSearchBridge() {
    }

    public static boolean isParallelSafeIndex(Object index) {
        if (index == null || Runtime.getRuntime().availableProcessors() < 3) {
            return false;
        }
        if (!ClientConfig.deferredJeiInit) {
            return false;
        }
        String name = index.toString();
        return "UNPREFIXED".equals(name)
            || "MOD_NAMES".equals(name)
            || "TAGS".equals(name)
            || "CREATIVE_TABS".equals(name)
            || "IDENTIFIERS".equals(name);
    }

    public static boolean isLazyTooltipIndex(Object index, Collection<?> ingredients) {
        if (index == null || ingredients == null || ingredients.size() < 1024) {
            return false;
        }
        if (!ClientConfig.deferredJeiInit) {
            return false;
        }
        return "TOOLTIPS".equals(index.toString());
    }

    private static boolean ensureInit(Object elementSearch) {
        if (initialized) {
            return available;
        }
        synchronized (JeiParallelSearchBridge.class) {
            if (initialized) {
                return available;
            }
            try {
                Class<?> searchCls = elementSearch.getClass();
                Field pf = searchCls.getDeclaredField("elementPrefixParser");
                pf.setAccessible(true);
                Field sf = searchCls.getDeclaredField("prefixedSearchables");
                sf.setAccessible(true);
                Method gpi = null;
                for (Method m : pf.getType().getDeclaredMethods()) {
                    if ("getPrefixInfo".equals(m.getName()) && m.getParameterCount() == 1) {
                        m.setAccessible(true);
                        gpi = m;
                        break;
                    }
                }
                Method cs = null;
                Method uc = null;
                for (Method m : searchCls.getDeclaredMethods()) {
                    if ("createSearchable".equals(m.getName()) && m.getParameterCount() == 2) {
                        m.setAccessible(true);
                        cs = m;
                    } else if ("updateCombinedSearchables".equals(m.getName()) && m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        uc = m;
                    }
                }
                if (gpi != null && cs != null && uc != null) {
                    parserField = pf;
                    searchablesField = sf;
                    getPrefixInfoMethod = gpi;
                    createSearchableMethod = cs;
                    updateCombinedMethod = uc;
                    available = true;
                }
            } catch (Throwable ignored) {
                available = false;
            }
            initialized = true;
            return available;
        }
    }

    public static Object resolvePrefixInfo(Object elementSearch, Object index) {
        if (!ensureInit(elementSearch)) {
            return null;
        }
        try {
            Object parser = parserField.get(elementSearch);
            if (parser == null) {
                return null;
            }
            return getPrefixInfoMethod.invoke(parser, index);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isTooltipDeferAllowed(Object prefixInfo) {
        if (prefixInfo == null) {
            return false;
        }
        try {
            Method m = prefixGetModeMethod;
            if (m == null) {
                m = prefixInfo.getClass().getMethod("getMode");
                m.setAccessible(true);
                prefixGetModeMethod = m;
            }
            Object mode = m.invoke(prefixInfo);
            return mode != null && "REQUIRE_PREFIX".equals(mode.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isTooltipToken(Object tokenInfo, Object tooltipPrefixInfo) {
        if (tokenInfo == null || tooltipPrefixInfo == null) {
            return false;
        }
        try {
            Method m = tokenPrefixInfoMethod;
            if (m == null) {
                m = tokenInfo.getClass().getDeclaredMethod("prefixInfo");
                m.setAccessible(true);
                tokenPrefixInfoMethod = m;
            }
            Object pi = m.invoke(tokenInfo);
            return pi == tooltipPrefixInfo;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    public static void materializeDeferred(Object elementSearch, Object prefixInfo, Collection<?> ingredients) {
        if (prefixInfo == null || ingredients == null || !available) {
            return;
        }
        try {
            Object searchable = createSearchableMethod.invoke(null, prefixInfo, ingredients);
            if (searchable != null) {
                Map<Object, Object> map = (Map<Object, Object>)searchablesField.get(elementSearch);
                if (map != null) {
                    map.put(prefixInfo, searchable);
                    updateCombinedMethod.invoke(elementSearch);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static CompletableFuture<Object[]> submitBuild(Object elementSearch, Object index, Collection<?> ingredients) {
        if (ingredients == null || ingredients.size() < 256 || !ensureInit(elementSearch)) {
            return null;
        }
        try {
            Object prefixInfo = resolvePrefixInfo(elementSearch, index);
            if (prefixInfo == null) {
                return null;
            }
            final List<?> snapshot = new ArrayList<>(ingredients);
            return CompletableFuture.supplyAsync(() -> {
                try {
                    Object searchable = createSearchableMethod.invoke(null, prefixInfo, snapshot);
                    return new Object[]{prefixInfo, searchable, snapshot};
                } catch (Throwable t) {
                    return new Object[]{prefixInfo, null, snapshot};
                }
            }, ForkJoinPool.commonPool());
        } catch (Throwable ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static void finishBuilds(Object elementSearch, List<CompletableFuture<Object[]>> futures) {
        if (futures == null || futures.isEmpty() || !available) {
            return;
        }
        try {
            Map<Object, Object> map = (Map<Object, Object>)searchablesField.get(elementSearch);
            if (map == null) {
                return;
            }
            for (CompletableFuture<Object[]> future : futures) {
                try {
                    Object[] res = future.join();
                    if (res == null || res[0] == null) {
                        continue;
                    }
                    Object prefixInfo = res[0];
                    Object searchable = res[1];
                    if (searchable == null && res[2] != null) {
                        searchable = createSearchableMethod.invoke(null, prefixInfo, res[2]);
                    }
                    if (searchable != null) {
                        map.put(prefixInfo, searchable);
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
