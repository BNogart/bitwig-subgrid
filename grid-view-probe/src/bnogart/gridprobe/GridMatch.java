package bnogart.gridprobe;

import com.bitwig.flt.document.core.master.device.vQq; // document module: cell x = MgQ(), y = unz()
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * dev.128 (backlog 18 and 19): finding saved modules again when the Grid changed outside the probe.
 *
 * Bitwig gives a Grid module no identity of its own that the probe can read (the module id is its type's, the
 * same for two ADSRs), and the probe never writes into the Grid document. So saved data finds a module by
 * its cell and type. A side file now also keeps the list of modules it was saved with (cell, type); when the
 * Grid no longer matches that list, saved cells are mapped to where the modules are now:
 * <ol>
 *   <li>same cell, same type: unchanged;</li>
 *   <li>the only unmatched saved module of a type, and the only unmatched module of that type now: moved;</li>
 *   <li>others of a type with several: moved by the offset most moved modules share (moved together).</li>
 * </ol>
 * Anything left is not found, as before.
 *
 * dev.215 (audit GVP-001.2): a delete plus a new module of the same type elsewhere looked like a move (rule 2). Each
 * saved module now also keeps what it was cabled to (the types at the other ends, its "links"); rule 2 takes a
 * module as moved only when its links are the same now (a moved module keeps its cables, a new one has its own).
 * For files saved before dev.215 (no links), rule 2 needs at least two modules moved by the same offset (moved
 * together); a lone guess is left not found.
 */
final class GridMatch {
    private GridMatch() { }

    record Mod(int x, int y, String type, String links) {
        Mod(int x, int y, String type) { this(x, y, type, null); }
    }

    /** dev.215: for each module, the sorted types of the modules at the other ends of its cables. */
    static Map<Object, String> links(Collection<?> modules, GridCables cables) {
        Map<Object, List<String>> ends = new java.util.IdentityHashMap<>();
        if (cables == null || !cables.complete) return Map.of();
        // only cables between the given modules (a preset's members: the ones copied with them)
        Set<Object> mine = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        mine.addAll(modules);
        for (Map.Entry<Object, Object> e : cables.feeds.entrySet()) {
            Object i = cables.owner(e.getKey()), o = cables.owner(e.getValue());
            if (i == null || o == null || i == o || !mine.contains(i) || !mine.contains(o)) continue;
            ends.computeIfAbsent(i, k -> new ArrayList<>()).add(String.valueOf(SubGridStore.typeOf(o)));
            ends.computeIfAbsent(o, k -> new ArrayList<>()).add(String.valueOf(SubGridStore.typeOf(i)));
        }
        Map<Object, String> out = new java.util.IdentityHashMap<>();
        for (Object m : modules) { List<String> l = ends.getOrDefault(m, new ArrayList<>()); java.util.Collections.sort(l); out.put(m, String.join("|", l)); }
        return out;
    }

    /** Saved cell to current cell for the saved modules not where they were; empty when nothing moved. */
    record Result(Map<Long, int[]> moved, int savedCount, int missing, boolean changed) {
        int[] at(int x, int y) { int[] to = moved.get(cell(x, y)); return to != null ? to : new int[] { x, y }; }
        String summary() {
            if (!changed) return "unchanged since saved";
            return "changed since saved (" + savedCount + " modules then): " + moved.size() + " moved and found again"
                    + (missing > 0 ? ", " + missing + " not found" : "");
        }
    }

    static final Result NONE = new Result(Map.of(), 0, 0, false);

    static long cell(int x, int y) { return ((long) x << 32) ^ (y & 0xffffffffL); }

    /** The modules as saved: cells relative to (ox, oy). */
    static JsonArray write(Collection<?> modules, int ox, int oy, GridCables cables) {
        Map<Object, String> links = links(modules, cables);
        JsonArray out = new JsonArray();
        for (Object m : modules) {
            if (!(m instanceof vQq v)) continue;
            JsonObject o = new JsonObject();
            o.addProperty("x", v.MgQ() - ox); o.addProperty("y", v.unz() - oy);
            String type = SubGridStore.typeOf(m);
            if (type != null) o.addProperty("type", type);
            String l = links.get(m);
            if (l != null) o.addProperty("links", l); // dev.215
            out.add(o);
        }
        return out;
    }

    static List<Mod> read(JsonElement saved) {
        List<Mod> out = new ArrayList<>();
        if (!(saved instanceof JsonArray list)) return out;
        for (JsonElement e : list)
            if (e instanceof JsonObject o && o.has("x") && o.has("y"))
                out.add(new Mod(o.get("x").getAsInt(), o.get("y").getAsInt(), o.has("type") ? o.get("type").getAsString() : null,
                        o.has("links") ? o.get("links").getAsString() : null));
        return out;
    }

