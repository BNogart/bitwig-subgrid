package bnogart.gridprobe;

import bitwig.obf.SZB; // native color (6.1.4 iok)
import bitwig.obf.dwF; // native widget (6.1.4 dve)
import bitwig.obf.dLg; // mouse release
import bitwig.obf.dLf; // mouse press
import bitwig.obf.dLk; // mouse drag
import bitwig.obf.dMt; // context menu builder
import bitwig.obf.dMX; // inline text edit request (duF renames through it)
import bitwig.obf.dMz; // inline text edit overlay
import bitwig.obf.dtt; // mouse gesture
import bitwig.obf.epr; // widget geometry helpers: coordinate mapping, picking
import bitwig.obf.eqv; // modifiers
import bitwig.obf.eqw; // mouse button
import bitwig.obf.lIl; // Grid item model (dy3 extends it)
import com.bitwig.ramona.core.IqI; // selectable document object
import bitwig.obf.qVP; // Grid editor model (6.1.4 TIq)
import bitwig.obf.tRH; // native output endpoint
import bitwig.obf.zjl; // native input endpoint; byf() is its connected output
import com.bitwig.base.geom.DoublePoint;
import com.bitwig.base.geom.Dr3;
import com.bitwig.base.geom.Yk;
import com.bitwig.base.geom.eKb;
import com.bitwig.base.geom.uXa;
import com.bitwig.flt.widget.core.device.B3U; // Grid child placed by cell (module widgets implement it)
import com.bitwig.flt.widget.core.device.MOm; // native Grid module editor
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas: port registry, cable paint, cable gestures
import com.bitwig.flt.widget.core.device.fzc; // native Grid port widget
import com.bitwig.flt.widget.core.device.gIF; // native Grid module widget
import com.bitwig.graphics.ijY;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * SubGrid stage S2: in a projected probe editor, each SubGrid's members stay in the editor but are
 * hidden, and one SubGrid block with boundary pins stands in for them. Adapted from the Virtual
 * SubGrid experiment (sg-ui-001 dev.9), whose pin/cable path passed runtime connect and Undo checks:
 * - each pin is one native endpoint of a member that crosses the group boundary, or is free;
 * - the member's original port widget (fzc) stays registered with the cable canvas; cable paint,
 *   drag start anchors and drop picking are redirected to the pin, so Bitwig itself validates and
 *   commits every connection and records it in Undo;
 * - cables between two members are not painted.
 * Unlike the experiment, nothing is moved in the Grid document: the members are hidden in this view only.
 */
final class SubGridPins {
    static final int CELL = 72;              // Grid cell pitch (Lpf: 72 px per cell)
    static final int WIDTH = 2 * CELL - 3;   // two cells wide, like a native module (3 px gutter)
    static final int PIN_TOP = 35, PIN_ROW = 36, PIN_INSET = 10; // native port rows and inset
    static final int PIN_GAP = 12;
    static final int TITLE_HEIGHT = 22;     // title strip: a double-click there renames
    static final double PIN_RADIUS = 3.5;   // native port ring: fzc paints wGt(7) * 0.5

    record Pin(fzc port, Object endpoint, gIF owner, boolean output, double x, double y, SZB color, boolean wired) { // dev.73: wired = crosses the boundary
        boolean hit(double px, double py) { return Math.hypot(px - x, py - y) <= 7.5; } // easy to hit, as before
    }

    static final class Projection {
        final MOm editor;
        final fha canvas;
        final SubGrids.Group group;
        final Set<gIF> members;
        final List<Pin> pins;
        final Map<fzc, Pin> byPort; // every member port widget of an exposed endpoint -> its pin
        final Block view;
        private boolean broken;

        Projection(MOm editor, fha canvas, SubGrids.Group group, Set<gIF> members, List<Pin> pins, Map<fzc, Pin> byPort) {
            this.editor = editor; this.canvas = canvas; this.group = group;
            this.members = members; this.pins = List.copyOf(pins); this.byPort = byPort;
            for (Pin pin : this.pins) byEndpoint.put(pin.endpoint, pin);
            this.view = new Block(this);
        }

        // dev.78: Bitwig rebuilds module and port widgets (a module added, e.g. a port tag); until the block is
        // rebuilt, the new widgets of members are found by their Grid items, so they stay hidden, their inner
        // cables too, and cables from outside still end at the pins (they showed for a moment)
        private final Map<Object, Pin> byEndpoint = new IdentityHashMap<>();
        Pin pin(fzc port) {
            Pin pin = byPort.get(port);
            if (pin != null || port == null) return pin;
            pin = byEndpoint.get(port.frp());
            return pin != null && member(ancestor(port, gIF.class)) ? pin : null;
        }
        boolean member(dwF widget) { return widget instanceof gIF g && (members.contains(g) || group.members.contains(g.Fhl())); }
        /** dev.78: replaced by a rebuild that is not ready yet: stays shown (block, hidden members) until it is. */
        volatile boolean retiring;
        private volatile boolean detachedSeen;
        volatile long retiringSince;
        boolean contains(fzc port) { return member(ancestor(port, gIF.class)); }

        /** Cheap check on the paint path: attached, and every pin still has its native endpoint. */
        boolean valid() {
            if (broken) return false;
            if (retiring) return true; // its replacement is being built: members stay hidden meanwhile
            if (view.oRH() != editor) {
                // dev.78: Bitwig dropped the block widget (it rebuilds the editor's children, e.g. a module added):
                // the members stay hidden, and the block is rebuilt (or put back) on the next UI step
                if (!detachedSeen) { detachedSeen = true; stale = true; GridProbe.MOD.log("SubGrid: " + group.name() + ": SubGrid block detached; rebuilding it"); queueRebuild(group, 0); }
                return true;
            }
            if (stale) return true; // rebuild queued: block and hidden members stay meanwhile
            if (exposureVersion != SubGrids.exposureVersion) { stale = true; queueRebuild(group, 0); return true; } // dev.73: exposed or unexposed
            if (harnessVersion != Harnesses.version) { // a harness channel may now cross the boundary
                stale = true;
                queueRebuild(group, 400);
                return true;
            }
            for (Pin pin : pins)
                if (pin.port.frp() != pin.endpoint || ancestor(pin.port, gIF.class) != pin.owner) {
                    // Bitwig rebuilt a member's port widgets (a module moved in the contents window).
                    // Rebuilding the block on every such change made those drags choppy (dev.56): the
                    // block stays and is rebuilt once the changes pause (or every 400 ms at most).
                    stale = true;
                    queueRebuild(group, 400);
                    return true;
                }
            return true;
        }
        private volatile boolean stale;
        /** dev.88: attached, current and not being replaced: its pins may start or end a cable. */
        boolean interactive() { return !broken && !retiring && !stale && view.oRH() == editor; }
        final int harnessVersion = Harnesses.version; // at build: harness channels counted as boundary crossings
        final int exposureVersion = SubGrids.exposureVersion; // dev.73
        volatile Set<Object> crossing = Set.of();            // dev.73: endpoints crossing the boundary at build

        DoublePoint inCanvas(Pin pin) { double s = view.z(); return epr.beI(view, pin.x * s, pin.y * s, canvas); }
    }

    private static final Map<MOm, List<Projection>> BY_EDITOR = new WeakHashMap<>();
    private static final Map<fha, List<Projection>> BY_CANVAS = new WeakHashMap<>();
    private static volatile boolean any;
    private static final AtomicBoolean HOOK_FAILED = new AtomicBoolean();

    private SubGridPins() { }

    // ---- attach (UI thread, from the probe window's timer) ----------------------------------------

    /** Attaches a block for each of the Grid's SubGrids not yet shown in this projected editor. */
    static void attach(MOm editor, qVP grid) {
        synchronized (BY_EDITOR) { PROJECTED.put(editor, Boolean.TRUE); }
        for (SubGrids.Group group : SubGrids.groupsOf(grid)) {
            if (prune(group)) continue;
            if (group.preview) continue; // dev.73: an import being previewed gets its block on Insert
            if (attached(editor, group)) {
                synchronized (BY_EDITOR) { Map<SubGrids.Group, Long> w = WAITING.get(editor); if (w != null) w.remove(group); }
                checkWiring(editor, group);
                continue;
            }
            try {
                String waiting = attach(editor, group);
                if (waiting != null) GridProbe.MOD.log("SubGrid: " + group.name() + " not attached yet: " + waiting);
            } catch (RuntimeException | LinkageError failure) {
                GridProbe.MOD.log("SubGrid: could not attach " + group.name() + "; its modules stay visible", failure);
                markFailed(editor, group);
            }
        }
    }


    /**
     * dev.73 (audit GVP-007): the block's pins follow the real wiring. Each tick, the endpoints crossing the
     * boundary are worked out again from Bitwig's own connections (zjl.byf); when they differ from the
     * block's, it is rebuilt (a cable made or removed in the stock view, Undo, a harness channel).
     */
    private static void checkWiring(MOm editor, SubGrids.Group group) {
        Projection p = null;
        synchronized (BY_EDITOR) { for (Projection q : BY_EDITOR.getOrDefault(editor, List.of())) if (q.group == group) p = q; }
        if (p == null || p.stale || p.broken || p.retiring) return;
        try {
            Set<Object> now = crossings(p);
            if (now == null || now.equals(p.crossing)) return;
            // fix (dev.73): when every crossing already has a pin and every pin is still crossing or
            // exposed, only the pins' wired look changes: no rebuild (it showed the modules for a moment)
            Set<Object> pinned = identitySet();
            for (Pin pin : p.pins) pinned.add(pin.endpoint);
            Set<Object> exposedNow = identitySet();
            for (SubGrids.Exposure e : group.exposures()) if (e.resolved()) exposedNow.add(e.endpoint);
            boolean same = pinned.containsAll(now);
            for (Object ep : pinned) same &= now.contains(ep) || exposedNow.contains(ep);
            if (same) {
                p.crossing = now;
                group.crossing = now;
                p.canvas.OCx(); p.view.OCx();
                return;
            }
            p.stale = true;
            queueRebuild(group, 0);
        } catch (RuntimeException | LinkageError failure) { failed(failure); }
    }

