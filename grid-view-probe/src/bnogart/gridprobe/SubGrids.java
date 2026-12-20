package bnogart.gridprobe;

import bitwig.obf.SZB; // native color (6.1.4 iok)
import bitwig.obf.cxg; // observable list (source of the editor's module widgets)
import bitwig.obf.dvf; // widget list bound to a cxg source
import bitwig.obf.dy3; // Grid module (implemented by ZFS)
import bitwig.obf.qVP; // Grid editor model (6.1.4 TIq)
import bitwig.obf.twa; // list predicate
import bitwig.obf.vaY; // filtered/sorted view of a cxg
import bitwig.obf.VVQ; // module drag payload
import bitwig.obf.ila; // drop operation
import bitwig.obf.lYN; // drop context
import bitwig.obf.umc; // document drop operation base
import com.bitwig.base.async.PPR; // completion callback
import com.bitwig.flt.document.core.iface.clipboard.module.ModuleGridInsertionPoint;
import com.bitwig.flt.document.core.iface.clipboard.module.bNN; // module drop payload
import bml.actions.ActionContext;
import com.bitwig.base.geom.Dr3; // axis argument of the Grid's cell/pixel conversion
import com.bitwig.base.geom.eKb; // integer point
import com.bitwig.flt.widget.core.device.MOm; // native Grid module editor (6.1.4 kUM)
import com.bitwig.flt.widget.core.device.gIF; // native Grid module widget (6.1.4 DyG)
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * SubGrid stage S1: presentation-only groups of Grid modules. Nothing in the Grid document changes:
 * - a projected probe view keeps each group's members but hides them, and shows a block with pins (SubGridPins);
 *   wires to the pins edit the members' real ports;
 * - a SubGrid contents view shows only that group's members;
 * - the stock Grid editor and the sound are untouched.
 * Groups last for the session (not saved yet).
 */
final class SubGrids {
    /** One SubGrid: its members and the cell rectangle its block covers ([x0,x1) by [y0,y1)). */
    static final class Group {
        final int number;
        final qVP grid;
        final Set<Object> members; // dy3, by identity
        volatile int x0, y0;  // block position (cell); the probe's, not the Grid document's
        volatile int cellsW = 2, cellsH = 2; // block size in cells (set by the block); off limits in the view
        final int x1, y1;
        Group(int number, qVP grid, Set<Object> members, int x0, int y0, int x1, int y1) {
            this.number = number; this.grid = grid; this.members = members;
            this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        }
        volatile String customName; // set by Rename SubGrid; null: the default name
        volatile String colorName;  // chosen in the Inspector (ProbeColors); null: the SubGrid accent
        volatile boolean preview; // dev.73: an imported preset waiting for Insert/Cancel in its contents window: no block
        // dev.88 (audit GVP-003.1): the modules the import's copy made, by identity; Cancel deletes only these
        final Set<Object> imported = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        volatile boolean selectWhenShown; // just created: selected when its block first appears (as a new group in Bitwig)
        // dev.95 (deferred item 17): just created: the ports wired across the boundary when its block is first
        // built become exposures, so removing such a wire later keeps the row (as for a port exposed by hand)
        volatile boolean adoptCrossings;
        volatile java.util.List<CrossingModulation.Item> importModulation = java.util.List.of(); // dev.138: from the preset's side file
        volatile boolean showLost;          // dev.139: the import preview's list of modulations not kept is open
        volatile boolean bringModulators = true; // dev.139 (option A): Insert also brings the preset's device modulators
        volatile ModulatorImport.Plan modulatorPlan; // dev.139: what A would bring (null: nothing)
        volatile Runnable importRelease;    // dev.139: releases the preset device, kept for A until Insert or Cancel
        volatile bitwig.obf.ogi importContext; // dev.139: the editor context for the modulator paste
        final java.util.Map<Object, Object> importCopies = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>()); // preset module → its copy
        volatile String presetChanged; // dev.128 (item 18): imported from a preset edited outside the probe: what changed
        // dev.140 (undo safety): members that left the Grid while others stayed (Delete, Undo of their insert),
        // with their rows; they rejoin, rows and names included, when the module comes back (Undo, Redo)
        final List<Departed> departed = new ArrayList<>(); // guarded by itself
        String name() { String n = customName; return n != null && !n.isBlank() ? n : "SubGrid " + number; }