    static List<Mod> now(Collection<?> modules, int ox, int oy, GridCables cables) {
        Map<Object, String> links = links(modules, cables);
        List<Mod> out = new ArrayList<>();
        for (Object m : modules) if (m instanceof vQq v) out.add(new Mod(v.MgQ() - ox, v.unz() - oy, SubGridStore.typeOf(m), links.get(m)));
        return out;
    }

    private static boolean same(String a, String b) { return a == null || b == null || a.equals(b); }

    /** Maps saved cells to current ones (see the class comment). {@code saved} empty: nothing to compare (old file). */
    static Result match(List<Mod> saved, List<Mod> now) {
        if (saved.isEmpty()) return NONE;
        Map<Long, Mod> nowAt = new HashMap<>();
        for (Mod m : now) nowAt.put(cell(m.x(), m.y()), m);
        Set<Long> savedAt = new HashSet<>();
        List<Mod> lost = new ArrayList<>();
        for (Mod s : saved) {
            savedAt.add(cell(s.x(), s.y()));
            Mod here = nowAt.get(cell(s.x(), s.y()));
            if (here == null || !same(s.type(), here.type())) lost.add(s);
        }
        List<Mod> free = new ArrayList<>(); // modules now at a cell no saved module of their type had
        for (Mod m : now) {
            boolean claimed = false;
            for (Mod s : saved) if (s.x() == m.x() && s.y() == m.y() && same(s.type(), m.type())) { claimed = true; break; }
            if (!claimed) free.add(m);
        }
        boolean changed = !lost.isEmpty() || saved.size() != now.size();
        if (lost.isEmpty()) return new Result(Map.of(), saved.size(), 0, changed);

        Map<Long, int[]> moved = new HashMap<>();
        Set<Long> proven = new HashSet<>(); // dev.215: matched by links too
        Set<Mod> used = new HashSet<>();
        Map<Long, Integer> offsets = new HashMap<>();
        // 2. the only one of its type on both sides
        for (Mod s : lost) {
            if (s.type() == null) continue;
            Mod only = null; int lostOfType = 0, freeOfType = 0;
            for (Mod l : lost) if (s.type().equals(l.type())) lostOfType++;
            for (Mod f : free) if (s.type().equals(f.type())) { freeOfType++; only = f; }
            if (lostOfType == 1 && freeOfType == 1) {
                // dev.215 (audit GVP-001.2): with links on both sides, they must agree (else a replacement, not a move)
                if (s.links() != null && only.links() != null) {
                    if (!s.links().equals(only.links())) continue;
                    proven.add(cell(s.x(), s.y()));
                }
                moved.put(cell(s.x(), s.y()), new int[] { only.x(), only.y() });
                used.add(only);
                offsets.merge(cell(only.x() - s.x(), only.y() - s.y()), 1, Integer::sum);
            }
        }
        // dev.215: a lone match without links (an older file) stands only when another module moved by the same offset
        for (java.util.Iterator<Map.Entry<Long, int[]>> it = moved.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, int[]> m = it.next();
            if (proven.contains(m.getKey())) continue;
            int sx = (int) (m.getKey() >> 32), sy = (int) (long) m.getKey();
            long off = cell(m.getValue()[0] - sx, m.getValue()[1] - sy);
            if (offsets.getOrDefault(off, 0) >= 2) continue;
            for (Mod f : free) if (f.x() == m.getValue()[0] && f.y() == m.getValue()[1]) used.remove(f);
            offsets.merge(off, -1, Integer::sum);
            it.remove();
        }
        // 3. the offset most of those share, for the rest
        long common = 0; int best = 0;
        for (Map.Entry<Long, Integer> o : offsets.entrySet()) if (o.getValue() > best) { best = o.getValue(); common = o.getKey(); }
        if (best > 0) {
            int dx = (int) (common >> 32), dy = (int) common;
            for (Mod s : lost) {
                if (moved.containsKey(cell(s.x(), s.y()))) continue;
                for (Mod f : free) {
                    if (used.contains(f) || f.x() != s.x() + dx || f.y() != s.y() + dy || !same(s.type(), f.type())) continue;
                    moved.put(cell(s.x(), s.y()), new int[] { f.x(), f.y() });
                    used.add(f);
                    break;
                }
            }
        }
        return new Result(moved, saved.size(), lost.size() - moved.size(), true);
    }
}