    /** The member endpoints wired across the boundary now (real cables and harness channels), or null. */
    private static Set<Object> crossings(Projection p) {
        Set<Object> memberOut = identitySet(), memberIn = identitySet();
        List<gIF> modules = new ArrayList<>();
        List<fzc> ports = new ArrayList<>();
        collect(p.editor, modules, ports);
        Map<Object, gIF> owner = new IdentityHashMap<>();
        for (fzc w : ports) {
            Object ep = w.frp();
            gIF o = ancestor(w, gIF.class);
            if (o == null) continue;
            owner.put(ep, o);
            if (p.members.contains(o)) { if (ep instanceof tRH) memberOut.add(ep); else if (ep instanceof zjl) memberIn.add(ep); }
        }
        Set<Object> result = identitySet();
        for (fzc w : ports) {
            if (!(w.frp() instanceof zjl in)) continue;
            tRH src = in.byf();
            if (src == null) continue;
            boolean to = memberIn.contains(in), from = memberOut.contains(src);
            if (!from && !owner.containsKey(src)) { fzc reg = registered(p.canvas, src); if (reg == null || ancestor(reg, gIF.class) == null) continue; from = p.members.contains(ancestor(reg, gIF.class)); }
            if (from && !to) result.add(src);
            if (!from && to) result.add(in);
        }
        for (Harnesses.Node node : Harnesses.of(p.group.grid)) {
            if (!node.origin) continue;
            if (Integer.valueOf(p.group.number).equals(Harnesses.effectiveScope(node))) continue; // dev.121: a block inside this SubGrid's view: not across
            for (Harnesses.Channel ch : node.channels()) {
                if (ch.source != null && memberOut.contains(ch.source)) result.add(ch.source);
                synchronized (ch.targets) { for (Object t : ch.targets.keySet()) if (memberIn.contains(t)) result.add(t); }
            }
        }
        return result;
    }

    /** Drops members deleted from the Grid; a SubGrid with none left is removed. True when removed. */
    private static boolean prune(SubGrids.Group group) {
        Set<Object> present = identitySet();
        present.addAll(group.grid.dvk());
        int before = group.members.size();
        if (!group.members.removeIf(m -> !present.contains(m))) return false;
        if (group.members.isEmpty()) {
            removeGroup(group);
            GridProbe.MOD.log("SubGrid: all " + before + " modules of " + group.name() + " were deleted; the SubGrid is gone");
            return true;
        }
        GridProbe.MOD.log("SubGrid: " + (before - group.members.size()) + " module(s) of " + group.name() + " were deleted; rebuilding its block");
        invalidate(group);
        return false;
    }