        // A module insert in this SubGrid's contents view: modules added to the Grid since it began
        // (its hover preview, then the inserted modules) are shown there, and join the SubGrid once dropped.
        volatile Set<Object> joiningBefore;
        volatile long joiningSince;
        volatile long joiningOpened; // dev.136: when the join window opened (the 60 s cap)
        volatile boolean joiningDropped;
        // dev.190 (audit GVP-003.2): the Grid cells the drop inserts into (x, y, w, h); only new modules there join
        volatile int[] joiningArea;
        final Set<Object> joiningForeign = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()); // logged once
        boolean joining(Object item) { Set<Object> before = joiningBefore; return before != null && !before.contains(item); }

        // dev.73: the boundary interface. Explicit exposures, in the order they were made; one per member
        // endpoint. Ports wired across the boundary are pins too (automatic), published by the projected
        // block when it is built: autoRows in pin order, and the endpoints that cross the boundary.
        final List<Exposure> exposures = new ArrayList<>(); // guarded by itself
        volatile List<Row> autoRows = List.of();
        volatile Set<Object> crossing = Set.of();
        volatile Map<Object, Integer> inputCounts = Map.of(); // dev.74: member module -> its input ports, at the last block build
        List<Exposure> exposures() { synchronized (exposures) { return new ArrayList<>(exposures); } }
        // Interface order: endpoints in the order they first appeared (rows and block pins). Identity, small.
        private final List<Object> order = new ArrayList<>();
        List<Object> order() { synchronized (order) { return new ArrayList<>(order); } }
        void order(List<Object> o) { synchronized (order) { order.clear(); order.addAll(o); } } // dev.140: Undo of a reorder
        void exposures(List<Exposure> rows) { synchronized (exposures) { exposures.clear(); exposures.addAll(rows); exposureVersion++; } } // dev.140
        void appendOrder(Object endpoint) { synchronized (order) { for (Object o : order) if (o == endpoint) return; order.add(endpoint); } }
        void keepOrder(Set<Object> present) { synchronized (order) { order.removeIf(o -> !present.contains(o)); } }

        /**
         * dev.99 (item 22): rows dragged into a new order. {@code sequence} is one panel's endpoints in their new
         * order; they take the places those endpoints had in the interface order (the other side's stay). The
         * exposures follow, so the order is saved with the project and in presets. Blocks rebuild their pins.
         */
        void reorder(List<Object> sequence) {
            synchronized (order) {
                for (Object e : sequence) { boolean in = false; for (Object o : order) if (o == e) { in = true; break; } if (!in) order.add(e); }
                List<Integer> slots = new ArrayList<>();
                for (int i = 0; i < order.size(); i++) for (Object e : sequence) if (order.get(i) == e) { slots.add(i); break; }
                for (int k = 0; k < slots.size() && k < sequence.size(); k++) order.set(slots.get(k), sequence.get(k));
            }
            List<Object> now = order();
            synchronized (exposures) {
                exposures.sort(java.util.Comparator.comparingInt(x -> { for (int i = 0; i < now.size(); i++) if (now.get(i) == x.endpoint) return i; return Integer.MAX_VALUE; }));
                exposureVersion++;
            }
        }
    }

    /**
     * dev.73: a member port published on the SubGrid's boundary. The endpoint (tRH output or zjl input) is
     * the session identity; module, cell, type and port id are kept to save it and to find it again after a
     * reload. Unresolved (endpoint null): read back but not found unambiguously; shown greyed, never bound
     * by position alone.
     */
    static final class Exposure {
        final boolean output;
        volatile Object endpoint, module;
        volatile int x, y;
        volatile String type, port;
        volatile boolean reset; // dev.73: from a preset where Bitwig dropped this unplugged channel: wiring it makes a new one
        volatile int savedInputs; // dev.74: inputs its module had when the preset was saved (0: unknown)
        // dev.122: exposed by dragging from a receiver tag or a destination output (in the SubGrid's view): that
        // block's number (0: none) and kind; the dashed line starts at its pin, not at the module's port
        volatile boolean viaTag;
        volatile String name; // dev.127 (item 16): the row's own name (null: the port's)
        volatile int viaNumber;
        // dev.206 (the Grid is the truth): the outside ends of this row's cable across the boundary (an output row:
        // the outside inputs it feeds; an input row: the outside output feeding it), read from the Grid each tick;
        // when Bitwig moves the inside end (an insert, a delete that reconnects, Undo, Redo), the row follows it
        volatile List<Object> outside = List.of();
        Exposure(boolean output) { this.output = output; }
        boolean resolved() { return endpoint != null; }
    }

    /** dev.73: a row of the boundary interface: an exposure, or a port wired across the boundary. */
    record Row(Object endpoint, boolean output, Exposure exposure, String label, Object module) {
        boolean automatic() { return exposure == null; }
    }

    static volatile int exposureVersion; // bumped on every expose/unexpose: blocks rebuild

    /** What a probe editor shows: the projected Grid (contents == null) or one SubGrid's contents. */
    static final class Role {
        final qVP grid;
        final Group contents;
        Role(qVP grid, Group contents) { this.grid = grid; this.contents = contents; }
        boolean shows(Object item) {
            if (contents != null) return contents.members.contains(item) || contents.joining(item) || ViewLayout.previewIn(contents, item); // dev.137
            for (Group g : groupsOf(grid)) if (g.members.contains(item)) return false;
            return true;
        }
        @Override public String toString() { return contents == null ? "projected" : contents.name() + " contents"; }
    }


    private static final List<Group> GROUPS = new ArrayList<>();
    private static final Map<MOm, Role> EDITORS = new WeakHashMap<>();
    private static final ThreadLocal<Role> BUILDING = new ThreadLocal<>();
    private static final ThreadLocal<MOm> BINDING = new ThreadLocal<>();
    private static final AtomicBoolean FILTER_FAILED = new AtomicBoolean();
    private static volatile boolean anyEditors;
    static boolean anyEditors() { return anyEditors; }

    private SubGrids() { }

    static List<Group> groupsOf(qVP grid) {
        synchronized (GROUPS) {
            List<Group> out = new ArrayList<>();
            for (Group g : GROUPS) if (g.grid == grid) out.add(g);
            return out;
        }
    }

    static List<Group> all() { synchronized (GROUPS) { return new ArrayList<>(GROUPS); } }
    /** dev.95 (audit: project close): the Grid's project closed; its SubGrids are saved in its side file. */
    static int evict(qVP grid) {
        int n;
        synchronized (GROUPS) { int before = GROUPS.size(); GROUPS.removeIf(g -> g.grid == grid); n = before - GROUPS.size(); }
        synchronized (PARKED) { PARKED.removeIf(p -> p.grid() == grid); }
        return n;
    }

    /** A new SubGrid of these modules (Import Preset as SubGrid), numbered after the Grid's others. */
    static Group add(qVP grid, Set<Object> members, String name, int x0, int y0) {
        synchronized (GROUPS) {
            int number = nextNumber(grid);
            Group group = new Group(number, grid, members, x0, y0, x0 + 4, y0 + 2);
            group.customName = name;
            GROUPS.add(group);
            return group;
        }
    }

    /** A SubGrid read back from the project's side file (SubGridStore). */
    static Group restore(qVP grid, int number, String name, Set<Object> members, int x0, int y0, int x1, int y1) {
        Group group = new Group(number, grid, members, x0, y0, x1, y1);
        group.customName = name;
        synchronized (GROUPS) { GROUPS.add(group); ISSUED.merge(grid, number, Math::max); }
        return group;
    }

    /**
     * dev.215 (audit GVP-034): a number never given to a SubGrid of this Grid before: harness blocks keep the
     * number of the SubGrid whose view holds them, so a deleted SubGrid's number must not come back with a new
     * one (its blocks would move into it). Above every live, parked (deleted, Undo can bring it back) and issued
     * number, and every number a harness block of this Grid is scoped to. The caller holds GROUPS.
     */
    private static final Map<qVP, Integer> ISSUED = new java.util.WeakHashMap<>();
    private static int nextNumber(qVP grid) {
        int top = ISSUED.getOrDefault(grid, 0);
        for (Group g : GROUPS) if (g.grid == grid) top = Math.max(top, g.number);
        synchronized (PARKED) { for (Parked p : PARKED) if (p.grid() == grid) top = Math.max(top, p.number()); }
        for (Harnesses.Node n : Harnesses.of(grid)) if (n.scope != null) top = Math.max(top, n.scope);
        ISSUED.put(grid, top + 1);
        return top + 1;
    }


    // ---- deleted and undone (dev.63) ---------------------------------------------------------------
    // When every module of a SubGrid leaves the Grid (Delete, Redo of a delete), its block is parked;
    // when they come back (Undo), the block is restored with its name, colour and place. Modules are
    // matched by identity, else by document cell and kind (Undo may bring back new objects).

    private record Parked(qVP grid, int number, String name, String color, int x0, int y0, int x1, int y1,
                          Set<Object> members, List<long[]> cells, List<String> kinds, List<Exposure> exposures) { } // dev.140: + rows

    /** dev.140: a member that left the Grid while the SubGrid kept others: cell, kind, its rows and where they stood. */
    record Departed(Object module, long x, long y, String kind, List<Exposure> exposures, List<Integer> at, long undoMark) { }

    /**
     * dev.140: Undo and Redo runs so far (GridProbe's undo hooks). A module matched by cell and kind instead of
     * identity must have come back after one of them, so a module placed later at the same cell is not taken.
     */
    // dev.213 (audit GVP-045): counted per project Undo history, so an Undo in another project cannot let a
    // same-kind module at the old cell take a departed member's place
    private static final Map<Object, Long> UNDO_COUNTS = Collections.synchronizedMap(new java.util.WeakHashMap<>());
    static void undoRan(Object history) { if (history != null) UNDO_COUNTS.merge(history, 1L, Long::sum); ProbeWindow.tickSoon(); } // dev.209
    static long undoCount(qVP grid) {
        try { Object h = ProbeUndo.history(grid); Long n = h == null ? null : UNDO_COUNTS.get(h); return n == null ? 0 : n; }
        catch (RuntimeException | LinkageError failure) { return 0; }
    }
    private static final List<Parked> PARKED = new ArrayList<>();

    private static String kind(Object m) { return m == null ? "" : m.getClass().getName(); }

    /** Each probe tick: parks SubGrids whose modules are all gone, restores parked ones whose modules are back. */
    static void tickParked(qVP grid) {
        try {
            List<Object> now = grid.dvk();
            Set<Object> present = Collections.newSetFromMap(new IdentityHashMap<>());
            present.addAll(now);
            for (Group g : groupsOf(grid)) {
                if (g.members.isEmpty()) continue;
                List<Object> gone = new ArrayList<>();
                for (Object m : g.members) if (!present.contains(m)) gone.add(m);
                if (gone.size() == g.members.size()) { park(g); continue; }
                if (!gone.isEmpty()) depart(g, gone); // dev.140: some left: kept aside with their rows
                rejoin(g, now, present);
            }
            List<Parked> mine;
            synchronized (PARKED) { mine = new ArrayList<>(); for (Parked p : PARKED) if (p.grid == grid) mine.add(p); }
            if (mine.isEmpty()) return;
            Set<Object> grouped = hiddenMembers(grid);
            for (Parked p : mine) {
                Set<Object> back = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Object m : p.members) if (present.contains(m) && !grouped.contains(m)) back.add(m);
                if (back.size() < p.members.size()) { // by cell and kind
                    back.clear();
                    for (int i = 0; i < p.cells.size(); i++) {
                        Object found = null;
                        for (Object m : now)
                            if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z && z.MgQ() == p.cells.get(i)[0] && z.unz() == p.cells.get(i)[1]
                                    && kind(m).equals(p.kinds.get(i)) && !grouped.contains(m)) { found = m; break; }
                        if (found == null) { back = null; break; }
                        back.add(found);
                    }
                }
                if (back == null || back.isEmpty()) continue;
                synchronized (PARKED) { PARKED.remove(p); }
                Group g = restore(grid, p.number, p.name, back, p.x0, p.y0, p.x1, p.y1);
                g.colorName = p.color;
                if (p.exposures() != null && !p.exposures().isEmpty()) { // dev.140: its rows and their names come back too
                    synchronized (g.exposures) {
                        for (Exposure e : p.exposures()) { if (e.module != null && !back.contains(e.module)) { e.endpoint = null; e.module = null; } g.exposures.add(e); }
                        exposureVersion++;
                    }
                }
                GridProbe.MOD.log("SubGrid: " + g.name() + " restored: its " + back.size() + " module(s) are back (Undo)");
            }
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid: deleted/undone check failed", failure);
        }
    }

    /** All the SubGrid's modules left the Grid: its block goes, kept aside until they come back. */
    static void park(Group g) {
        List<long[]> cells = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        for (Object m : g.members)
            if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z) { cells.add(new long[] { z.MgQ(), z.unz() }); kinds.add(kind(m)); }
        Set<Object> members = Collections.newSetFromMap(new IdentityHashMap<>());
        members.addAll(g.members);
        synchronized (PARKED) {
            PARKED.add(new Parked(g.grid, g.number, g.customName, g.colorName, g.x0, g.y0, g.x1, g.y1, members, cells, kinds, g.exposures()));
            while (PARKED.size() > 50) PARKED.remove(0);
        }
        SubGridPins.removeGroup(g);
        GridProbe.MOD.log("SubGrid: " + g.name() + " parked: its modules left the Grid (Delete); Undo brings the block back");
    }

    /** dev.140: these members left the Grid, the others stay: each is kept aside with its rows (and their places). */
    private static void depart(Group g, List<Object> gone) {
        for (Object m : gone) {
            long x = 0, y = 0;
            if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z) { x = z.MgQ(); y = z.unz(); }
            List<Exposure> rows = new ArrayList<>();
            List<Integer> at = new ArrayList<>();
            synchronized (g.exposures) {
                // dev.205/206 (user: deleting the module a port drop inserted did not give the row back): a row whose
                // cable Bitwig reconnected to another member follows it instead of leaving with the module
                GridCables cables = GridCables.of(g.grid); // dev.206: follows its cable before leaving with the module
                for (Exposure e : g.exposures) if (e.module == m) SubGridInterface.follow(g, e, cables);
                for (int i = 0; i < g.exposures.size(); i++) { Exposure e = g.exposures.get(i); if (e.module == m) { rows.add(e); at.add(i); } }
                if (!rows.isEmpty()) { g.exposures.removeIf(e -> e.module == m); exposureVersion++; }
            }
            g.members.remove(m);
            synchronized (g.departed) {
                g.departed.add(new Departed(m, x, y, kind(m), rows, at, undoCount(g.grid)));
                while (g.departed.size() > 64) g.departed.remove(0);
            }
            GridProbe.MOD.log("SubGrid: a module of " + g.name() + " left the Grid (cell " + x + "," + y + (rows.isEmpty() ? "" : ", " + rows.size() + " row(s)")
                    + "); kept aside: Undo brings it back into the SubGrid");
        }
        SubGridPins.invalidate(g);
    }

    /** dev.140: departed members back in the Grid (by identity; else by cell and kind after an Undo or Redo) rejoin with their rows. */
    private static void rejoin(Group g, List<Object> now, Set<Object> present) {
        List<Departed> mine;
        synchronized (g.departed) { if (g.departed.isEmpty()) return; mine = new ArrayList<>(g.departed); }
        Set<Object> grouped = hiddenMembers(g.grid);
        boolean any = false;
        for (Departed d : mine) {
            Object back = present.contains(d.module()) && !grouped.contains(d.module()) ? d.module() : null;
            boolean same = back != null;
            if (back == null && undoCount(g.grid) > d.undoMark())
                for (Object m : now)
                    if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z && z.MgQ() == d.x() && z.unz() == d.y()
                            && kind(m).equals(d.kind()) && !grouped.contains(m)) { back = m; break; }
            if (back == null) continue;
            synchronized (g.departed) { g.departed.remove(d); }
            g.members.add(back);
            grouped.add(back);
            synchronized (g.exposures) {
                for (int k = 0; k < d.exposures().size(); k++) {
                    Exposure e = d.exposures().get(k);
                    if (!same) { e.endpoint = null; e.module = null; } // found again by cell, type and port id
                    g.exposures.add(Math.min(d.at().get(k), g.exposures.size()), e);
                }
                if (!d.exposures().isEmpty()) exposureVersion++;
            }
            any = true;
            GridProbe.MOD.log("SubGrid: a module of " + g.name() + " is back (" + (same ? "same module" : "by cell and kind") + "); it rejoins"
                    + (d.exposures().isEmpty() ? "" : " with " + d.exposures().size() + " row(s)"));
        }
        if (any) SubGridPins.invalidate(g);
    }

    static Group latest(qVP grid) { List<Group> all = groupsOf(grid); return all.isEmpty() ? null : all.get(all.size() - 1); }

    /** Modules hidden in projected views (members of the Grid's SubGrids); they take no view space. */
    static java.util.Set<Object> hiddenMembers(qVP grid) {
        java.util.Set<Object> all = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Group g : groupsOf(grid)) all.addAll(g.members);
        return all;
    }

    static void remove(Group group) { synchronized (GROUPS) { GROUPS.remove(group); } }
    /** dev.95: Undo of an explode: the same SubGrid comes back (its modules are hidden again in every probe). */
    static void reinstate(Group group) { synchronized (GROUPS) { if (!GROUPS.contains(group)) GROUPS.add(group); } }

    /** The SubGrid whose members are exactly these modules (as clicking its block selects them), or null. */
    static Group matching(Collection<Object> selected) {
        if (selected == null || selected.isEmpty()) return null;
        Set<Object> chosen = Collections.newSetFromMap(new IdentityHashMap<>());
        chosen.addAll(selected);
        synchronized (GROUPS) {
            for (Group g : GROUPS) if (g.members.size() == chosen.size() && chosen.containsAll(g.members)) return g;
        }
        return null;
    }

    // ---- per-editor module filter ------------------------------------------------------------
    // MOm.Gef(qVP) binds the editor to its Grid; its first dvf.beI(cxg) gives the module widget list
    // its source (MXO over the Grid's modules). Probe editors get a vaY filtered by their role.

    /** Builds a probe panel; Grid editors bound meanwhile get {@code role}. */
    static <T> T building(Role role, Supplier<T> build) {
        BUILDING.set(role);
        try { return build.get(); } finally { BUILDING.remove(); }
    }

    /** Gives the probe's editors their role, for a binding that happens after the build. */
    static void register(Role role, List<MOm> editors) {
        synchronized (EDITORS) { for (MOm e : editors) EDITORS.put(e, role); anyEditors = true; }
    }

    static void forget(List<MOm> editors) { synchronized (EDITORS) { for (MOm e : editors) EDITORS.remove(e); } }

    /** The role of a probe editor, or null for any other editor (the stock Grid view included). */
    static Role roleOf(MOm editor) { if (!anyEditors || editor == null) return null; synchronized (EDITORS) { return EDITORS.get(editor); } }

    // hook: GridProbe.subgridBind
    static void binding(MOm editor) {
        BINDING.set(editor);
        Role role = BUILDING.get();
        if (role != null) register(role, List.of(editor));
    }

    // hook: GridProbe.subgridFilter

    static void moduleSource(dvf widgets, cxg source) {
        cxg shown = source;
        try {
            MOm editor = BINDING.get();
            Role role;
            synchronized (EDITORS) { role = editor == null ? null : EDITORS.get(editor); }
            if (role != null && role.contents != null && source != null) { // contents view: only the members
                vaY filtered = new vaY(source);
                filtered.beI((twa) role::shows);
                shown = filtered;
                GridProbe.MOD.log("SubGrid: editor " + GridProbe.describe(editor) + " shows the " + role + " (" 
                        + groupsOf(role.grid).size() + " SubGrids on this Grid)");
            }
        } catch (RuntimeException | LinkageError failure) {
            shown = source;
            if (FILTER_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid filter failed; the probe shows every module", failure);
        }
        widgets.beI(shown);
    }


    // ---- inserts in a contents view join the SubGrid ------------------------------------------

    /** A module drop in a SubGrid's contents view: Bitwig's own operation, and new modules join the SubGrid. */
    static ila contentsDrop(Group group, bNN payload, ModuleGridInsertionPoint target, lYN context) {
        if (payload instanceof VVQ drag && !drag.a_(target, context)) { // a move of members: Bitwig's own
            Map<Object, long[]> before = MOVE_START.computeIfAbsent(drag, d -> cells(group.grid));
            ila real = payload.beI(target, context);
            return real == null ? null : new MoveWatch(payload, target, context, real, group, drag, before);
        }
        long now = System.nanoTime();
        if (group.joiningBefore == null || now - group.joiningSince > 3_000_000_000L) {
            Set<Object> before = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            before.addAll(group.grid.dvk());
            group.joiningDropped = false;
            group.joiningOpened = now;
            group.joiningBefore = before;
        }
        group.joiningSince = now;
        ila real = payload.beI(target, context);
        return real == null ? null : new JoinInsert(payload, target, context, real, group);
    }

    // Diagnostics (dev.59): which modules a move in the contents view displaced besides the dragged
    // ones. The view hides the other modules but they stay in the Grid, where Bitwig's move makes room.
    private static final Map<Object, Map<Object, long[]>> MOVE_START = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static Map<Object, long[]> cells(qVP grid) {
        Map<Object, long[]> out = new java.util.IdentityHashMap<>();
        for (Object m : grid.dvk()) if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z) out.put(m, new long[] { z.MgQ(), z.unz() });
        return out;
    }

    static final class MoveWatch extends umc {
        private final ila real;
        private final Group group;
        private final VVQ drag;
        private final Map<Object, long[]> before;
        MoveWatch(bNN payload, ModuleGridInsertionPoint target, lYN context, ila real, Group group, VVQ drag, Map<Object, long[]> before) {
            super(payload, target, context);
            this.real = real; this.group = group; this.drag = drag; this.before = before;
        }
        @Override public boolean beI() { return real.beI(); }
        @Override public boolean Gef() { return real.Gef(); }
        @Override public void sCA() { real.sCA(); }
        @Override public void beI(PPR done) {
            real.Gef(done);
            MOVE_START.remove(drag);
            try {
                bitwig.obf.drf.EO().asyncExec(() -> {
                    try {
                        java.util.Set<Object> dragged = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                        dragged.addAll(drag.tWW());
                        List<String> moved = new ArrayList<>();
                        for (Map.Entry<Object, long[]> e : cells(group.grid).entrySet()) {
                            long[] was = before.get(e.getKey());
                            if (was == null || dragged.contains(e.getKey()) || (was[0] == e.getValue()[0] && was[1] == e.getValue()[1])) continue;
                            moved.add((group.members.contains(e.getKey()) ? "member " : "HIDDEN ") + GridProbe.describe(e.getKey())
                                    + " (" + was[0] + "," + was[1] + ")->(" + e.getValue()[0] + "," + e.getValue()[1] + ")");
                        }
                        GridProbe.MOD.log("SubGrid contents: moved " + dragged.size() + " module(s); also displaced by Bitwig: "
                                + (moved.isEmpty() ? "none" : String.join(", ", moved)));
                    } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid contents: move check failed", failure); }
                });
            } catch (RuntimeException | LinkageError ignored) { }
        }
    }

    static final class JoinInsert extends umc {
        private final ila real;
        private final Group group;
        JoinInsert(bNN payload, ModuleGridInsertionPoint target, lYN context, ila real, Group group) {
            super(payload, target, context);
            this.real = real; this.group = group; this.target = target;
        }
        @Override public boolean beI() { return real.beI(); }
        @Override public boolean Gef() { return real.Gef(); }
        @Override public void sCA() { group.joiningSince = System.nanoTime(); real.sCA(); }
        @Override public void beI(PPR done) {
            group.joiningSince = System.nanoTime();
            group.joiningDropped = true;
            // dev.190 (audit GVP-003.2): Bitwig inserts at the target cell; the copy keeps its layout from there
            ModuleGridInsertionPoint at = target();
            group.joiningArea = at == null ? null : new int[] { at.BBg, at.unz, JOIN_EXTENT, JOIN_EXTENT };
            real.Gef(done); // dev.191: Bitwig's own callback, unwrapped (Bitwig casts it to its Pv: dev.190 crashed)
            tickJoining(group.grid);
        }
        private ModuleGridInsertionPoint target;
        private ModuleGridInsertionPoint target() { return target; }
    }

    /** dev.190: the width and height (cells) a contents drop can fill from its target cell (a multi-module copy). */
    static final int JOIN_EXTENT = 16;

    /** Each tick: dropped inserts join their SubGrid; a join window ends 3 s after the last hover or drop. */
    static void tickJoining(qVP grid) {
        for (Group group : groupsOf(grid)) {
            Set<Object> before = group.joiningBefore;
            if (before == null) continue;
            if (group.joiningDropped) {
                List<Object> added = new ArrayList<>();
                int[] area = group.joiningArea;
                for (Object m : grid.dvk()) {
                    if (before.contains(m) || group.members.contains(m)) continue;
                    // dev.190 (audit GVP-003.2): a module new elsewhere in the Grid (another editor) is not this drop's
                    if (area != null && m instanceof com.bitwig.flt.document.core.master.device.vQq v && (v.MgQ() < area[0] || v.MgQ() >= area[0] + area[2] || v.unz() < area[1] || v.unz() >= area[1] + area[3])) {
                        if (group.joiningForeign.add(m)) GridProbe.MOD.log("SubGrid: " + group.name() + ": a new module at Grid cell (" + v.MgQ() + "," + v.unz() + ") is outside the drop; it does not join");
                        continue;
                    }
                    added.add(m);
                }
                if (!added.isEmpty()) {
                    group.members.addAll(added);
                    GridProbe.MOD.log("SubGrid: " + added.size() + " module(s) inserted in the contents view joined " + group.name());
                    SubGridPins.invalidate(group);
                }
            }
            // dev.80: Bitwig sends no hover steps while the pointer rests, so the join window (which keeps the
            // insert's preview module shown in the contents view) ran out mid-drag and the preview vanished
            // until the mouse moved. While the drag (mouse button) is still down, the window stays open.
            if (!group.joiningDropped && SubGridPins.mouseGestureActive()) { group.joiningSince = System.nanoTime(); continue; }
            // dev.136: Bitwig sends no drag events at all while the pointer rests (dev.135 log: the last drag-over
            // event 3.4 s before the window closed), so no event can say "still held". Bitwig's own preview module
            // can: it stays in the Grid while the drag is held and is taken out when the drag is cancelled. While it
            // is there (and not dropped), the window stays open; at most 60 s.
            if (!group.joiningDropped && System.nanoTime() - group.joiningOpened < 60_000_000_000L) {
                boolean preview = false;
                for (Object m : grid.dvk()) if (!before.contains(m) && !group.members.contains(m)) { preview = true; break; }
                if (preview) { group.joiningSince = System.nanoTime(); continue; }
            }
            if (System.nanoTime() - group.joiningSince > 3_000_000_000L) {
                if (!group.joiningDropped) GridProbe.MOD.log("SubGrid: " + group.name() + ": insert preview ended without a drop (last drag-over event "
                        + (System.nanoTime() - SubGridPins.dragOverAt) / 1_000_000L + " ms ago)"); // dev.135
                group.joiningBefore = null; group.joiningDropped = false; group.joiningArea = null; group.joiningForeign.clear();
            }
        }
    }
    // ---- Create SubGrid ----------------------------------------------------------------------

    /** Records the selected modules as a SubGrid of the right-clicked editor's Grid; null if none. */
    /** dev.162: the SubGrids the selected modules belong to, by name ("SubGrid SG2", "SubGrids SG1 and SG2"). */
    private static String owners(qVP grid, ActionContext context) {
        List<String> names = new ArrayList<>();
        try {
            Set<Object> selected = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            selected.addAll(selectedModules(context.selection()));
            for (Group g : groupsOf(grid)) for (Object m : g.members) if (selected.contains(m)) { names.add(g.name()); break; }
        } catch (RuntimeException | LinkageError ignored) { }
        if (names.isEmpty()) return "a SubGrid";
        if (names.size() == 1) return "SubGrid " + names.get(0);
        return "SubGrids " + String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    static Group create(ActionContext context, MOm editor) {
        SubGridStore.restore(editor.QDQ()); // dev.71 (audit GVP-004): saved SubGrids first
        List<Object> selected = selectedModules(context.selection());
        if (selected.isEmpty()) {
            GridProbe.MOD.log("SubGrid: no selected modules found in " + GridProbe.describe(context.selection()) + "; fields:\n" + fields(context.selection()));
            return null;
        }
        Set<Object> members = Collections.newSetFromMap(new IdentityHashMap<>());
        members.addAll(selected);
        // dev.71 (audit GVP-006): a module belongs to one SubGrid at most; those already in one are left out
        int owned = 0;
        for (Group g : groupsOf(editor.QDQ())) for (Object m : g.members) if (members.remove(m)) owned++;
        if (owned > 0) GridProbe.MOD.log("SubGrid: " + owned + " selected module(s) already belong to a SubGrid and were left out");
        if (members.isEmpty()) {
            GridProbe.MOD.log("SubGrid: every selected module already belongs to a SubGrid; nothing created");
            ProbeNotice.post("No SubGrid created: the selected modules already belong to " + owners(editor.QDQ(), context) + ". Open the projected view to see it.", true); // dev.162
            return null;
        }
        if (owned > 0) ProbeNotice.post(owned + " selected module(s) already belong to " + owners(editor.QDQ(), context) + " and were left out of the new SubGrid.", false); // dev.162
        // The block covers the members' cells, measured on the editor they were selected in.
        eKb origin = editor.kKc();
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, found = 0;
        for (Object candidate : editor.Bqk(gIF.class).toList()) {
            if (!(candidate instanceof gIF widget) || !members.contains(widget.MgQ())) continue;
            eKb at = widget.kKc();
            long left = at.MgQ() - origin.MgQ(), top = at.Anf() - origin.Anf();
            x0 = Math.min(x0, editor.Gef(left, Dr3.beI));
            y0 = Math.min(y0, editor.Gef(top, Dr3.Gef));
            x1 = Math.max(x1, editor.Gef(left + Math.max(1, widget.rtK() - 1), Dr3.beI) + 1);
            y1 = Math.max(y1, editor.Gef(top + Math.max(1, widget.cBV() - 1), Dr3.Gef) + 1);
            found++;
        }
        if (found == 0) {
            GridProbe.MOD.log("SubGrid: " + selected.size() + " selected modules, but none is shown in editor " + GridProbe.describe(editor));
            return null;
        }
        x1 = Math.max(x1, x0 + 4); y1 = Math.max(y1, y0 + 2); // room for the label
        // dev.216 (user: a SubGrid made in the stock Grid appeared far from its modules in the probe): the block shows
        // in the probe view, where modules can stand at other cells than in the Grid (moved in the probe, placed after
        // a drop); made outside the probe, it goes where its members show in the probe view
        if (!ViewLayout.projected(editor)) {
            int vx = Integer.MAX_VALUE, vy = Integer.MAX_VALUE;
            for (Object m : members) if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z) {
                int[] c = ViewLayout.cell(editor.QDQ(), z); vx = Math.min(vx, c[0]); vy = Math.min(vy, c[1]);
            }
            if (vx != Integer.MAX_VALUE && (vx != x0 || vy != y0)) {
                GridProbe.MOD.log("SubGrid: made in the stock Grid at cell (" + x0 + "," + y0 + "); its block goes where its modules show in the probe view (" + vx + "," + vy + ")");
                x1 += vx - x0; y1 += vy - y0; x0 = vx; y0 = vy;
            }
        }
        Group group;
        synchronized (GROUPS) {
            int number = nextNumber(editor.QDQ()); // dev.215 (audit GVP-034)
            group = new Group(number, editor.QDQ(), members, x0, y0, x1, y1);
            group.selectWhenShown = true;
            group.adoptCrossings = true;
            GROUPS.add(group);
        }
        GridProbe.MOD.log(String.format("SubGrid: created %s with %d modules (%d shown), cells (%d,%d)-(%d,%d): %s",
                group.name(), members.size(), found, x0, y0, x1, y1, names(selected)));
        Group made = group; // dev.140: Undo takes it away (its modules are shown again where they were), Redo brings it back
        ProbeUndo.record(made.grid, "create " + made.name(), () -> SubGridPins.removeGroup(made), () -> {
            for (Group other : groupsOf(made.grid)) for (Object m : made.members) if (other.members.contains(m)) { GridProbe.MOD.log("Redo: a module of " + made.name() + " is now in " + other.name() + "; not created again"); return; }
            reinstate(made); exposureVersion++;
            GridProbe.MOD.log("SubGrid: " + made.name() + " created again (redo)");
        });
        return group;
    }

    /** The selection right-clicked on: Bitwig keeps its modules in a collection of its state (as the SubGrid mod reads it). */
    static List<Object> selectedModules(Object selection) {
        List<Object> modules = new ArrayList<>();
        if (selection == null) return modules;
        Object state = field(selection, "Gef");
        for (Object holder : state == null ? List.of(selection) : List.of(state, selection)) {
            for (String name : new String[]{"dvk", "CMT", "ogS"}) {
                if (!(field(holder, name) instanceof Collection<?> items)) continue;
                for (Object item : items) if (item instanceof dy3 && !containsIdentity(modules, item)) modules.add(item);
                if (!modules.isEmpty()) return modules;
            }
        }
        return modules;
    }

    private static boolean containsIdentity(List<Object> list, Object value) {
        for (Object o : list) if (o == value) return true;
        return false;
    }

    private static Object field(Object owner, String name) {
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(owner);
            } catch (NoSuchFieldException ignored) {
                // superclass
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return null;
            }
        }
        return null;
    }

    private static String fields(Object owner) {
        if (owner == null) return "  (no selection)";
        StringBuilder out = new StringBuilder();
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                Object v = field(owner, f.getName());
                out.append("  ").append(c.getSimpleName()).append('.').append(f.getName()).append(" = ")
                        .append(v instanceof Collection<?> col ? "collection(" + col.size() + ")" : GridProbe.describe(v)).append('\n');
            }
        return out.toString();
    }

    private static String names(List<Object> modules) {
        StringBuilder out = new StringBuilder();
        for (Object m : modules) out.append(out.length() == 0 ? "" : ", ").append(GridProbe.describe(m));
        return out.toString();
    }
}
