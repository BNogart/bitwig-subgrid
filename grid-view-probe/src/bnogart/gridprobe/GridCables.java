package bnogart.gridprobe;

import bitwig.obf.qVP; // Grid editor model
import bitwig.obf.tRH; // native output endpoint
import bitwig.obf.zjl; // native input endpoint; byf() is its connected output
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * dev.206 ("the Grid is the truth", GRID-IS-TRUTH-SKETCH.md): one read of a Grid's cables, shared by every SubGrid
 * row and harness channel of a tick. Read-only: which output feeds each input, which inputs each output feeds, and
 * the Grid module that owns each endpoint (hidden modules included). Kept until the Grid changes (at most 1 s, dev.217).
 */
final class GridCables {
    private GridCables() { }

    final Map<Object, Object> feeds = new IdentityHashMap<>();       // input -> its output
    final Map<Object, List<Object>> fed = new IdentityHashMap<>();   // output -> its inputs
    final Map<Object, Object> owner = new IdentityHashMap<>();       // endpoint -> Grid module
    final Set<Object> modules = Collections.newSetFromMap(new IdentityHashMap<>());
    private long at;
    /** dev.213 (audit GVP-042): false when the read failed; followers then change nothing. */
    boolean complete = true;
    /**
     * dev.213 (audit GVP-039, GVP-040, GVP-041): when each input got its current cable (ms; 0: already so when the
     * probe first read this Grid). A follower takes a cable as the successor of one it tracked only when it is new;
     * a cable that was already there is someone else's (a fan-out branch, a sibling input).
     */
    private final Map<Object, Long> since = new IdentityHashMap<>();
    static final long NEW_MS = 5000;

    /** True when this input got its current cable recently (after the probe's earlier reads of this Grid). */
    boolean isNew(Object in) {
        Long t = since.get(in);
        return t != null && t > 0 && System.currentTimeMillis() - t < NEW_MS;
    }

    /** True when a cable joins the two modules, either way. */
    boolean linked(Object a, Object b) {
        if (a == null || b == null) return false;
        for (Map.Entry<Object, Object> e : feeds.entrySet()) {
            Object i = owner(e.getKey()), o = owner(e.getValue());
            if ((i == a && o == b) || (i == b && o == a)) return true;
        }
        return false;
    }

    Object feeds(Object in) { return feeds.get(in); }
    List<Object> fed(Object out) { List<Object> l = fed.get(out); return l == null ? List.of() : l; }
    Object owner(Object endpoint) { return endpoint == null ? null : owner.get(endpoint); }
    boolean present(Object module) { return module != null && modules.contains(module); }

    private static final Map<qVP, GridCables> CACHE = new WeakHashMap<>();
    private static final Map<qVP, GridCables> LAST_GOOD = new WeakHashMap<>(); // dev.213: the last complete read, for cable ages
    private static long reads, slow, failures;
    static long reads() { return reads; } // dev.215: reads per Grid change (audit GVP-046)

    static GridCables of(qVP grid) {
        long now = System.nanoTime();
        synchronized (CACHE) {
            GridCables c = CACHE.get(grid);
            // dev.217 (user: bigger SubGrids, check the performance; dev.216 log: 265 modules read in 10-31 ms, about 15
            // reads a second while only looking): Bitwig's "Grid changed" event forgets the read (stale), so a read is
            // kept up to 1 s (was 50 ms), the fallback for changes that send no event
            if (c != null && now - c.at < 1_000_000_000L) return c;
        }
        GridCables c = read(grid);
        if (c == null) { // dev.213 (audit GVP-042): a failed read is not published; the last complete one, marked incomplete
            GridCables last;
            synchronized (CACHE) { last = LAST_GOOD.get(grid); }
            GridCables stand = new GridCables();
            if (last != null) { stand.feeds.putAll(last.feeds); stand.fed.putAll(last.fed); stand.owner.putAll(last.owner); stand.modules.addAll(last.modules); stand.since.putAll(last.since); }
            stand.complete = false;
            return stand;
        }
        long wall = System.currentTimeMillis();
        synchronized (CACHE) {
            GridCables last = LAST_GOOD.get(grid);
            for (Map.Entry<Object, Object> e : c.feeds.entrySet()) {
                Object in = e.getKey();
                if (last == null) { c.since.put(in, 0L); continue; }
                Long t = last.since.get(in);
                c.since.put(in, last.feeds.get(in) == e.getValue() && t != null ? t : wall);
            }
            LAST_GOOD.put(grid, c);
        }
        c.at = System.nanoTime();
        long ms = (c.at - now) / 1_000_000;
        reads++;
        if (reads == 1 || (ms > 5 && slow++ % 100 == 0))
            GridProbe.MOD.log("GridCables: read " + c.modules.size() + " module(s), " + c.feeds.size() + " cable(s) in " + ms + " ms (read " + reads + ")");
        synchronized (CACHE) { CACHE.put(grid, c); }
        return c;
    }

    /**
     * dev.217: for drawing: the last read, however old, never a new one (a frame must not read the Grid; the
     * row drawing read it every frame once the cache had expired). Reads only when there is none yet.
     */
    static GridCables cached(qVP grid) {
        synchronized (CACHE) { GridCables c = CACHE.get(grid); if (c != null) return c; GridCables last = LAST_GOOD.get(grid); if (last != null) return last; }
        return of(grid);
    }

    /** Forgets the cached read (after the probe itself changed cables). */
    static void stale(qVP grid) { synchronized (CACHE) { CACHE.remove(grid); } }

    private static GridCables read(qVP grid) {
        GridCables c = new GridCables();
        try {
            c.modules.addAll(grid.dvk());
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<Object> covered = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Object m : grid.dvk()) {
                if (covered.contains(m) || !(m instanceof com.bitwig.ramona.core.IqI root)) continue;
                // the query is not limited to the module it starts from (dev.196 log): modules whose inputs it already
                // returned are not asked again
                for (Object o : com.bitwig.ramona.core.m1k.Gef(root, zjl.class, (String) null)) {
                    if (!seen.add(o)) continue;
                    Object mine = moduleOf(o, c.modules);
                    if (mine == null) continue;
                    covered.add(mine);
                    c.owner.put(o, mine);
                    tRH src = ((zjl) o).byf();
                    if (src == null) continue;
                    c.feeds.put(o, src);
                    c.fed.computeIfAbsent(src, k -> new ArrayList<>()).add(o);
                    if (!c.owner.containsKey(src)) c.owner.put(src, moduleOf(src, c.modules));
                }
            }
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            if (failures++ % 50 == 0) GridProbe.MOD.log("GridCables: could not read the Grid's cables (" + failures + " time(s)); nothing follows until a read succeeds", failure);
            return null;
        }
        return c;
    }

    /** The owner of an output that feeds nothing (not in the read): walk up to the Grid module. */
    Object ownerOf(Object endpoint) {
        Object o = owner(endpoint);
        return o != null ? o : moduleOf(endpoint, modules);
    }

    static Object moduleOf(Object o, Set<Object> modules) {
        for (int i = 0; i < 10 && o != null; i++) {
            if (modules.contains(o)) return o;
            o = o instanceof com.bitwig.ramona.core.ytz y ? y.L_() : null;
        }
        return null;
    }
}
