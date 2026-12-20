package bnogart.gridprobe;

import bitwig.obf.OUi; // drop target base
import bitwig.obf.VVQ; // module drag payload: tWW() modules, wLf() grabbed module, jTs()/ZRB() grab offset
import bitwig.obf.dwF; // native widget
import bitwig.obf.lYN; // drop context
import bitwig.obf.qVP; // Grid editor model; the document nWI implements it
import com.bitwig.flt.document.core.iface.clipboard.module.ModuleGridInsertionPoint; // a Grid cell drop target
import com.bitwig.flt.document.core.iface.clipboard.module.bNN; // module drop payload (drag, browser, paste)
import com.bitwig.flt.document.core.master.device.ZFS; // document module
import com.bitwig.flt.widget.core.device.MOm; // native Grid module editor
import com.bitwig.flt.widget.core.device.dbW; // module widget base: cell column/row fields
import com.bitwig.flt.widget.core.device.gIF; // module widget
import bitwig.obf.ila; // drop operation
import bitwig.obf.umc; // document drop operation base (xyy, the no-op, extends it)
import com.bitwig.base.async.PPR; // completion callback
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The projected probe's own module layout (option 2). A module has a view cell that may differ from
 * its document cell; the Grid document is never moved by the probe.
 *
 * - Module widgets in a projected probe show the view cell: the document's writes into a widget's
 *   column/row are swapped for the view cell (dbW.unz/Bqk hooks), and each tick reconciles.
 * - A module drag dropped in a projected probe sets view cells only; the document move is skipped.
 * - A new module dropped in a projected probe (browser, copy, paste) goes to the same document cell
 *   when that is free there; otherwise to a free document cell right of the patch, and the probe
 *   shows it at the cell where it was dropped.
 * The layout lives in memory only (saving with the project comes later).
 */
final class ViewLayout {
    private ViewLayout() { }

    /** View cell per module, per Grid; a module without an entry shows at its document cell. */
    private static final Map<qVP, Map<ZFS, int[]>> CELLS = new WeakHashMap<>();
    /** The last drop target an editor produced, so a commit can tell whether it came from a probe. */
    private static volatile MOm lastEditor;
    private static volatile OUi lastTarget;
    private static volatile boolean any;

    // ---- which editors use the layout ---------------------------------------------------------

    /** Projected probe editors (not the stock view, not a SubGrid's contents window). */
    static boolean projected(MOm editor) {
        SubGrids.Role role = SubGrids.roleOf(editor);
        return role != null && role.contents == null;
    }

    static MOm editorOf(dwF widget) {
        for (dwF w = widget; w != null; w = w.oRH()) if (w instanceof MOm editor) return editor;
        return null;
    }

    static int[] cell(qVP grid, ZFS module) {
        synchronized (CELLS) {
            Map<ZFS, int[]> cells = CELLS.get(grid);
            int[] at = cells == null ? null : cells.get(module);
            if (at != null) return at.clone();
        }
        return new int[] { module.MgQ(), module.unz() };
    }

    private static void put(qVP grid, ZFS module, int x, int y) {
        synchronized (CELLS) {
            Map<ZFS, int[]> cells = CELLS.computeIfAbsent(grid, g -> new WeakHashMap<>());
            if (x == module.MgQ() && y == module.unz()) cells.remove(module); else cells.put(module, new int[] { x, y });
            any = true;
        }
    }


    // ---- widget position (hooks: GridProbe.layoutColumn / layoutRow) ---------------------------

    /** The column a module widget should take: its view cell in a projected probe, else the document's. */
    static int column(dbW widget, int document) {
        if (!(widget instanceof gIF module)) return document;
        remember(module);
        if (!any) return document;
        int[] at = viewCell(module);
        return at == null ? document : at[0];
    }

    static int row(dbW widget, int document) {
        if (!any || !(widget instanceof gIF module)) return document;
        int[] at = viewCell(module);
        return at == null ? document : at[1];
    }

    /**
     * dev.85: every module widget Bitwig lays out, by its module. The drag's preview widget is not among the
     * editor's children that reconcile walks (dev.84, seen live: the preview stayed at its first cell while the
     * log said it moved, and jumped to the drop cell on release), so it is moved through this record.
     */
    private static final Map<ZFS, List<java.lang.ref.WeakReference<gIF>>> WIDGETS = new WeakHashMap<>();

    private static void remember(gIF module) {
        try {
            if (!(module.Fhl() instanceof ZFS zfs)) return;
            synchronized (WIDGETS) {
                List<java.lang.ref.WeakReference<gIF>> list = WIDGETS.computeIfAbsent(zfs, k -> new java.util.ArrayList<>());
                list.removeIf(r -> r.get() == null);
                for (java.lang.ref.WeakReference<gIF> r : list) if (r.get() == module) return;
                list.add(new java.lang.ref.WeakReference<>(module));
            }
        } catch (RuntimeException | LinkageError ignored) { }
    }

    /** Puts the widgets of these modules at their view cells now, wherever they live; the count moved. */
    private static int moveWidgets(qVP grid, java.util.Collection<ZFS> modules) {
        int moved = 0;
        for (ZFS m : modules) {
            List<gIF> widgets = new java.util.ArrayList<>();
            synchronized (WIDGETS) { List<java.lang.ref.WeakReference<gIF>> list = WIDGETS.get(m); if (list != null) for (java.lang.ref.WeakReference<gIF> r : list) { gIF w = r.get(); if (w != null) widgets.add(w); } }
            int[] at = cell(grid, m);
            for (gIF w : widgets) {
                try {
                    MOm editor = editorOf(w.oRH());
                    if (editor == null || SubGrids.roleOf(editor) == null) continue; // the stock view keeps the Grid's cells
                    boolean changed = false;
                    if (w.Gef() != at[0]) { w.Anf(at[0]); changed = true; }
                    if (w.sCA() != at[1]) { w.ymo(at[1]); changed = true; }
                    if (changed) { moved++; w.OCx(); }
                } catch (RuntimeException | LinkageError ignored) { }
            }
        }
        return moved;
    }

