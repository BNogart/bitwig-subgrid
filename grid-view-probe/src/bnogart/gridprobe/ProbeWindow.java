package bnogart.gridprobe;

import bitwig.obf.HLP; // native axis size policy (6.1.4 svm)
import bitwig.obf.SZB; // native color (6.1.4 iok)
import bitwig.obf.WjQ;
import com.bitwig.flt.widget.core.device.fha; // cable canvas (dev.79 veil) // per-Grid editor slot: the attached editor and shared selection (6.1.4 Zje)
import bitwig.obf.aCZ; // project window (6.1.4 aBW)
import bitwig.obf.aCt; // title bar contributor; the Grid view implements it (6.1.4 aBr)
import bitwig.obf.dXL; // native box layout (6.1.4 dWb)
import bitwig.obf.aDs; // main window content: holds the dock target (6.1.4 aCp)
import bitwig.obf.aRC; // device panel built from a panel model (6.1.4 aQl)
import bitwig.obf.aEp; // dockable window contract: gives the Dock/Undock buttons (6.1.4 aDn)
import bitwig.obf.aEv; // floating window open mode, as Multi Bus EQ (6.1.4 aDr)
import bitwig.obf.bac; // main window panel that can host a docked window (6.1.4 aYH)
import bitwig.obf.dVg; // native scroll view (the Grid view's scroll areas)
import bitwig.obf.dpU; // window open mode (6.1.4 doF)
import com.bitwig.base.geom.eKb; // integer point
import bitwig.obf.dqN; // window dimensions (6.1.4 dpx)
import bitwig.obf.drf; // UI queue (6.1.4 dpN)
import bitwig.obf.dvv; // native dialog (6.1.4 dtX)
import bitwig.obf.dwF; // native widget (6.1.4 dve)
import bitwig.obf.dxF; // window dimensions contract (6.1.4 dwg)
import bitwig.obf.qVP; // Grid editor model (6.1.4 TIq)
import bitwig.obf.uWn; // the Grid view state object (6.1.4 XfG)
import bitwig.obf.wQ1; // native minimum/natural/maximum sizes (6.1.4 ruA)
import com.bitwig.flt.document.core.iface.bMt; // project document interface (6.1.4 pHd)
import com.bitwig.flt.widget.core.device.KSR; // full stock Grid view: scroll, zoom, cable canvas, editor (6.1.4 kHn)
import com.bitwig.flt.widget.core.device.MOm; // native Grid module editor (6.1.4 kUM)
import com.bitwig.flt.widget.core.device.gIF; // native Grid module widget (6.1.4 DyG)
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TimerTask;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A Bitwig window hosting a second native view of the same Grid: a fresh copy of the Grid device's own
 * panel (Multi Bus EQ's method). It opens docked in the main window, in the same frame Bitwig gives its
 * own docked device windows, or floating; Bitwig's Undock / Dock buttons switch between the two.
 * Each probe view has its own scroll position and zoom (see GridProbe's view-state hooks).
 */
final class ProbeWindow extends dvv implements aEp {
    enum Placement { DOCKED, FLOATING }

    static final String TITLE = "Grid View Probe";
    static final SZB BACKGROUND = SZB.beI(21, 38, 51); // #152633, the Grid cells
    static final SZB CONTENTS_BACKGROUND = SZB.beI(34, 33, 58); // dev.73: #22213A, a SubGrid's contents view
    static final SZB LINES = SZB.beI(33, 63, 82);      // #213F52, shows between the cells as grid lines
    /** Grid views (KSR) of open probes. Read on the paint path. */
    private static final Map<dwF, Boolean> VIEWS = new WeakHashMap<>();
    private static volatile boolean anyOpen;

    private final aCZ owner;
    private final qVP grid;
    private final MOm stock;
    private final int number;
    private final SubGrids.Role role; // the projected Grid, or one SubGrid's contents
    private final List<MOm> editors = new ArrayList<>(); // the panel's Grid editors
    private boolean contextShown; // dev.160: the SubGrid view's context was given to the Inspector once
    private final aRC panel;         // dialog content: the fresh device panel
    private final List<KSR> views = new ArrayList<>(); // the panel's Grid views of this Grid (normally one)
    private final AtomicBoolean tickPending = new AtomicBoolean();
    private TimerTask timer;
    private boolean disposed, laidOut;
    private String lastSlot = "", lastCounts = "", lastHost = "";

    /** dev.98: where Back goes from a SubGrid view opened in place: the view it came from, at its scroll and zoom. */
    record Return(SubGrids.Role role, long x, long y, double zoom) { }
    private final Return back;        // null: no Back (the probe itself, or a contents window opened on its own)
    private Return restore;           // the scroll and zoom to put back once laid out (after Back)

    ProbeWindow(aCZ owner, qVP grid, MOm stock, int number, SubGrids.Role role, Return back) {
        this.owner = owner; this.grid = grid; this.stock = stock; this.number = number; this.role = role;
        this.back = role.contents != null ? back : null;
        if (role.contents == null && back != null) restore = back; // dev.163 (user: centre on every view change): Back keeps the zoom, then centres
        XhI(); // dialog initialization (6.1.4 zqN)
        // dev.97: a SubGrid's window shows a breadcrumb, parent › SubGrid (the parent is the stock Grid window's title)
        String title = role.contents != null ? parentName(stock) + " \u203A " + role.contents.name() : number > 1 ? TITLE + " " + number : TITLE;
        ((com.bitwig.ramona.core.EO) eLj()).setValue(title); // title (6.1.4 Txc)
        panel = freshPanel();
        // dev.89 (deferred item 2, the thick grey frame): as Bitwig's own device window (aRg): the panel fills the
        // window both ways (aRC.a_/Gef(zfc)), and no dialog style is set. The Multi Bus EQ style used before
        // (mum().qzt()) padded the content, so the Grid sat in a wide grey frame.
        try { panel.a_(bitwig.obf.zfc.beI()); panel.Gef(bitwig.obf.zfc.beI()); } catch (RuntimeException | LinkageError e) { GridProbe.MOD.log("probe: panel fill not set", e); }
        BBg(panel); // dialog content (6.1.4 IwV(dve))
        af(false); dvk(true); I_(); // as Multi Bus EQ (6.1.4 vpw(false), Grk(true), H_())
    }

    /**
     * Multi Bus EQ's method (NativeCurves.create): never host a bare native widget or detach one from
     * Bitwig's panel; build a fresh view of the device's own panel from its model (aRC.Anf, 6.1.4
     * aQl.hUR) and let every widget on the path from the Grid view to the panel grow.
     * The Grid views built here get their own scroll and zoom (GridProbe.building).
     */
    private aRC freshPanel() {
        if (!(stock.byf(aRC.class) instanceof aRC stockPanel)) throw new IllegalStateException("the stock Grid editor is not inside a device panel (aRC)");
        // fresh panel from the stock panel's model; its editors are bound with this window's SubGrid role
        aRC built = SubGrids.building(role, () -> GridProbe.building(grid, () -> aRC.Anf(stockPanel.IKw())));
        try {
            for (Object candidate : built.Bqk(KSR.class).toList())
                if (candidate instanceof KSR k && k.iEE() == grid) views.add(k); // the view's Grid (6.1.4 FB1 getter)
            if (views.isEmpty()) throw new IllegalStateException("the fresh device panel has no Grid view of this Grid");
            synchronized (VIEWS) { for (KSR k : views) VIEWS.put(k, Boolean.TRUE); anyOpen = true; }
            for (Object candidate : built.Bqk(MOm.class).toList()) if (candidate instanceof MOm e) editors.add(e);
            SubGrids.register(role, editors); // also for a binding after the build
            log("view: " + role + ", Grid editors=" + editors.size());
            veil(true); // dev.79: nothing shows until the view has settled
            for (KSR k : views) for (dwF w = k; w != null; w = w.oRH()) { fill(w); if (w == built) break; }
            fill(built);
            log("fresh panel " + GridProbe.describe(built) + ": Grid views=" + views.size() + ", own scroll/zoom="
                    + views.stream().filter(GridProbe::hasOwnView).count() + ", widgets=" + built.Bqk(dwF.class).count());
            return built;
        } catch (RuntimeException | LinkageError failure) { forgetViews(); built.iz_(); throw failure; }
    }

    /** Opens docked in the main window when Bitwig offers a dock there, else floating. */
    private Placement opened = Placement.DOCKED; // dev.101: as asked when opened
    void open(Placement placement) {
        opened = placement;
        bac dock = placement == Placement.DOCKED ? dockTarget() : null;
        if (dock != null) {
            dpU docked = dock.sSO(); // the panel's docked-window mode (6.1.4 aYF), as Bitwig's own Dock button
            beI(dock, docked);       // open (6.1.4 cfM(dve, doF))
            log("opened docked in the main window (" + GridProbe.describe(dock) + "); Undock floats it");
        } else {
            beI(owner, aEv.beI); // floating window (6.1.4 cfM(dve, aDr.cfM))
            log("opened floating" + (placement == Placement.DOCKED ? " (no dock in this window)" : "") + "; Dock puts it in the main window");
        }
        restoreStockSlot("after open", true);
        timer = drf.EO().beI(() -> {
            if (tickPending.compareAndSet(false, true)) drf.EO().asyncExec(this::tick);
        }, 500, 500);
        // dev.92: the first tick came only with the timer, 500 ms after opening, so a view switch showed the
        // window empty for ~550 ms (dev.91 log: first layout +503 ms, shown +46 ms after). While it settles,
        // the window now ticks every FAST_TICK_MS from the start; each tick schedules the next until shown.
        if (veiled) FAST.schedule(() -> drf.EO().asyncExec(() -> { if (tickPending.compareAndSet(false, true)) tick(); }), FAST_TICK_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** The main window's dock target, as the floating frame's Dock button finds it (aEq.kys). */
    private bac dockTarget() {
        try {
            aDs host = aDs.sCA(owner); // (6.1.4 aCp)
            if (host == null) { log("no main window content to dock into"); return null; }
            bac dock = host.jOe();
            if (dock == null) log("the main window has no dock target");
            return dock;
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("could not find the main window's dock; opening floating", failure);
            return null;
        }
    }

    private static void fill(dwF widget) { widget.a_(Fill.FILL); widget.Gef(Fill.FILL); } // (6.1.4 a_(svm), MRY(svm))

    /**
     * The probe's editor takes the Grid's single editor slot when it attaches (on open, dock and
     * undock), which moves the minimap and anything else following the slot to the probe. Give it
     * back to the stock editor while that one is shown.
     */
    private void restoreStockSlot(String when, boolean verbose) {
        WjQ slot = slotOrNull(); // per-Grid editor slot (6.1.4 TIq.MIO)
        if (slot == null || slot.scr() == stock) return;
        Object before = slot.scr();
        if (before != null && !(before instanceof dwF w && owns(w))) {
            if (verbose) log("slot " + when + " held by another stock editor " + GridProbe.describe(before) + "; left as is");
            return;
        }
        if (!stock.TUb()) { // attached
            if (verbose) log("slot " + when + ": stock editor " + GridProbe.describe(stock) + " is not shown; left as is");
            return;
        }
        slot.beI(stock);
        log("slot " + when + ": given back to stock editor " + GridProbe.describe(stock) + " (was " + GridProbe.describe(before) + ")");
    }

    private volatile boolean gridGone;

    /** The Grid device was deleted: its document model no longer answers (dev.56 crash: NPE in Tqp.LYs). */
    private boolean gridDeleted() {
        try { grid.LYs(); return false; } catch (RuntimeException failure) { return true; }
    }

    /** The Grid's editor slot, or null (Grid deleted). Never throws: it also runs while Bitwig closes the window. */
    private WjQ slotOrNull() {
        if (gridGone) return null;
        try { return grid.LYs(); } catch (RuntimeException failure) { gridGone = true; return null; }
    }

    /** True when the widget is inside one of this probe's Grid views (view switch, dev.67). */
    boolean contains(dwF widget) {
        for (dwF w = widget; w != null; w = w.oRH()) for (KSR k : views) if (w == k) return true;
        return false;
    }

    /** True when the widget is, or is inside, a probe Grid view. */
    static boolean owns(dwF widget) { return root(widget) != null; }

    /** True when the widget is inside a probe Grid view (shown in #152633). Runs on every paint. */
    static boolean recolored(dwF widget) { return anyOpen && root(widget) != null; }

    private static dwF root(dwF widget) {
        synchronized (VIEWS) { if (VIEWS.isEmpty()) return null; }
        for (dwF current = widget; current != null; current = current.oRH()) // parent (6.1.4 RbC)
            synchronized (VIEWS) { if (VIEWS.containsKey(current)) return current; }
        return null;
    }

    private String slot() {
        WjQ slot = slotOrNull();
        Object editor = slot == null ? null : slot.scr(); // attached editor (6.1.4 UoZ.wGc)
        String who = editor == null ? "empty" : editor == stock ? "stock" : editor instanceof dwF w && owns(w) ? "PROBE" : "other stock";
        return who + " " + GridProbe.describe(editor);
    }

    /**
     * dev.209 (user: after deleting the Attenuate the cable took about 3 s to come back; dev.208 log: 3.5 s from the
     * delete to "a module of SG1 left the Grid"): a delete, Undo or Redo asks every open probe for a tick soon
     * (60 and 250 ms), so members that left or came back and the rows and harnesses that follow them are seen at once.
     */
    static void tickSoon() {
        for (ProbeWindow w : GridProbe.openWindows()) GridCables.stale(w.grid); // dev.217: reads are kept up to 1 s now
        for (ProbeWindow w : GridProbe.openWindows())
            for (long ms : new long[] { 60, 250 })
                FAST.schedule(() -> drf.EO().asyncExec(() -> { if (!w.disposed && w.tickPending.compareAndSet(false, true)) w.tick(); }), ms, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /**
     * dev.211 (user: "the probe should receive a notification every time there is a change in the Grid"; dev.210
     * log: Bitwig's own "Grid changed" list, qoB.beI(NVD), fired 5 times for a port insert and once for a delete):
     * each burst of events gives every probe showing that Grid one tick 30 ms after the first, with the cable read
     * taken afresh, so joining, departures, rows and harnesses follow at once wherever the change was made.
     */
    private static final java.util.Set<qVP> GRID_PENDING = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    static void gridChanged(qVP grid) {
        if (grid == null || !GRID_PENDING.add(grid)) return;
        try {
            FAST.schedule(() -> {
                try { drf.EO().asyncExec(() -> catchUpGrid(grid)); }
                catch (RuntimeException | LinkageError failure) { GRID_PENDING.remove(grid); GridProbe.MOD.log("Grid events: could not queue the catch-up", failure); }
            }, 30, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (RuntimeException failure) { GRID_PENDING.remove(grid); GridProbe.MOD.log("Grid events: could not schedule the catch-up", failure); }
    }

    // dev.213 (audit GVP-043): a window busy with a tick when a Grid change comes ticks once more right after it
    private volatile boolean again;
    private static long catchUps, slowCatchUps; // dev.215

    private static void catchUpGrid(qVP grid) {
        {
            GRID_PENDING.remove(grid);
            try {
                long t0 = System.nanoTime(), r0 = GridCables.reads();
                int windows = 0;
                GridCables.stale(grid);
                for (ProbeWindow w : GridProbe.openWindows()) {
                    if (w.grid != grid || w.disposed) continue;
                    windows++;
                    if (w.tickPending.compareAndSet(false, true)) w.tick(); else w.again = true;
                }
                repaintAll(grid);
                // dev.215 (audit GVP-046): the UI time of each Grid change's catch-up, its cable reads and windows;
                // the first few, then slow ones (over 30 ms) once in 20
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (++catchUps <= 3 || (ms > 30 && slowCatchUps++ % 20 == 0))
                    GridProbe.MOD.log("Grid events: catch-up " + catchUps + " took " + ms + " ms (" + windows + " window(s), "
                            + (GridCables.reads() - r0) + " cable read(s), " + grid.dvk().size() + " modules)");
                // dev.212: rows and blocks rebuilt by the tick (queued for the next UI turn) are drawn too
                FAST.schedule(() -> drf.EO().asyncExec(() -> repaintAll(grid)), 120, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Grid events: the catch-up tick failed", failure); }
        }
    }

    /**
     * dev.212 (user: with dev.211 the cables still took some time to show; log: the row followed 39 ms after the
     * drop and 43 ms after the delete, but nothing asked Bitwig to draw again, so the change showed only with the
     * next mouse move or redraw): every view showing the Grid, its SubGrid blocks and their views are drawn again.
     */
    private static void repaintAll(qVP grid) {
        try {
            for (SubGrids.Group g : SubGrids.groupsOf(grid)) SubGridPins.repaint(g);
            for (ProbeWindow w : GridProbe.openWindows()) if (w.grid == grid && !w.disposed) w.repaintViews();
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Grid events: could not draw the views again", failure); }
    }

    private boolean deviceSelected; // dev.15

    private void tick() {
        try {
            if (disposed) return;
            if (gridGone) return;
            if (!deviceSelected) { // dev.15 (user): the Grid device selected in its track when the probe opens, as a click on it
                deviceSelected = true;
                try { ProbeInspector.selectGridDevice(grid); }
                catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("[probe " + number + "] Inspector: could not select the Grid device", failure); }
            }
            // dev.16: another device selected in Bitwig ends this Grid's block selection, as in the OG Grid; the
            // probe then leaves the Inspector to Bitwig
            ProbeSelection.Sel sel = ProbeSelection.current();
            if (sel != null && sel.grid() == grid && ProbeInspector.otherDeviceSelected(grid)) ProbeSelection.clear(null, "another device selected in Bitwig");
            MOm multi = ProbeSelection.multiEditor();
            if (multi != null && editors.contains(multi) && ProbeSelection.multiActive(multi) && ProbeInspector.otherDeviceSelected(grid)) ProbeSelection.clearMulti("another device selected in Bitwig");
            if (gridDeleted()) {
                gridGone = true;
                log("its Grid was deleted; closing the probe");
                // As the close button does (dpW.sCA -> beI(0) -> iz_), after this tick.
                drf.EO().asyncExec(() -> {
                    try { if (!disposed) sCA(); }
                    catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("[probe " + number + "] could not close; close it by hand", failure); }
                });
                return;
            }
            if (!laidOut && panel.rtK() > 0 && panel.cBV() > 0) { // pixel width/height (6.1.4 Sxo, yiX)
                laidOut = true;
                log("first layout " + panel.rtK() + "x" + panel.cBV() + " px; Grid view " + views.get(0).rtK() + "x" + views.get(0).cBV() + " px");
            }
            String host = docked() ? "docked" : "floating";
            if (!host.equals(lastHost)) { if (!lastHost.isEmpty()) { log("now " + host); laidOut = false; } lastHost = host; }
            if (laidOut) SubGridStore.restore(grid); // once per Grid: SubGrids saved with the project
            if (laidOut) restoreView(); // dev.98: after Back
            if (laidOut) keepHeldView();
            SubGrids.tickJoining(grid);
            if (laidOut) GridEvents.attach(grid); // dev.209 diagnostic: which Grid listener fires for which change
            SubGrids.tickParked(grid); // deleted SubGrids come back with Undo (dev.63)
            if (laidOut && role.contents == null) for (MOm e : editors) { ViewLayout.reconcile(e, grid); SubGridPins.attach(e, grid); SubGridPins.refreshSelection(e); Harnesses.refresh(e, grid); ProbeSelection.tick(e); } // own layout, SubGrid blocks, pins, selection
            if (laidOut && role.contents != null && !contextShown) { // dev.160: the opened view's SubGrid in the Inspector
                contextShown = true;
                if (ProbeSelection.current() == null && !editors.isEmpty())
                    ProbeSelection.selectView(role.contents, editors.get(0), SubGridPins.ancestor(editors.get(0), fha.class), "view opened");
            }
            if (laidOut && role.contents != null) for (MOm e : editors) { ViewLayout.reconcile(e, grid); ViewLayout.diagJoin(e, role.contents); SubGridInterface.tick(e, role.contents); Harnesses.refresh(e, grid); ProbeSelection.tick(e); } // contents: members at their view cells (dev.60); dev.120: its own harness blocks
            // dev.79: centering after the own layout (it centered on the Grid cells, then the members moved)
            // dev.222 (user: something weird while dragging Audio Out; dev.221 log: the drag began 1 s after the view
            // opened, the dev.217 re-check came during it, counted the dragged module in the box and scrolled after it
            // four times): a drag or any mouse gesture ends centring for this view
            if (laidOut && centerTicks < CENTER_TICKS && SubGridPins.mouseGestureActive()) {
                centerTicks = CENTER_TICKS; centerSet = false;
                log("centring stopped: a drag or mouse gesture began; the view stays where the user has it");
            }
            if (laidOut && centerTicks < CENTER_TICKS) centerOnModules();
            if (veiled) settle();
            restoreStockSlot("tick", false);
            String now = slot();
            if (!now.equals(lastSlot)) { log("slot owner: " + now); lastSlot = now; }
            // dev.88 (audit GVP-032): the whole-window diagnostic counts walk every widget; once a second, not every tick
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastCountsAt >= 1000) {
                lastCountsAt = nowMs;
                long probeModules = panel.Bqk(gIF.class).count();
                long mainModules = owner.Bqk(gIF.class).count(); // module widgets in the main window, docked probes included
                String counts = "module widgets: probe=" + probeModules + ", main window=" + mainModules + "; " + GridProbe.viewState(views);
                if (!counts.equals(lastCounts)) { log(counts); lastCounts = counts; }
            }
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("probe diagnostics failed", failure);
        } finally {
            tickPending.set(false);
            if (again && !disposed) { // dev.213 (audit GVP-043): a Grid change came during this tick
                again = false;
                drf.EO().asyncExec(() -> { if (!disposed && tickPending.compareAndSet(false, true)) { tick(); repaintViews(); } });
            }
            if (veiled && !disposed) FAST.schedule(() -> drf.EO().asyncExec(() -> { if (tickPending.compareAndSet(false, true)) tick(); }), FAST_TICK_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    // ---- dev.79: open without jumps --------------------------------------------------------------
    // Opening showed the modules at their Grid cells at the stock view's scroll, then centred, then moved
    // to their view cells, then centred again (several jumps over ~1.5 s). Now the editor's widgets and
    // cables are not painted until the view has settled; meanwhile the window ticks every FAST_TICK_MS,
    // so it shows once, in place, within a few frames (at most VEIL_MAX_MS).
    private static final long FAST_TICK_MS = 40, VEIL_MAX_MS = 1500;
    private static final java.util.concurrent.ScheduledExecutorService FAST = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "grid-view-probe open"); t.setDaemon(true); return t;
    });
    private static volatile java.util.Set<Object> VEILED = java.util.Set.of();
    private volatile boolean veiled;
    private long veiledAt;
    private int settledTicksAfterLayout;

    /** True while the window holding this editor (or cable canvas) is still settling: paint nothing yet. */
    static boolean veiled(Object editorOrCanvas) {
        java.util.Set<Object> v = VEILED;
        return !v.isEmpty() && editorOrCanvas != null && v.contains(editorOrCanvas);
    }

    private void veil(boolean on) {
        if (on && !veiled) veiledAt = System.currentTimeMillis();
        if (!on && !veiled) return;
        veiled = on;
        synchronized (FAST) {
            java.util.Set<Object> next = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            next.addAll(VEILED);
            for (MOm e : editors) {
                fha canvas = SubGridPins.ancestor(e, fha.class);
                if (on) { next.add(e); if (canvas != null) next.add(canvas); }
                else { next.remove(e); if (canvas != null) next.remove(canvas); }
            }
            VEILED = next.isEmpty() ? java.util.Set.of() : java.util.Collections.unmodifiableSet(next);
        }
        if (!on) for (MOm e : editors) {
            try { e.OCx(); fha canvas = SubGridPins.ancestor(e, fha.class); if (canvas != null) canvas.OCx(); }
            catch (RuntimeException | LinkageError ignored) { }
        }
    }

    /** Shows the view once it is laid out, centred (or held) and has had its own layout for two ticks. */
    private void settle() {
        long age = System.currentTimeMillis() - veiledAt;
        if (laidOut && centerTicks >= CENTER_TICKS) settledTicksAfterLayout++;
        // the canvas may only be found once the editor is in the window: veil it too
        if (age < VEIL_MAX_MS && editors.stream().anyMatch(e -> { fha c = SubGridPins.ancestor(e, fha.class); return c != null && !VEILED.contains(c); })) veil(true); // adds the canvas, keeps the start time
        if (settledTicksAfterLayout >= 2 || age >= VEIL_MAX_MS) {
            veil(false);
            log(String.format("shown after %d ms%s; %s", age, age >= VEIL_MAX_MS ? " (time limit)" : "", GridProbe.viewState(views)));
        }
    }

    // ---- open on the modules ------------------------------------------------------------------
    // Each Grid view has its own canvas origin, so the stock view's scroll value shows a different area
    // in the probe (dev.10 log: modules at editor x~99857 while the probe showed x 109..1414; a module
    // added there landed at x=569, where the user clicked). Bitwig's scroll-into-view (dwF.beI(x,y,w,h,...))
    // did not move it. In the probe the scroll value is the editor's pixel offset at the view's left/top
    // edge, so the probe sets it directly: median module center minus half the viewport. The median
    // ignores a stray module far from the rest. It checks again on the next ticks in case Bitwig re-bases.

    private static final int CENTER_TICKS = 6;
    private int centerTicks, settledTicks;
    private boolean centerSet; private long centerSetX, centerSetY; private double centerSetZoom; // fix: what centering last set
    private volatile java.util.Set<Object> focus; // modules to center on (a new SubGrid's); null: all
    private boolean fitDone; // dev.98: a contents view zooms to fit once, when it opens (dev.220: the probe view too)

    /** dev.73: scrolls a probe view so this module is on screen (when it is not); the module never moves. */
    static void reveal(MOm editor, dwF module) { // a module or a probe block
        dwF view = root(editor);
        if (!(view instanceof KSR k)) return;
        uWn own = GridProbe.own(k);
        if (own == null) return;
        eKb origin = editor.kKc(), at = module.kKc();
        long cx = at.MgQ() - origin.MgQ() + module.rtK() / 2, cy = at.Anf() - origin.Anf() + module.cBV() / 2;
        dwF port = editor.byf(dVg.class) instanceof dVg scroll && scroll.rtK() > 0 && scroll.rtK() < 20000 ? scroll : view;
        double zoom = own.ymo().getDoubleValue();
        if (!(zoom > 0)) zoom = 1;
        double vw = port.rtK(), vh = port.cBV(); // dev.219: scroll and editor positions are zoomed pixels, as the viewport
        long sx = own.byf().getLongValue(), sy = own.Bqk().getLongValue();
        if (cx >= sx && cx <= sx + vw && cy >= sy && cy <= sy + vh) return; // on screen already
        own.byf().setLongValue(Math.round(cx - vw / 2)); own.Bqk().setLongValue(Math.round(cy - vh / 2));
        GridProbe.MOD.log(String.format("reveal: scrolled %d,%d -> %d,%d to show a block at editor %d,%d", sx, sy, Math.round(cx - vw / 2), Math.round(cy - vh / 2), cx, cy)); // dev.221
    }

    /** dev.75 (view switch): opens exactly where the stock view was: no centering, and the view is held. */
    void keepAsOpened() {
        // dev.163 (user: centre on every view change): the stock view's zoom, centred on the modules
        log("opened at the stock view's zoom; centring on the modules; " + GridProbe.viewState(views));
    }

    /** dev.75 (view switch back): the stock view takes this probe's scroll and zoom (the Grid's shared view state). */
    void shareView() {
        try {
            if (views.isEmpty()) return;
            uWn own = GridProbe.own(views.get(0));
            WjQ shared = grid.LYs();
            if (own == null || shared == null) return;
            shared.ymo().setDoubleValue(own.ymo().getDoubleValue());
            shared.byf().setLongValue(own.byf().getLongValue());
            shared.Bqk().setLongValue(own.Bqk().getLongValue());
            log(String.format("stock view takes the probe's view: x=%d y=%d zoom=%.2f", own.byf().getLongValue(), own.Bqk().getLongValue(), own.ymo().getDoubleValue()));
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("could not pass the probe's view to the stock view", failure); }
    }

    /** Opens on these modules (where the user was working) instead of the middle of the whole Grid. */
    void focusOn(java.util.Collection<Object> modules) {
        java.util.Set<Object> set = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        set.addAll(modules);
        focus = set;
        // dev.35: opened by Create SubGrid, the probe starts where the stock view was (its scroll and zoom);
        // centering on top of that was the small jump the user saw, so it is skipped
        centerTicks = CENTER_TICKS;
    }

    // ---- hold the view (create / explode: Bitwig scrolls to a new selection) -------------------
    private static final int HOLD_TICKS = 4; // ~2 s of ticks
    private long holdX, holdY;
    private double holdZoom;
    private int holdTicks;

    /** Keeps this probe's scroll where it is now for the next ticks; a change Bitwig makes is put back. */
    void holdView() {
        if (views.isEmpty()) return;
        uWn own = GridProbe.own(views.get(0));
        if (own == null) return;
        holdX = own.byf().getLongValue(); holdY = own.Bqk().getLongValue(); holdZoom = own.ymo().getDoubleValue();
        holdTicks = HOLD_TICKS;
    }

    private void keepHeldView() {
        if (holdTicks <= 0 || views.isEmpty()) return;
        holdTicks--;
        uWn own = GridProbe.own(views.get(0));
        if (own == null || own.ymo().getDoubleValue() != holdZoom) { holdTicks = 0; return; } // the user zoomed: let go
        if (SubGridPins.mouseGestureActive()) { holdTicks = 0; return; } // fix: the user is dragging or scrolling: let go
        long x = own.byf().getLongValue(), y = own.Bqk().getLongValue();
        if (x != holdX || y != holdY) {
            own.byf().setLongValue(holdX); own.Bqk().setLongValue(holdY);
            log(String.format("view held: scroll %d,%d put back to %d,%d", x, y, holdX, holdY));
        }
    }

    private boolean cellBoxLogged; // dev.218
    private void centerOnModules() {
        KSR view = views.get(0);
        uWn own = GridProbe.own(view);
        MOm editor = null;
        for (Object candidate : view.Bqk(MOm.class).toList())
            if (candidate instanceof MOm m && m.QDQ() == grid) { editor = m; break; }
        if (own == null || editor == null || !editor.TUb()) return; // wait until the probe's editor is shown
        centerTicks++;
        eKb origin = editor.kKc(); // absolute positions; subtracting gives editor coordinates
        List<Long> xs = new ArrayList<>(), ys = new ArrayList<>();
        long minX = Long.MAX_VALUE, minY = Long.MAX_VALUE, maxX = Long.MIN_VALUE, maxY = Long.MIN_VALUE; // dev.98: the modules' box
        // dev.163: in the projected view a SubGrid's members are hidden; its block stands for them
        java.util.Set<Object> grouped = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        if (role.contents == null && focus == null) for (SubGrids.Group g : SubGrids.groupsOf(grid)) grouped.addAll(g.members);
        List<dwF> placed = new ArrayList<>();
        for (Object candidate : editor.Bqk(gIF.class).toList()) if (candidate instanceof gIF module && !grouped.contains(module.Fhl())) placed.add(module);
        if (role.contents == null && focus == null) for (Object candidate : editor.Bqk(SubGridPins.Block.class).toList()) if (candidate instanceof dwF block) placed.add(block);
        for (dwF module : placed) {
            java.util.Set<Object> only = focus;
            if (only != null && !(module instanceof gIF tile && only.contains(tile.MgQ()))) continue;
            eKb at = module.kKc(); // (x = MgQ, y = Anf)
            xs.add(at.MgQ() - origin.MgQ() + module.rtK() / 2);
            ys.add(at.Anf() - origin.Anf() + module.cBV() / 2);
            minX = Math.min(minX, at.MgQ() - origin.MgQ()); maxX = Math.max(maxX, at.MgQ() - origin.MgQ() + module.rtK());
            minY = Math.min(minY, at.Anf() - origin.Anf()); maxY = Math.max(maxY, at.Anf() - origin.Anf() + module.cBV());
        }
        if (xs.isEmpty() && focus != null) { log("focus modules not shown yet; centering on all"); focus = null; return; }
        if (xs.isEmpty()) { log("no modules to center on; " + GridProbe.viewState(views)); centerTicks = CENTER_TICKS; return; }
        Collections.sort(xs); Collections.sort(ys);
        long cx = xs.get(xs.size() / 2), cy = ys.get(ys.size() / 2);
        // the visible area: the scroll view holding the editor, unless it reports a content-sized box
        dwF port = editor.byf(dVg.class) instanceof dVg scroll && scroll.rtK() > 0 && scroll.rtK() < 20000 ? scroll : view;
        double zoom = own.ymo().getDoubleValue();
        if (!(zoom > 0)) zoom = 1;
        // dev.98: a SubGrid's contents view fits all its members inside the scope frame, clear of the Inputs and
        // Outputs panels: zoomed out when they do not fit at the current zoom (never zoomed in past 100 %), and
        // centred on the box of the members (not the median) in the frame's middle
        double frameDy = 0;
        if (role.contents != null) {
            frameDy = (ProbeStyle.INSET_TOP - ProbeStyle.INSET_BOTTOM) / 2.0;
            // dev.218 (user: SubGrid 2's view still not centred, its modules at the bottom right; dev.217 log: centred on
            // 31 module widgets, though it has 38 members, and the check 1 s later found the same box): the box is now
            // the members' cells in this view (where the probe puts them), turned into editor units as the probe's own
            // blocks are placed, not the widgets' positions (some not laid out, or not yet moved to their view cells)
            long bx0 = Long.MAX_VALUE, by0 = Long.MAX_VALUE, bx1 = Long.MIN_VALUE, by1 = Long.MIN_VALUE; int counted = 0;
            for (Object m : role.contents.members) {
                if (!(m instanceof com.bitwig.flt.document.core.master.device.ZFS z)) continue;
                int[] c = ViewLayout.cell(grid, z);
                int w = Math.max(1, z.IvP()), h = Math.max(1, z.CtA());
                bx0 = Math.min(bx0, editor.beI((long) c[0], com.bitwig.base.geom.Dr3.beI)); bx1 = Math.max(bx1, editor.beI((long) (c[0] + w), com.bitwig.base.geom.Dr3.beI));
                by0 = Math.min(by0, editor.beI((long) c[1], com.bitwig.base.geom.Dr3.Gef)); by1 = Math.max(by1, editor.beI((long) (c[1] + h), com.bitwig.base.geom.Dr3.Gef));
                counted++;
            }
            if (counted > 0) {
                if (!cellBoxLogged) {
                    cellBoxLogged = true;
                    log(String.format("contents: members' box from their view cells x %d..%d, y %d..%d (%d members); from widgets x %d..%d, y %d..%d (%d widgets)",
                            bx0, bx1, by0, by1, counted, minX, maxX, minY, maxY, xs.size()));
                }
                minX = bx0; maxX = bx1; minY = by0; maxY = by1;
            }
            cx = (minX + maxX) / 2; cy = (minY + maxY) / 2;
            if (!fitDone) {
                fitDone = true;
                double side = ProbeStyle.INSET_X + SubGridInterface.MARGIN + SubGridInterface.W + 16;
                double availW = port.rtK() - 2 * side, availH = port.cBV() - ProbeStyle.INSET_TOP - ProbeStyle.INSET_BOTTOM - 24;
                // dev.219: editor units are zoomed pixels (the box shrinks with the zoom), so the box at 100 % is box / zoom
                double boxW = Math.max(1, maxX - minX) / zoom, boxH = Math.max(1, maxY - minY) / zoom;
                double fit = Math.min(Math.min(availW / boxW, availH / boxH), Math.max(zoom, 1));
                if (availW > 40 && availH > 40 && fit < zoom) {
                    fit = Math.max(fit, .25);
                    own.ymo().setDoubleValue(fit);
                    log(String.format("contents: zoom %.2f -> %.2f so the %dx%d box of %d members fits the frame (%.0fx%.0f)", zoom, fit, maxX - minX, maxY - minY, xs.size(), availW, availH));
                    settledTicks = 0; centerSet = false;
                    return; // dev.219: the modules move with the new zoom; measured again on the next tick
                }
            }
        } else {
            // dev.220 (user: the dev.217-219 centring works great for SubGrid views; do it for the probe view too; dev.219
            // log: the probe view centred on the median of 4 blocks, 101115, while their box is 100575..101223, so
            // it sat off to one side): centred on the box of its modules and blocks, and zoomed out once, when it
            // opens, if they do not fit (never zoomed in; Back keeps the zoom the user had)
            cx = (minX + maxX) / 2; cy = (minY + maxY) / 2;
            if (!fitDone && focus == null) {
                fitDone = true;
                double availW = port.rtK() - 48, availH = port.cBV() - 48;
                double boxW = Math.max(1, maxX - minX) / zoom, boxH = Math.max(1, maxY - minY) / zoom;
                double fit = Math.min(availW / boxW, availH / boxH);
                if (availW > 40 && availH > 40 && fit < zoom) {
                    fit = Math.max(fit, .25);
                    own.ymo().setDoubleValue(fit);
                    log(String.format("probe view: zoom %.2f -> %.2f so the %dx%d box of %d modules and blocks fits (%.0fx%.0f)", zoom, fit, maxX - minX, maxY - minY, xs.size(), availW, availH));
                    settledTicks = 0; centerSet = false;
                    return; // measured again at the new zoom on the next tick
                }
            }
        }
        // dev.219 (user screenshot: SubGrid 1 at 50 %, its modules at the bottom right; dev.218 log: box x 99496..100144
        // for 18 cells = 36 units a cell, so editor units are zoomed pixels; the modules' left edge was on screen at
        // box left - scroll = 965 px): the scroll and the editor's positions are in the same zoomed pixels, so half the
        // viewport is subtracted as it is (dividing it by the zoom scrolled twice too far at 50 %; the same at 100 %)
        long targetX = Math.round(cx - port.rtK() / 2.0), targetY = Math.round(cy - (port.cBV() / 2.0 + frameDy));
        long x = own.byf().getLongValue(), y = own.Bqk().getLongValue();
        // fix: the user scrolled or zoomed since the last centering step: they have the view, centering stops
        // (it pulled the view back for up to 3 s after a window opened)
        if (centerSet && (own.ymo().getDoubleValue() != centerSetZoom || Math.abs(x - centerSetX) > 4 || Math.abs(y - centerSetY) > 4)) {
            centerTicks = CENTER_TICKS; centerSet = false;
            log("stopped centering: the view was scrolled or zoomed; " + GridProbe.viewState(views));
            return;
        }
        boolean done;
        if (Math.abs(x - targetX) <= 4 && Math.abs(y - targetY) <= 4) {
            done = ++settledTicks >= 2;
            if (done) log(String.format("centered on %d modules at editor %d,%d; viewport %dx%d (%s); %s",
                    xs.size(), cx, cy, port.rtK(), port.cBV(), GridProbe.describe(port), GridProbe.viewState(views)));
            // dev.222 (user: centring should happen only once after changing views): no later re-check (dev.217); since
            // dev.218 the box comes from the members' view cells, so a view is centred right the first time
        } else {
            settledTicks = 0;
            own.byf().setLongValue(targetX); // scroll x (WjQ.byf)
            own.Bqk().setLongValue(targetY); // scroll y (WjQ.Bqk)
            centerSet = true; centerSetX = targetX; centerSetY = targetY; centerSetZoom = own.ymo().getDoubleValue();
            log(String.format("centering on %d modules: median center %d,%d (x %d..%d, y %d..%d); viewport %dx%d (%s); scroll %d,%d -> %d,%d",
                    xs.size(), cx, cy, xs.get(0), xs.get(xs.size() - 1), ys.get(0), ys.get(ys.size() - 1),
                    port.rtK(), port.cBV(), GridProbe.describe(port), x, y, targetX, targetY));
            done = false;
        }
        if (done || centerTicks >= CENTER_TICKS) { centerTicks = CENTER_TICKS; if (!done) log("stopped centering; " + GridProbe.viewState(views)); }
    }


    /** True while the probe sits in the main window rather than its own window. */
    private boolean docked() { return byf(aCZ.class) == owner; } // ancestor (6.1.4 TMF)
    boolean isDocked() { return docked() || "docked".equals(lastHost); }

    /** dev.98: this view and its scroll and zoom, for Back. */
    Return here() {
        uWn own = views.isEmpty() ? null : GridProbe.own(views.get(0));
        if (own == null) return new Return(role, 0, 0, 0);
        return new Return(role, own.byf().getLongValue(), own.Bqk().getLongValue(), own.ymo().getDoubleValue());
    }

    /** dev.98: Back (title bar): the view this SubGrid view was opened from, in the same place. */
    void goBack() {
        if (back == null || disposed) return;
        GridProbe.switchView(this, back.role(), back);
    }
    boolean hasBack() { return back != null; }

    /** dev.100: set when this window closes to switch views (Back, or a SubGrid opened in place). */
    volatile boolean switching;

    /** dev.98: after Back, the probe opens at the scroll and zoom it had when the SubGrid was opened. */
    private void restoreView() {
        Return r = restore;
        if (r == null || views.isEmpty()) return;
        uWn own = GridProbe.own(views.get(0));
        if (own == null) return;
        restore = null;
        if (r.zoom() > 0) own.ymo().setDoubleValue(r.zoom());
        // dev.163 (user): no scroll restore; the view centres on its modules (centerOnModules, next ticks)
        fitDone = true; // dev.220: Back keeps the zoom the user had; only the centring is redone
        log(String.format("back: zoom %.2f kept; centring on the modules", r.zoom()));
    }

    private void log(String message) { GridProbe.MOD.log("[probe " + number + "] " + message); }

    // ---- title bar controls ------------------------------------------------------------------
    // Bitwig's Grid window (aRg) asks its content's header contributor (aCt; the Grid view YEs is one) to
    // fill the title bar: aCt.beI on the left part (layer lock, drum pads, module search), aCt.Gef on the
    // right part (zoom out / in). The window frame calls these when it builds the title bar, docked
    // (baa) or floating (aEq). The probe asks its own Grid view, so the controls act on the probe.

    @Override public void a_(dXL left) { // title bar, left part (dpW.a_)
        super.a_(left);
        header(left, true);
    }

    @Override public void Gef(dXL right) { // title bar, right part (dpW.Gef)
        super.Gef(right);
        header(right, false);
    }

    /** dev.97: the breadcrumb's parent: the title of the window that shows the stock Grid, else "Grid". */
    private static String parentName(MOm stock) {
        try {
            for (dwF w = stock; w != null; w = w.oRH())
                if (w instanceof bitwig.obf.dpW window && !(w instanceof ProbeWindow)) {
                    String t = ((com.bitwig.ramona.core.EO) window.eLj()).ymo();
                    if (t != null && !t.isBlank()) return t;
                }
        } catch (RuntimeException | LinkageError ignored) { }
        return "Grid";
    }

    private void header(dXL part, boolean left) {
        try {
            if (left && projected()) part.IvP(new ProbeStyle.Tag()); // dev.97: the PROBE tag, left of the controls
            if (left && back != null) part.IvP(new ProbeStyle.Back(this)); // dev.98: back to the view it came from
            if (views.isEmpty()) return;
            aCt controls = views.get(0);
            if (left) controls.beI(part); else controls.Gef(part);
            log("title bar " + (left ? "left (lock, drum pads, search)" : "right (zoom)") + " added from the probe's Grid view");
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("could not add the Grid view's title bar controls", failure);
        }
    }

    @Override public bMt Anf() { return owner.cdX(); } // project document (6.1.4 aDn.hUR / aBW.mtS)
    qVP grid() { return grid; }
    aCZ owner() { return owner; }
    MOm stock() { return stock; }
    boolean shows(MOm editor) { return editors.contains(editor); }

    /** dev.161: repaints this window's Grid editors and their cable canvases. */
    void repaintViews() {
        for (MOm e : editors) {
            try { e.OCx(); fha c = SubGridPins.ancestor(e, fha.class); if (c != null) c.OCx(); }
            catch (RuntimeException | LinkageError ignored) { }
        }
    }
    int number() { return number; }
    boolean projected() { return role.contents == null; }

    /** Floating size: the stock Grid device panel's size, so the probe matches what it mirrors. */
    @Override public dxF lz_() { // (6.1.4 ly_)
        long w = 1100, h = 700;
        try {
            if (stock.byf(aRC.class) instanceof aRC stockPanel && stockPanel.rtK() > 0 && stockPanel.cBV() > 0) { w = stockPanel.rtK(); h = stockPanel.cBV() + 40; }
        } catch (RuntimeException | LinkageError ignored) { }
        return new dqN(Math.max(600, w), Math.max(400, h));
    }

    private void forgetViews() {
        synchronized (VIEWS) { for (KSR k : views) VIEWS.remove(k); anyOpen = !VIEWS.isEmpty(); }
        GridProbe.forget(views);
        SubGrids.forget(editors);
        SubGridPins.forget(editors);
        Harnesses.forget(editors);
        ProbeSelection.forgetEditors(editors);
        SubGridInterface.forget(editors); // dev.88 (audit GVP-023): this window's port widgets
    }

    private long lastCountsAt;

    /**
     * dev.91 (deferred item 2, the thick grey frame): a dialog takes its style from {@code Xit()}, and the style
     * sets the content box's padding and the title bar's. The dev.90 log: the probe's panel sat 15 px inside its
     * content box on every side, the title bar was 39 px; Bitwig's device window (aRg): 0 px and 32 px. aRg asks
     * its device panel for the window style (aCt.sCA(), found from the panel), else the theme's (np2().Ml2().BCC());
     * the probe answered with the plain dialog style. It now asks as aRg does.
     */
    @Override public bitwig.obf.egP Xit() {
        bitwig.obf.egP style = null;
        try {
            if (panel != null && bitwig.obf.epr.beI(panel, bitwig.obf.aCt.class) instanceof bitwig.obf.aCt host) style = host.sCA();
            if (style == null && jm_() instanceof com.bitwig.flt.widget.theme.ClS theme) style = theme.Ml2().BCC(); // aRg.np2(): the theme
        } catch (RuntimeException | LinkageError e) {
            if (!styleFailed) { styleFailed = true; GridProbe.MOD.log("probe: device window style not found; the dialog style is used", e); }
        }
        if (style != null && !styleLogged) { styleLogged = true; GridProbe.MOD.log("probe: window style " + style + " (as Bitwig's device window)"); }
        return style != null ? style : super.Xit();
    }
    private boolean styleFailed, styleLogged;

    SubGrids.Group contents() { return role.contents; }

    @Override public void iz_() { // dispose (6.1.4 iy_)
        boolean first = !disposed;
        if (first) bitwig.obf.drf.EO().asyncExec(() -> { // dev.209: stop listening to Grids no probe shows any more
            java.util.Set<qVP> shown = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            try {
                for (ProbeWindow w : GridProbe.openWindows()) if (w != this && !w.disposed) shown.add(w.grid);
                GridEvents.detachExcept(shown);
            } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Grid events: could not stop listening", failure); }
        });
        if (first && role.contents != null && role.contents.preview) { // dev.73: closing an import preview cancels it
            SubGrids.Group g = role.contents;
            bitwig.obf.drf.EO().asyncExec(() -> SubGridImport.cancel(g, "its window was closed"));
        }
        if (first && back != null && !switching) { // dev.100: closing a SubGrid view opened in place returns to the probe
            try {
                // dev.101: as the window last was; while closing, it has already left the dock (dev.100 log: docked,
                // then "back to projected (FLOATING)")
                Placement placement = "docked".equals(lastHost) ? Placement.DOCKED : "floating".equals(lastHost) ? Placement.FLOATING : opened;
                Return to = back;
                log("closed by the user: back to " + to.role() + " (" + placement + ")");
                bitwig.obf.drf.EO().asyncExec(() -> GridProbe.reopen(owner, stock, to, placement));
            } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("closing: could not return to the probe", failure); }
        }
        if (first) {
            disposed = true;
            if (timer != null) timer.cancel();
            try { veil(false); } catch (RuntimeException | LinkageError ignored) { }
            log("closing; slot: " + slot());
            // dev.185: the blocks' hosted input knobs, before the window goes (as the SubGrid UI's panels, dev.172)
            try { SubGridPins.disposeKnobs(editors); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("closing: input knobs not disposed", failure); }
        }
        super.iz_();
        if (first) {
            // Never throw here: Bitwig runs this while closing the window, where an exception is fatal.
            try { forgetViews(); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("closing: forget views failed", failure); }
            GridProbe.closed(this);
            try { restoreStockSlot("after close", true); log("closed; slot: " + slot()); }
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("closing: slot restore failed", failure); }
        }
    }

    /** Let the content fill the window (Multi Bus EQ's GraphSize). */
    private static final class Fill implements HLP {
        static final Fill FILL = new Fill();
        @Override public long beI(wQ1 sizes) { return 0; }                // minimum
        // natural, capped: the Grid canvas is 200000 px; asking for it laid the whole view out at that
        // size, so nothing scrolled and the window showed the canvas corner (dev.11 log)
        @Override public long Gef(wQ1 sizes) { return Math.min(sizes.Gef(), NATURAL_CAP); }
        static final long NATURAL_CAP = 400;
        @Override public long sCA(wQ1 sizes) { return Long.MAX_VALUE; }   // maximum
    }
}
