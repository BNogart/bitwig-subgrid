package bnogart.gridprobe;

import bitwig.obf.Ae2; // parameter (value atom); aH_(): its id
import com.bitwig.flt.document.core.master.SZB; // routing target
import com.bitwig.flt.document.core.master.device.YIK; // routing base: target cCV(), amount byf()
import com.bitwig.flt.document.core.master.device.aoy; // modulation source atom; jTT(): its routings
import com.bitwig.flt.document.core.master.device.tIb; // device base; GYU(): source atoms, LdK(): modulator grid
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * dev.138 (modulation crossing a SubGrid's boundary, design "A and B", approved 2026-12-18): which wireless
 * modulation of a SubGrid will not fully come along in a preset of it. Reads only. The dev.130-136 study
 * (PGE-SPIKE) found three cases:
 * - DEVICE_MODULATOR: a device (slot) modulator routed to a member: saved in the preset, but the import copies
 *   modules only (option A brings it);
 * - SOURCE_OUTSIDE: a Grid module outside routed to a member: not in the preset (its source is pruned);
 * - TARGET_OUTSIDE: a member routed to a parameter outside the SubGrid: saved, but Bitwig drops it on import.
 */
final class CrossingModulation {
    private CrossingModulation() { }

    enum Kind {
        DEVICE_MODULATOR("comes with the import only with \"bring device modulators\"", "needs the import option",
                "comes with \"Bring device modulators\" (preview bar)"),
        SOURCE_OUTSIDE("not in the preset: its source is outside", "not saved: source outside",
                "its source wasn't in the preset; route it again after Insert"),
        TARGET_OUTSIDE("dropped on import: its target is outside", "dropped: target outside",
                "its target wasn't in the preset; route it again after Insert");
        final String meaning, brief, advice; // log; Inspector (short); import list
        Kind(String meaning, String brief, String advice) { this.meaning = meaning; this.brief = brief; this.advice = advice; }
    }

    record Item(Kind kind, String text) { }

    /** The SubGrid's crossing routings, in the live device. Empty when there are none or they cannot be read. */
    static List<Item> of(SubGrids.Group group) {
        List<Item> out = new ArrayList<>();
        try {
            if (!(SubGridPresetSave.deviceOf(group.grid) instanceof tIb device)) return out;
            Set<Object> gridModules = identity(group.grid.dvk());
            Set<Object> members = identity(group.members);
            Set<Object> seen = identity(List.of());
            // device (slot) modulators
            if (device.LdK() instanceof com.bitwig.flt.document.core.master.device.cGx slots)
                for (Object s : slots.dvk()) {
                    if (!(s instanceof com.bitwig.flt.document.core.master.device.QFr slot)) continue;
                    Object modulator = slot.MvA();
                    if (!(modulator instanceof com.bitwig.flt.document.core.master.device.QNo q)) continue;
                    for (Object a : q.beI(aoy.class).toList())
                        for (Object r : routings(a)) {
                            seen.add(r);
                            Object target = targetModule(r, gridModules);
                            if (target != null && members.contains(target))
                                out.add(new Item(Kind.DEVICE_MODULATOR, "Device " + modulatorName(modulator) + " → " + describe(target) + " " + param(r)));
                        }
                }
            // Grid modules' modulation outputs (in the device-level source list)
            for (Object a : device.GYU()) {
                Object source = moduleOf(a, gridModules);
                if (source == null) continue; // a device modulator: above
                for (Object r : routings(a)) {
                    if (!seen.add(r)) continue;
                    Object target = targetModule(r, gridModules);
                    boolean sourceIn = members.contains(source), targetIn = target != null && members.contains(target);
                    if (!sourceIn && targetIn)
                        out.add(new Item(Kind.SOURCE_OUTSIDE, "Outside " + describe(source) + " → " + describe(target) + " " + param(r)));
                    else if (sourceIn && !targetIn)
                        out.add(new Item(Kind.TARGET_OUTSIDE, describe(source) + " → outside " + (target == null ? "" : describe(target) + " ") + param(r)));
                }
            }
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            GridProbe.MOD.log("Crossing modulation: could not read " + group.name() + ": " + failure);
        }
        return out;
    }

    /**
     * dev.144 (Member modulation, approved sketch): per member, the parameters modulated (any source: device
     * modulators, other members, modules outside) in the order first met, and how many routings start from its own
     * modulation outputs. Members with neither are left out. Read from the live device; empty when it cannot be read.
     */
    record MemberStats(List<Object> params, int out) { }

    static java.util.Map<Object, MemberStats> members(SubGrids.Group group) {
        java.util.Map<Object, List<Object>> params = new java.util.IdentityHashMap<>();
        java.util.Map<Object, int[]> out = new java.util.IdentityHashMap<>();
        try {
            if (!(SubGridPresetSave.deviceOf(group.grid) instanceof tIb device)) return java.util.Map.of();
            Set<Object> gridModules = identity(group.grid.dvk());
            Set<Object> members = identity(group.members);
            Set<Object> seen = identity(List.of());
            List<Object[]> all = new ArrayList<>(); // {routing, source module or null}
            if (device.LdK() instanceof com.bitwig.flt.document.core.master.device.cGx slots)
                for (Object s : slots.dvk())
                    if (s instanceof com.bitwig.flt.document.core.master.device.QFr slot && slot.MvA() instanceof com.bitwig.flt.document.core.master.device.QNo q)
                        for (Object a : q.beI(aoy.class).toList()) for (Object r : routings(a)) if (seen.add(r)) all.add(new Object[] { r, null });
            for (Object a : device.GYU()) {
                Object source = moduleOf(a, gridModules);
                for (Object r : routings(a)) if (seen.add(r)) all.add(new Object[] { r, source });
            }
            for (Object[] e : all) {
                Object r = e[0], source = e[1];
                if (source != null && members.contains(source)) out.computeIfAbsent(source, k -> new int[1])[0]++;
                Object target = targetModule(r, gridModules);
                if (target == null || !members.contains(target) || !(r instanceof YIK y) || y.cCV() == null || !(y.cCV().neH() instanceof Ae2 p)) continue;
                List<Object> list = params.computeIfAbsent(target, k -> new ArrayList<>());
                boolean has = false; for (Object o : list) if (o == p) has = true;
                if (!has) list.add(p);
            }
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            GridProbe.MOD.log("Member modulation: could not read " + group.name() + ": " + failure);
        }
        java.util.Map<Object, MemberStats> result = new java.util.IdentityHashMap<>();
        Set<Object> keys = identity(params.keySet()); keys.addAll(out.keySet());
        for (Object m : keys) result.put(m, new MemberStats(params.getOrDefault(m, List.of()), out.containsKey(m) ? out.get(m)[0] : 0));
        return result;
    }

    static com.google.gson.JsonArray toJson(List<Item> items) {
        com.google.gson.JsonArray array = new com.google.gson.JsonArray();
        for (Item i : items) {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            o.addProperty("kind", i.kind().name());
            o.addProperty("text", i.text());
            array.add(o);
        }
        return array;
    }

    static List<Item> fromJson(com.google.gson.JsonElement element) {
        List<Item> out = new ArrayList<>();
        if (!(element instanceof com.google.gson.JsonArray array)) return out;
        for (com.google.gson.JsonElement e : array) {
            try {
                com.google.gson.JsonObject o = e.getAsJsonObject();
                out.add(new Item(Kind.valueOf(o.get("kind").getAsString()), o.get("text").getAsString()));
            } catch (RuntimeException skipped) { }
        }
        return out;
    }

    /** One line per item, grouped by kind; "" when none. */
    static String describe(List<Item> items) {
        if (items.isEmpty()) return "";
        StringBuilder b = new StringBuilder(items.size() + " modulation(s) won't fully come along:");
        for (Kind k : Kind.values()) {
            List<Item> of = items.stream().filter(i -> i.kind() == k).toList();
            if (of.isEmpty()) continue;
            b.append("\n  ").append(k.meaning).append(':');
            for (Item i : of) b.append("\n    ").append(i.text());
        }
        return b.toString();
    }

    static long count(List<Item> items, Kind kind) { return items.stream().filter(i -> i.kind() == kind).count(); }

    // ---- reading -----------------------------------------------------------------------------------

    private static List<?> routings(Object atom) {
        try { return atom instanceof aoy a && a.jTT() != null ? a.jTT() : List.of(); } catch (RuntimeException | LinkageError | AssertionError e) { return List.of(); }
    }

    private static Object targetModule(Object routing, Set<Object> gridModules) {
        try {
            if (!(routing instanceof YIK r)) return null;
            SZB target = r.cCV();
            Object p = target == null ? null : target.neH();
            return p == null ? null : moduleOf(p, gridModules);
        } catch (RuntimeException | LinkageError | AssertionError e) { return null; }
    }

    private static String param(Object routing) {
        try {
            if (routing instanceof YIK r && r.cCV() != null && r.cCV().neH() instanceof Ae2 p && p.aH_() != null) return p.aH_();
        } catch (RuntimeException | LinkageError | AssertionError ignored) { }
        return "(parameter)";
    }

    /** The Grid module owning {@code o} (o itself, or a parent within 10 levels); null if it is not one of them. */
    static Object moduleOf(Object o, Set<Object> gridModules) {
        for (int i = 0; i < 10 && o != null; i++) {
            if (gridModules.contains(o)) return o;
            o = o instanceof com.bitwig.ramona.core.ytz y ? y.L_() : null;
        }
        return null;
    }

    private static String describe(Object module) {
        String type = SubGridStore.typeOf(module);
        return type != null ? type : module.getClass().getSimpleName();
    }

    /** dev.139: a device modulator's own name (Mmq.az_(), e.g. "LFO"); "modulator" if it has none. */
    static String modulatorName(Object modulator) {
        try { // dev.140: Mmq is the modulator's container ("CONTENTS"); the modulator device inside it has the type name
            // dev.141: dev.140 named an LFO "ADSR": the search reached the Grid module it modulates. Grid modules
            // (ZFS) are skipped; the candidates are logged once to confirm the name
            if (modulator instanceof com.bitwig.ramona.core.IqI root) {
                List<String> seen = new ArrayList<>();
                String found = null;
                for (Object o : com.bitwig.ramona.core.m1k.Gef(root, bitwig.obf.dy3.class, (String) null)) {
                    String t = SubGridStore.typeOf(o);
                    seen.add(o.getClass().getSimpleName() + "=" + t);
                    if (found == null && !(o instanceof com.bitwig.flt.document.core.master.device.ZFS) && t != null && !t.isBlank()) found = t;
                }
                if (NAME_LOGGED.compareAndSet(false, true)) GridProbe.MOD.log("Crossing modulation: device modulator name candidates " + seen + "; using " + found);
                if (found != null) return found;
            }
            if (modulator instanceof com.bitwig.flt.document.core.master.device.Mmq m) {
                String n = m.az_();
                if (NAME_LOGGED.compareAndSet(false, true)) GridProbe.MOD.log("Crossing modulation: a device modulator's name reads \"" + n + "\"");
                if (n != null && !n.isBlank() && n.length() < 40 && !n.matches("[0-9a-fA-F-]{20,}") && !n.equals(n.toUpperCase())) return n;
            }
        } catch (RuntimeException | LinkageError | AssertionError ignored) { }
        String type = SubGridStore.typeOf(modulator);
        return type != null ? type : "modulator";
    }
    private static final java.util.concurrent.atomic.AtomicBoolean NAME_LOGGED = new java.util.concurrent.atomic.AtomicBoolean();

    private static String name(Object o) {
        String type = o == null ? null : SubGridStore.typeOf(o);
        return type != null ? type : o == null ? "?" : o.getClass().getSimpleName();
    }

    private static Set<Object> identity(java.util.Collection<?> items) {
        Set<Object> s = Collections.newSetFromMap(new IdentityHashMap<>());
        s.addAll(items);
        return s;
    }
}