    private static int[] viewCell(gIF module) {
        try {
            MOm editor = editorOf(module.oRH());
            if (editor == null || SubGrids.roleOf(editor) == null || !(module.Fhl() instanceof ZFS zfs)) return null; // probe and contents windows
            qVP grid = editor.QDQ();
            synchronized (CELLS) {
                Map<ZFS, int[]> cells = CELLS.get(grid);
                int[] at = cells == null ? null : cells.get(zfs);
                if (at != null) return at;
                return null;
            }
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /** Each tick: places a projected editor's module widgets at their view cells, and adopts redirected inserts. */
    static void reconcile(MOm editor, qVP grid) {
        try {
            if (!any) return;
            for (Object child : editor.Bqk(gIF.class).toList()) {
                if (!(child instanceof gIF module) || !(module.Fhl() instanceof ZFS zfs)) continue;
                int[] at = cell(grid, zfs);
                if (module.Gef() != at[0]) module.Anf(at[0]);
                if (module.sCA() != at[1]) module.ymo(at[1]);
            }
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("ViewLayout: reconcile failed", failure);
        }
    }


    // ---- Explode: the members come back at the block's place in the view ----------------------

    /** Puts the modules (keeping their layout) with their top-left at x,y in the view, or the nearest free spot. */
    static void placeTogether(qVP grid, java.util.Collection<Object> items, int x, int y) {
        Map<ZFS, int[]> at = new IdentityHashMap<>();
        int bx = Integer.MAX_VALUE, by = Integer.MAX_VALUE;
        for (Object o : items) if (o instanceof ZFS m) { int[] c = cell(grid, m); at.put(m, c); bx = Math.min(bx, c[0]); by = Math.min(by, c[1]); }
        if (at.isEmpty()) return;
        int ox = x - bx, oy = y - by;
        for (int r = 0; r <= 64; r++) {
            Map<ZFS, int[]> best = null;
            long bestD = Long.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) {
                if (Math.max(Math.abs(dx), Math.abs(dy)) != r) continue;
                long d = (long) dx * dx + (long) dy * dy;
                if (d >= bestD) continue;
                Map<ZFS, int[]> placement = placed(at, new int[] { ox + dx, oy + dy });
                if (overlaps(grid, placement) != null) continue;
                best = placement; bestD = d;
            }
            if (best != null) {
                best.forEach((m, c) -> put(grid, m, c[0], c[1]));
                GridProbe.MOD.log("ViewLayout: " + best.size() + " module(s) placed back in the view near cell (" + x + "," + y + ")");
                return;
            }
        }
        GridProbe.MOD.log("ViewLayout: no free spot near cell (" + x + "," + y + "); the modules keep their cells");
    }
    // ---- drops (hooks: GridProbe.layoutTarget / layoutCommit) ----------------------------------

    static OUi target(MOm editor, OUi target, Object payload) {
        OUi out = target;
        try { out = parkTarget(editor, target, payload); }
        catch (RuntimeException | LinkageError failure) { out = target; if (PARK_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("ViewLayout: park and drag failed; Bitwig's own target used", failure); }
        if (out != null) { lastEditor = editor; lastTarget = out; }
        return out;
    }
    /**
     * dev.89: Bitwig asks the module widget under the pointer before the editor. Over Bitwig's own preview at the
     * parking spot, it answered with a target relative to that module, so the editor (and park and drag) was
     * never asked there: the view cell with the parking spot's number was skipped (dev.88 log: (6,-1) -> (8,-1),
     * park (7,-1)). Over another module's edge it answers "insert beside it", which would rearrange the Grid.
     * In a probe view, for an insert, the widget passes: the editor answers, by the cell, as everywhere else.
     */
    static OUi moduleTarget(gIF widget, OUi target, Object payload) {
        if (target == null || !(payload instanceof bNN insert)) return target;
        try {
            MOm editor = editorOf(widget);
            SubGrids.Role role = editor == null ? null : SubGrids.roleOf(editor);
            if (role == null) return target; // stock views: unchanged (dev.137: SubGrid views pass too, as they park and drag)
            qVP grid = widget.DYQ();
            if (grid == null || insert instanceof VVQ v && sameGrid(v, grid)) return target; // a move: its own path
            if (MODULE_PASS_LOGGED.compareAndSet(false, true))
                GridProbe.MOD.log("ViewLayout: a module widget (" + widget.Fhl() + ") answered an insert drop itself; in the probe the editor answers, by the cell");
            return null;
        } catch (RuntimeException | LinkageError failure) { return target; }
    }
    private static final java.util.concurrent.atomic.AtomicBoolean MODULE_PASS_LOGGED = new java.util.concurrent.atomic.AtomicBoolean();

    private static final java.util.concurrent.atomic.AtomicBoolean PARK_FAILED = new java.util.concurrent.atomic.AtomicBoolean();

    private static final Set<Object> SEEN_DROPS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** Commits a module drop. Drops from a projected probe are translated; all others go to Bitwig unchanged. */
    static ila commit(bNN payload, ModuleGridInsertionPoint target, lYN context) {
        SubGridPins.dragHoverAt = System.nanoTime(); // a module drag is under way (asked at every hover step)
        MOm editor = lastEditor;
        OUi last = lastTarget;
        boolean fromEditor = editor != null && last != null && last.equals(target);
        // dev.193 (user: a module released over another in a SubGrid view; dev.193 log): the release can come with a
        // target the probe's editor never answered ("not matched"), e.g. a module widget's own drop target. Bitwig then
        // applied it unchanged at that target's Grid cell, where hidden modules of other SubGrids are, and one of them
        // left the Grid. A drop of the insert drag a probe view is running goes to that drag's parked insert instead.
        if (!fromEditor) {
            ila parked = parkedDrop(editor, payload, target, context);
            if (parked != null || unmatchedRefused) { unmatchedRefused = false; return parked; }
        }
        SubGrids.Role role = fromEditor ? SubGrids.roleOf(editor) : null;
        if (SEEN_DROPS.add(payload)) // dev.80 diagnostic: which window and path each drag goes through
            GridProbe.MOD.log("ViewLayout: drag " + payload.getClass().getSimpleName() + " over "
                    + (role == null ? (fromEditor ? "the stock Grid view" : "a Grid editor not matched to the last target") : role.contents != null ? "the " + role + " view" : "the probe view"));
        if (role != null && role.contents != null) {
            // dev.60: a move of members is view-only, like in the probe: they collide only with each other
            // (the other modules are not in this view), and the Grid document is never rearranged.
            try {
                qVP grid = target.wGt();
                // dev.141 (user: dragging glitches in a SubGrid view): a drag of this Grid's own modules is always a
                // move here, as in the probe view. Requiring every dragged module to be a member sent a second drag
                // object of the same drag down the insert path (dev.140 log), which parked the member in the Grid
                if (payload instanceof VVQ drag && sameGrid(drag, grid) && !copying(context)) { // dev.80: as in the probe, whatever a_ says
                    notMembers(role.contents, drag);
                    return move(editor, grid, drag, target, context, role.contents.members);
                }
            } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid: contents-view move failed; Bitwig moves it", failure); }
            // dev.137 (user: "use park and drag"): an insert in a SubGrid view parks in the Grid like in the probe
            // view, so Bitwig's preview never follows the pointer (it vanished when the pointer rested); on the
            // drop, the new modules join the SubGrid
            if (payload instanceof VVQ drag && !copying(context) && moveUnderWay()) { odd(drag, target.wGt(), "drop"); return null; } // dev.142
            if (portMode(target)) { // dev.202: a drop on a port or beside a module: Bitwig's own, as in the stock Grid
                ila nativeDrop = nativePort(editor, role.contents, payload, target, context);
                if (nativeDrop != null) return nativeDrop;
            }
            try { InsertDrag d = dragFor(target.wGt(), payload); d.contents = role.contents; return insert(editor, target.wGt(), payload, target, context); }
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid: park and drag failed in the contents view; the old path is used", failure); }
            try { return SubGrids.contentsDrop(role.contents, payload, target, context); }
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid: contents-view drop not tracked", failure); return payload.beI(target, context); }
        }
        boolean probe = role != null;
        if (!probe) return payload.beI(target, context);
        try {
            qVP grid = target.wGt();
            // dev.80: a drag of this Grid's own modules is a move, whatever a_ says. a_ is true when the target's
            // document differs from the payload's (or it has none), and in the dev.79 log it flipped within one
            // drag: its steps went alternately through move and insert, so the preview jumped between the two.
            if (payload instanceof VVQ drag && sameGrid(drag, grid) && !copying(context)) return move(editor, grid, drag, target, context, null);
            if (payload instanceof VVQ drag && !copying(context) && moveUnderWay()) { odd(drag, grid, "drop"); return null; } // dev.142
            return insert(editor, grid, payload, target, context); // dev.88: a copy (modifier held) makes new modules, as an insert
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("ViewLayout: could not translate a drop; Bitwig handles it unchanged", failure);
            return payload.beI(target, context);
        }
    }

    private static boolean unmatchedRefused;
    private static final Set<Object> UNMATCHED_LOGGED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /**
     * dev.193: an unmatched drop target while a probe view runs this payload's insert drag (hovered within the last
     * second, not dropped): the drag's own parked insert (INSERT mode, at its parking spot, shown where the probe showed
     * the preview), or refused (null, unmatchedRefused) when the preview never had a free cell. Null with
     * unmatchedRefused false: not such a drop; Bitwig's own path.
     */
    // ---- dev.202: drops on a port or beside a module in a SubGrid view are Bitwig's own --------------------------

    /** INSERT_FOR_PORT, INSERT_BEFORE or INSERT_AFTER: Bitwig places the module by a port or a module and wires it. */
    static boolean portMode(ModuleGridInsertionPoint target) {
        com.bitwig.flt.document.core.iface.clipboard.module.JDx mode = target == null ? null : target.byf;
        return mode != null && mode != com.bitwig.flt.document.core.iface.clipboard.module.JDx.beI && mode != com.bitwig.flt.document.core.iface.clipboard.module.JDx.Gef;
    }

    private static final Set<Object> NATIVE_LOGGED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /**
     * dev.202 (user: "the insertion over port is working fine in the OG grid; detect the placement is in the SubGrid
     * view and update the view to match"): the drop goes to Bitwig unchanged (it places the module, wires it and makes
     * room, moving modules if it must, as in the stock Grid); after it, the new modules join the SubGrid, show beside
     * the module they were dropped on as it shows in this view, modules Bitwig moved move by as much in the view, and
     * an exposed row follows its boundary cable (dev.199).
     */
    private static ila nativePort(MOm editor, SubGrids.Group contents, bNN payload, ModuleGridInsertionPoint target, lYN context) {
        if (payload instanceof VVQ v && sameGrid(v, target.wGt()) && !copying(context)) return null; // a move: never here
        ila real = payload.beI(target, context);
        if (real == null) return null;
        if (NATIVE_LOGGED.add(payload))
            GridProbe.MOD.log("ViewLayout: a drop by a port or a module in " + contents.name() + "'s view (" + target.byf + " at Grid cell " + target.Heb() + "," + target.iMb()
                    + "): Bitwig's own, as in the stock Grid; the view follows it");
        return new NativePort(payload, target, context, real, editor, target.wGt(), contents);
    }

    static final class NativePort extends umc {
        private final ila real;
        private final MOm editor;
        private final qVP grid;
        private final SubGrids.Group contents;
        private final ModuleGridInsertionPoint at;

        NativePort(bNN payload, ModuleGridInsertionPoint target, lYN context, ila real, MOm editor, qVP grid, SubGrids.Group contents) {
            super(payload, target, context);
            this.real = real; this.editor = editor; this.grid = grid; this.contents = contents; this.at = target;
        }

        @Override public boolean beI() { return real.beI(); }
        @Override public boolean Gef() { return real.Gef(); }
        @Override public void sCA() {
            try { real.sCA(); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("ViewLayout: Bitwig's port drop preview failed", failure); }
        }

        @Override public void beI(PPR done) {
            Set<ZFS> before = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<ZFS, int[]> was = new IdentityHashMap<>();
            for (Object o : grid.dvk()) if (o instanceof ZFS m) { before.add(m); was.put(m, new int[] { m.MgQ(), m.unz() }); }
            // where the module dropped on shows in this view, relative to its Grid cell (the new one shows beside it)
            int[] shift = { 0, 0 };
            if (at.Anf instanceof ZFS anchor && before.contains(anchor)) { int[] v = cell(grid, anchor); shift = new int[] { v[0] - anchor.MgQ(), v[1] - anchor.unz() }; }
            InsertDrag record = new InsertDrag(at, before, new int[] { at.Heb(), at.iMb() });
            record.contents = contents; record.dropped = true;
            // dev.213 (audit GVP-003.3): nothing joins on the drop itself (Bitwig may refuse it, and another edit may
            // add a module nearby meanwhile); the drag's join window closes, and the catch-up below takes only the
            // modules this drop made: new, near the drop and cabled to the module or port dropped on
            contents.joiningBefore = null; contents.joiningDropped = false; contents.joiningArea = null; contents.joiningForeign.clear();
            real.Gef(done); // Bitwig's own callback, unwrapped (dev.191)
            int[] s = shift;
            for (int ms : new int[] { 40, 150, 600 }) // dev.208: the first as soon as Bitwig has applied the drop
                LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> catchUp(editor, grid, record, was, s, ms == 600)), ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        }

    }
    private static final int JOIN_REACH = 16;

    /**
     * dev.213 (audit GVP-003.3): the modules this port drop made: new since the drop, within reach of the drop's
     * cell and cabled to the module dropped on (or the port's module); with no such cable (Bitwig could not wire it),
     * the single new module within 3 cells of the drop. Empty: not applied yet (or refused).
     */
    private static List<ZFS> madeBy(qVP grid, InsertDrag record, GridCables cables) {
        List<ZFS> fresh = new ArrayList<>(), near = new ArrayList<>(), linked = new ArrayList<>();
        for (Object o : grid.dvk()) if (o instanceof ZFS m && !record.before.contains(m)) fresh.add(m);
        ModuleGridInsertionPoint at = (ModuleGridInsertionPoint) record.payload;
        Object anchor = at.Anf;
        if (anchor == null && at.Bqk != null) anchor = cables.ownerOf(at.Bqk);
        for (ZFS m : fresh) {
            int dx = Math.abs(m.MgQ() - at.Heb()), dy = Math.abs(m.unz() - at.iMb());
            if (dx > JOIN_REACH || dy > JOIN_REACH) continue;
            if (anchor != null && cables.linked(m, anchor)) linked.add(m);
            else if (dx <= 3 && dy <= 3) near.add(m);
        }
        if (!linked.isEmpty()) return linked;
        return near.size() == 1 ? near : List.of();
    }

    /** dev.202: after Bitwig's own port drop: show the new modules beside their anchor, move moved modules alike. */
    private static void catchUp(MOm editor, qVP grid, InsertDrag record, Map<ZFS, int[]> was, int[] shift, boolean last) {
        try {
            SubGrids.Group g = record.contents;
            if (g == null) return;
            if (record.claimed == null) GridCables.stale(grid); // dev.215 (audit GVP-046): a fresh read only while looking for the drop's modules
            GridCables cables = GridCables.of(grid);
            List<ZFS> fresh = List.of();
            if (record.claimed == null) {
                fresh = madeBy(grid, record, cables);
                if (fresh.isEmpty()) {
                    if (last) GridProbe.MOD.log("ViewLayout: no module made by the port drop in " + g.name() + "'s view was found (refused, or not wired); nothing joins");
                    return;
                }
                record.claimed = fresh;
                // dev.208: the new modules join and the rows follow here at once
                g.members.addAll(fresh);
                GridProbe.MOD.log("SubGrid: " + fresh.size() + " module(s) made by the port drop joined " + g.name());
                SubGridPins.invalidate(g);
            }
            boolean rowsMoved = false;
            synchronized (g.exposures) { for (SubGrids.Exposure e : g.exposures) if (SubGridInterface.follow(g, e, cables)) rowsMoved = true; }
            if (rowsMoved) SubGridPins.repaint(g);
            List<String> shown = new ArrayList<>(), moved = new ArrayList<>();
            synchronized (CELLS) {
                Map<ZFS, int[]> cells = CELLS.get(grid);
                for (ZFS m : fresh) {
                    if (cells != null && cells.containsKey(m)) continue;
                    if (shift[0] != 0 || shift[1] != 0) put(grid, m, m.MgQ() + shift[0], m.unz() + shift[1]);
                    shown.add(SubGridStore.typeOf(m) + " at view cell (" + (m.MgQ() + shift[0]) + "," + (m.unz() + shift[1]) + ")");
                }
                // dev.213 (audit GVP-003.3): only this SubGrid's members follow Bitwig's moves here (the room Bitwig made
                // for the drop); a module of another view moved by other work keeps its own place
                for (Map.Entry<ZFS, int[]> e : was.entrySet()) {
                    ZFS m = e.getKey(); int[] old = e.getValue();
                    if (!g.members.contains(m)) continue;
                    int dx = m.MgQ() - old[0], dy = m.unz() - old[1];
                    if (dx == 0 && dy == 0) continue;
                    int[] view = cells == null ? null : cells.get(m);
                    if (view != null) put(grid, m, view[0] + dx, view[1] + dy);
                    e.setValue(new int[] { m.MgQ(), m.unz() }); // dev.223: counted once (a module shown at its Grid cell was reported on every catch-up)
                    moved.add(SubGridStore.typeOf(m) + " by (" + dx + "," + dy + ")");
                }
            }
            if (!shown.isEmpty() || !moved.isEmpty())
                GridProbe.MOD.log("ViewLayout: after Bitwig's port drop: new " + shown + "; moved by Bitwig " + moved);
            reconcile(editor, grid); // rows and harness channels follow their cables by themselves (dev.206)
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            GridProbe.MOD.log("ViewLayout: could not follow Bitwig's port drop in the view", failure);
        }
    }

    private static ila parkedDrop(MOm editor, bNN payload, ModuleGridInsertionPoint target, lYN context) {
        unmatchedRefused = false;
        try {
            if (editor == null || payload == null || target == null) return null;
            SubGrids.Role role = SubGrids.roleOf(editor);
            qVP grid = target.wGt();
            if (role == null || grid == null || editor.QDQ() != grid) return null;
            if (payload instanceof VVQ v && sameGrid(v, grid) && !copying(context)) { // a move: its own path
                // dev.201: never Bitwig's port insert of a moved module (it rewires the module's own cables)
                if (target.byf != com.bitwig.flt.document.core.iface.clipboard.module.JDx.beI && target.byf != com.bitwig.flt.document.core.iface.clipboard.module.JDx.Gef) {
                    unmatchedRefused = true;
                    if (UNMATCHED_LOGGED.add(payload)) GridProbe.MOD.log("ViewLayout: a move released over a port (" + target.byf + ") with a target the probe did not give: refused; the view move stands");
                }
                return null;
            }
            InsertDrag drag;
            synchronized (CELLS) { drag = INSERTS.get(payload); if (drag == null) { InsertDrag a = ACTIVE.get(grid); if (a != null && a.payload.getClass() == payload.getClass()) drag = a; } }
            if (drag == null || drag.dropped) return null;
            // dev.200 (dev.199 log: the pointer rested over AD's port for more than 1 s before the release; the drop
            // fell through to Bitwig's own target: inserted at a Grid cell next to AD, outside the SubGrid): the drag's
            // record lasts until the drag ends, so a resting pointer is still this drag (10 s guard against a stale one)
            long idle = System.nanoTime() - drag.lastHover;
            if (idle > 10_000_000_000L) { GridProbe.MOD.log("ViewLayout: a drop with a target the probe did not give, " + idle / 1_000_000 + " ms after the drag's last hover; left to Bitwig"); return null; }
            if (!drag.free) {
                unmatchedRefused = true;
                GridProbe.MOD.log("ViewLayout: a drop with a target the probe did not give, before the preview had a free cell; refused");
                return null;
            }
            if (role.contents != null) drag.contents = role.contents;
            // dev.195 (user: drop over a port stopped working in the SubGrid view): the unmatched target is often a
            // port's own (INSERT_FOR_PORT, or before/after a module): its mode, module and port are kept, only the place
            // is the parking spot, so Bitwig still inserts and connects. A REPLACE of a module shown in this view is
            // Bitwig's own (unchanged); of a hidden one (another SubGrid's member) it becomes a plain insert.
            com.bitwig.flt.document.core.iface.clipboard.module.JDx mode = target.byf;
            com.bitwig.flt.document.core.iface.clipboard.module.JDx INSERT = com.bitwig.flt.document.core.iface.clipboard.module.JDx.beI;
            if (mode == com.bitwig.flt.document.core.iface.clipboard.module.JDx.Gef) { // REPLACE
                boolean shown = target.Anf != null && role.shows(target.Anf);
                if (shown) { GridProbe.MOD.log("ViewLayout: a replace of " + target.Anf + " (shown in this view): Bitwig's own"); return null; }
                GridProbe.MOD.log("ViewLayout: a replace of a module hidden in this view (" + target.Anf + ") refused; inserted instead");
                mode = INSERT;
            }
            if (role.contents != null && portMode(target)) { // dev.202: Bitwig's own drop, unchanged; the view catches up
                ila nativeDrop = nativePort(editor, role.contents, payload, target, context);
                if (nativeDrop == null) unmatchedRefused = true;
                return nativeDrop;
            }
            ModuleGridInsertionPoint at = mode == INSERT || mode == null
                    ? new ModuleGridInsertionPoint(grid, drag.park[0], drag.park[1], editor.ckt().MgQ(), INSERT)
                    : new ModuleGridInsertionPoint(grid, target.Anf, target.Bqk, drag.park[0], drag.park[1], editor.ckt().MgQ(), mode);
            ila real = payload.beI(at, context);
            if (mode != INSERT && mode != null && drag.portDrop == null) drag.portDrop = new Object[] { mode }; // a port drop: its insert may land left of the parking spot
            if (UNMATCHED_LOGGED.add(payload))
                GridProbe.MOD.log("ViewLayout: a drop with a target the probe did not give (" + mode + ", Grid cell " + target.Heb() + "," + target.iMb()
                        + (target.Bqk != null ? ", port " + target.Bqk : "") + ") goes to this drag's parking spot, shown at view cell ("
                        + (drag.park[0] + drag.dx) + "," + (drag.park[1] + drag.dy) + ")");
            if (real == null) { unmatchedRefused = true; return null; }
            return new ViewInsert(payload, at, context, real, editor, grid, drag);
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("ViewLayout: could not route an unmatched drop to the parked insert", failure);
            return null;
        }
    }

    /**
     * dev.88 (audit GVP-027): Bitwig's own VVQ drop reads the copy flag from the drop context (rtB.Gef); a
     * same-Grid drag with it is a copy, not a move, and must make new modules.
     */
    private static boolean copying(lYN context) {
        try { return context != null && context.beI(bitwig.obf.rtB.Gef); } catch (RuntimeException | LinkageError e) { return false; }
    }


    /**
     * dev.142 (user: dragging interferes with the other views; dev.141 log): during a view move refused over an
     * occupied cell, Bitwig asked again (pointer resting) with a module drag that is not one of this Grid's own
     * modules, and the probe began an insert for it: a preview parked in the Grid, seen by every open view. While a
     * view move is under way, such a drag is now "not allowed" here, never an insert.
     */
    private static boolean moveUnderWay() {
        // this drag's own move: a move step since the drag-over stream last broke, and the stream still going
        // (a cancelled drag can leave its record; a later drag starts with a break in the stream)
        long now = System.nanoTime();
        return !DRAG_START.isEmpty() && LAST_MOVE_STEP != 0 && LAST_MOVE_STEP >= STREAM_START && now - LAST_STEP < 500_000_000L;
    }

    /** dev.142 diagnostic: what that module drag holds (once per drag object). */
    private static void odd(VVQ drag, qVP grid, String where) {
        if (!ODD_SEEN.add(drag)) return;
        StringBuilder b = new StringBuilder("ViewLayout: a module drag during a view move is not a move of this Grid's modules (" + where + "): ");
        try {
            List<?> items = drag.tWW();
            Set<Object> present = Collections.newSetFromMap(new IdentityHashMap<>());
            if (grid != null) present.addAll(grid.dvk());
            b.append(items.size()).append(" item(s)");
            for (Object m : items) b.append("; ").append(m == null ? "null" : m.getClass().getSimpleName())
                    .append(m instanceof ZFS z ? (z.Xit() == grid ? " in this Grid" : " Grid " + z.Xit()) : " (not a module)")
                    .append(present.contains(m) ? ", listed" : ", not listed");
            boolean same = false;
            synchronized (DRAG_START) { for (VVQ d : DRAG_START.keySet()) if (d == drag) same = true; }
            b.append("; same object as the move: ").append(same);
        } catch (RuntimeException | LinkageError failure) { b.append("could not read it: ").append(failure); }
        GridProbe.MOD.log(b + "; not allowed here (no insert)");
    }
    private static final Set<Object> ODD_SEEN = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** dev.141 diagnostic: a move in a SubGrid view whose drag object holds modules that are not its members (once per drag object). */
    private static void notMembers(SubGrids.Group group, VVQ drag) {
        if (!NOT_MEMBERS_SEEN.add(drag)) return;
        List<Object> others = new ArrayList<>();
        for (Object m : drag.tWW()) if (!group.members.contains(m)) others.add(m);
        if (!others.isEmpty()) GridProbe.MOD.log("ViewLayout: a move in " + group.name() + "'s view carries " + others.size() + " module(s) not in it: "
                + others + "; moved in the view as members are");
    }
    private static final Set<Object> NOT_MEMBERS_SEEN = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static boolean sameGrid(VVQ drag, qVP grid) {
        List<?> items = drag.tWW();
        if (items.isEmpty()) return false;
        boolean owner = true;
        for (Object m : items) if (!(m instanceof ZFS zfs) || zfs.Xit() != grid) { owner = false; break; }
        if (owner) return true;
        // dev.201 (dev.200 log: moving the just-inserted Attenuate in SG1's view went down the insert path, "insert drag
        // begins (VVQ)", and its release over its own output became a port insert that cut its cable to Mod Delay): the
        // Grid a module reports can differ from the target's Grid object; a drag whose modules are all in this Grid's
        // list is a move of them
        Set<Object> present = Collections.newSetFromMap(new IdentityHashMap<>());
        present.addAll(grid.dvk());
        for (Object m : items) if (!present.contains(m)) return false;
        if (MOVE_BY_LIST.add(drag)) GridProbe.MOD.log("ViewLayout: a drag of " + items.size() + " module(s) of this Grid (not reporting it as theirs): a move");
        return true;
    }
    private static final Set<Object> MOVE_BY_LIST = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** dev.95: insert records with no hover for 1.5 s are dropped (each holds its payload and Grid modules). */
    private static void pruneInserts() {
        long now = System.nanoTime();
        synchronized (CELLS) {
            INSERTS.values().removeIf(d -> now - d.lastHover > 1_500_000_000L);
            ACTIVE.values().removeIf(d -> now - d.lastHover > 1_500_000_000L);
        }
    }

    static java.util.List<qVP> grids() { synchronized (CELLS) { return new ArrayList<>(CELLS.keySet()); } }

    /** dev.95 (audit: project close): forgets everything kept for a Grid of a closed project. */
    static void evict(qVP grid) {
        synchronized (CELLS) {
            CELLS.remove(grid);
            ACTIVE.remove(grid);
            INSERTS.values().removeIf(d -> { for (ZFS m : d.before) return m.Xit() == grid; return false; });
        }
        MOm e = lastEditor;
        if (e != null) { try { if (e.QDQ() == grid) { lastEditor = null; lastTarget = null; } } catch (RuntimeException | LinkageError failure) { lastEditor = null; lastTarget = null; } }
        synchronized (DRAG_START) { DRAG_WHERE.values().removeIf(w -> w[1] == grid); DRAG_START.keySet().removeIf(d -> !DRAG_WHERE.containsKey(d)); }
    }

    /** Where a drag's modules were in the view when it began; hover previews are absolute from here. */
    private static final Map<VVQ, Map<ZFS, int[]>> DRAG_START = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<VVQ, Object[]> DRAG_WHERE = Collections.synchronizedMap(new WeakHashMap<>()); // {editor, grid}

    /**
     * dev.95 (audit: a cancelled move left modules shifted). Hook on Bitwig's drag gesture clearing its hover
     * state (dKk.sCA): it runs when a drag leaves the window or is cancelled, on a drop that nothing takes, and
     * right before a taken drop is applied. A view-only move under way puts its modules back where they were
     * when it began; a taken drop then places them again (ViewMove), and a drag coming back in moves them
     * from the start again (move).
     */
    static void dragCleared() {
        // dev.137 diagnostic: Bitwig's drag-clear events (drag left / drop), at most one line per 500 ms
        long t = System.nanoTime();
        if (t - CLEAR_LOGGED > 500_000_000L) { CLEAR_LOGGED = t; GridProbe.MOD.log("ViewLayout: Bitwig cleared the drag's hover state (drag left or drop)"); }
        // dev.132: Bitwig clears the hover state many times a second during some drags (dev.131 log: 3,800 calls in
        // one second); putting the modules back on each call made them flicker between their start and the pointer.
        // Now one check runs once the drag has had no hover step for QUIET_MS: a drag still under way keeps moving.
        if (PUT_BACK_PENDING.compareAndSet(false, true)) {
            // dev.95 (audit: lifecycle): an insert drag that ended keeps no record once its drop had time to land
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(ViewLayout::pruneInserts), 2, java.util.concurrent.TimeUnit.SECONDS);
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(ViewLayout::putBackWhenQuiet), QUIET_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            // dev.193: an insert in a SubGrid view whose drop Bitwig applied without the probe's drop step
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(ViewLayout::adoptUnclaimed), 700, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /**
     * dev.193 (user: a module dropped in a SubGrid view moved on its own and did not join; dev.192 log): released
     * over a member module (the preview at the last free cell), the drop was applied by Bitwig without the probe's
     * drop step (no "dropped" line): the module landed at the cell the preview showed and joined nothing. After a
     * contents-view insert drag ends without that step, its own new modules join the SubGrid: modules new in the Grid
     * since the drag began, in no SubGrid, at the cell the probe showed the preview (or at the parking spot), within
     * the drag's footprint (audit GVP-003.2: nothing else joins).
     */
    private static void adoptUnclaimed() {
        List<InsertDrag> ended = new ArrayList<>();
        long now = System.nanoTime();
        synchronized (CELLS) {
            for (InsertDrag d : new java.util.HashSet<>(ACTIVE.values()))
                if (d.contents != null && !d.dropped && !d.unclaimedChecked && d.free && now - d.lastHover > 400_000_000L) ended.add(d);
        }
        if (ended.isEmpty() || SubGridPins.mouseGestureActive()) return;
        for (InsertDrag d : ended) {
            d.unclaimedChecked = true;
            SubGrids.Group group = d.contents;
            qVP grid = group.grid;
            int[] ext = d.extent == null ? new int[] { 8, 8 } : d.extent;
            int sx = d.park[0] + d.dx, sy = d.park[1] + d.dy; // where the probe showed the preview
            Set<Object> grouped = Collections.newSetFromMap(new IdentityHashMap<>());
            for (SubGrids.Group g : SubGrids.groupsOf(grid)) grouped.addAll(g.members);
            List<Object> mine = new ArrayList<>();
            for (Object o : grid.dvk()) {
                if (!(o instanceof ZFS m) || d.before.contains(m) || grouped.contains(m)) continue;
                boolean atShown = m.MgQ() >= sx && m.MgQ() < sx + ext[0] && m.unz() >= sy && m.unz() < sy + ext[1];
                boolean atPark = m.MgQ() >= d.park[0] && m.MgQ() < d.park[0] + ext[0] && m.unz() >= d.park[1] && m.unz() < d.park[1] + ext[1];
                if (atShown || atPark) mine.add(m);
            }
            if (mine.isEmpty()) continue;
            group.members.addAll(mine);
            SubGridPins.invalidate(group);
            GridProbe.MOD.log("ViewLayout: " + mine.size() + " module(s) of an insert Bitwig dropped without the probe's drop step joined " + group.name() + " " + describe(castModules(mine)));
        }
    }

    private static List<ZFS> castModules(List<Object> list) { List<ZFS> out = new ArrayList<>(); for (Object o : list) if (o instanceof ZFS m) out.add(m); return out; }

    private static volatile long CLEAR_LOGGED;

    private static final Map<MOm, String> JOIN_STATE = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * dev.137 diagnostic (test 130: an insert's preview vanishes in a SubGrid view when the pointer rests): each
     * tick while a join window is open and not dropped, the preview modules with their Grid cell, view cell, widget
     * cell and whether the view shows them; one line each time any of it changes.
     */
    static void diagJoin(MOm editor, SubGrids.Group group) {
        try {
            java.util.Set<Object> before = group.joiningBefore;
            String state;
            if (before == null || group.joiningDropped) state = "";
            else {
                StringBuilder b = new StringBuilder();
                SubGrids.Role role = SubGrids.roleOf(editor);
                for (Object o : group.grid.dvk()) {
                    if (before.contains(o) || group.members.contains(o) || !(o instanceof ZFS m)) continue;
                    int[] v = cell(group.grid, m);
                    String widget = "no widget";
                    for (Object c : editor.Bqk(gIF.class).toList())
                        if (c instanceof gIF w && w.Fhl() == m) widget = "widget at (" + w.Gef() + "," + w.sCA() + ")";
                    b.append(String.format(" [%s: Grid (%d,%d), view (%d,%d), %s, shown %s]", GridProbe.describe(m), m.MgQ(), m.unz(), v[0], v[1], widget,
                            role == null ? "?" : String.valueOf(role.shows(m))));
                }
                state = b.length() == 0 ? " none (Bitwig has no preview module in the Grid)" : b.toString();
            }
            String last = JOIN_STATE.put(editor, state);
            if (!state.equals(last == null ? "" : last) && !state.isEmpty())
                GridProbe.MOD.log("SubGrid view insert: preview" + state);
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid view insert: diagnostic failed: " + failure); }
    }

    private static final long QUIET_MS = 1500; // dev.133: was 250 (dev.132 log: a pause mid-drag put the modules back)
    private static final java.util.concurrent.atomic.AtomicBoolean PUT_BACK_PENDING = new java.util.concurrent.atomic.AtomicBoolean();
    private static volatile long STREAM_START = 0; // dev.142: when the current drag's drag-over stream began
    private static volatile long LAST_STEP = 0; // dev.132: nanoTime of the last hover step of a view move

    private static volatile long LAST_MOVE_STEP = 0; // dev.133: the last view-move step (move()), for the diagnostic
    private static final java.util.concurrent.atomic.AtomicBoolean OVER_LOGGED = new java.util.concurrent.atomic.AtomicBoolean();

    /** dev.133: hook (drag over, every pointer step of a drag): the drag is alive. */
    static void dragOver() {
        long now = System.nanoTime();
        // diagnostic, once a session: do drag-over events keep coming while the pointer is still?
        if (!DRAG_START.isEmpty() && now - LAST_MOVE_STEP > 400_000_000L && LAST_MOVE_STEP != 0 && OVER_LOGGED.compareAndSet(false, true))
            GridProbe.MOD.log("ViewLayout: drag-over events continue while the view move has no new step (pointer still?): a still drag counts as alive");
        if (now - LAST_STEP > 500_000_000L) STREAM_START = now; // dev.142: a new drag (the stream had a break)
        LAST_STEP = now;
        // dev.135: Bitwig asks for the drop target only when the pointer moves; drag-over events keep coming while it
        // rests. The SubGrid view's join window (which keeps an insert's preview shown) ran out after a 3 s pause
        // because only the drop-target query marked the drag as held.
        SubGridPins.dragHoverAt = now;
        SubGridPins.dragOverAt = now;
    }

    /** dev.133: hook (a drop, entry): a view move under way goes back now; a taken drop places it right after. */
    static void dropping() {
        try { if (!DRAG_START.isEmpty()) putBack(); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("ViewLayout: drop put-back failed", failure); }
    }

    private static void putBackWhenQuiet() {
        long quietFor = (System.nanoTime() - LAST_STEP) / 1_000_000L;
        if (quietFor < QUIET_MS) { // still dragging: look again later
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(ViewLayout::putBackWhenQuiet), QUIET_MS - quietFor + 10, java.util.concurrent.TimeUnit.MILLISECONDS);
            return;
        }
        PUT_BACK_PENDING.set(false);
        putBack();
    }

    private static void putBack() {
        List<Map.Entry<VVQ, Map<ZFS, int[]>>> under;
        synchronized (DRAG_START) { if (DRAG_START.isEmpty()) return; under = new ArrayList<>(DRAG_START.entrySet()); }
        for (Map.Entry<VVQ, Map<ZFS, int[]>> e : under) {
            try {
                Object[] where = DRAG_WHERE.get(e.getKey());
                if (where == null || !(where[0] instanceof MOm editor) || !(where[1] instanceof qVP grid)) continue;
                Map<ZFS, int[]> start = new IdentityHashMap<>(e.getValue());
                boolean moved = false;
                for (Map.Entry<ZFS, int[]> m : start.entrySet()) { int[] now = cell(grid, m.getKey()); if (now[0] != m.getValue()[0] || now[1] != m.getValue()[1]) moved = true; }
                if (!moved) continue;
                apply(editor, grid, start);
                // dev.119: in a SubGrid contents view the put-back did not take, so it ran again on every call
                // (30,000+ log lines, a glitchy drag): when it does not take, stop for this drag
                boolean still = false;
                for (Map.Entry<ZFS, int[]> m : start.entrySet()) { int[] now = cell(grid, m.getKey()); if (now[0] != m.getValue()[0] || now[1] != m.getValue()[1]) still = true; }
                if (still) {
                    synchronized (DRAG_START) { DRAG_START.remove(e.getKey()); }
                    GridProbe.MOD.log("ViewLayout: drag of " + start.size() + " module(s) ended; put-back did not take in this view (" + GridProbe.describe(editor) + "); left as they are");
                    continue;
                }
                GridProbe.MOD.log("ViewLayout: drag of " + start.size() + " module(s) left or ended: back at their cells until a drop places them");
            } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("ViewLayout: could not put dragged modules back", failure); }
        }
    }

    /**
     * A drag within the probe. Bitwig asks for the operation at every hover step; like a native Grid
     * drag, the modules follow cell by cell: each step places them at start + cursor delta (repeat-safe).
     * The returned ViewMove confirms that placement when Bitwig applies the drop. A step that would
     * overlap a visible module returns null ("not allowed") and the modules stay at the last good cell.
     */
    private static ila move(MOm editor, qVP grid, VVQ drag, ModuleGridInsertionPoint target, lYN context, Set<Object> only) {
        Map<ZFS, int[]> start = DRAG_START.computeIfAbsent(drag, d -> {
            Map<ZFS, int[]> s = new IdentityHashMap<>();
            for (ZFS m : modules(drag)) s.put(m, cell(grid, m));
            ZFS ref = drag.wLf(); int[] v = s.get(ref);
            if (ref != null && v != null) // dev.79 diagnostic: the first step should move by about (0,0)
                GridProbe.MOD.log(String.format("ViewLayout: drag of %d module(s) begins: grabbed one at view cell (%d,%d), Grid cell (%d,%d); grab offset (%d,%d); first target (%d,%d)",
                        s.size(), v[0], v[1], ref.MgQ(), ref.unz(), drag.jTs(), drag.ZRB(), target.Heb(), target.iMb()));
            return s;
        });
        DRAG_WHERE.put(drag, new Object[] { editor, grid });
        FIRST_TARGET.computeIfAbsent(drag, d -> new int[] { target.Heb(), target.iMb() }); // dev.143
        long stepNow = System.nanoTime();
        if (stepNow - LAST_STEP > 500_000_000L) STREAM_START = stepNow; // dev.143: a move step can come before the first drag-over
        LAST_STEP = LAST_MOVE_STEP = stepNow; // dev.132
        int[] d = keepBelowTop(editor, start, delta(drag, target, start)); // dev.134
        Map<ZFS, int[]> next = placed(start, d);
        String blocker = overlaps(grid, next, only);
        if (blocker != null) { refused(blocker); return null; }
        apply(editor, grid, next);
        return new ViewMove(drag, target, context, editor, grid, only);
    }

    /**
     * dev.82: the move is the target minus the grabbed module's view cell at the drag start. The target is
     * already where the grabbed module's top-left goes (the grab offset is applied by Bitwig). Three drags in
     * the logs agree: the first target equals the start view cell each time (view (-3,-3) / Grid (0,2) /
     * offset (2,4) / first target (-3,-3); view (2,-1) / Grid (2,1) / offset (0,1) / first target (2,-1);
     * view = Grid (6,0) / offset (0,0) / first target (6,0)). Both earlier formulas (with Grid cell + offset, or
     * view cell + offset) moved the module by a cell or more on the first step whenever the offset was not 0.
     */
    private static int[] delta(VVQ drag, ModuleGridInsertionPoint target, Map<ZFS, int[]> start) {
        // dev.143 (user: the drag starts with a "not allowed" mark): the first target is up to a cell away from the
        // grabbed module's view cell (dev.142 log: view (1,-1), first target (2,-1); view (2,3), first (2,2)), so the
        // first step jumped a cell and was refused next to a neighbour. The move is now measured from the first target.
        int[] first = FIRST_TARGET.get(drag);
        if (first != null) return new int[] { target.Heb() - first[0], target.iMb() - first[1] };
        ZFS ref = drag.wLf();
        int[] at = start == null ? null : start.get(ref);
        int rx = at != null ? at[0] : ref.MgQ(), ry = at != null ? at[1] : ref.unz();
        return new int[] { target.Heb() - rx, target.iMb() - ry };
    }

    private static final Map<VVQ, int[]> FIRST_TARGET = Collections.synchronizedMap(new WeakHashMap<>()); // dev.143

    // ---- dev.134: dragged modules stay below the module bar ------------------------------------------

    /** The move d, shifted down if it would put a module's top above the first row below the module bar. */
    private static int[] keepBelowTop(MOm editor, Map<ZFS, int[]> start, int[] d) {
        int min = topRow(editor);
        if (min == Integer.MIN_VALUE || start == null || start.isEmpty()) return d;
        int top = Integer.MAX_VALUE;
        for (int[] at : start.values()) top = Math.min(top, at[1] + d[1]);
        return top < min ? new int[] { d[0], d[1] + (min - top) } : d;
    }

    private static final Map<Object, Boolean> TOP_LOGGED = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * The first view row whose top edge is at or below both the scroll view's top and the module bar's bottom
     * (Tln, the Grid view's strip of I/O modules, which overlays the canvas): Integer.MIN_VALUE if unknown.
     */
    static int topRow(MOm editor) {
        try {
            double limit = Double.NEGATIVE_INFINITY;
            String from = "";
            bitwig.obf.dVg scroll = SubGridPins.ancestor(editor, bitwig.obf.dVg.class);
            if (scroll != null) { limit = bitwig.obf.epr.beI(scroll, 0.0, 0.0, editor).Gef(); from = "scroll view top"; }
            com.bitwig.flt.widget.core.device.KSR view = SubGridPins.ancestor(editor, com.bitwig.flt.widget.core.device.KSR.class);
            com.bitwig.flt.widget.core.device.Tln bar = view == null ? null : find(view, com.bitwig.flt.widget.core.device.Tln.class, 0);
            if (bar != null && bar.cBV() > 0) {
                double bottom = bitwig.obf.epr.beI(bar, 0.0, (double) bar.cBV(), editor).Gef();
                if (bottom > limit) { limit = bottom; from = "module bar bottom"; }
            }
            if (limit == Double.NEGATIVE_INFINITY) return Integer.MIN_VALUE;
            double y0 = editor.beI(0L, com.bitwig.base.geom.Dr3.Gef), pitch = editor.beI(1L, com.bitwig.base.geom.Dr3.Gef) - y0;
            if (!(pitch > 0)) return Integer.MIN_VALUE;
            int row = (int) Math.ceil((limit - y0) / pitch - 1e-6);
            if (TOP_LOGGED.put(editor, Boolean.TRUE) == null)
                GridProbe.MOD.log("ViewLayout: dragged modules stay at view row " + row + " or below (" + from + " at " + Math.round(limit - y0)
                        + " px from row 0, cell " + Math.round(pitch) + " px" + (bar == null ? "; module bar not found" : "") + ")");
            return row;
        } catch (RuntimeException | LinkageError failure) {
            if (TOP_LOGGED.put(editor, Boolean.TRUE) == null) GridProbe.MOD.log("ViewLayout: top row unknown", failure);
            return Integer.MIN_VALUE;
        }
    }

    private static <T> T find(Object widget, Class<T> type, int depth) {
        if (type.isInstance(widget)) return type.cast(widget);
        if (depth > 12 || !(widget instanceof bitwig.obf.dxu box)) return null;
        for (Object c : box.jn_()) { T hit = find(c, type, depth + 1); if (hit != null) return hit; }
        return null;
    }

    private static Map<ZFS, int[]> placed(Map<ZFS, int[]> start, int[] d) {
        Map<ZFS, int[]> next = new IdentityHashMap<>();
        start.forEach((m, at) -> next.put(m, new int[] { at[0] + d[0], at[1] + d[1] }));
        return next;
    }

    static void apply(MOm editor, qVP grid, Map<ZFS, int[]> cells) { // dev.224: GroupMove too
        boolean changed = false;
        for (Map.Entry<ZFS, int[]> e : cells.entrySet()) {
            int[] now = cell(grid, e.getKey());
            if (now[0] == e.getValue()[0] && now[1] == e.getValue()[1]) continue;
            put(grid, e.getKey(), e.getValue()[0], e.getValue()[1]);
            changed = true;
        }
        if (changed) { lastRefusal = ""; reconcile(editor, grid); }
    }

    private static List<ZFS> modules(VVQ drag) {
        List<ZFS> modules = new ArrayList<>();
        for (Object m : drag.tWW()) modules.add((ZFS) m);
        return modules;
    }

    private static volatile String lastRefusal = "";

    private static void refused(String blocker) {
        if (blocker.equals(lastRefusal)) return; // hover asks repeatedly
        lastRefusal = blocker;
        GridProbe.MOD.log("ViewLayout: move not allowed here, it would overlap " + blocker);
    }

    /** Confirms a view-only move when Bitwig applies the drop: no document change, no undo step. */
    static final class ViewMove extends umc {
        private final VVQ drag;
        private final ModuleGridInsertionPoint target;
        private final MOm editor;
        private final qVP grid;
        private final Set<Object> only;

        ViewMove(VVQ drag, ModuleGridInsertionPoint target, lYN context, MOm editor, qVP grid, Set<Object> only) {
            super(drag, target, context);
            this.drag = drag; this.target = target; this.editor = editor; this.grid = grid; this.only = only;
        }

        @Override public boolean beI() { return false; } // the cursor kind (dKk); as Bitwig's no-op xyy

        @Override public void beI(PPR done) {
            try {
                Map<ZFS, int[]> start = DRAG_START.remove(drag);
                if (start != null && ProbeSelection.multiActive(editor)) {
                    // dev.224: selected blocks move with the dragged modules, by the same cells (one check, one Undo step)
                    int[] d = keepBelowTop(editor, start, delta(drag, target, start));
                    GroupMove move = GroupMove.forModules(editor, start);
                    if (move.to(d[0], d[1])) move.finish();
                    else apply(editor, grid, start); // refused: everything back where it was
                } else if (start != null) {
                    int[] d = keepBelowTop(editor, start, delta(drag, target, start)); // dev.134
                    Map<ZFS, int[]> next = placed(start, d);
                    if (overlaps(grid, next, only) == null) {
                        apply(editor, grid, next);
                        if (d[0] != 0 || d[1] != 0) { // dev.140: Undo puts them back at their view cells (the next tick lays them out)
                            Map<ZFS, int[]> from = new IdentityHashMap<>(start), to = new IdentityHashMap<>(next);
                            ProbeUndo.record(grid, "move " + start.size() + " module(s) in the view",
                                    () -> from.forEach((m, c) -> put(grid, m, c[0], c[1])), () -> to.forEach((m, c) -> put(grid, m, c[0], c[1])));
                        }
                    }
                    GridProbe.MOD.log("ViewLayout: moved " + start.size() + " module(s) by (" + d[0] + "," + d[1] + ") in the view; the Grid is unchanged");
                }
            } catch (RuntimeException | LinkageError failure) {
                GridProbe.MOD.log("ViewLayout: view move failed", failure);
            }
            if (done != null) done.beI((Object) null);
        }
    }


    // ---- SubGrid blocks are off limits in the view ---------------------------------------------

    /** The SubGrid block (other than {@code except}) whose view area overlaps the w x h area at x,y, or null. */
    static SubGrids.Group blockOver(qVP grid, int x, int y, int w, int h, SubGrids.Group except) {
        for (SubGrids.Group g : SubGrids.groupsOf(grid)) {
            if (g == except) continue;
            if (x < g.x0 + g.cellsW && g.x0 < x + w && y < g.y0 + g.cellsH && g.y0 < y + h) return g;
        }
        return null;
    }

    /** What already occupies the area in the view (a visible module or another block), or null when free. */
    static String areaTaken(qVP grid, int x, int y, int w, int h, SubGrids.Group except) {
        SubGrids.Group block = blockOver(grid, x, y, w, h, except);
        if (block != null) return block.name() + " block";
        Set<Object> hidden = SubGrids.hiddenMembers(grid);
        for (Object o : grid.dvk()) {
            if (!(o instanceof ZFS other) || hidden.contains(other)) continue;
            int[] b = cell(grid, other);
            if (x < b[0] + other.IvP() && b[0] < x + w && y < b[1] + other.CtA() && b[1] < y + h) return String.valueOf(other);
        }
        return null;
    }
    /**
     * dev.224: what a moving selection (modules and SubGrid blocks at their new cells) would overlap among the
     * modules and SubGrid blocks that stay, or null. In a SubGrid view ({@code only}: its members) blocks do not
     * count. The moving items keep their places among themselves, so they are not checked against each other.
     */
    static String groupOverlap(qVP grid, Map<ZFS, int[]> modules, Map<SubGrids.Group, int[]> groups, Set<Object> only) {
        Set<Object> hidden = only != null ? Set.of() : SubGrids.hiddenMembers(grid);
        List<int[]> areas = new ArrayList<>(); List<String> names = new ArrayList<>();
        modules.forEach((m, at) -> { areas.add(new int[] { at[0], at[1], m.IvP(), m.CtA() }); names.add(String.valueOf(m)); });
        if (only == null) groups.forEach((g, at) -> { areas.add(new int[] { at[0], at[1], g.cellsW, g.cellsH }); names.add(g.name() + " block"); });
        for (int i = 0; i < areas.size(); i++) {
            int[] a = areas.get(i);
            for (Object o : grid.dvk()) {
                if (!(o instanceof ZFS other) || modules.containsKey(other) || hidden.contains(other)) continue;
                if (only != null && !only.contains(other)) continue;
                int[] b = cell(grid, other);
                if (a[0] < b[0] + other.IvP() && b[0] < a[0] + a[2] && a[1] < b[1] + other.CtA() && b[1] < a[1] + a[3])
                    return other + " at view cell (" + b[0] + "," + b[1] + ") (moving " + names.get(i) + ")";
            }
            if (only != null) continue;
            for (SubGrids.Group g : SubGrids.groupsOf(grid)) {
                if (groups.containsKey(g)) continue;
                if (a[0] < g.x0 + g.cellsW && g.x0 < a[0] + a[2] && a[1] < g.y0 + g.cellsH && g.y0 < a[1] + a[3])
                    return g.name() + " block at view cell (" + g.x0 + "," + g.y0 + ") (moving " + names.get(i) + ")";
            }
        }
        return null;
    }

    /** The visible module the given placement would overlap in the view (hidden SubGrid members excluded), or null. */
    private static String overlaps(qVP grid, Map<ZFS, int[]> placement) { return overlaps(grid, placement, null); }

    /** As above; with {@code only}, just those modules count (a SubGrid's contents view) and blocks do not. */
    private static String overlaps(qVP grid, Map<ZFS, int[]> placement, Set<Object> only) {
        Set<Object> hidden = only != null ? Set.of() : SubGrids.hiddenMembers(grid);
        for (Map.Entry<ZFS, int[]> e : placement.entrySet()) {
            ZFS m = e.getKey();
            int ax = e.getValue()[0], ay = e.getValue()[1], aw = m.IvP(), ah = m.CtA();
            for (Object o : grid.dvk()) {
                if (!(o instanceof ZFS other) || placement.containsKey(other) || hidden.contains(other)) continue;
                if (only != null && !only.contains(other)) continue;
                int[] b = cell(grid, other);
                if (ax < b[0] + other.IvP() && b[0] < ax + aw && ay < b[1] + other.CtA() && b[1] < ay + ah)
                    return other + " at view cell (" + b[0] + "," + b[1] + ") size " + other.IvP() + "x" + other.CtA()
                            + "; moving " + m + " to (" + ax + "," + ay + ") size " + aw + "x" + ah;
            }
            SubGrids.Group block = only != null ? null : blockOver(grid, ax, ay, aw, ah, null);
            if (block != null) return block.name() + " block at view cell (" + block.x0 + "," + block.y0 + "); moving " + m + " to (" + ax + "," + ay + ")";
        }
        return null;
    }

    /**
     * New modules dropped in the probe (browser, copy, paste). Bitwig previews an insert by really
     * inserting the module into the Grid while hovering (a preview transaction). When the drop cell
     * is free in the Grid, Bitwig's own operation is used. Otherwise a ViewInsert sends the module to
     * the nearest free Grid spot, and the probe shows it (preview included) at the hovered cell.
     */
    /**
     * dev.82: park and drag. An insert drag in the probe (browser, preset, paste) gets one parking spot in the
     * Grid when it begins: right of every module (SubGrid members included), where nothing overlaps. Bitwig is
     * always given that same spot, so it makes its preview insert once and keeps it; on every mouse step the
     * probe moves the preview, in its view only, to the hovered cell (as a module move). Over a cell where a
     * module or SubGrid block shows in the probe, the preview stays at the last free cell. The dropped modules
     * stay parked in the Grid and show at the drop cell in the probe (layout option 2: the Grid is not
     * rearranged for the view).
     */
    private static ila insert(MOm editor, qVP grid, bNN payload, ModuleGridInsertionPoint target, lYN context) {
        InsertDrag drag = dragFor(grid, payload);
        boolean parked = target.Heb() == drag.park[0] && target.iMb() == drag.park[1];
        // dev.84: normally the drop target is already the parking spot (parkTarget); otherwise follow it here
        if (!parked && !follow(editor, grid, drag, target.Heb(), target.iMb())) return null;
        ModuleGridInsertionPoint at = parked ? target : parkedPoint(editor, grid, drag, target);
        ila real = payload.beI(at, context);
        return real == null ? null : new ViewInsert(payload, at, context, real, editor, grid, drag);
    }

    /** dev.137: the module is the preview of an insert drag under way in this SubGrid's view. */
    static boolean previewIn(SubGrids.Group group, Object item) {
        if (group == null || !(item instanceof ZFS m)) return false;
        synchronized (CELLS) {
            InsertDrag drag = ACTIVE.get(group.grid);
            return drag != null && drag.contents == group && !drag.before.contains(m);
        }
    }

    /** The insert drag of this payload: one per drag, even when Bitwig sends a second payload object (dev.83). */
    private static InsertDrag dragFor(qVP grid, Object payload) {
        synchronized (CELLS) {
            InsertDrag drag = INSERTS.get(payload);
            InsertDrag current = ACTIVE.get(grid);
            if (drag == null && current != null && !current.dropped && System.nanoTime() - current.lastHover < 1_000_000_000L
                    && current.payload.getClass() == payload.getClass()) { // dev.88 (GVP-028): the same kind of drag only
                drag = current;
                INSERTS.put(payload, drag);
            }
            if (drag == null) {
                Set<ZFS> before = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Object o : grid.dvk()) if (o instanceof ZFS m) before.add(m);
                drag = new InsertDrag(payload, before, park(grid, before));
                INSERTS.put(payload, drag);
                ACTIVE.put(grid, drag);
                GridProbe.MOD.log("ViewLayout: insert drag begins (" + payload.getClass().getSimpleName() + "); parked at Grid cell ("
                        + drag.park[0] + "," + drag.park[1] + "); the probe's preview follows the pointer");
            }
            return drag;
        }
    }

    private static ModuleGridInsertionPoint parkedPoint(MOm editor, qVP grid, InsertDrag drag, ModuleGridInsertionPoint hovered) {
        return new ModuleGridInsertionPoint(grid, drag.park[0], drag.park[1], editor.ckt().MgQ(), hovered.jTs());
    }

    /**
     * The pointer is over view cell (vx, vy): the preview goes there in the probe (view only), unless a module
     * or SubGrid block shows there. False while the pointer has not yet been over a free cell (no preview, no
     * drop, as over an occupied cell in the stock Grid).
     */
    private static boolean follow(MOm editor, qVP grid, InsertDrag drag, int vx, int vy) {
        drag.lastHover = System.nanoTime();
        drag.steps++;
        int dx = vx - drag.park[0], dy = vy - drag.park[1];
        int[] size = size(grid, drag.payload instanceof bNN b ? b : null, drag);
        int min = topRow(editor); // dev.134: the preview stays below the module bar
        if (min != Integer.MIN_VALUE && vy < min) { vy = min; dx = vx - drag.park[0]; dy = vy - drag.park[1]; }
        String blocker = viewTaken(grid, drag, dx, dy, size);
        if (blocker != null && !drag.free) {
            // dev.134 (park and drag): the Grid spot is fixed already, so a drag that starts over modules in the
            // view shows its preview at the nearest free view cell, and can be dropped there
            int[] near = nearestFreeView(grid, drag, vx, vy, size, min);
            if (near != null) {
                hover("insert: view cell (" + vx + "," + vy + ") shows " + blocker + "; preview at the nearest free cell (" + near[0] + "," + near[1] + ")");
                vx = near[0]; vy = near[1]; dx = vx - drag.park[0]; dy = vy - drag.park[1];
                blocker = null;
            }
        }
        if (blocker != null) {
            drag.blocked++;
            hover("insert: view cell (" + vx + "," + vy + ") shows " + blocker + (drag.free ? "; the preview stays at the last free cell" : "; no preview yet"));
            return drag.free;
        }
        if (!drag.free || dx != drag.dx || dy != drag.dy) {
            if (!drag.free) GridProbe.MOD.log("ViewLayout: first free cell (" + vx + "," + vy + "): Grid modules " + grid.dvk().size() + ", before the drag " + drag.before.size()
                    + ", preview modules found " + describe(added(grid, drag.before)));
            drag.free = true;
            drag.dx = dx; drag.dy = dy;
            place(grid, drag, dx, dy);      // the preview follows the pointer, in the view only
            reconcileNow(editor, grid);
        }
        hover("insert: shown at view cell (" + vx + "," + vy + ")");
        return true;
    }

    /**
     * dev.84 (park and drag, the user's design): Bitwig asks the editor for the drop target on every pointer
     * move. In a probe view, for an insert (not a move of the Grid's own modules), the answer is always the
     * parking spot; the hovered cell only moves the probe's preview. Bitwig then makes its preview insert once,
     * at the parking spot, and leaves the Grid alone until the drop, where the module goes in at that spot.
     */
    private static OUi parkTarget(MOm editor, OUi target, Object payload) {
        if (!(target instanceof ModuleGridInsertionPoint hovered) || !(payload instanceof bNN insertPayload)) return target;
        SubGrids.Role role = SubGrids.roleOf(editor);
        if (role == null) return target; // dev.137: the probe view and SubGrid views (was the probe view only)
        qVP grid = hovered.wGt();
        if (grid == null || insertPayload instanceof VVQ v && sameGrid(v, grid)) { // a move: view only, own path (dev.141: members or not)
            if (insertPayload instanceof VVQ v && role.contents != null) notMembers(role.contents, v);
            return target;
        }
        if (insertPayload instanceof VVQ v && moveUnderWay()) { odd(v, grid, "drop target"); return null; } // dev.142
        InsertDrag drag = dragFor(grid, payload);
        drag.contents = role.contents;
        // dev.88: the parking spot's own view cell was skipped here (the dev.87 log: (7,0) -> (7,-2) -> (7,0),
        // never (7,-1)); every hovered cell, the parking spot's included, moves the preview
        if (!follow(editor, grid, drag, hovered.Heb(), hovered.iMb())) return null;
        return parkedPoint(editor, grid, drag, hovered);
    }

    /**
     * The parking spot: two cells right of every module the probe knows of, at the top row. dev.83: the dev.82
     * log shows a second insert parked on the first one's cell (6,-1), so Bitwig made room by moving modules in
     * the Grid. Now the modules come from the Grid and from the view layout's records, the spot keeps a gap,
     * and it is checked against every module's Grid area (moved right until free).
     */
    private static int[] park(qVP grid, Set<ZFS> modules) {
        Set<ZFS> all = Collections.newSetFromMap(new IdentityHashMap<>());
        all.addAll(modules);
        for (Object o : grid.dvk()) if (o instanceof ZFS m) all.add(m);
        synchronized (CELLS) { Map<ZFS, int[]> cells = CELLS.get(grid); if (cells != null) for (ZFS m : cells.keySet()) if (m != null && m.Xit() == grid) all.add(m); }
        int right = Integer.MIN_VALUE, top = Integer.MAX_VALUE;
        for (ZFS m : all) { right = Math.max(right, m.MgQ() + m.IvP()); top = Math.min(top, m.unz()); }
        int x = all.isEmpty() ? 0 : right + 2, y = all.isEmpty() ? 0 : top;
        for (int tries = 0; tries < 64 && !documentFree(grid, x, y, 8, 8, all); tries++) x++;
        GridProbe.MOD.log("ViewLayout: parking spot (" + x + "," + y + "): right of " + all.size() + " module(s), Grid right edge " + right);
        return new int[] { x, y };
    }

    /** What shows in the probe where the drag's modules would go at (dx, dy) from the parking spot, or null. */
    /**
     * dev.88 (audit GVP-028): the drag's footprint, one box per module relative to the top-left of them all
     * (x, y, w, h). Collision checks and the drawn preview both put it at the hovered cell, so what is checked
     * is what is shown. Remembered, for the drop's ownership check.
     */
    private static List<int[]> footprint(qVP grid, InsertDrag drag, int[] size) {
        List<ZFS> added = added(grid, drag.before);
        List<int[]> boxes = new ArrayList<>();
        if (added.isEmpty()) { boxes.add(new int[] { 0, 0, size[0], size[1] }); return boxes; }
        int ax = Integer.MAX_VALUE, ay = Integer.MAX_VALUE;
        for (ZFS m : added) { ax = Math.min(ax, m.MgQ()); ay = Math.min(ay, m.unz()); }
        int w = 1, h = 1;
        for (ZFS m : added) { boxes.add(new int[] { m.MgQ() - ax, m.unz() - ay, m.IvP(), m.CtA() }); w = Math.max(w, m.MgQ() - ax + m.IvP()); h = Math.max(h, m.unz() - ay + m.CtA()); }
        drag.extent = new int[] { w, h };
        return boxes;
    }

    /** dev.134: the free view cell nearest to (vx, vy), at or below row min; null within 12 cells. */
    private static int[] nearestFreeView(qVP grid, InsertDrag drag, int vx, int vy, int[] size, int min) {
        for (int r = 1; r <= 12; r++) {
            int[] best = null; long bestD = Long.MAX_VALUE;
            for (int ix = -r; ix <= r; ix++) for (int iy = -r; iy <= r; iy++) {
                if (Math.max(Math.abs(ix), Math.abs(iy)) != r) continue;
                int cx = vx + ix, cy = vy + iy;
                if (min != Integer.MIN_VALUE && cy < min) continue;
                long d = (long) ix * ix + (long) iy * iy;
                if (d >= bestD || viewTaken(grid, drag, cx - drag.park[0], cy - drag.park[1], size) != null) continue;
                best = new int[] { cx, cy }; bestD = d;
            }
            if (best != null) return best;
        }
        return null;
    }

    private static String viewTaken(qVP grid, InsertDrag drag, int dx, int dy, int[] size) {
        int hx = drag.park[0] + dx, hy = drag.park[1] + dy;
        List<int[]> boxes = new ArrayList<>();
        for (int[] b : footprint(grid, drag, size)) boxes.add(new int[] { hx + b[0], hy + b[1], b[2], b[3] });
        SubGrids.Group contents = drag.contents; // dev.137: in a SubGrid view only its members are there
        Set<Object> hidden = contents != null ? Set.of() : SubGrids.hiddenMembers(grid);
        for (int[] b : boxes) {
            SubGrids.Group block = contents != null ? null : blockOver(grid, b[0], b[1], b[2], b[3], null);
            if (block != null) return block.name() + " block";
            for (ZFS other : drag.before) {
                if (contents != null ? !contents.members.contains(other) : hidden.contains(other)) continue;
                int[] c = cell(grid, other);
                if (b[0] < c[0] + other.IvP() && c[0] < b[0] + b[2] && b[1] < c[1] + other.CtA() && c[1] < b[1] + b[3]) return String.valueOf(other);
            }
        }
        return null;
    }

    private static volatile String lastHover = "";
    private static void hover(String line) { if (!line.equals(lastHover)) { lastHover = line; GridProbe.MOD.log("ViewLayout: " + line); } }

    /** One insert drag (one payload): the modules that existed before it, so its preview modules are known. */
    private static final class InsertDrag {
        final Object payload;
        final Set<ZFS> before;
        final int[] park;                 // dev.82: the Grid cell Bitwig inserts at, for the whole drag
        volatile int dx, dy;              // the hovered cell minus the parking spot (last free one)
        volatile long lastHover = System.nanoTime();
        volatile boolean dropped;
        volatile boolean free;            // dev.84: the pointer has been over a free cell
        volatile SubGrids.Group contents; // dev.137: the SubGrid view the drag is in (null: the probe view)
        volatile boolean placeLogged;
        volatile int[] extent;            // dev.88: the footprint's width and height, in cells
        volatile boolean unclaimedChecked; // dev.193: adoptUnclaimed looked at this drag
        volatile Object[] portDrop; // dev.196: set for a port drop (its mode)
        volatile List<ZFS> claimed; // dev.213: the modules a native port drop made (null: not found yet)
        final Set<ZFS> foreignLogged = Collections.newSetFromMap(new IdentityHashMap<>());
        volatile int steps, blocked, previews; // dev.84: per-drag summary, logged on drop
        InsertDrag(Object payload, Set<ZFS> before, int[] park) { this.payload = payload; this.before = before; this.park = park; }
    }
    private static final Map<Object, InsertDrag> INSERTS = new WeakHashMap<>();
    private static final Map<qVP, InsertDrag> ACTIVE = new WeakHashMap<>(); // dev.83: the insert drag under way per Grid

    /** Modules added since the drag began (its preview, or the inserted modules). */
    /** dev.86 diagnostics: each module with its Grid cell, view cell and number of recorded widgets. */
    private static String describe(List<ZFS> modules) {
        StringBuilder b = new StringBuilder().append(modules.size());
        for (ZFS m : modules) {
            int widgets; synchronized (WIDGETS) { List<?> l = WIDGETS.get(m); widgets = l == null ? 0 : l.size(); }
            int[] v = null; try { v = cell((qVP) m.Xit(), m); } catch (RuntimeException | LinkageError ignored) { }
            b.append(" [Grid (").append(m.MgQ()).append(',').append(m.unz()).append(")")
             .append(v == null ? "" : ", view (" + v[0] + "," + v[1] + ")").append(", ").append(widgets).append(" widget(s)]");
        }
        return b.toString();
    }

    private static List<ZFS> added(qVP grid, Set<ZFS> before) {
        List<ZFS> added = new ArrayList<>();
        for (Object o : grid.dvk()) if (o instanceof ZFS m && !before.contains(m)) added.add(m);
        // dev.86: the dev.85 logs never found the preview in the Grid's module list, though a fourth module
        // widget showed up; modules with a laid-out widget in this Grid count too
        synchronized (WIDGETS) {
            for (Map.Entry<ZFS, List<java.lang.ref.WeakReference<gIF>>> e : WIDGETS.entrySet()) {
                ZFS m = e.getKey();
                if (m == null || before.contains(m) || added.contains(m)) continue;
                boolean live = false; for (java.lang.ref.WeakReference<gIF> r : e.getValue()) if (r.get() != null) live = true;
                try { if (live && m.Xit() == grid) added.add(m); } catch (RuntimeException | LinkageError ignored) { }
            }
        }
        return added;
    }

    /** The cell size of what is being inserted: its preview modules, a copied drag's modules, or an estimate. */
    private static int[] size(qVP grid, bNN payload, InsertDrag drag) {
        List<ZFS> modules = added(grid, drag.before);
        if (modules.isEmpty() && payload instanceof VVQ copy) modules = modules(copy);
        if (modules.isEmpty()) return new int[] { 1, 1 }; // dev.134: was 4x3; a guess bigger than a 1x1 module blocked free cells
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        for (ZFS m : modules) {
            x0 = Math.min(x0, m.MgQ()); y0 = Math.min(y0, m.unz());
            x1 = Math.max(x1, m.MgQ() + m.IvP()); y1 = Math.max(y1, m.unz() + m.CtA());
        }
        return new int[] { Math.max(1, x1 - x0), Math.max(1, y1 - y0) };
    }

    /** The free Grid spot (for a w x h area) closest to x,y; the drag's own preview modules don't count. */
    private static int[] nearestFree(qVP grid, int x, int y, int w, int h, Set<ZFS> before) {
        for (int r = 1; r <= 64; r++) {
            int[] best = null;
            long bestD = Long.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) {
                if (Math.max(Math.abs(dx), Math.abs(dy)) != r) continue; // the ring at distance r
                long d = (long) dx * dx + (long) dy * dy;
                if (d >= bestD || !documentFree(grid, x + dx, y + dy, w, h, before)) continue;
                best = new int[] { x + dx, y + dy };
                bestD = d;
            }
            if (best != null) return best;
        }
        int right = 0;
        for (Object o : grid.dvk()) if (o instanceof ZFS m) right = Math.max(right, m.MgQ() + m.IvP());
        return new int[] { right + 2, y };
    }

    /** From now on, the drag's added modules show at their Grid cell + (dx, dy) in the view. */
    /** Puts the drag's added modules (its preview, or the inserted modules) at their Grid cell + (dx, dy). */
    private static int place(qVP grid, InsertDrag drag, int dx, int dy) {
        List<ZFS> added = added(grid, drag.before);
        // dev.87: the dev.86 log shows Bitwig's preview is a module of its own, outside the Grid's module list,
        // at Grid cell (0,0), not at the parking spot; offsetting it from its own cell showed it 7 cells left.
        // The drag's modules now go with their top-left at the hovered cell (parking spot + dx,dy), keeping
        // their layout among themselves, wherever Bitwig keeps them.
        int ax = Integer.MAX_VALUE, ay = Integer.MAX_VALUE;
        for (ZFS m : added) { ax = Math.min(ax, m.MgQ()); ay = Math.min(ay, m.unz()); }
        int hx = drag.park[0] + dx, hy = drag.park[1] + dy;
        for (ZFS m : added) put(grid, m, hx + m.MgQ() - ax, hy + m.unz() - ay);
        int moved = moveWidgets(grid, added);
        if (!drag.placeLogged && !added.isEmpty()) {
            drag.placeLogged = true;
            int known; synchronized (WIDGETS) { known = 0; for (ZFS m : added) { List<?> l = WIDGETS.get(m); if (l != null) known += l.size(); } }
            GridProbe.MOD.log("ViewLayout: preview: " + added.size() + " module(s), " + known + " widget(s) known, " + moved + " moved to the hovered cell");
        }
        return added.size();
    }

    private static void reconcileNow(MOm editor, qVP grid) {
        try { reconcile(editor, grid); } catch (RuntimeException | LinkageError ignored) { }
    }

    private static final java.util.concurrent.ScheduledExecutorService LATER = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "grid-view-probe layout"); t.setDaemon(true); return t;
    });

    /**
     * After a drop: the inserted modules are placed at the drop cell, once each. Bitwig may replace the preview
     * modules with the real ones a moment later, so new ones are looked for again at 150 and 500 ms; a module
     * that already has a view cell (placed, or moved by the user since) is left alone.
     */
    private static void adoptOnce(MOm editor, qVP grid, InsertDrag drag, int dx, int dy, long since) {
        int placed = placeNew(grid, drag, dx, dy);
        reconcileNow(editor, grid);
        if (placed > 0) GridProbe.MOD.log("ViewLayout: " + placed + " inserted module(s) placed at the drop cell");
        for (long ms : new long[] { 150, 500 })
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> {
                try {
                    int n = placeNew(grid, drag, dx, dy);
                    if (n > 0) { reconcileNow(editor, grid); GridProbe.MOD.log("ViewLayout: " + n + " inserted module(s) placed at the drop cell (after " + ms + " ms)"); }
                    if (ms == 500) synchronized (CELLS) { INSERTS.remove(drag.payload); }
                } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("ViewLayout: placing the inserted modules failed", failure); }
            }), ms, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** As place, but only for added modules without a view cell yet; with dx = dy = 0 they need none. */
    private static int placeNew(qVP grid, InsertDrag drag, int dx, int dy) {
        if (dx == 0 && dy == 0) return 0;
        int n = 0;
        // dev.88 (audit GVP-028): Bitwig inserts at the parking spot, so only new modules inside the drag's
        // footprint there are this insert's; another module new in the Grid within 500 ms is left alone
        int[] ext = drag.extent == null ? new int[] { 8, 8 } : drag.extent;
        for (ZFS m : added(grid, drag.before)) {
            if (m.MgQ() < drag.park[0] || m.MgQ() >= drag.park[0] + ext[0] || m.unz() < drag.park[1] || m.unz() >= drag.park[1] + ext[1]) {
                if (drag.foreignLogged.add(m)) GridProbe.MOD.log("ViewLayout: a new module at Grid cell (" + m.MgQ() + "," + m.unz() + ") is not this insert's; left where it is");
                continue;
            }
            boolean has;
            synchronized (CELLS) { Map<ZFS, int[]> cells = CELLS.get(grid); has = cells != null && cells.containsKey(m); }
            if (!has) { put(grid, m, m.MgQ() + dx, m.unz() + dy); n++; }
        }
        return n;
    }

    static final class ViewInsert extends umc {
        private final ila real;
        private final MOm editor;
        private final qVP grid;
        private final InsertDrag drag;

        ViewInsert(bNN payload, ModuleGridInsertionPoint target, lYN context, ila real, MOm editor, qVP grid, InsertDrag drag) {
            super(payload, target, context);
            this.real = real; this.editor = editor; this.grid = grid; this.drag = drag;
        }

        @Override public boolean beI() { return real.beI(); } // cursor kind
        @Override public boolean Gef() { return real.Gef(); } // can be previewed

        /** Bitwig's preview insert, at the parking spot; its modules show at the hovered cell from the same step. */
        @Override public void sCA() {
            drag.previews++;
            int modulesBefore = grid.dvk().size(), widgetsBefore; synchronized (WIDGETS) { widgetsBefore = WIDGETS.size(); }
            try { real.sCA(); }
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("ViewLayout: insert preview failed", failure); }
            int found = place(grid, drag, drag.dx, drag.dy);
            if (drag.previews <= 3) {
                int widgetsAfter; synchronized (WIDGETS) { widgetsAfter = WIDGETS.size(); }
                GridProbe.MOD.log("ViewLayout: preview " + drag.previews + " by " + real.getClass().getName() + ": Grid modules " + modulesBefore + " -> " + grid.dvk().size()
                        + ", known before the drag " + drag.before.size() + ", recorded widgets " + widgetsBefore + " -> " + widgetsAfter + ", preview modules found " + describe(added(grid, drag.before))
                        + ", shown at view cell (" + (drag.park[0] + drag.dx) + "," + (drag.park[1] + drag.dy) + ")");
            }
            reconcileNow(editor, grid);
        }

        /** Drop: inserted at the parking spot, shown at the drop cell (placed once; never put back later). */
        @Override public void beI(PPR done) {
            drag.dropped = true;
            GridProbe.MOD.log("ViewLayout: dropped; inserted at Grid cell (" + drag.park[0] + "," + drag.park[1] + "), shown at view cell ("
                    + (drag.park[0] + drag.dx) + "," + (drag.park[1] + drag.dy) + "); " + drag.steps + " mouse steps, " + drag.blocked + " over taken cells, "
                    + drag.previews + " Bitwig preview(s), each a module outside the Grid's list");
            SubGrids.Group contents = drag.contents;
            if (contents != null) { // dev.137: the inserted modules join the SubGrid (each tick until they are there)
                Set<Object> before = Collections.newSetFromMap(new IdentityHashMap<>());
                before.addAll(drag.before);
                long now = System.nanoTime();
                // dev.190 (audit GVP-003.2): only new modules in this insert's footprint at the parking spot join
                int[] ext = drag.extent == null ? new int[] { 8, 8 } : drag.extent;
                // dev.200 (dev.199 log: Amplify dropped on Triangle's input was placed by Bitwig at (17,-1), left of the
                // parking spot (18,-1), so its output reaches the port's side; it did not join and showed in SG1's view
                // as a module not in it): a port drop's insert may land left of the parking spot, so its area reaches
                // back as far as the footprint is wide (only modules new since the drag began join)
                contents.joiningArea = drag.portDrop == null ? new int[] { drag.park[0], drag.park[1], ext[0], ext[1] }
                        : new int[] { drag.park[0] - ext[0], drag.park[1] - ext[1], ext[0] * 2, ext[1] * 2 };
                contents.joiningDropped = true; contents.joiningSince = now; contents.joiningOpened = now;
                contents.joiningBefore = before;
            }
            real.Gef(done); // dev.191: Bitwig's own callback, unwrapped (Bitwig casts it to its Pv: dev.190 crashed)
            adoptOnce(editor, grid, drag, drag.dx, drag.dy, System.nanoTime());
            if (contents != null) SubGrids.tickJoining(grid);
        }
    }


    /** True when no Grid module (other than the drag's own preview) covers the w x h area at x,y. */
    private static boolean documentFree(qVP grid, int x, int y, int w, int h, Set<ZFS> before) {
        for (Object o : grid.dvk()) {
            if (!(o instanceof ZFS m) || !before.contains(m)) continue;
            if (x < m.MgQ() + m.IvP() && m.MgQ() < x + w && y < m.unz() + m.CtA() && m.unz() < y + h) return false;
        }
        return true;
    }

}