    private static final java.util.concurrent.ScheduledExecutorService LATER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "grid-view-probe subgrid"); t.setDaemon(true); return t; });
    private static final Set<SubGrids.Group> QUEUED = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Map<SubGrids.Group, Integer> REBUILDS = Collections.synchronizedMap(new IdentityHashMap<>());

    /** A mouse gesture is active in some Bitwig window (as dtt.kwH finds them: drf.JVj, dou.wGt). */
    /** Last hover step of a module drag-and-drop (ViewLayout.commit): such drags are not mouse gestures (dev.58). */
    static volatile long dragHoverAt = Long.MIN_VALUE / 2;
    static volatile long dragOverAt = Long.MIN_VALUE / 2; // dev.135: the last drag-over event (dKk.beI(dKW))

    /** dev.165: when a block's input knob was last pressed (Bitwig then selects the knob's hidden module). */
    static volatile long knobTouchedAt;
    static boolean knobInUse() { return System.currentTimeMillis() - knobTouchedAt < 1500 || (mouseGestureActive() && System.currentTimeMillis() - knobTouchedAt < 30_000); }

    static boolean mouseGestureActive() {
        if (System.nanoTime() - dragHoverAt < 300_000_000L) return true;
        try {
            for (Object d : bitwig.obf.drf.EO().JVj()) if (d instanceof bitwig.obf.dou display && display.wGt() != null) return true;
        } catch (RuntimeException | LinkageError ignored) { }
        return false;
    }

    /** Rebuilds the group's blocks after the delay, on the UI thread; at most one queued per group. */
    static void queueRebuild(SubGrids.Group group, long delayMs) {
        if (!QUEUED.add(group)) return;
        Runnable run = () -> {
            if (mouseGestureActive()) { // a drag under way (e.g. a module in the contents window): wait for its end
                LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> { QUEUED.remove(group); queueRebuild(group, 0); }), 150, java.util.concurrent.TimeUnit.MILLISECONDS);
                return;
            }
            QUEUED.remove(group);
            int n = REBUILDS.merge(group, 1, Integer::sum);
            if (n <= 3 || n % 20 == 0) GridProbe.MOD.log("SubGrid: " + group.name() + ": member ports changed; block rebuilt (" + n + ")");
            invalidate(group);
        };
        try {
            if (delayMs <= 0) bitwig.obf.drf.EO().asyncExec(run);
            else LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(run), delayMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (RuntimeException | LinkageError e) {
            QUEUED.remove(group);
            GridProbe.MOD.log("SubGrid: could not queue the rebuild", e);
        }
    }

    /**
     * Rebuilds the group's blocks (members or pins changed). dev.78: make before break: the new block is built
     * at once, in the same UI step, and only then does the old one go, so no frame shows the members, their
     * cables or an empty spot. When the new one cannot be built yet (Bitwig still building widgets), the old
     * block stays (put back if Bitwig dropped it) and the rebuild is tried again shortly.
     */
    static void invalidate(SubGrids.Group group) {
        List<Projection> old = new ArrayList<>();
        synchronized (BY_EDITOR) {
            for (Set<SubGrids.Group> failed : FAILED.values()) failed.remove(group);
            long now = System.currentTimeMillis();
            for (List<Projection> list : BY_EDITOR.values()) for (Projection p : list) if (p.group == group && !p.broken) {
                if (!p.retiring) { p.retiring = true; p.retiringSince = now; }
                old.add(p);
            }
        }
        for (Projection p : old) replace(p);
    }

    private static final long RETIRE_MS = 2500, RETRY_MS = 50;

    /** Builds the replacement of a retiring projection; keeps the old one shown until that works. */
    private static void replace(Projection old) {
        if (old.broken) return; // replaced, or the SubGrid went
        String waiting;
        try { waiting = attach(old.editor, old.group); }
        catch (RuntimeException | LinkageError failure) { waiting = String.valueOf(failure); }
        if (waiting == null || old.broken) return; // attach swapped it
        if (System.currentTimeMillis() - old.retiringSince > RETIRE_MS) {
            GridProbe.MOD.log("SubGrid: " + old.group.name() + ": block could not be rebuilt (" + waiting + "); its modules show");
            synchronized (BY_EDITOR) { drop(old); }
            return;
        }
        try { // Bitwig may have dropped the old block widget: put it back meanwhile
            if (old.view.oRH() != old.editor && old.editor.KrW()) {
                old.editor.IvP(old.view);
                old.view.sCA(old.editor.beI((long) old.group.x0, Dr3.beI), old.editor.beI((long) old.group.y0, Dr3.Gef));
                old.view.sCA(old.view.ttX());
            }
        } catch (RuntimeException | LinkageError failure) { failed(failure); }
        LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> replace(old)), RETRY_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** Removes one projection (under BY_EDITOR). */
    private static void drop(Projection p) {
        p.broken = true;
        p.view.disposeKnobs(); // dev.185: the hosted input knobs
        try { if (p.view.oRH() == p.editor) p.editor.neH(p.view); p.canvas.OCx(); } catch (RuntimeException | LinkageError failure) { failed(failure); }
        List<Projection> list = BY_EDITOR.get(p.editor);
        if (list != null) list.remove(p);
        List<Projection> onCanvas = BY_CANVAS.get(p.canvas);
        if (onCanvas != null) onCanvas.remove(p);
    }

    private static void detach(SubGrids.Group group) {
        for (List<Projection> list : BY_EDITOR.values()) {
            for (Projection p : list) if (p.group == group) {
                p.broken = true;
                p.view.disposeKnobs(); // dev.185
                if (p.view.oRH() == p.editor) p.editor.neH(p.view); // remove the child (as sg-ui-001)
                p.canvas.OCx();
            }
            list.removeIf(p -> p.group == group);
        }
        for (List<Projection> list : BY_CANVAS.values()) list.removeIf(p -> p.group == group);
    }

    /** Explode: the SubGrid goes, and its modules come back at the block's place in the view. */
    static void explode(SubGrids.Group group) {
        List<MOm> editors = new ArrayList<>();
        synchronized (BY_EDITOR) { for (List<Projection> list : BY_EDITOR.values()) for (Projection p : list) if (p.group == group) editors.add(p.editor); }
        for (MOm editor : editors) GridProbe.holdView(editor); // keep the view where it is (no jump)
        removeGroup(group);
        ViewLayout.placeTogether(group.grid, new ArrayList<>(group.members), group.x0, group.y0);
        // the modules stay selected, so they are easy to move as one in a busy patch
        for (MOm editor : editors) {
            try { editor.ckt().Gef(new ArrayList<Object>(group.members)); }
            catch (RuntimeException | LinkageError failure) { failed(failure); }
        }
        GridProbe.MOD.log("SubGrid: exploded " + group.name() + "; its " + group.members.size() + " modules are back (the Grid never changed)");
        // dev.95 (item 8): Bitwig's Undo brings it back while nothing else was done since
        ProbeUndo.record(group.grid, "explode " + group.name(), () -> {
            for (SubGrids.Group other : SubGrids.groupsOf(group.grid)) for (Object m : group.members) if (other.members.contains(m)) { GridProbe.MOD.log("Undo: a module of " + group.name() + " is now in " + other.name() + "; not brought back"); return; }
            SubGrids.reinstate(group); SubGrids.exposureVersion++;
            GridProbe.MOD.log("SubGrid: " + group.name() + " is back (undo); its modules are hidden again");
        }, () -> explode(group));
    }
    private static final Map<MOm, Set<SubGrids.Group>> FAILED = new WeakHashMap<>();

    private static void markFailed(MOm editor, SubGrids.Group group) {
        synchronized (BY_EDITOR) { FAILED.computeIfAbsent(editor, e -> identitySet()).add(group); }
    }

    private static boolean attached(MOm editor, SubGrids.Group group) {
        synchronized (BY_EDITOR) {
            Set<SubGrids.Group> failed = FAILED.get(editor);
            if (failed != null && failed.contains(group)) return true;
            for (Projection p : BY_EDITOR.getOrDefault(editor, List.of())) if (p.group == group && !p.retiring) return true;
            return false;
        }
    }

    /** Returns null when attached, else why it must wait for a later tick. */
    private static String attach(MOm editor, SubGrids.Group group) {
        fha canvas = ancestor(editor, fha.class);
        if (canvas == null) return "no cable canvas above the editor";
        List<gIF> modules = new ArrayList<>();
        List<fzc> ports = new ArrayList<>();
        collect(editor, modules, ports);
        Set<gIF> members = identitySet();
        for (gIF module : modules) if (group.members.contains(module.Fhl())) members.add(module);
        if (members.size() < group.members.size()) return members.size() + " of " + group.members.size() + " member widgets built";

        List<Port> all = new ArrayList<>();
        for (fzc widget : ports) {
            gIF owner = ancestor(widget, gIF.class);
            Object endpoint = widget.frp();
            if (owner == null || !(endpoint instanceof tRH || endpoint instanceof zjl)) continue; // modulation ports: not in S2
            all.add(new Port(widget, endpoint, owner, endpoint instanceof tRH));
        }
        // Cables by endpoint identity: each connected input names its output (zjl.byf).
        Map<Object, Port> outputs = new IdentityHashMap<>();
        for (Port p : all) if (p.output) outputs.putIfAbsent(p.endpoint, p);
        Set<Object> connectedIn = identitySet(), connectedOut = identitySet(), crossingIn = identitySet(), crossingOut = identitySet();
        int internal = 0;
        for (Port input : all) {
            if (input.output) continue;
            tRH upstream = ((zjl) input.endpoint).byf();
            if (upstream == null) continue;
            Port output = outputs.get(upstream);
            if (output == null) {
                fzc registered = registered(canvas, upstream);
                if (registered != null) output = new Port(registered, upstream, ancestor(registered, gIF.class), true);
            }
            if (output == null || output.owner == null) return "a connected input has no output widget yet";
            connectedIn.add(input.endpoint); connectedOut.add(output.endpoint);
            boolean from = members.contains(output.owner), to = members.contains(input.owner);
            if (from && !to) crossingOut.add(output.endpoint);
            if (!from && to) crossingIn.add(input.endpoint);
            if (from && to) internal++;
        }
        // dev.61: harness channels cross the boundary too (the harness is outside every SubGrid): a member
        // output feeding a channel, and a member input fed by a destination, get pins even before the
        // real cable exists (a channel waiting for its destination has none).
        // dev.121: except a block placed in this SubGrid's own view (dev.120): it is inside the SubGrid
        for (Harnesses.Node node : Harnesses.of(group.grid)) {
            if (!node.origin) continue;
            if (Integer.valueOf(group.number).equals(Harnesses.effectiveScope(node))) continue;
            for (Harnesses.Channel ch : node.channels()) {
                if (ch.source != null) crossingOut.add(ch.source);
                synchronized (ch.targets) { for (Object t : ch.targets.keySet()) crossingIn.add(t); }
            }
        }
        // Boundary endpoints: wired across the boundary, one per endpoint, ordered as on the canvas.
        // dev.73: plus the ports the user exposed (wired or not), first and in their order
        List<Object[]> memberPorts = new ArrayList<>();
        for (Port p : all) if (members.contains(p.owner)) memberPorts.add(new Object[] { p.widget, p.endpoint, p.owner, p.output });
        SubGridInterface.resolve(group, memberPorts);
        if (group.adoptCrossings) { group.adoptCrossings = false; SubGridInterface.adopt(canvas, group, memberPorts, crossingIn, crossingOut); }
        Map<Object, Integer> rank = new IdentityHashMap<>();
        int r = 0;
        for (SubGrids.Exposure e : group.exposures()) if (e.resolved()) rank.putIfAbsent(e.endpoint, r++);
        Map<Object, Port> unique = new IdentityHashMap<>();
        List<Port> exposed = new ArrayList<>();
        for (Port p : all) {
            if (!members.contains(p.owner)) continue;
            boolean crossing = p.output ? crossingOut.contains(p.endpoint) : crossingIn.contains(p.endpoint);
            if ((crossing || rank.containsKey(p.endpoint)) && unique.putIfAbsent(p.endpoint, p) == null) exposed.add(p);
        }
        List<long[]> anchors = new ArrayList<>();
        for (Port p : exposed) {
            eKb a = canvas.MgQ((fzc) p.widget);
            if (a == null) return "a member port has no canvas position yet";
            anchors.add(new long[]{a.Anf(), a.MgQ()});
        }
        Integer[] order = new Integer[exposed.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> {
            int y = Long.compare(anchors.get(a)[0], anchors.get(b)[0]);
            return y != 0 ? y : Long.compare(anchors.get(a)[1], anchors.get(b)[1]);
        });
        // fix (dev.73): pins keep the order they first appeared in (a new one goes below the others);
        // ones seen for the first time join by canvas position; the panels use the same order
        for (SubGrids.Exposure e : group.exposures()) if (e.resolved()) group.appendOrder(e.endpoint);
        for (Integer i : order) group.appendOrder(exposed.get(i).endpoint);
        Set<Object> present = identitySet();
        for (Port p : exposed) present.add(p.endpoint);
        group.keepOrder(present);
        Map<Object, Integer> seen = new IdentityHashMap<>();
        List<Object> firstSeen = group.order();
        for (int k = 0; k < firstSeen.size(); k++) seen.put(firstSeen.get(k), k);
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(seen.getOrDefault(exposed.get(a).endpoint, Integer.MAX_VALUE), seen.getOrDefault(exposed.get(b).endpoint, Integer.MAX_VALUE)));
        List<Pin> pins = new ArrayList<>();
        int ins = 0, outs = 0;
        for (Integer i : order) {
            Port p = exposed.get(i);
            fzc port = (fzc) p.widget;
            int index = p.output ? outs++ : ins++;
            double x = p.output ? WIDTH - PIN_INSET : PIN_INSET;
            double y = PIN_TOP + index * PIN_ROW;
            pins.add(new Pin(port, p.endpoint, (gIF) p.owner, p.output, x, y, port.Gak(), crossingIn.contains(p.endpoint) || crossingOut.contains(p.endpoint)));
        }
        Map<Object, Pin> byEndpoint = new IdentityHashMap<>();
        for (Pin pin : pins) byEndpoint.put(pin.endpoint, pin);
        Map<fzc, Pin> byPort = new IdentityHashMap<>();
        for (Port p : all) if (members.contains(p.owner) && byEndpoint.get(p.endpoint) instanceof Pin pin) byPort.put((fzc) p.widget, pin);

        Set<Object> crossingAll = identitySet();
        for (Object[] mp : memberPorts) if (((Boolean) mp[3] ? crossingOut : crossingIn).contains(mp[1])) crossingAll.add(mp[1]); // member endpoints only
        List<SubGrids.Row> autoRows = new ArrayList<>();
        for (Pin pin : pins) if (!rank.containsKey(pin.endpoint)) autoRows.add(new SubGrids.Row(pin.endpoint, pin.output, null, SubGridInterface.label(pin.endpoint, pin.owner.Fhl(), memberPorts), pin.owner.Fhl()));
        group.autoRows = List.copyOf(autoRows); group.crossing = crossingAll; // dev.73: for the contents view's panels
        Map<Object, Integer> inputs = new IdentityHashMap<>();
        for (Object[] mp : memberPorts) if (!(Boolean) mp[3]) inputs.merge(((gIF) mp[2]).Fhl(), 1, Integer::sum);
        group.inputCounts = inputs; // dev.74: saved with a preset, to notice a channel Bitwig drops on import
        Projection projection = new Projection(editor, canvas, group, members, pins, byPort);
        projection.crossing = crossingAll;
        Block view = projection.view;
        editor.IvP(view); // add as a child of the Grid editor, beside the module widgets
        view.sCA(editor.beI((long) view.Gef(), Dr3.beI), editor.beI((long) view.sCA(), Dr3.Gef));
        view.sCA(view.ttX());
        synchronized (BY_EDITOR) {
            // dev.78: the block it replaces goes now, in the same UI step as the new one comes
            for (Projection q : new ArrayList<>(BY_EDITOR.getOrDefault(editor, List.of()))) if (q.group == group && q.retiring) drop(q);
            BY_EDITOR.computeIfAbsent(editor, e -> new ArrayList<>()).add(projection);
            BY_CANVAS.computeIfAbsent(canvas, c -> new ArrayList<>()).add(projection);
            any = true;
        }
        canvas.OCx(); // repaint the cables
        GridProbe.MOD.log(String.format("SubGrid: %s attached in editor %s: %d members hidden, %d pins (%d in, %d out), %d internal cables hidden",
                group.name(), GridProbe.describe(editor), members.size(), pins.size(), ins, outs, internal));
        if (group.selectWhenShown && SubGrids.roleOf(editor) != null) { group.selectWhenShown = false; select(view); }
        return null;
    }

    /** dev.185: disposes the hosted input knobs of these editors' blocks (the probe window closes). */
    static void disposeKnobs(java.util.Collection<MOm> editors) {
        List<Projection> found = new ArrayList<>();
        synchronized (BY_EDITOR) { for (MOm e : editors) { List<Projection> list = BY_EDITOR.get(e); if (list != null) found.addAll(list); } }
        for (Projection p : found) p.view.disposeKnobs();
    }

    static void forget(List<MOm> editors) {
        synchronized (BY_EDITOR) {
            for (MOm editor : editors) {
                List<Projection> gone = BY_EDITOR.remove(editor);
                FAILED.remove(editor);
                if (gone == null) continue;
                for (Projection p : gone) {
                    List<Projection> list = BY_CANVAS.get(p.canvas);
                    if (list != null) { list.remove(p); if (list.isEmpty()) BY_CANVAS.remove(p.canvas); }
                }
            }
            any = !BY_EDITOR.isEmpty();
        }
    }

    private record Port(Object widget, Object endpoint, Object owner, boolean output) { }

    static fzc registered(fha canvas, tRH endpoint) {
        Object port = canvas.unz.get(endpoint); // output port registry (6.1.7 fha.unz / fha.Anf)
        if (!(port instanceof fzc)) port = canvas.Anf.get(endpoint);
        return port instanceof fzc result ? result : null;
    }

    static void collect(dwF parent, List<gIF> modules, List<fzc> ports) {
        for (int i = 0; i < parent.KkD(); i++) {
            dwF child = parent.n_(i);
            if (child instanceof fha || child instanceof Block) continue;
            if (child instanceof gIF module) modules.add(module);
            if (child instanceof fzc port) ports.add(port);
            collect(child, modules, ports);
        }
    }

    // ---- queries from the hooks (paint/input paths: keep cheap) -----------------------------------

    /** True for a member module widget of a valid projection: not painted, not hit, not marquee-selected. */
    static boolean hidden(dwF widget) {
        if (!(widget instanceof gIF module) || !(module.oRH() instanceof MOm editor)) return false;
        if (!any && !SubGrids.anyEditors()) return false;
        try {
            List<Projection> list;
            synchronized (BY_EDITOR) { list = BY_EDITOR.get(editor); }
            if (list != null) for (Projection p : list) if (p.member(module) && p.valid()) return true;
            if (PROJECTED.containsKey(editor) || ViewLayout.projected(editor)) return waiting(editor, module); // a new probe view too, before its first tick
        } catch (RuntimeException | LinkageError failure) {
            failed(failure);
        }
        return false;
    }

    /**
     * fix (dev.73): a member of a SubGrid whose block is not (yet, or again) attached in this projected
     * editor stays hidden for a short while: on a view switch and on a rebuild the block comes on the next
     * tick, and the modules no longer flash up exploded in between. If the block does not come within
     * WAIT_MS, the modules show (better than an empty spot).
     */
    private static final long WAIT_MS = 2500;
    private static final Map<MOm, Boolean> PROJECTED = new WeakHashMap<>();
    private static final Map<MOm, Map<SubGrids.Group, Long>> WAITING = new WeakHashMap<>();

    /** A member module (of this port) hidden only because its block is not attached in its editor yet. */
    private static boolean waitingMember(fzc port) {
        gIF module = ancestor(port, gIF.class);
        if (module == null || !(module.oRH() instanceof MOm editor)) return false;
        List<Projection> list;
        synchronized (BY_EDITOR) { if (!PROJECTED.containsKey(editor) && !ViewLayout.projected(editor)) return false; list = BY_EDITOR.get(editor); }
        if (list != null) for (Projection p : list) if (p.member(module)) return false; // its block is there: pins take the cables
        return waiting(editor, module);
    }

    private static boolean waiting(MOm editor, gIF module) {
        Object item = module.Fhl();
        qVP grid = editor.QDQ();
        if (item == null || grid == null) return false;
        for (SubGrids.Group g : SubGrids.groupsOf(grid)) {
            if (!g.members.contains(item)) continue;
            if (g.preview) return true; // dev.73: an import being previewed shows only in its contents window
            long now = System.currentTimeMillis();
            Long since;
            synchronized (BY_EDITOR) { since = WAITING.computeIfAbsent(editor, e -> new IdentityHashMap<>()).computeIfAbsent(g, k -> now); }
            return now - since < WAIT_MS;
        }
        return false;
    }

    // dev.80: the SubGrid pin under the pointer, for Bitwig's bottom bar title (GridProbe.pinTitle)
    private static volatile fzc hoverPort;
    private static volatile Object hoverCanvas, hoverBlock;
    private static volatile long hoverLabelAt;
    /** The member port of the pin under the pointer, when asked by its canvas or block; else null. */
    /** dev.94: the hover bottom bar: over a SubGrid pin its port's title and description, over a harness pin its name. */
    static bitwig.obf.dsg barInfo(bitwig.obf.dsg info) {
        if (info == null) return null;
        try {
            fzc p = hoverPort;
            if (p != null && System.currentTimeMillis() - hoverLabelAt < 400) {
                fzc port = p;
                return new bitwig.obf.dsg(new bitwig.obf.dsh() {
                    @Override public bitwig.obf.JW iF_() { return port.iF_(); }
                    @Override public bitwig.obf.JW iG_() { return port.iG_(); }
                }, info.Gef());
            }
            String harness = Harnesses.hoverTitleAny();
            if (harness != null) {
                bitwig.obf.JW title = new ProbeValue(() -> harness, v -> { });
                bitwig.obf.JW none = info.beI() == null ? null : info.beI().iG_();
                return new bitwig.obf.dsg(new bitwig.obf.dsh() {
                    @Override public bitwig.obf.JW iF_() { return title; }
                    @Override public bitwig.obf.JW iG_() { return none; }
                }, info.Gef());
            }
        } catch (RuntimeException | LinkageError failure) { failed(failure); }
        return info;
    }

    static fzc hoverPort(Object widget) {
        fzc p = hoverPort;
        if (p == null || System.currentTimeMillis() - hoverLabelAt > 600) return null;
        return widget == hoverCanvas || widget == hoverBlock ? p : null;
    }

    /** The pin standing in for this member port widget on this canvas, or null. */
    static Pin pin(fha canvas, fzc port) {
        Projection p = projectionOf(canvas, port);
        return p == null ? null : p.pin(port);
    }

    static Projection projectionOf(fha canvas, fzc port) {
        if (!any) return null;
        List<Projection> list;
        synchronized (BY_EDITOR) { list = BY_CANVAS.get(canvas); }
        if (list == null) return null;
        for (Projection p : list) if (p.pin(port) != null && p.valid()) return p;
        return null;
    }

    /** True when both ends of the cable are members of one valid projection: the cable is inside the SubGrid. */
    static boolean internal(fha canvas, fzc source, fzc target) {
        if (!any && !SubGrids.anyEditors()) return false;
        try {
            List<Projection> list;
            synchronized (BY_EDITOR) { list = BY_CANVAS.get(canvas); }
            if (list != null) for (Projection p : list) if (p.contains(source) && p.contains(target) && p.valid()) return true;
            // dev.78: a member waiting for its block (view switch, first tick) is hidden: its cables are too,
            // until the block and its pins come (they showed for a moment)
            if (waitingMember(source) || waitingMember(target)) return true;
        } catch (RuntimeException | LinkageError failure) {
            failed(failure);
        }
        return false;
    }

    /** Where the cable canvas should anchor this port: at its pin when it has one. */
    static eKb anchor(fha canvas, fzc port) {
        try {
            Projection p = projectionOf(canvas, port);
            Pin pin = p == null ? null : p.pin(port);
            if (pin != null) {
                DoublePoint c = p.inCanvas(pin);
                return new eKb(Math.round(c.beI() - port.rtK() * .5), Math.round(c.Gef() - port.cBV() * .5));
            }
        } catch (RuntimeException | LinkageError failure) {
            failed(failure);
        }
        return canvas.MgQ(port);
    }

    /** Bounds a free cable drag starts from: the pin's, when the dragged port has one. */
    static Yk dragBounds(dwF port, dwF root) {
        if (root instanceof fha canvas && port instanceof fzc nativePort && pin(canvas, nativePort) != null) {
            eKb a = anchor(canvas, nativePort);
            return new Yk(a.MgQ(), a.Anf(), nativePort.rtK(), nativePort.cBV());
        }
        return epr.beI(port, root);
    }

    /** dev.88: the pin's port widget is attached and still is its member's endpoint, in this SubGrid. */
    private static boolean live(Projection p, Pin pin) {
        try {
            fzc port = pin.port();
            if (port == null || port.oRH() == null || port.frp() != pin.endpoint()) return false; // attached (hidden members do not paint, so not KrW)
            gIF owner = ancestor(port, gIF.class);
            return owner == pin.owner() && p.group.members.contains(owner.Fhl());
        } catch (RuntimeException | LinkageError e) { return false; }
    }

    /** Port picking under the pointer: on a pin there is no port, so no cable starts or lands there. */
    static Object pick(dwF root, double x, double y, Class<?> type) {
        if (any && root instanceof fha canvas && type == fzc.class) {
            try {
                List<Projection> list;
                synchronized (BY_EDITOR) { list = BY_CANVAS.get(canvas); }
                boolean onPin = false;
                try {
                if (list != null) for (Projection p : list) {
                    if (!p.valid()) continue;
                    DoublePoint local = epr.beI(canvas, x, y, p.view);
                    Pin pin = pinAt(p, local.beI(), local.Gef());
                    if (pin == null) continue;
                    onPin = true;
                    // dev.93: Bitwig asks the cable canvas for the port under the pointer on every move, before the
                    // block; the block's own hover never ran over a pin, so the bottom bar (canvas title) and the
                    // name inside the block had no pin to show. The pin found here is the hovered one.
                    p.view.hover(pin);
                    // dev.88 (audit GVP-024): a block being replaced still paints, but its pins take no cables; a pin
                    // is used only if its port widget still is that member's live endpoint
                    if (!p.interactive() || !live(p, pin)) return null;
                    return type.isInstance(pin.port()) ? pin.port() : null; // the member's own port: Bitwig validates and commits
                }
                } finally {
                    if (!onPin && hoverCanvas == canvas) hoverPort = null; // dev.94: off the pins, the bar is Bitwig's again
                }
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
            }
        }
        return epr.beI(root, x, y, type);
    }


    /**
     * Context-menu target (hook on dwF.gNZ): over a SubGrid block, its members are selected and one
     * member module answers, so Bitwig builds the same menu as for a selected module (selection
     * actions included). A hidden member never takes a menu elsewhere: its editor does.
     */
    static dwF menuTarget(dwF root, double x, double y, bitwig.obf.twa descend, bitwig.obf.twa accept) {
        dwF hit = epr.Gef(root, x, y, descend, accept);
        try { dwF harness = Harnesses.menuTarget(root, x, y); if (harness != null) return harness; }
        catch (RuntimeException | LinkageError failure) { failed(failure); }
        if (!any) return hit;
        try {
            List<Projection> all = new ArrayList<>();
            synchronized (BY_EDITOR) { for (List<Projection> list : BY_CANVAS.values()) all.addAll(list); }
            for (Projection p : all) {
                if (!p.valid() || !isAncestor(root, p.view)) continue;
                DoublePoint local = epr.beI(root, x, y, p.view);
                if (local.beI() < 0 || local.Gef() < 0 || local.beI() > Block.WIDTH_PX * p.view.z() || local.Gef() > p.view.heightPx() * p.view.z()) continue;
                GridProbe.MOD.log("SubGrid menu: " + p.group.name() + " (its own menu)");
                return p.view; // Bitwig builds the block's menu: Block.beI(dMt, …)
            }
            gIF owner = ancestor(hit, gIF.class);
            if (owner != null && hidden(owner) && owner.oRH() != null) return owner.oRH();
        } catch (RuntimeException | LinkageError failure) {
            failed(failure);
        }
        return hit;
    }

    private static boolean isAncestor(dwF root, dwF widget) {
        for (dwF w = widget; w != null; w = w.oRH()) if (w == root) return true;
        return false;
    }


    /**
     * dev.71 (audit GVP-016): set when the probe opens Bitwig's inline text field (SubGrid, tag), used
     * once by the next field that closes, and only within 2 minutes; a field that never opened or
     * closed without committing cannot leave it set for a later native edit.
     */
    private static volatile long renamingSince;
    static void renaming(boolean on) { renamingSince = on ? System.nanoTime() : 0; }

    /**
     * Hook on dMz.fpX: the inline field cancels when a mouse gesture is active as it closes. The
     * double-click or menu click that opened a SubGrid rename can still count as one, which
     * discarded the typed name; for a SubGrid rename, no gesture is reported, so it commits.
     */
    static bitwig.obf.dtt renameGesture(bitwig.obf.dou display) {
        long since = renamingSince;
        renamingSince = 0; // one close per open field
        boolean ours = since != 0 && System.nanoTime() - since < 120_000_000_000L;
        return ours ? null : display.wGt();
    }
    /** Rename SubGrid (menu action): edits the name on the group's first visible block. */
    static boolean rename(SubGrids.Group group) {
        List<Projection> all = new ArrayList<>();
        synchronized (BY_EDITOR) { for (List<Projection> list : BY_EDITOR.values()) all.addAll(list); }
        for (Projection p : all) if (p.group == group && p.valid()) { rename(p.view); return true; }
        return false;
    }

    /**
     * Bitwig's own inline text field (the overlay a native label opens on Rename), placed over the
     * block's title strip. Enter commits, Escape cancels, as for any Bitwig name.
     */
    static void rename(Block block) {
        SubGrids.Group group = block.projection.group;
        renaming(true);
        try { dMz.beI(new dMX() {
            @Override public dwF beI() { return block; }
            @Override public java.util.concurrent.CompletionStage Gef() {
                return java.util.concurrent.CompletableFuture.completedStage(group.name());
            }
            @Override public void beI(String text) {
                renaming(false);
                String name = text == null ? "" : text.strip();
                String before = group.customName;
                group.customName = name.isEmpty() ? null : name;
                ProbeUndo.value(group.grid, "rename SubGrid " + group.number, before, group.customName, v -> { group.customName = v; repaint(group); }); // dev.140
                GridProbe.MOD.log("SubGrid " + group.number + " renamed to \"" + group.name() + "\"");
                block.OCx();
            }
            @Override public Yk sCA() {
                long h = block.cBV() * TITLE_HEIGHT / Math.max(1, block.heightPx());
                return new Yk(0, 0, block.rtK(), h);
            }
        }); } catch (RuntimeException | LinkageError failure) { renaming(false); throw failure; }
    }
    private static volatile Object lastDouble; private static volatile long lastDoubleAt;

    /**
     * Fix (item 4 re-check): a double-click on a SubGrid output pin. Bitwig's own double-click on the member's
     * port removes every cable from that output, the hidden ones inside the SubGrid too; the pin stands only
     * for the wires that leave the block, so only those go (one undo step). True when the press was taken.
     * An input pin needs nothing: its one cable comes from outside, and Bitwig removes it as usual.
     */
    static boolean doubleClickPin(fha canvas, double x, double y) {
        if (!any) return false;
        try {
            List<Projection> list;
            synchronized (BY_EDITOR) { list = BY_CANVAS.get(canvas); }
            if (list == null) return false;
            for (Projection p : list) {
                if (!p.valid()) continue;
                DoublePoint local = epr.beI(canvas, x, y, p.view);
                Pin pin = pinAt(p, local.beI(), local.Gef());
                if (pin == null) continue;
                if (!pin.output() || !p.interactive() || !live(p, pin) || !(pin.endpoint() instanceof tRH out)) return false;
                long now = System.nanoTime();
                if (lastDouble == out && now - lastDoubleAt < 600_000_000L) return true; // the same double-click, asked again
                lastDouble = out; lastDoubleAt = now;
                List<zjl> leaving = new ArrayList<>();
                int inside = 0;
                for (Object o : canvas.byf) {
                    if (!(o instanceof fzc w) || !(w.frp() instanceof zjl in) || in.byf() != out) continue;
                    gIF owner = ancestor(w, gIF.class);
                    if (owner != null && p.group.members.contains(owner.Fhl())) { inside++; continue; }
                    boolean twice = false;
                    for (zjl l : leaving) if (l == in) twice = true;
                    if (!twice) leaving.add(in);
                }
                String name = Harnesses.id(out);
                if (leaving.isEmpty()) { GridProbe.MOD.log("SubGrid pin: " + name + " of " + p.group.name() + " has no wires leaving the SubGrid"); return true; }
                qVP grid = canvas.scr != null ? canvas.scr : p.group.grid;
                final int kept = inside;
                bitwig.obf.drf.EO().asyncExec(() -> {
                    try {
                        grid.Gef("Remove cables from " + p.group.name());
                        try { for (zjl in : leaving) if (in.byf() == out) in.beI((tRH) null); } finally { grid.mEL(); }
                        GridProbe.MOD.log("SubGrid pin: double-click on " + name + " of " + p.group.name() + ": " + leaving.size()
                                + " cable(s) leaving the SubGrid removed, " + kept + " inside kept");
                    } catch (RuntimeException | LinkageError failure) { failed(failure); }
                });
                return true;
            }
        } catch (RuntimeException | LinkageError failure) { failed(failure); }
        return false;
    }

    static Pin pinAt(Projection p, double x, double y) {
        double s = p.view.z(); x /= s; y /= s; // local (zoomed) to block units
        Pin nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (Pin pin : p.pins) {
            double d = Math.hypot(x - pin.x, y - pin.y);
            if (pin.hit(x, y) && d < best) { nearest = pin; best = d; }
        }
        return nearest;
    }

    private static void failed(Throwable failure) {
        if (HOOK_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid pin hook failed; Bitwig's behavior used", failure);
    }

    /** dev.231: Ctrl held on this press (eqv bit 2): Bitwig adds or removes one module with Ctrl-click; Shift-click is
     *  its range select (user test), so blocks follow Ctrl. Was Shift (eqv bit 1) in dev.224-230. */
    static boolean shift(bitwig.obf.dLf press) {
        try { return press != null && press.ymo() != null && press.ymo().sCA(); } catch (RuntimeException | LinkageError failure) { return false; }
    }

    static <T> T ancestor(Object widget, Class<T> type) {
        for (dwF node = widget instanceof dwF view ? view : null; node != null; node = node.oRH())
            if (type.isInstance(node)) return type.cast(node);
        return null;
    }

    private static <T> Set<T> identitySet() { return Collections.newSetFromMap(new IdentityHashMap<>()); }

    // ---- select, move, remove ----------------------------------------------------------------

    /** Selects one block of its canvas (deselecting the others) and clears the Grid's module selection. */
    static void select(Block block) {
        Projection p = block.projection;
        // The hidden members are not selected (a selection makes Bitwig build a module menu over the
        // block); ProbeSelection clears the Grid selection so the Inspector shows the block's panel.
        ProbeSelection.select(p.group, p.editor, p.canvas);
        block.OCx();
    }

    /** Each tick: a block shows as selected while all its hidden members are in the Grid selection. */
    static void refreshSelection(MOm editor) {
        if (!any) return;
        List<Projection> list;
        synchronized (BY_EDITOR) { List<Projection> l = BY_EDITOR.get(editor); list = l == null ? List.of() : new ArrayList<>(l); }
        if (list.isEmpty()) return;
        try {
            for (Projection p : list) {
                if (!p.valid()) continue;
                // dev.229 (user: the knobs greyed only after a click in the view): checked each tick, not only when
                // the block repaints; a change repaints the block (title, pins and knobs at once)
                if (p.view.fadeKnobs(inactive(p.group))) { p.view.OCx(); p.canvas.OCx(); }
                // a block's selection is its own (select/deselect): hidden members are never selected
                double s = p.view.z(); // zoom changed: size the block like its native neighbours
                if (Math.abs(s - p.view.builtZoom) > 1e-3) {
                    p.view.builtZoom = s;
                    p.view.sCA(new uXa(Math.round(WIDTH * s), Math.round(p.view.heightPx() * s)));
                    place(p.group);
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            failed(failure);
        }
    }

    /**
     * Deselecting: a press on the Grid editor's empty space (editorPress) or a module selected (refreshSelection).
     * The time of the last press or release on a block keeps a block's own click from deselecting it.
     */
    private static volatile long blockGestureAt;
    static void blockGesture() { blockGestureAt = System.nanoTime(); }

    /**
     * A press on the cable canvas: deselect the blocks, unless the same click turns out to be on a block.
     * Coordinates proved unreliable (dev.31/34: canvas units vs block pixels/cells), so the deselect is
     * queued to run after the current click is handled; a press on a block in between cancels it.
     */
    static void canvasPress(fha canvas, double x, double y) {
        ProbeSelection.Sel selected = ProbeSelection.current();
        if (selected == null || selected.canvas() != canvas || selected.view()) return; // dev.160: a view context stays
        if (ProbeSelection.busy()) return; // during a block gesture Bitwig repeats press calls: not clicks
        long pressed = System.nanoTime();
        try {
            bitwig.obf.drf.EO().asyncExec(() -> {
                long since = (pressed - blockGestureAt) / 1_000_000L;
                if (blockGestureAt >= pressed - 300_000_000L || ProbeSelection.busy()) return; // the click was on a block (either order)
                ProbeSelection.clear(canvas, String.format("press on the canvas at %.0f,%.0f, %d ms after the last block gesture", x, y, since));
            });
        } catch (RuntimeException | LinkageError failure) { failed(failure); }
    }

    /** Deselects every block of the canvas. */
    static void deselect(fha canvas, String reason) { ProbeSelection.clear(canvas, reason); }

    /** Repaints a group's blocks in every probe (name or colour changed in the Inspector). */
    /** dev.153: every member deactivated (none left active); false for an empty SubGrid or when it can't be read. */
    static boolean inactive(SubGrids.Group group) {
        boolean any = false;
        try {
            for (Object m : group.members) if (m instanceof com.bitwig.flt.document.core.master.device.vQq v) { any = true; if (v.JrT()) return false; }
        } catch (RuntimeException | LinkageError e) { return false; }
        return any;
    }

    static void repaint(SubGrids.Group group) {
        List<Projection> all = new ArrayList<>();
        synchronized (BY_EDITOR) { for (List<Projection> list : BY_EDITOR.values()) for (Projection p : list) if (p.group == group) all.add(p); }
        // dev.233: the knobs' grey is applied here too: a repaint asked from the probe's timer tick is drawn only on
        // the next mouse event (as dev.161 found for the colour), one asked inside the click is drawn at once
        for (Projection p : all) { try { p.view.fadeKnobs(inactive(p.group)); p.view.OCx(); p.canvas.OCx(); } catch (RuntimeException | LinkageError ignored) { } }
        GridProbe.repaintContents(group); // dev.161: its open SubGrid views too (colour was shown only on the next mouse move)
    }

    /** The projection of a group in an editor (its block widget and pins), or null. */
    static Projection projectionOf(SubGrids.Group group, MOm editor) {
        synchronized (BY_EDITOR) {
            List<Projection> list = BY_EDITOR.get(editor);
            if (list != null) for (Projection p : list) if (p.group == group) return p;
        }
        return null;
    }

    /** Puts every attached block of the group at the group's cell, in every probe. */
    static void place(SubGrids.Group group) {
        List<Projection> all = new ArrayList<>();
        synchronized (BY_EDITOR) { for (List<Projection> list : BY_EDITOR.values()) for (Projection p : list) if (p.group == group) all.add(p); }
        for (Projection p : all) {
            p.view.sCA(p.editor.beI((long) group.x0, Dr3.beI), p.editor.beI((long) group.y0, Dr3.Gef));
            p.canvas.OCx();
        }
    }

    /** Removes the SubGrid: its blocks go and its modules are shown again in every probe. */
    static void removeGroup(SubGrids.Group group) {
        ProbeSelection.forget(group);
        SubGrids.remove(group);
        synchronized (BY_EDITOR) { detach(group); }
        GridProbe.MOD.log("SubGrid: removed " + group.name() + "; its modules are shown again (the contents window, if open, stays until closed)");
    }

    /** Drag on the block body: moves it cell by cell. Positions are read in the editor's coordinates. */
    private static volatile long DOUBLE_AT = Long.MIN_VALUE / 2; // dev.129: a double-click the press method acted on

    static final class Move extends dtt {
        private final Block block;
        private final DoublePoint press;
        private final int startX, startY;
        private final double localY; // dev.129: the press in the block (title strip or body)
        private int lastX, lastY;

        @Override public String e_(double x, double y) { return block.projection.group.name(); } // dev.89: bottom-bar texts
        @Override public String i_(double x, double y) { return "SubGrid of " + block.projection.group.members.size() + " modules; double-click opens its contents"; }
        @Override public String beI(double x, double y, bitwig.obf.eqv mods) { return "Select"; }
        @Override public String sCA(double x, double y, bitwig.obf.eqv mods) { return "Move"; }

        Move(Block block, double x, double y) {
            this.block = block;
            this.press = epr.beI(block, x, y, block.projection.editor);
            this.localY = y;
            this.startX = lastX = block.projection.group.x0;
            this.startY = lastY = block.projection.group.y0;
        }

        private GroupMove group; // dev.224: a press on a block of a multi-selection moves them all
        private boolean toggled;  // dev.224: Shift-click: added or taken out, no move

        // The real press: select now (the press method also answers hover queries).
        @Override public void beI(dLf pressed) {
            super.beI(pressed);
            blockGesture();
            Projection pr = block.projection;
            if (shift(pressed)) { toggled = true; ProbeSelection.toggle(pr.group, pr.editor, pr.canvas); }
            else if (ProbeSelection.inMulti(pr.group)) group = GroupMove.forBlock(pr.editor, pr.group);
            else select(block);
            ProbeSelection.gestureStarted();
            // dev.129: the double-click, counted here. Bitwig asks the block for its gesture while the pointer
            // hovers (clicks 0) and keeps that answer for the press, so the press method never saw clicks >= 2
            // (as harness pins before dev.118).
            if (Harnesses.realClicks(java.util.List.of(block.projection.group, "subgrid block")) >= 2 && System.nanoTime() - DOUBLE_AT > 600_000_000L) {
                boolean title = localY <= TITLE_HEIGHT * block.z();
                Block b = block; Projection p = block.projection;
                GridProbe.MOD.log("SubGrid block: double-click on " + p.group.name() + (title ? "'s title: rename" : ": open its view"));
                bitwig.obf.drf.EO().asyncExec(() -> {
                    try { if (title) rename(b); else if (!GridProbe.contentsOpen(p.group)) GridProbe.openContents(p.editor, p.group); }
                    catch (RuntimeException | LinkageError failure) { failed(failure); }
                });
            }
        }

        @Override public boolean jD_() { return true; } // a drag gesture (as the cable drag Ruz)

        @Override public void unz() { super.unz(); ProbeSelection.gestureEnded(); } // gesture over (released or cancelled)

        @Override public void beI(dLk drag) {
            super.beI(drag);
            try {
                Projection p = block.projection;
                if (!p.valid()) return;
                DoublePoint at = epr.beI(block, drag.wLf(), drag.dvk(), p.editor);
                double cellW = p.editor.beI(1L, Dr3.beI) - p.editor.beI(0L, Dr3.beI);
                double cellH = p.editor.beI(1L, Dr3.Gef) - p.editor.beI(0L, Dr3.Gef);
                int x = startX + (int) Math.round((at.beI() - press.beI()) / Math.max(1, cellW));
                int y = startY + (int) Math.round((at.Gef() - press.Gef()) / Math.max(1, cellH));
                if (toggled) return;
                if (group != null) { group.to(x - startX, y - startY); return; } // dev.224
                if (x == lastX && y == lastY) return;
                if (ViewLayout.areaTaken(p.group.grid, x, y, p.group.cellsW, p.group.cellsH, p.group) != null) return; // off limits: stay
                lastX = x; lastY = y;
                p.group.x0 = x; p.group.y0 = y;
                place(p.group);
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
            }
        }

        @Override public void beI(dLg release) {
            super.beI(release);
            blockGesture();
            ProbeSelection.gestureEnded();
            if (toggled) return;
            if (group != null) { // dev.224: moved together; a plain click (no move) selects just this block
                if (group.dx() != 0 || group.dy() != 0) group.finish();
                else select(block);
                return;
            }
            if (lastX != startX || lastY != startY) {
                GridProbe.MOD.log(String.format("SubGrid: moved %s from cell (%d,%d) to (%d,%d) (probe only)",
                        block.projection.group.name(), startX, startY, lastX, lastY));
                SubGrids.Group g = block.projection.group; // dev.140: Undo puts it back
                int[] from = { startX, startY }, to = { lastX, lastY };
                ProbeUndo.record(g.grid, "move " + g.name(), () -> { g.x0 = from[0]; g.y0 = from[1]; place(g); }, () -> { g.x0 = to[0]; g.y0 = to[1]; place(g); });
            }
        }
    }

    // ---- the block ---------------------------------------------------------------------------

    /** The SubGrid block: a Grid child placed at the group's cell, painting its name and pins. */
    static final class Block extends dwF implements B3U {
        static final int WIDTH_PX = WIDTH;
        int heightPx() { return height; }
        // Native Grid module look (6.1.7 dbW/fzc paint): dark rounded body, centered title, ring ports.
        private static final SZB BODY = new SZB(.173, .173, .173);    // #2C2C2C module body
        private static final SZB BORDER = new SZB(.10, .10, .10);     // #1A1A1A outline
        private static final SZB SELECTED = new SZB(.85, .85, .85);   // selection outline
        private static final SZB TITLE = new SZB(.56, .76, .87);      // #8FC2DE SubGrid accent
        private static final SZB ICON = new SZB(.55, .55, .55);       // modules icon
        private static final SZB TEXT = new SZB(.62, .62, .62);       // module count
        private final Projection projection;
        private final int height;

        SubGrids.Group group() { return projection.group; } // dev.224
        MOm editor() { return projection.editor; }
        fha canvas() { return projection.canvas; }

        Block(Projection projection) {
            this.projection = projection;
            int ins = 0, outs = 0;
            for (Pin pin : projection.pins) if (pin.output) outs++; else ins++;
            int rows = Math.max(ins, outs);
            int cells = Math.max(2, (int) Math.ceil((PIN_TOP + Math.max(0, rows - 1) * PIN_ROW + 26) / (double) CELL));
            projection.group.cellsH = cells; projection.group.cellsW = WIDTH / CELL + 1;
            this.height = cells * CELL - 3;
            iz_();
        }

        @Override public int Gef() { return projection.group.x0; } // cell column
        @Override public int sCA() { return projection.group.y0; } // cell row
        @Override public uXa ttX() { double s = z(); builtZoom = s; return new uXa(Math.round(WIDTH * s), Math.round(height * s)); }
        @Override public void beI(boolean selected) { }
        @Override public lIl MgQ() { return null; }
        @Override public dwF neH() { return this; }
        @Override public boolean iD_() { return projection.valid(); }

        /** The whole block takes the pointer: the body for select/move/menu, the pins for cables. */
        @Override public boolean c_(double x, double y) { return projection.valid(); }

        /**
         * Press: on a pin, no gesture, so the press reaches the cable canvas (wiring). On the body,
         * select the block; a double-click opens the contents; a drag moves the block by cells.
         */
        @Override public dtt beI(eqw button, double x, double y, eqv modifiers, int clicks) {
            try {
                // dev.163: on an input's knob, the member's own knob takes the gesture (Bitwig's drag, fine adjust,
                // double-click reset, Undo; its bottom-bar text on hover)
                // dev.185 (SUBGRID-UI-FINDINGS.md section 6): the knob is a fresh native knob hosted in the block; the
                // press goes to it through Bitwig's own routing with a 1 x 1 rectangle (an empty one finds nothing), so
                // the gesture, fine adjust, double-click reset, Undo and bottom-bar text are Bitwig's
                dwF knob = knobAt(x, y);
                if (knob != null && projection.valid()) {
                    double lx = x - knob.um(), ly = y - knob.KLw();
                    if (clicks > 0) knobTouchedAt = System.currentTimeMillis();
                    try { return knob.beI(button, lx, ly, new com.bitwig.base.geom.DoubleRectangle(lx - 0.5, ly - 0.5, 1, 1), modifiers, clicks); }
                    catch (RuntimeException | LinkageError | AssertionError failure) { GridProbe.MOD.log("Input knobs: press on a knob failed", failure); return null; }
                }
                if (clicks == 0) hover(pinAt(projection, x, y)); // fix (dev.73): the pin under the pointer shows its name
                if (!projection.valid() || pinAt(projection, x, y) != null || !eqw.beI.equals(button)) return null;
                // Bitwig asks this on every mouse move too (clicks 0) and uses the answer for the next
                // press, so the Move is returned either way; it selects only on a real press.
                if (clicks >= 2) select(this);
                if (clicks >= 2) DOUBLE_AT = System.nanoTime(); // dev.129: Move does not count this one again
                if (clicks >= 2 && y <= TITLE_HEIGHT * z()) { rename(this); return null; }
                if (clicks >= 2) { GridProbe.openContents(projection.editor, projection.group); return null; }
                return new Move(this, x, y);
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
                return null;
            }
        }

        // ---- dev.163: input knobs -------------------------------------------------------------------
        private Map<Pin, InputKnobs.Knob> knobs = Map.of();
        private long knobsAt;
        private boolean knobsLogged;

        /** The inputs' knobs (pins with a knob widget); found again every 2 s or when a widget was rebuilt. */
        Map<Pin, InputKnobs.Knob> knobs() {
            if (!InputKnobs.ENABLED) return Map.of(); // dev.167: parked (README Deferred)
            long now = System.currentTimeMillis();
            boolean stale = now - knobsAt > 2000;
            for (InputKnobs.Knob k : knobs.values()) if (k.widget().oRH() == null) stale = true; // Bitwig rebuilt the tile
            if (!stale) return knobs; // dev.190 (audit GVP-037): the stock knob is only read now (style, colour), no longer re-bound
            knobsAt = now;
            Map<Pin, InputKnobs.Knob> found = new IdentityHashMap<>();
            List<String> notes = new ArrayList<>();
            for (Pin pin : projection.pins) {
                if (pin.output) continue;
                InputKnobs.Knob k;
                try { k = InputKnobs.of(pin.owner, pin.endpoint); } catch (RuntimeException | LinkageError failure) { k = null; }
                if (k == null) continue;
                notes.add(SubGridInterface.label(pin.endpoint, pin.owner.Fhl(), null) + " -> " + k.param()
                        + (k.widget() == null ? " (no knob widget)" : " (" + k.widget().getClass().getSimpleName() + " " + k.widget().rtK() + "x" + k.widget().cBV() + ")"));
                if (k.widget() != null && k.widget().rtK() > 0 && k.widget().cBV() > 0) found.put(pin, k);
            }
            if (!knobsLogged) { knobsLogged = true; GridProbe.MOD.log("SubGrid " + projection.group.name() + ": input knobs " + (notes.isEmpty() ? "none" : String.join("; ", notes))); }
            knobs = found;
            // children change outside paint and layout; dev.190 (audit GVP-037): one queued reconciliation at a time
            if (!hostedMatches(found) && !knobsClosed && !hostQueued) { hostQueued = true; bitwig.obf.drf.EO().asyncExec(this::hostKnobs); }
            return knobs;
        }

        // ---- dev.185: hosted input knobs (SUBGRID-UI-FINDINGS.md sections 2 and 6) ----------------------------
        // A fresh native knob per input (apC, styled from the member's knob item and bound to the input's
        // attenuator, as Bitwig's knob item builder aWc does), added as a real child of the block. Bitwig paints it
        // (value, modulation) over the block's background (beI(ijY)); presses and right-clicks are routed to it.
        private final Map<Pin, dwF> hosted = new IdentityHashMap<>();
        private Boolean knobsFaded; // dev.227: the knobs' opacity as last set (null: not yet)

        /**
         * dev.227 (user: a deactivated SubGrid's knobs should be greyed out too): set only when it changes.
         * dev.228 (user: still not greyed; dwF.Bqk(float) is a layout value, not opacity): the knob's coloured
         * arc turns grey (InputKnobs.grey), as the block's title and pins do, and gets its colour back when active.
         */
        private boolean fadeKnobs(boolean off) {
            if (knobsFaded != null && knobsFaded == off) return false;
            knobsFaded = off;
            for (dwF knob : hosted.values()) InputKnobs.grey(knob, off);
            if (!hosted.isEmpty()) GridProbe.MOD.log("Input knobs: " + projection.group.name() + "'s knobs " + (off ? "faded (deactivated)" : "shown normally (active)"));
            return true;
        }
        private final Map<Pin, Object> hostedParams = new IdentityHashMap<>();
        private volatile boolean knobsClosed, hostQueued; // dev.190

        private boolean hostedMatches(Map<Pin, InputKnobs.Knob> found) {
            if (found.size() != hosted.size()) return false;
            for (Map.Entry<Pin, InputKnobs.Knob> e : found.entrySet()) if (hostedParams.get(e.getKey()) != e.getValue().param()) return false;
            return true;
        }

        /** Builds, adds and places a knob for each found input; disposes knobs whose input is gone. */
        private void hostKnobs() {
            hostQueued = false;
            // dev.190 (audit GVP-037): never for a block whose knobs were disposed (removed, or its window closed),
            // nor one being replaced or detached (valid() lets those paint, but they get no new controls)
            if (knobsClosed || !projection.interactive()) return;
            Map<Pin, InputKnobs.Knob> want = knobs;
            if (hostedMatches(want)) return;
            List<String> made = new ArrayList<>();
            for (Pin pin : new ArrayList<>(hosted.keySet())) {
                InputKnobs.Knob k = want.get(pin);
                if (k == null || hostedParams.get(pin) != k.param()) { disposeKnob(hosted.remove(pin)); hostedParams.remove(pin); }
            }
            for (Map.Entry<Pin, InputKnobs.Knob> e : want.entrySet()) {
                if (hosted.containsKey(e.getKey())) continue;
                try {
                    dwF knob = InputKnobs.build(e.getValue().param(), e.getKey().owner.Fhl(), e.getValue().widget()); // dev.188: its colour
                    if (knob == null) continue;
                    a_(knob, 0);
                    hosted.put(e.getKey(), knob);
                    knobsFaded = null; // dev.227: the next paint fades it too when the SubGrid is deactivated
                    hostedParams.put(e.getKey(), e.getValue().param());
                    made.add(String.valueOf(e.getValue().param()));
                } catch (RuntimeException | LinkageError | AssertionError failure) { GridProbe.MOD.log("Input knobs: could not host a knob for " + e.getValue().param(), failure); }
            }
            layoutKnobs();
            OCx();
            if (!made.isEmpty()) GridProbe.MOD.log("Input knobs: " + projection.group.name() + " hosts " + String.join(", ", made));
        }

        /** dev.186: fallback mini knob size, px at 100 % zoom, when the knob's style size is unknown. */
        static final double MINI_KNOB = 16;
        private boolean knobSizeLogged;

        /**
         * Each knob right of its input pin, centred on its row. dev.187: the box is the knob's own diameter (dOS.wtb():
         * its size style, "small", at the zoom); the knob paints a circle that wide, centred across and top-aligned,
         * so a smaller box clipped it (dev.186).
         */
        private void layoutKnobs() {
            double s = z();
            for (Map.Entry<Pin, dwF> e : hosted.entrySet()) {
                dwF knob = e.getValue();
                double d = MINI_KNOB * s;
                try { if (knob instanceof bitwig.obf.apC a) { int own = a.CtA().wtb(); if (own > 0) d = own; } }
                catch (RuntimeException | LinkageError ignored) { }
                if (!knobSizeLogged) { knobSizeLogged = true; GridProbe.MOD.log(String.format("Input knobs: knob diameter %.0f px at zoom %.2f", d, s)); }
                double w = d, h = d;
                double x = (PIN_INSET + PIN_RADIUS + 5) * s, y = e.getKey().y * s - h / 2.0;
                try {
                    knob.beI(Math.round(x), Math.round(y), Math.round(w), Math.round(h));
                    // never eAJ() here (inside the Grid editor's layout pass): the knob's own pass, after it
                    bitwig.obf.drf.EO().asyncExec(() -> { try { if (knob.oRH() == this) knob.qFL(); } catch (RuntimeException | LinkageError | AssertionError ignored) { } });
                } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Input knobs: could not place a knob", failure); }
            }
        }

        @Override public void beI(long x, long y, long w, long h) { super.beI(x, y, w, h); layoutKnobs(); }

        private void disposeKnob(dwF knob) {
            if (knob == null) return;
            try { if (knob.oRH() == this) neH(knob); knob.iz_(); }
            catch (RuntimeException | LinkageError | AssertionError failure) { GridProbe.MOD.log("Input knobs: could not dispose a knob", failure); }
        }

        /** Removes and disposes the hosted knobs (the block goes, or its window closes). */
        void disposeKnobs() {
            knobsClosed = true; // dev.190: no knob is built for this block after this
            for (dwF knob : new ArrayList<>(hosted.values())) disposeKnob(knob);
            hosted.clear(); hostedParams.clear();
        }

        /** The hosted knob under (x, y), local px; null when none. */
        private dwF knobAt(double x, double y) {
            if (!InputKnobs.ENABLED) return null;
            for (dwF knob : hosted.values())
                if (knob.oRH() == this && x >= knob.um() && y >= knob.KLw() && x < knob.um() + knob.rtK() && y < knob.KLw() + knob.cBV()) return knob;
            return null;
        }

        private volatile Pin hovered;
        private volatile long hoveredAt, scheduledAt;

        /** Bitwig asks for a gesture on every pointer move: the pin there is remembered for a moment. */
        private void hover(Pin pin) {
            Pin before = hovered;
            hovered = pin; hoveredAt = System.currentTimeMillis();
            if (pin != null) { hoverPort = pin.port; hoverCanvas = projection.canvas; hoverBlock = this; hoverLabelAt = hoveredAt; }
            else hoverPort = null;
            if (before != pin) OCx();
            // dev.93: asked many times a frame now (the canvas's port pick): one fade-out check per new pin or per 0.5 s
            if (pin != null && (before != pin || hoveredAt - scheduledAt > 500)) scheduledAt = hoveredAt; else return;
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> { if (System.currentTimeMillis() - hoveredAt >= HOVER_MS) { hovered = null; OCx(); } }),
                    HOVER_MS + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        private static final long HOVER_MS = 1500; // no pointer-leave event: the name goes after this

        /** Right-click menu on the block body. */
        @Override public void beI(dMt menu, double x, double y, eqv modifiers) {
            try {
                if (!projection.valid()) return;
                dwF knob = knobAt(x, y);
                if (knob != null) { InputKnobs.menu(knob, menu, x - knob.um(), y - knob.KLw(), modifiers); return; } // dev.185: the knob's own menu
                blockGesture();
                select(this);
                SubGrids.Group group = projection.group;
                MOm editor = projection.editor;
                if (!GridProbe.contentsOpen(group)) menu.beI("Open " + group.name(), () -> GridProbe.openContents(editor, group)); // dev.127
                menu.beI("Rename " + group.name(), () -> rename(this));
                // dev.149 (user): right-click on an exposed pin of the block: rename that port (the row's name)
                Pin pin = pinAt(projection, x, y);
                SubGrids.Exposure exposed = null;
                if (pin != null) for (SubGrids.Exposure e : group.exposures()) if (e.endpoint == pin.endpoint() && e.resolved()) exposed = e;
                if (exposed != null) {
                    SubGrids.Exposure e = exposed;
                    menu.beI("Rename Exposed Port...", () -> SubGridInterface.rename(this, group, e, x, y - 9, 110, 18));
                    if (e.name != null) menu.beI("Reset Exposed Port Name", () -> SubGridInterface.setName(group, e, null));
                }
                menu.beI("Explode " + group.name(), () -> explode(group));
                menu.beI("Save " + group.name() + " as Preset...", () -> SubGridPresetSave.choose(this, group));
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
            }
        }

        /** The Grid zoom as native modules see it (dwF.Lna: line widths, sizes); 1 at 100 %. */
        double z() { double s = Lna(); return s > 0 && s < 100 ? s : 1; }
        double builtZoom = 1;

        /** Native module font at this widget's zoom (dou.beI(ehb, widget)); Bitwig's default when unavailable. */
        private void font(ijY g, boolean title) {
            try { g.beI(kJ_().beI(title ? MXz().JTf() : MXz().XnJ(), this)); }
            catch (RuntimeException | LinkageError ignored) { }
        }

        private static final float FADED = .35f; // dev.153: an inactive SubGrid's ink

        /** dev.185: the body in the background, painted before the children (the hosted knobs), which paint over it. */
        @Override public void beI(ijY g) {
            if (!projection.valid()) return;
            double s = z(), w = WIDTH * s, h = height * s;
            g.sCA(0.5, 0.5, w - 1, h - 1, 3 * s); g.sCA(BODY); g.scr();
        }

        @Override public void Gef(ijY g) {
            if (!projection.valid()) return;
            knobs(); // finds the inputs' knobs (hosting is scheduled when they change)
            double s = z(), w = WIDTH * s, h = height * s;
            // outline (rounded rect path: sCA(x,y,w,h,r); scr() fills, wLf() strokes); the body is in beI(ijY)
            boolean selected = ProbeSelection.is(projection.group);
            g.BBg((selected ? 2 : 1) * s);
            g.sCA(0.5, 0.5, w - 1, h - 1, 3 * s); g.sCA(selected ? SELECTED : BORDER); g.wLf();
            // title, centered like a native module's
            String name = projection.group.name();
            font(g, false); // dev.189 (user): the stock modules' title size (the module font, not the larger one)
            SZB titleColor = ProbeColors.paint(projection.group.colorName);
            // dev.153 (user): greyed out while every member is deactivated (the panel's Active button), as Bitwig
            // fades an inactive module: title, icon, count and pins faded, no colour
            boolean off = inactive(projection.group);
            fadeKnobs(off); // dev.227
            if (off) titleColor = null;
            SZB titleInk = off ? TITLE.beI(FADED) : titleColor != null ? titleColor : TITLE;
            g.beI((w - g.beI(name).sCA()) / 2, 15 * s, name, titleInk);
            SZB icon = off ? ICON.beI(FADED) : titleColor != null ? titleColor : ICON, text = off ? TEXT.beI(FADED) : titleColor != null ? titleColor : TEXT; // the picked colour tints all of it
            // modules icon: 3 x 2 tiles in a frame, centered
            double cx = w / 2.0, cy = Math.max(46, height / 2.0 - 4) * s;
            double tile = 7 * s, gap = 2.5 * s, iw = 3 * tile + 2 * gap, ih = 2 * tile + gap, pad = 3.5 * s; // dev.189: smaller, clear of the knobs
            g.BBg(s);
            g.sCA(cx - iw / 2 - pad, cy - ih / 2 - pad, iw + 2 * pad, ih + 2 * pad, 3 * s); g.sCA(icon); g.wLf();
            for (int r = 0; r < 2; r++) for (int c = 0; c < 3; c++) {
                g.sCA(cx - iw / 2 + c * (tile + gap), cy - ih / 2 + r * (tile + gap), tile, tile, 1.5 * s); g.sCA(icon); g.scr();
            }
            int n = projection.group.members.size();
            String count = n + (n == 1 ? " module" : " modules");
            font(g, false); // dev.189 (user): the stock modules' text size
            g.beI((w - g.beI(count).sCA()) / 2, cy + ih / 2 + pad + 14 * s, count, text);
            // ports: rings in the signal color; outputs get a center dot (as native outputs)
            for (Pin pin : projection.pins) {
                double px = pin.x * s, py = pin.y * s;
                g.BBg(1.25 * s);
                g.Gef(px, py, PIN_RADIUS * s); g.sCA(BODY); g.scr();
                // dev.93 (user report): the pin's colour is its port's signal colour, as in the contents view's
                // panels; an exposed port with nothing connected outside is drawn fainter (dev.73: grey)
                SZB ring = projection.crossing.contains(pin.endpoint) ? pin.color : pin.color.beI(.55f);
                if (off) ring = pin.color.beI(FADED); // dev.153
                g.Gef(px, py, PIN_RADIUS * s); g.sCA(ring); g.wLf();
                if (pin.output) { g.Gef(px, py, 1.5 * s); g.sCA(ring); g.scr(); }
            }
            Pin over = hovered;
            if (over != null && System.currentTimeMillis() - hoveredAt < HOVER_MS && projection.pins.contains(over)) { // its name, inside the block
                font(g, false);
                String own = SubGridInterface.nameOf(projection.group, over.endpoint); // dev.127: a renamed row's name
                String label = own != null ? own : SubGridInterface.label(over.endpoint, over.owner.Fhl(), null);
                double tw = g.beI(label).sCA(), px = over.x * s, py = over.y * s;
                double tx = over.output ? px - (PIN_RADIUS + 4) * s - tw : px + (PIN_RADIUS + 4) * s;
                g.sCA(tx - 3 * s, py - 7 * s, tw + 6 * s, 14 * s, 2 * s); g.sCA(BORDER); g.scr();
                g.beI(tx, py + 4 * s, label, SELECTED);
            }
        }
    }
}
