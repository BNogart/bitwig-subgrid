package bnogart.gridprobe;

import bitwig.obf.OUi; // drop target base
import bitwig.obf.ila; // drop operation
import bitwig.obf.lYN; // drop context
import com.bitwig.flt.document.core.iface.clipboard.module.ModuleGridInsertionPoint;
import com.bitwig.flt.document.core.iface.clipboard.module.bNN; // module drop payload
import com.bitwig.flt.widget.core.device.dbW; // module widget base
import bitwig.obf.SZB; // native color (6.1.4 iok)
import bitwig.obf.WjQ; // per-Grid view state: editor slot, scroll, zoom (6.1.4 Zje)
import bitwig.obf.aCZ; // project window (6.1.4 aBW)
import bitwig.obf.baa; // docked-window open mode of a main window panel (6.1.4 aYF)
import bitwig.obf.dVg; // native scroll view (the Grid view's scroll areas)
import bitwig.obf.cxg; // observable list
import bitwig.obf.dWh; // marquee selection
import bitwig.obf.dpW; // native window (6.1.4 doH)
import bitwig.obf.epr; // widget geometry helpers
import com.bitwig.base.geom.Yk;
import com.bitwig.base.geom.eKb;
import com.bitwig.flt.widget.core.device.Ruz; // cable drag gesture
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import com.bitwig.flt.widget.core.device.fzc; // Grid port widget
import com.bitwig.flt.widget.core.device.gIF; // Grid module widget
import bitwig.obf.dvf; // widget list bound to a cxg source
import bitwig.obf.dwF; // native widget (6.1.4 dve)
import bitwig.obf.egG; // native color style (6.1.4 eeY)
import bitwig.obf.qVP; // Grid editor model; the Grid document nWI implements it (6.1.4 TIq)
import bitwig.obf.uWn; // the Grid view state object; af() makes a standalone one (6.1.4 XfG)
import bml.actions.ActionContext;
import bml.api.Arg;
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.Return;
import bml.api.This;
import com.bitwig.flt.widget.core.device.KSR; // full stock Grid view (6.1.4 kHn)
import com.bitwig.flt.widget.core.device.Lpf; // Grid canvas base; BBg(graphics) paints its background
import com.bitwig.graphics.ijY; // graphics
import com.bitwig.flt.widget.core.device.MOm; // native Grid module editor (6.1.4 kUM)
import com.bitwig.ramona.core.fph; // long property (6.1.4 pCj)
import com.bitwig.ramona.core.qAF; // double property (6.1.4 iYN)
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Probe: opens second, unmodified native Grid views of a shown Grid, docked in the main window or
 * floating. Changes to Bitwig's behavior, all limited to the probe's own views:
 * - background colors, resolved per widget at paint time (as Framework: Themes resolves colors);
 * - each probe Grid view scrolls and zooms on its own, from a standalone view-state object that
 *   belongs to no project (not saved, not in Undo);
 * - docking a probe keeps the window already docked there (Bitwig would close it).
 */
public final class GridProbe {
    static final Bml.Mod MOD = Bml.mod("grid-view-probe");
    /** Open probe windows; several per Grid are allowed. */
    private static final List<ProbeWindow> OPEN = new ArrayList<>();

    /** dev.193: the open probe windows (a copy). */
    static List<ProbeWindow> openWindows() { synchronized (OPEN) { return new ArrayList<>(OPEN); } }
    /** Private scroll/zoom state of each probe Grid view. */
    private static final Map<KSR, uWn> OWN_VIEW = new WeakHashMap<>();
    /** The Grid whose probe panel is being built on this thread; its Grid views get their own state. */
    private static final ThreadLocal<qVP> BUILDING = new ThreadLocal<>();
    private static boolean dockingProbe;
    private static final AtomicBoolean CANVAS_SEEN = new AtomicBoolean();
    private static final AtomicBoolean SCROLL_SEEN = new AtomicBoolean();
    private static final AtomicBoolean COLOR_FAILED = new AtomicBoolean();
    private static final AtomicBoolean VIEW_FAILED = new AtomicBoolean();
    private static final AtomicBoolean DOCK_FAILED = new AtomicBoolean();

    private GridProbe() { }

    // ---- colors ------------------------------------------------------------------------------

    // Lpf.BBg fills the Grid canvas with the theme's background, resolved through egG.beI(widget).
    // Only canvases inside a probe view get #152633; every other Grid gets Bitwig's call.
    @Hook(target = Lpf.class, method = "BBg(Lcom/bitwig/graphics/ijY;)V", at = At.REPLACE_CALL,
            callOwner = egG.class, call = "beI(LdwF;)LSZB;", id = "probe-grid-background")
    public static SZB canvasBackground(egG style, dwF widget) {
        // dev.97 (amber dots + scope frame): this colour strokes the Grid lines. In a probe view the lines are
        // stroked transparent and ProbeStyle.gridStroke draws the dots in their place.
        if (recolored(widget, CANVAS_SEEN, "probe Grid lines replaced by the amber dot grid")) {
            ProbeStyle.painting = widget instanceof Lpf canvas ? canvas : null;
            ProbeStyle.paintingContents = contentsCanvas(widget);
            return ProbeStyle.CANVAS.beI(0f);
        }
        return style.beI(widget);
    }

    // dwF.a_ paints a widget's own background style. The probe's scroll views get a lighter blue: the Grid's
    // lines are the gaps between the canvas cells, where this background shows through.
    @Hook(target = dwF.class, method = "a_(Lcom/bitwig/graphics/ijY;)V", at = At.REPLACE_CALL,
            callOwner = egG.class, call = "beI(LdwF;)LSZB;", id = "probe-scroll-background")
    public static SZB widgetBackground(egG style, dwF widget) {
        // dev.97: the probe's scroll area and Grid canvas are #121212; a SubGrid view's are #0C0C0C (the inside of
        // its scope frame is filled #121212 by ProbeStyle.gridStroke)
        if ((widget instanceof dVg || widget instanceof Lpf) && recolored(widget, SCROLL_SEEN, "probe view painted #121212 (SubGrid view: #0C0C0C outside its frame)"))
            return contentsCanvas(widget) ? ProbeStyle.OUTSIDE : ProbeStyle.CANVAS;
        return style.beI(widget);
    }

    // dev.97: Lpf.BBg ends by stroking the Grid lines; in a probe view the dots (and a SubGrid view's frame
    // fill) are drawn right after, below the modules and cables.
    @Hook(target = Lpf.class, method = "BBg(Lcom/bitwig/graphics/ijY;)V", at = At.REPLACE_CALL,
            callOwner = ijY.class, call = "wLf()V", id = "probe-dot-grid")
    public static void gridStroke(ijY g) { ProbeStyle.gridStroke(g); }

    /** dev.73: the canvas belongs to a SubGrid's contents view (its editor's role). */
    private static boolean contentsCanvas(dwF widget) {
        if (!SubGrids.anyEditors()) return false;
        MOm editor = SubGridPins.ancestor(widget, MOm.class);
        if (editor == null) editor = (MOm) widget.Bqk(MOm.class).findFirst().orElse(null);
        SubGrids.Role role = SubGrids.roleOf(editor);
        return role != null && role.contents != null;
    }

    private static boolean recolored(dwF widget, AtomicBoolean seen, String first) {
        try {
            if (!ProbeWindow.recolored(widget)) return false;
            if (seen.compareAndSet(false, true)) MOD.log(first);
            return true;
        } catch (RuntimeException | LinkageError failure) {
            if (COLOR_FAILED.compareAndSet(false, true)) MOD.log("probe color check failed; using Bitwig's colors", failure);
            return false;
        }
    }

    // ---- dev.102: Routing in the Grid's module menu (backlog item 12) ---------------

    @Hook(target = com.bitwig.flt.widget.core.device.Tln.class, method = "IKw()LdYy;", at = At.ENTRY, id = "module-menu-category")
    public static void moduleMenuTabs(@This com.bitwig.flt.widget.core.device.Tln menu) { ModuleMenu.addTab(); }

    @Hook(target = com.bitwig.flt.widget.core.device.Tln.class, method = "fBD()V", at = At.BEFORE_RETURN, id = "module-menu-tiles")
    public static void moduleMenuTiles(@This com.bitwig.flt.widget.core.device.Tln menu) { ModuleMenu.fill(menu); }

    @Hook(target = com.bitwig.flt.widget.core.device.Tln.class, method = "beI(Ljava/lang/String;)V", at = At.BEFORE_RETURN, id = "module-menu-chosen")
    public static void moduleMenuChosen(@This com.bitwig.flt.widget.core.device.Tln menu, @Arg(0) String category) { ModuleMenu.chosen(menu, category); }

    // dev.126: Bitwig lays out a Grid editor's children at the top-left of their cell (Lpf.iL_, through the final
    // dwF.sCA(long, long)); a port tag then goes back to the middle of its cell
    @Hook(target = Lpf.class, method = "iL_()V", at = At.BEFORE_RETURN, id = "tag-centre-after-layout")
    public static void afterChildLayout(@This Lpf editor) { Harnesses.centreTags(editor); }

    // ---- per-view scroll and zoom ------------------------------------------------------------
    // KSR reads its scroll position and zoom from the Grid's shared view state (WjQ byf/Bqk/ymo), bound
    // once when the view is built (YEs.kwH) and again by the zoom buttons. A probe view gets its own.

    @Hook(target = KSR.class, method = "ccv()Lcom/bitwig/ramona/core/fph;", at = At.WRAP_RETURN, allReturns = true, id = "probe-own-scroll-x")
    public static fph scrollX(@Return fph shared, @This KSR view) {
        uWn own = ownView(view);
        return own == null ? shared : own.byf();
    }

    @Hook(target = KSR.class, method = "mYH()Lcom/bitwig/ramona/core/fph;", at = At.WRAP_RETURN, allReturns = true, id = "probe-own-scroll-y")
    public static fph scrollY(@Return fph shared, @This KSR view) {
        uWn own = ownView(view);
        return own == null ? shared : own.Bqk();
    }

    @Hook(target = KSR.class, method = "Bqd()Lcom/bitwig/ramona/core/qAF;", at = At.WRAP_RETURN, allReturns = true, id = "probe-own-zoom")
    public static qAF zoom(@Return qAF shared, @This KSR view) {
        uWn own = ownView(view);
        return own == null ? shared : own.ymo();
    }

    /** Builds a probe panel; Grid views of {@code grid} created meanwhile get their own scroll and zoom. */
    static <T> T building(qVP grid, Supplier<T> build) {
        BUILDING.set(grid);
        try { return build.get(); } finally { BUILDING.remove(); }
    }

    private static uWn ownView(KSR view) {
        try {
            synchronized (OWN_VIEW) {
                uWn own = OWN_VIEW.get(view);
                if (own != null) return own;
                qVP grid = BUILDING.get();
                if (grid == null || view.iEE() != grid) return null; // the view's Grid (EKq.iEE)
                own = uWn.af(); // standalone view state: in no project, so not saved and not in Undo
                WjQ shared = grid.LYs();
                if (shared != null) { // open where the stock view is
                    own.byf().setLongValue(shared.byf().getLongValue());
                    own.Bqk().setLongValue(shared.Bqk().getLongValue());
                    own.ymo().setDoubleValue(shared.ymo().getDoubleValue());
                }
                OWN_VIEW.put(view, own);
                MOD.log("probe Grid view " + describe(view) + " has its own scroll/zoom " + describe(own));
                return own;
            }
        } catch (RuntimeException | LinkageError failure) {
            if (VIEW_FAILED.compareAndSet(false, true)) MOD.log("own scroll/zoom failed; the probe follows the stock view", failure);
            return null;
        }
    }

    static boolean hasOwnView(KSR view) { synchronized (OWN_VIEW) { return OWN_VIEW.containsKey(view); } }

    /** The probe view's own scroll/zoom state, or null. */
    static uWn own(KSR view) { synchronized (OWN_VIEW) { return OWN_VIEW.get(view); } }

    static String viewState(List<KSR> views) {
        synchronized (OWN_VIEW) {
            for (KSR view : views) {
                uWn own = OWN_VIEW.get(view);
                if (own != null) return String.format("own view x=%d y=%d zoom=%.2f", own.byf().getLongValue(), own.Bqk().getLongValue(), own.ymo().getDoubleValue());
            }
        }
        return "shared view";
    }

    static void forget(List<KSR> views) { synchronized (OWN_VIEW) { for (KSR view : views) OWN_VIEW.remove(view); } }

    // ---- SubGrid (S1): per-editor module filter and block paint, implemented in SubGrids -------

    // MOm.Gef(qVP) binds a Grid editor to its Grid; note which editor for the filter below.
    @Hook(target = MOm.class, method = "Gef(LqVP;)V", at = At.ENTRY, id = "subgrid-editor-bind")
    public static void subgridBind(@This MOm editor) { SubGrids.binding(editor); }

    // Its first dvf.beI(cxg) sets the source of the editor's module widgets; probe editors get a filtered one.
    @Hook(target = MOm.class, method = "Gef(LqVP;)V", at = At.REPLACE_CALL,
            callOwner = dvf.class, call = "beI(Lcxg;)V", occurrence = 1, id = "subgrid-editor-filter")
    public static void subgridFilter(dvf widgets, cxg source) { SubGrids.moduleSource(widgets, source); }

    // ---- SubGrid (S2): hidden members, pins and wires, implemented in SubGridPins ----------------
    // Adapted from the Virtual SubGrid experiment (sg-ui-001 dev.9). Every hook falls back to
    // Bitwig's own call outside a projected probe editor.

    private static final String PORT = "Lcom/bitwig/flt/widget/core/device/fzc;";
    private static final String GRAPHICS = "Lcom/bitwig/graphics/ijY;";
    private static final String CABLE = "beI(" + GRAPHICS + PORT + PORT + "Z)V";

    // Member module widgets of a SubGrid are not painted, not hit and not found by proximity.
    @Hook(target = dwF.class, method = "beI(" + GRAPHICS + "LdwF;Lcom/bitwig/base/geom/Yk;)V", at = At.REPLACE_CALL,
            callOwner = dwF.class, call = "KrW()Z", id = "subgrid-member-paint")
    public static boolean memberPaint(dwF widget) { return widget.KrW() && !SubGridPins.hidden(widget) && !ProbeWindow.veiled(widget.oRH()); }

    @Hook(target = dwF.class, method = "a_(DDI)I", at = At.REPLACE_CALL, callOwner = dwF.class, call = "KrW()Z", id = "subgrid-member-point")
    public static boolean memberPoint(dwF widget) { return widget.KrW() && !SubGridPins.hidden(widget); }

    @Hook(target = epr.class, method = "beI(LdwF;Lcom/bitwig/base/geom/Yk;DDLcom/bitwig/base/geom/DoubleRectangle;LNeU;Lepp;Lepp;Ltwa;)Ljava/lang/Object;",
            at = At.REPLACE_CALL, callOwner = dwF.class, call = "KrW()Z", id = "subgrid-member-proximity")
    public static boolean memberProximity(dwF widget) { return widget.KrW() && !SubGridPins.hidden(widget); }

    // ... and a marquee selection skips them.
    @Hook(target = dWh.class, method = "beI(Lcom/bitwig/base/geom/DoublePoint;)Ljava/util/Set;", at = At.REPLACE_CALL,
            callOwner = dwF.class, call = "beI(Lcom/bitwig/base/geom/Yk;Ljava/lang/Class;ZZZ)Ljava/util/List;", id = "subgrid-member-marquee")
    public static List<?> memberMarquee(dwF root, Yk rectangle, Class<?> type, boolean a, boolean b, boolean c) {
        List<?> found = root.beI(rectangle, type, a, b, c);
        if (type == gIF.class) ProbeSelection.marqueeBlocks(root, rectangle, a, b, c); // dev.224: the box takes probe blocks too
        if (type != gIF.class || found.stream().noneMatch(row -> row instanceof dwF w && SubGridPins.hidden(w))) return found;
        return found.stream().filter(row -> !(row instanceof dwF w) || !SubGridPins.hidden(w)).toList();
    }

    // Cables between two members of a SubGrid are inside it: not painted.
    @Hook(target = fha.class, method = "Anf(" + GRAPHICS + ")V", at = At.REPLACE_CALL, callOwner = fha.class, call = CABLE, id = "subgrid-internal-cable")
    public static void cable(fha canvas, com.bitwig.graphics.ijY g, fzc source, fzc target, boolean flag) {
        if (SubGridPins.internal(canvas, source, target) || ProbeWindow.veiled(canvas)) return; // dev.79: none while a window opens
        if (!Harnesses.cable(canvas, g, source, target, flag)) canvas.beI(g, source, target, flag); // harness stubs or cable style
    }

    // Harness cables and the stubs into origin pins, under the cables (probe canvases only).
    @Hook(target = fha.class, method = "Anf(" + GRAPHICS + ")V", at = At.ENTRY, id = "harness-frame")
    public static void harnessFrame(@This fha canvas, @Arg(0) com.bitwig.graphics.ijY g) { ViewSwitch.graphics = g; Harnesses.frame(canvas, g); }

    // A cable at a member port is drawn to its pin.
    @Hook(target = fha.class, method = CABLE, at = At.REPLACE_CALL, callOwner = fha.class,
            call = "MgQ(" + PORT + ")Lcom/bitwig/base/geom/eKb;", occurrence = 1, id = "subgrid-cable-anchor-1")
    public static eKb cableAnchor1(fha canvas, fzc port) { return Harnesses.anchor(canvas, port); }

    @Hook(target = fha.class, method = CABLE, at = At.REPLACE_CALL, callOwner = fha.class,
            call = "MgQ(" + PORT + ")Lcom/bitwig/base/geom/eKb;", occurrence = 2, id = "subgrid-cable-anchor-2")
    public static eKb cableAnchor2(fha canvas, fzc port) { return Harnesses.anchor(canvas, port); }

    // The cable drag gesture paints its own cable: port to port once it snaps (from the destination
    // pin it was pulled from, dev.53 report), port to pointer otherwise (snapped onto a harness pin).
    @Hook(target = com.bitwig.flt.widget.core.device.H1Q.class, method = "Gef(" + GRAPHICS + ")V", at = At.REPLACE_CALL,
            callOwner = fha.class, call = CABLE, id = "harness-drag-cable")
    public static void dragCable(fha canvas, com.bitwig.graphics.ijY g, fzc from, fzc to, boolean flag) { Harnesses.dragCable(canvas, g, from, to, flag); }

    @Hook(target = com.bitwig.flt.widget.core.device.H1Q.class, method = "Gef(" + GRAPHICS + ")V", at = At.REPLACE_CALL,
            callOwner = fha.class, call = "beI(" + GRAPHICS + PORT + "DDZZ)V", id = "harness-drag-to-pin")
    public static void dragToPoint(fha canvas, com.bitwig.graphics.ijY g, fzc from, double x, double y, boolean a, boolean b) { Harnesses.dragToPoint(canvas, g, from, x, y, a, b); }

    // A cable dragged out of a pin starts at the pin.
    @Hook(target = fha.class, method = "beI(" + GRAPHICS + PORT + "DDZZ)V", at = At.REPLACE_CALL,
            callOwner = epr.class, call = "beI(LdwF;LdwF;)Lcom/bitwig/base/geom/Yk;", id = "subgrid-drag-anchor")
    public static Yk dragAnchor(dwF port, dwF root) { return Harnesses.dragBounds(port, root); }

    // ... and a cable dragged out of an input (from the pointer to the port): an origin pin's stand-in.
    @Hook(target = fha.class, method = "beI(" + GRAPHICS + "DD" + PORT + "ZZ)V", at = At.REPLACE_CALL,
            callOwner = epr.class, call = "beI(LdwF;LdwF;)Lcom/bitwig/base/geom/Yk;", id = "harness-reverse-drag-anchor")
    public static Yk reverseDragAnchor(dwF port, dwF root) { return Harnesses.dragBounds(port, root); }

    // A dropped cable is connected: never to the stand-in input of a drag from an origin pin.
    @Hook(target = com.bitwig.flt.widget.core.device.H1Q.class, method = "Gef(Leqv;)V", at = At.REPLACE_CALL,
            callOwner = bitwig.obf.zjl.class, call = "beI(LtRH;)V", occurrence = 1, id = "harness-commit-1")
    public static void commit1(bitwig.obf.zjl in, bitwig.obf.tRH out) { Harnesses.commit(in, out); }

    // (the second call: a drag that started on an input, as from an origin pin)
    @Hook(target = com.bitwig.flt.widget.core.device.H1Q.class, method = "Gef(Leqv;)V", at = At.REPLACE_CALL,
            callOwner = bitwig.obf.zjl.class, call = "beI(LtRH;)V", occurrence = 2, id = "harness-commit-2")
    public static void commit2(bitwig.obf.zjl in, bitwig.obf.tRH out) { Harnesses.commit(in, out); }

    // Pressing on a pin, and dropping a cable on one, pick the member's original port widget:
    // Bitwig then validates, commits and records the connection in Undo as usual.
    // The click count of a canvas press, for the pick below (a double-click on a harness pin).
    @Hook(target = fha.class, method = "beI(Leqw;DDLeqv;I)Ldtt;", at = At.ENTRY, id = "harness-canvas-clicks")
    public static void canvasClicks(@Arg(3) bitwig.obf.eqv modifiers, @Arg(4) int clicks) {
        Harnesses.CLICKS = clicks;
        if (clicks > 0) { try { ProbeSelection.pressed(modifiers != null && modifiers.sCA(), "canvas"); } catch (RuntimeException | LinkageError ignored) { } } // dev.224; dev.231: Ctrl, as Bitwig adds one module
    }

    // dev.118: every real press reaches a gesture's press event (Bitwig's cable gestures keep dtt's, empty):
    // double-clicks on probe pins are counted there, not on the press queries Bitwig also sends on hover
    @Hook(target = bitwig.obf.dtt.class, method = "beI(LdLf;)V", at = At.ENTRY, id = "probe-real-press")
    public static void realPress(@This bitwig.obf.dtt gesture, @Arg(0) bitwig.obf.dLf press) {
        // dev.232 (user: Ctrl-click on a native module after Ctrl-clicking blocks cleared the blocks): a press on a
        // module is not a canvas press, so its Ctrl was never seen; every real press reaches here with its modifiers
        ProbeSelection.pressed(SubGridPins.shift(press), "gesture");
        Harnesses.realPress(gesture);
    }

    @Hook(target = fha.class, method = "beI(Leqw;DDLeqv;I)Ldtt;", at = At.REPLACE_CALL,
            callOwner = epr.class, call = "beI(LdwF;DDLjava/lang/Class;)Ljava/lang/Object;", id = "subgrid-pick-pin")
    public static Object pickPin(dwF root, double x, double y, Class<?> type) { return Harnesses.pressPick(root, x, y, type); }

    @Hook(target = Ruz.class, method = "beI(LdLk;)V", at = At.REPLACE_CALL,
            callOwner = epr.class, call = "beI(LdwF;DDLjava/lang/Class;)Ljava/lang/Object;", id = "subgrid-drop-pin")
    public static Object dropPin(dwF root, double x, double y, Class<?> type) { Object port = Harnesses.dropPick(root, x, y, type); return SubGridInterface.dropOver(root, x, y) ? null : port; } // dev.73: over a boundary panel slot, no port

    // dev.89 (deferred item 15): a widget's right-click menu. On a member port in a SubGrid contents view, the
    // menu also offers to expose that port on the SubGrid (or to unexpose it), after Bitwig's own entries.
    @Hook(target = dwF.class, method = "jTs(DDLeqv;)LdMt;", at = At.REPLACE_CALL, callOwner = dwF.class,
            call = "beI(LdMt;DDLeqv;)V", id = "port-expose-menu")
    public static void portMenu(dwF widget, bitwig.obf.dMt menu, double x, double y, bitwig.obf.eqv mods) {
        widget.beI(menu, x, y, mods); // Bitwig's own entries
        if (widget instanceof fzc port) SubGridInterface.portMenu(port, menu);
        else if (widget instanceof fha canvas) SubGridInterface.panelMenu(canvas, menu, x, y); // dev.89: a panel row's menu
    }

    // The Grid's own right-click menu on empty space (Insert ...): in a probe view, the harness
    // blocks can be placed there, at the clicked cell.
    @Hook(target = MOm.class, method = "beI(LdMt;DDLeqv;)V", at = At.REPLACE_CALL, callOwner = MOm.class,
            call = "beI(LdMt;II)V", id = "harness-grid-menu")
    public static void gridMenu(MOm editor, bitwig.obf.dMt menu, int column, int row) {
        editor.beI(menu, column, row); // Bitwig's Insert menu
        try {
            qVP grid = editor.QDQ();
            if (grid == null) return;
            menu.Gef("Harness");
            if (Harnesses.blockView(editor)) {
                // In a probe: at the clicked cell (the probe's own layout). dev.120: also in a SubGrid's contents view,
                // where the block belongs to that SubGrid
                int[] cell = {column, row};
                Integer scope = Harnesses.scopeOf(editor);
                menu.beI("Place Harness Origin", () -> Harnesses.place(grid, true, cell, scope));
                menu.beI("Place Harness Destination", () -> Harnesses.place(grid, false, cell, scope));
                menu.Gef("Port Tag"); // dev.70
                menu.beI("Add Port Tag...", () -> Harnesses.placeTag(grid, cell, scope));
                menu.Gef("SubGrid");
                menu.beI("Import Preset as SubGrid...", () -> SubGridImport.choose(editor, grid, editor, cell));
            } else if (SubGrids.roleOf(editor) == null) {
                // In the stock Grid: harness blocks live in the probe's layout, so the block goes to a
                // free spot there and the probe opens docked if none shows this Grid.
                // The probe starts from the Grid's own cells, so the clicked cell is the same place there.
                int[] cell = {column, row};
                menu.beI("Place Harness Origin (in probe)", () -> placeFromStock(editor, grid, true, cell));
                menu.beI("Place Harness Destination (in probe)", () -> placeFromStock(editor, grid, false, cell));
                menu.Gef("Port Tag");
                menu.beI("Add Port Tag... (in probe)", () -> placeTagFromStock(editor, grid, cell));
                menu.Gef("SubGrid");
                menu.beI("Import Preset as SubGrid... (in probe)", () -> importFromStock(editor, grid, cell));
                menu.Gef("Grid View Probe"); // dev.66: open the probe from the Grid itself
                menu.beI("Show Grid View Probe", () -> showFromStock(editor, ProbeWindow.Placement.DOCKED));
                menu.beI("Show Grid View Probe (Floating)", () -> showFromStock(editor, ProbeWindow.Placement.FLOATING));
            }
        } catch (RuntimeException | LinkageError failure) {
            if (MENU_FAILED.compareAndSet(false, true)) MOD.log("Harness: could not add to the Grid menu", failure);
        }
    }
    private static final AtomicBoolean MENU_FAILED = new AtomicBoolean();

    /** Import Preset from the stock Grid's empty-space menu: a probe opens docked if none shows this Grid. */
    private static void importFromStock(MOm stock, qVP grid, int[] cell) {
        try {
            boolean shown = false;
            for (ProbeWindow open : OPEN) shown |= open.grid() == grid && open.projected();
            if (!shown && stock.byf(aCZ.class) instanceof aCZ window) open(window, stock, new SubGrids.Role(grid, null), ProbeWindow.Placement.DOCKED);
            SubGridImport.choose(stock, grid, stock, cell);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("SubGrid import: could not start", failure);
        }
    }


    // ---- view switch (dev.67): a toggle in the corner of every Grid view ---------------------------
    @Hook(target = fha.class, method = "Anf(" + GRAPHICS + ")V", at = At.BEFORE_RETURN, id = "view-switch-paint")
    public static void viewSwitchPaint(@This fha canvas) { ModuleMenu.paintGhost(canvas, ViewSwitch.graphics); if (!ProbeWindow.veiled(canvas)) SubGridInterface.paint(canvas, ViewSwitch.graphics); ViewSwitch.paint(canvas, ViewSwitch.graphics); ViewSwitch.graphics = null; }

    // dev.80: Bitwig's bottom bar starts with the hovered widget's title (dwF.iF_; a port widget fzc gives its
    // port's name: "AUDIO IN  DRAG Create cable  DOUBLE-DRAG Move cable"). Over a SubGrid block pin, the widget
    // there is the cable canvas or the block, which have none: they give the hovered pin's port title.
    // dev.94: the bottom bar on hover is built by dqz.sCA(dwe,DD): the widget it picks under the pointer gives the
    // title (dsh.iF_/iG_), the hover gestures give the hints. Over a SubGrid or harness pin that widget is not
    // the canvas or the block, so the title hook below never applied (dev.93 report: the in-block name shows,
    // the bar does not). The bar's title now comes from the hovered pin's port; Bitwig's hints are kept.
    // dev.95 (deferred item 8): Undo and Redo of probe-only deletes. Bitwig's undo manager (dgR) undoes with
    // mEL() (if dvk(): history.byf(), then history.Bqk()) and redoes with LYs() (BCC(): history.ymo(), then
    // history.scr()). While a probe step is the latest action, these answer for it (ProbeUndo).
    // dvk() (Undo available) = wLf() && history.byf(); BCC() (Redo available) = wLf() && history.ymo()
    @Hook(target = bitwig.obf.dgR.class, method = "dvk()Z", at = At.REPLACE_CALL, callOwner = bitwig.obf.diF.class, call = "byf()Z", id = "probe-undo-available")
    public static boolean undoAvailable(bitwig.obf.diF history) { return history.byf() || ProbeUndo.canUndo(history); }

    @Hook(target = bitwig.obf.dgR.class, method = "BCC()Z", at = At.REPLACE_CALL, callOwner = bitwig.obf.diF.class, call = "ymo()Z", id = "probe-redo-available")
    public static boolean redoAvailable(bitwig.obf.diF history) { return history.ymo() || ProbeUndo.canRedo(history); }

    @Hook(target = bitwig.obf.dgR.class, method = "mEL()V", at = At.REPLACE_CALL, callOwner = bitwig.obf.diF.class, call = "byf()Z", id = "probe-undo-check")
    public static boolean undoCheck(bitwig.obf.diF history) { return history.byf() || ProbeUndo.canUndo(history); }

    @Hook(target = bitwig.obf.dgR.class, method = "mEL()V", at = At.REPLACE_CALL, callOwner = bitwig.obf.diF.class, call = "Bqk()V", id = "probe-undo")
    public static void undo(bitwig.obf.diF history) { SubGrids.undoRan(history); if (!ProbeUndo.undo(history)) history.Bqk(); }

    // dev.141 (user: Undo said "Change"): Bitwig names the next Undo / Redo from its own history (diF.PJ3() / gNZ());
    // while a probe step is next, its own name is shown
    @Hook(target = bitwig.obf.diF.class, method = "PJ3()Ljava/lang/String;", at = At.WRAP_RETURN, allReturns = true, id = "probe-undo-name")
    public static String undoName(@Return String name, @This bitwig.obf.diF history) { return ProbeUndo.name(history, name, false); }

    @Hook(target = bitwig.obf.diF.class, method = "gNZ()Ljava/lang/String;", at = At.WRAP_RETURN, allReturns = true, id = "probe-redo-name")
    public static String redoName(@Return String name, @This bitwig.obf.diF history) { return ProbeUndo.name(history, name, true); }

    @Hook(target = bitwig.obf.dgR.class, method = "LYs()V", at = At.REPLACE_CALL, callOwner = bitwig.obf.diF.class, call = "ymo()Z", id = "probe-redo-check")
    public static boolean redoCheck(bitwig.obf.diF history) { return history.ymo() || ProbeUndo.canRedo(history); }

    @Hook(target = bitwig.obf.dgR.class, method = "LYs()V", at = At.REPLACE_CALL, callOwner = bitwig.obf.diF.class, call = "scr()V", id = "probe-redo")
    public static void redo(bitwig.obf.diF history) { SubGrids.undoRan(history); if (!ProbeUndo.redo(history)) history.scr(); }

    @Hook(target = bitwig.obf.dqz.class, method = "sCA(Ldwe;DD)Ldsg;", at = At.WRAP_RETURN, allReturns = true, id = "pin-bottom-bar")
    public static bitwig.obf.dsg pinBar(@Return bitwig.obf.dsg info) { return SubGridPins.barInfo(info); }

    @Hook(target = dwF.class, method = "iF_()LJW;", at = At.WRAP_RETURN, allReturns = true, id = "probe-pin-title")
    public static bitwig.obf.JW pinTitle(@Return bitwig.obf.JW title, @This dwF widget) {
        if (!(widget instanceof fha) && !(widget instanceof SubGridPins.Block)) return title;
        try {
            fzc port = SubGridPins.hoverPort(widget);
            if (port != null) return port.iF_();
            String harness = Harnesses.hoverTitle(widget); // dev.89: harness pins and port tags
            return harness == null ? title : new ProbeValue(() -> harness, v -> { });
        } catch (RuntimeException | LinkageError failure) { return title; }
    }

    @Hook(target = fha.class, method = "beI(Leqw;DDLeqv;I)Ldtt;", at = At.WRAP_RETURN, allReturns = true, id = "view-switch-press")
    public static bitwig.obf.dtt viewSwitchPress(@Return bitwig.obf.dtt gesture, @This fha canvas, @Arg(0) bitwig.obf.eqw button) {
        bitwig.obf.dtt result = SubGridInterface.press(canvas, ViewSwitch.press(canvas, gesture, button, ViewSwitch.pressX, ViewSwitch.pressY), button, ViewSwitch.pressX, ViewSwitch.pressY, ViewSwitch.pressClicks); // dev.73: boundary panels
        footerProbe(result, ViewSwitch.pressX, ViewSwitch.pressY);
        return result;
    }

    // dev.73 diagnostic (bottom-bar info on SubGrid/harness pins, deferred item 6): the hover texts a gesture
    // offers Bitwig (dtt e_/i_ and the click/drag descriptions), logged when a new combination appears
    // (at most 40 lines), so a native port and a probe pin can be compared in the log.
    private static final java.util.Set<String> FOOTER_SEEN = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static void footerProbe(bitwig.obf.dtt g, double x, double y) {
        if (g == null || FOOTER_SEEN.size() >= 40) return;
        try {
            bitwig.obf.eqv none = null;
            String line = g.getClass().getName() + " | e_=" + g.e_(x, y) + " | i_=" + g.i_(x, y) + " | beI=" + safe(() -> g.beI(x, y, none))
                    + " | unz=" + safe(() -> g.unz(x, y, none)) + " | sCA=" + safe(() -> g.sCA(x, y, none));
            if (FOOTER_SEEN.add(line)) MOD.log("footer probe: " + line);
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            if (FOOTER_SEEN.add("failed " + g.getClass().getName())) MOD.log("footer probe failed for " + g.getClass().getName() + ": " + failure);
        }
    }
    private static String safe(java.util.function.Supplier<String> s) { try { return s.get(); } catch (RuntimeException | LinkageError | AssertionError e) { return "!" + e.getClass().getSimpleName(); } }

    @Hook(target = fha.class, method = "beI(Leqw;DDLeqv;I)Ldtt;", at = At.ENTRY, id = "view-switch-press-at")
    public static void viewSwitchPressAt(@Arg(1) double x, @Arg(2) double y, @Arg(4) int clicks) { ViewSwitch.pressX = x; ViewSwitch.pressY = y; ViewSwitch.pressClicks = clicks; }

    /** View switch, probe side in the stock view: a docked probe of this Grid, unless one is open. */
    static void switchToProbe(MOm stock) {
        qVP grid = stock.QDQ();
        for (ProbeWindow open : OPEN) if (open.grid() == grid && open.projected()) { MOD.log("View switch: a probe of this Grid is already open"); return; }
        MOD.log("View switch: probe view");
        ProbeWindow opened = showFromStock(stock, ProbeWindow.Placement.DOCKED);
        // dev.75: a view switch keeps the stock view's scroll and zoom exactly (copied when the probe's view was
        // built): no centering on the modules (that was the jump), and the view is held while Bitwig settles
        if (opened != null) opened.keepAsOpened();
    }

    /** View switch, stock side in a probe: that probe closes (the stock view stays where it is). */
    static void switchToStock(dwF inProbe) {
        for (ProbeWindow open : new ArrayList<>(OPEN)) if (open.contains(inProbe)) {
            open.shareView(); // dev.75: the stock view takes the probe's scroll and zoom, so modules stay where they were on screen
            MOD.log("View switch: stock view; closing probe " + open.number()); open.sCA(); return;
        }
        MOD.log("View switch: no probe found for this view");
    }

    private static ProbeWindow showFromStock(MOm stock, ProbeWindow.Placement placement) {
        try {
            aCZ window = stock.byf(aCZ.class) instanceof aCZ w ? w : null;
            if (window == null) { MOD.log("No Bitwig project window above this Grid editor"); return null; }
            MOD.log("[" + placement + "] invoked from the Grid's right-click menu");
            return open(window, stock, new SubGrids.Role(stock.QDQ(), null), placement);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not open the Grid view probe", failure);
            return null;
        }
    }

    /** dev.70: Add Port Tag from the stock Grid: placed in the probe's layout, the probe opened if needed. */
    static void placeTagFromStock(MOm stock, qVP grid, int[] cell) {
        try {
            Harnesses.placeTag(grid, cell);
            for (ProbeWindow open : OPEN) if (open.grid() == grid && open.projected()) return;
            aCZ window = stock.byf(aCZ.class) instanceof aCZ w ? w : null;
            if (window != null) open(window, stock, new SubGrids.Role(grid, null), ProbeWindow.Placement.DOCKED);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Port tag: could not place the tag", failure);
        }
    }

    static void placeFromStock(MOm stock, qVP grid, boolean origin, int[] cell) {
        try {
            Harnesses.place(grid, origin, cell);
            for (ProbeWindow open : OPEN) if (open.grid() == grid && open.projected()) return;
            aCZ window = stock.byf(aCZ.class) instanceof aCZ w ? w : null;
            if (window != null) open(window, stock, new SubGrids.Role(grid, null), ProbeWindow.Placement.DOCKED);
            else MOD.log("Harness: placed; open Grid View Probe to see it");
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Harness: could not place the block", failure);
        }
    }

    // The Inspector handles a selection: remembered, so the probe can make it build its panel again
    // when a SubGrid or harness block is selected (ProbeInspector, dev.49 spike).
    @Hook(target = bitwig.obf.aZy.class, method = "beI(LyAn;)V", at = At.ENTRY, id = "inspector-seen")
    public static void inspectorSeen(@This bitwig.obf.aZy inspector, @Arg(0) bitwig.obf.yAn shown) { ProbeInspector.seen(inspector, shown); }

    // A cable drag released over a harness pin: the harness wires it (before Bitwig commits the drag).
    @Hook(target = Ruz.class, method = "beI(LdLg;)V", at = At.ENTRY, id = "harness-cable-release")
    public static void cableRelease(@This Ruz gesture) { SubGridInterface.release(gesture); Harnesses.release(gesture); }

    // ---- docking -----------------------------------------------------------------------------
    // A main window panel shows one docked window at a time: docking another closes the docked
    // windows that allow it (dpW.lb_, true for Bitwig's device windows). Docking a probe keeps
    // them, so the stock Grid window returns when the probe is closed or undocked.

    @Hook(target = baa.class, method = "a_(LdwF;LdpW;)V", at = At.ENTRY, id = "probe-dock-which")
    public static void docking(@Arg(1) dpW window) { dockingProbe = window instanceof ProbeWindow; }

    @Hook(target = baa.class, method = "a_(LdwF;LdpW;)V", at = At.REPLACE_CALL,
            callOwner = dpW.class, call = "lb_()Z", id = "probe-dock-keep")
    public static boolean closesOnDock(dpW docked) {
        try {
            if (dockingProbe && !(docked instanceof ProbeWindow)) {
                MOD.log("kept docked window " + describe(docked) + " under the probe");
                return false;
            }
        } catch (RuntimeException | LinkageError failure) {
            if (DOCK_FAILED.compareAndSet(false, true)) MOD.log("dock check failed; Bitwig's behavior", failure);
        }
        return docked.lb_();
    }

    // ---- actions -----------------------------------------------------------------------------

    static void show(ActionContext context, ProbeWindow.Placement placement) {
        try {
            MOD.log("[" + placement + "] invoked from " + (context.menu() == null ? "Commander/shortcut" : context.menu().id())
                    + "; clicked widget " + describe(context.widget()));
            aCZ window = window(context);
            if (window == null) { MOD.log("No Bitwig project window in the action context; run the action from the main window"); return; }
            MOm stock = stockEditor(context, window);
            if (stock == null) { MOD.log("No open Grid editor found. Show a Poly Grid or FX Grid device's Grid first."); return; }
            open(window, stock, new SubGrids.Role(stock.QDQ(), null), placement);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not open the Grid view probe", failure);
        }
    }

    private static ProbeWindow open(aCZ window, MOm stock, SubGrids.Role role, ProbeWindow.Placement placement) {
        return open(window, stock, role, placement, null);
    }

    private static ProbeWindow open(aCZ window, MOm stock, SubGrids.Role role, ProbeWindow.Placement placement, ProbeWindow.Return back) {
        qVP grid = stock.QDQ();
        ProbeInspector.probeOpened(grid); // the Inspector usually shows this Grid's device now (opened from its menu)
        int number = 1;
        for (ProbeWindow open : OPEN) if (open.grid() == grid) number = Math.max(number, open.number() + 1);
        var probe = new ProbeWindow(window, grid, stock, number, role, back);
        OPEN.add(probe);
        MOD.log("open probe windows: " + OPEN.size() + " (" + number + " for this Grid), view: " + role);
        probe.open(placement);
        return probe;
    }

    /**
     * Create SubGrid: records the selected modules as a SubGrid (presentation only) and opens a docked
     * probe in which they are replaced by one block, and a floating window with the SubGrid's contents.
     */
    static void createSubGrid(ActionContext context) {
        try {
            MOD.log("[Create SubGrid] selection " + describe(context.selection()) + " (" + context.selectionKind() + "); clicked widget " + describe(context.widget()));
            MOm clicked = context.widget() instanceof dwF w && w.byf(MOm.class) instanceof MOm e && e.QDQ() != null ? e : null;
            // Created inside a projected probe: the SubGrid goes there; its timer attaches the block
            // (dev.29: the action context had no project window, and nothing was created).
            for (ProbeWindow open : OPEN)
                if (clicked != null && open.shows(clicked) && open.projected()) {
                    open.holdView(); // Bitwig may scroll when the selection goes into a block: keep the view
                    SubGrids.Group group = SubGrids.create(context, clicked);
                    if (group != null) MOD.log("SubGrid: " + group.name() + " created in probe " + open.number() + " (kept its zoom and scroll)");
                    return;
                }
            aCZ window = window(context);
            if (window == null) { MOD.log("SubGrid: no Bitwig project window in the action context"); return; }
            MOm stock = stockEditor(context, window);
            if (clicked == null) clicked = stock;
            if (clicked == null || stock == null) { MOD.log("SubGrid: no open Grid editor found"); return; }
            SubGrids.Group group = SubGrids.create(context, clicked);
            if (group == null) return;
            // An open projected probe of this Grid shows the new block on its next tick. Opening another
            // one replaced it: its zoom and scroll were reset, and every block was rebuilt (dev.28 report).
            for (ProbeWindow open : OPEN)
                if (open.grid() == group.grid && open.projected()) {
                    MOD.log("SubGrid: " + group.name() + " goes into the open probe " + open.number() + " (kept its zoom and scroll)");
                    return;
                }
            ProbeWindow probe = open(window, stock, new SubGrids.Role(group.grid, null), ProbeWindow.Placement.DOCKED);
            probe.focusOn(group.members); // open where the user was working, at the stock view's zoom
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not create the SubGrid", failure);
        }
    }


    /**
     * Import Preset as SubGrid (device menu): Bitwig's file dialog, then the preset's modules are copied
     * into this Grid and grouped (SubGridImport). A probe is opened, docked, if none shows this Grid.
     */
    static void importPresetAsSubGrid(ActionContext context) {
        try {
            aCZ window = window(context);
            if (window == null) { MOD.log("SubGrid import: no Bitwig project window in the action context"); return; }
            MOm stock = stockEditor(context, window);
            qVP grid = context.device() instanceof com.bitwig.flt.document.core.master.device.sgH device && device.Qnz() != null
                    ? device.Qnz() : stock == null ? null : stock.QDQ();
            if (grid == null || stock == null) { MOD.log("SubGrid import: no Grid found for this action"); return; }
            if (stock.QDQ() != grid) MOD.log("SubGrid import: the open Grid editor shows another Grid; its selection model is used");
            boolean shown = false;
            for (ProbeWindow open : OPEN) shown |= open.grid() == grid && open.projected();
            if (!shown && stock.QDQ() == grid) open(window, stock, new SubGrids.Role(grid, null), ProbeWindow.Placement.DOCKED);
            dwF anchor = context.widget() instanceof dwF w ? w : stock;
            SubGridImport.choose(anchor, grid, stock);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("SubGrid import: could not start", failure);
        }
    }

    // ---- harnesses (view-only cable bundles) and cable styles ------------------------------------

    /** The Grid an action is about: the clicked Grid editor's, else the device's, else the open editor's. */
    static qVP actionGrid(ActionContext context) {
        try {
            if (context.widget() instanceof dwF w && w.byf(MOm.class) instanceof MOm e && e.QDQ() != null) return e.QDQ();
            if (context.device() instanceof com.bitwig.flt.document.core.master.device.sgH d && d.Qnz() != null) return d.Qnz();
            aCZ window = window(context);
            MOm stock = window == null ? null : stockEditor(context, window);
            return stock == null ? null : stock.QDQ();
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /** Harnesses draw in projected probes only: opens one, docked, when none shows this Grid. */
    private static void ensureProbe(ActionContext context, qVP grid) {
        for (ProbeWindow open : OPEN) if (open.grid() == grid && open.projected()) return;
        aCZ window = window(context);
        MOm stock = window == null ? null : stockEditor(context, window);
        if (stock != null && stock.QDQ() == grid) open(window, stock, new SubGrids.Role(grid, null), ProbeWindow.Placement.DOCKED);
        else MOD.log("Harness: no probe shows this Grid; open Grid View Probe to see it");
    }

    /** Place Harness Origin / Destination (device menu): a new block in the probe's view. */
    static void placeHarness(ActionContext context, boolean origin) {
        try {
            qVP grid = actionGrid(context);
            if (grid == null) { MOD.log("Harness: no Grid for this action"); return; }
            Harnesses.place(grid, origin);
            ensureProbe(context, grid);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Harness: could not place the block", failure);
        }
    }

    static void removeHarnesses(ActionContext context) {
        MOD.log("Harness: removed " + Harnesses.removeAll(actionGrid(context)) + " harness block(s) of this Grid (real cables unchanged)");
    }

    static void cableStyle(ActionContext context, Harnesses.CableStyle style) {
        qVP grid = actionGrid(context);
        if (grid == null) { MOD.log("Cable style: no Grid for this action"); return; }
        Harnesses.style(grid, style);
        MOD.log("Cable style: " + style.label + " for this Grid (probe views)");
        ensureProbe(context, grid);
    }

    static void toggleExpandHarnesses(ActionContext context) {
        Harnesses.expanded = !Harnesses.expanded;
        Harnesses.changed();
        MOD.log("Harness: " + (Harnesses.expanded ? "expanded: real cables drawn on their own" : "drawn through their harnesses again"));
    }

    /** The SubGrid whose block was clicked (its members are the selection), or null. */
    static SubGrids.Group selectedGroup(ActionContext context) {
        try { return SubGrids.matching(SubGrids.selectedModules(context.selection())); }
        catch (RuntimeException | LinkageError failure) { return null; }
    }


    /** dev.127: true when a probe window shows this SubGrid's contents now (Open is then not offered). */
    static boolean contentsOpen(SubGrids.Group group) {
        if (group == null) return false;
        try { for (ProbeWindow window : OPEN) if (window.contents() == group) return true; }
        catch (RuntimeException | LinkageError failure) { MOD.log("could not check open views", failure); }
        return false;
    }

    /** Keeps the view of the probe that shows this editor where it is (create / explode). */
    static void holdView(MOm editor) {
        try { for (ProbeWindow window : OPEN) if (window.shows(editor)) window.holdView(); }
        catch (RuntimeException | LinkageError failure) { MOD.log("could not hold the view", failure); }
    }

    /** From the selection menu: rename the SubGrid whose block was clicked (inline, on its title). */
    static void renameSelectedSubGrid(ActionContext context) {
        SubGrids.Group group = selectedGroup(context);
        if (group == null) { MOD.log("SubGrid: the selection is not a SubGrid"); return; }
        try { if (!SubGridPins.rename(group)) MOD.log("SubGrid: " + group.name() + " has no visible block to rename"); }
        catch (RuntimeException | LinkageError failure) { MOD.log("Could not rename " + group.name(), failure); }
    }
    /** From the selection menu: explode the SubGrid whose block was clicked. */
    static void explodeSelectedSubGrid(ActionContext context) {
        SubGrids.Group group = selectedGroup(context);
        if (group == null) { MOD.log("SubGrid: the selection is not a SubGrid"); return; }
        try { SubGridPins.explode(group); } catch (RuntimeException | LinkageError failure) { MOD.log("Could not explode " + group.name(), failure); }
    }

    /** From the selection menu: open the contents view of the SubGrid whose block was clicked. */
    static void openSelectedSubGrid(ActionContext context) {
        SubGrids.Group group = selectedGroup(context);
        if (group == null) { MOD.log("SubGrid: the selection is not a SubGrid"); return; }
        try {
            aCZ window = window(context);
            MOm stock = window == null ? null : stockEditor(context, window);
            if (stock == null) { MOD.log("SubGrid: no open Grid editor found"); return; }
            open(window, stock, new SubGrids.Role(group.grid, group), ProbeWindow.Placement.FLOATING);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not open " + group.name(), failure);
        }
    }
    /** Opens the contents of the Grid's latest SubGrid, floating. */
    static void openSubGrid(ActionContext context) {
        try {
            aCZ window = window(context);
            MOm stock = window == null ? null : stockEditor(context, window);
            if (stock == null) { MOD.log("SubGrid: no open Grid editor found"); return; }
            SubGrids.Group group = SubGrids.latest(stock.QDQ());
            if (group == null) { MOD.log("SubGrid: this Grid has no SubGrid"); return; }
            open(window, stock, new SubGrids.Role(group.grid, group), ProbeWindow.Placement.FLOATING);
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not open the SubGrid", failure);
        }
    }

    /** Forgets the Grid's SubGrids; probes opened afterwards show every module again. */
    static void clearSubGrids(ActionContext context) {
        try {
            aCZ window = window(context);
            MOm stock = window == null ? null : stockEditor(context, window);
            if (stock == null) { MOD.log("SubGrid: no open Grid editor found"); return; }
            // dev.71 (audit GVP-005): through the same path as Remove/Explode, so open probes drop the blocks now
            List<SubGrids.Group> groups = new java.util.ArrayList<>(SubGrids.groupsOf(stock.QDQ()));
            // dev.88 (audit GVP-030): a pending import keeps its Insert/Cancel choice; Remove SubGrids leaves it alone
            int pending = 0;
            for (java.util.Iterator<SubGrids.Group> i = groups.iterator(); i.hasNext(); ) if (i.next().preview) { i.remove(); pending++; }
            for (SubGrids.Group g : groups) SubGridPins.removeGroup(g);
            MOD.log("SubGrid: removed " + groups.size() + " SubGrids of this Grid (presentation only; their modules are shown again)"
                    + (pending > 0 ? "; " + pending + " pending import(s) left for Insert or Cancel" : ""));
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not remove the SubGrids", failure);
        }
    }

    static void closed(ProbeWindow window) { OPEN.remove(window); }


    // Context menu over a SubGrid block: the same menu as for a selected module.
    @Hook(target = dwF.class, method = "gNZ(DDLeqv;)Ldtj;", at = At.REPLACE_CALL, callOwner = epr.class,
            call = "Gef(LdwF;DDLtwa;Ltwa;)LdwF;", id = "subgrid-menu-target")
    public static dwF subgridMenuTarget(dwF root, double x, double y, bitwig.obf.twa descend, bitwig.obf.twa accept) {
        return SubGridPins.menuTarget(root, x, y, descend, accept);
    }

    // Bitwig's inline text field commits a SubGrid rename even if the opening click still counts as a gesture.
    @Hook(target = bitwig.obf.dMz.class, method = "fpX()V", at = At.REPLACE_CALL, callOwner = bitwig.obf.dou.class,
            call = "wGt()Ldtt;", id = "subgrid-rename-commit")
    public static bitwig.obf.dtt subgridRenameCommit(bitwig.obf.dou display) {
        return SubGridPins.renameGesture(display);
    }
    // ---- the probe's own module layout (ViewLayout) -----------------------------------------

    // A document write into a module widget's column/row is swapped for the probe's view cell.
    @Hook(target = dbW.class, method = "unz(I)V", at = At.REPLACE_CALL, callOwner = dbW.class, call = "Anf(I)V", id = "layout-column")
    public static void layoutColumn(dbW widget, int column) { widget.Anf(ViewLayout.column(widget, column)); }

    @Hook(target = dbW.class, method = "Bqk(I)V", at = At.REPLACE_CALL, callOwner = dbW.class, call = "ymo(I)V", id = "layout-row")
    public static void layoutRow(dbW widget, int row) { widget.ymo(ViewLayout.row(widget, row)); }

    // Remembers which editor produced the current drop target.
    // dev.95 (audit: project close): Bitwig disposes a document's undo manager when its project closes
    @Hook(target = bitwig.obf.dgR.class, method = "byf()V", at = At.ENTRY, id = "project-undo-disposed")
    public static void undoDisposed(@This bitwig.obf.dgR manager) { ProjectClose.disposing(manager); }

    // dev.95: a drag gesture clears its hover state (left, cancelled, refused, or just before its drop is applied)
    @Hook(target = bitwig.obf.dKk.class, method = "sCA()V", at = At.ENTRY, id = "drag-cleared")
    public static void dragCleared() { ViewLayout.dragCleared(); }

    // dev.133: the drag events around it: drag over (every pointer step; dKk.beI(dKW)) keeps a view move alive,
    // a drop (dKk.beI(dKY)) puts the modules back at once, before a taken drop places them (as before dev.132)
    // dev.157: the SubGrid Inspector's Grid navigator (guI) shows the members only: its Grid (Nsd.frp, through which
    // it reads modules and extents) is a members-only stand-in for the probe's own navigators; its press gives a click
    // that opens the contents view, and its editor-steering drag and drop gestures are none. Others are untouched.
    @Hook(target = com.bitwig.flt.widget.core.device.Nsd.class, method = "frp()LqVP;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-grid")
    public static bitwig.obf.qVP navigatorGrid(@Return bitwig.obf.qVP grid, @This com.bitwig.flt.widget.core.device.Nsd widget) { return SubGridNavigator.grid(widget, grid); }

    @Hook(target = com.bitwig.flt.widget.core.device.guI.class, method = "Gef(Leqw;DDLeqv;I)Ldtt;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-press")
    public static bitwig.obf.dtt navigatorPress(@Return bitwig.obf.dtt gesture, @This com.bitwig.flt.widget.core.device.guI widget) { return SubGridNavigator.press(widget, gesture); }

    @Hook(target = com.bitwig.flt.widget.core.device.guI.class, method = "beI(DDLeqv;Lcom/bitwig/base/geom/DoubleRectangle;I)Ldwt;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-drag")
    public static bitwig.obf.dwt navigatorDrag(@Return bitwig.obf.dwt gesture, @This com.bitwig.flt.widget.core.device.guI widget) { return (bitwig.obf.dwt) SubGridNavigator.none(widget, gesture); }

    @Hook(target = com.bitwig.flt.widget.core.device.guI.class, method = "beI(DDLepD;)LdKq;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-drop")
    public static bitwig.obf.dKq navigatorDrop(@Return bitwig.obf.dKq target, @This com.bitwig.flt.widget.core.device.guI widget) { return (bitwig.obf.dKq) SubGridNavigator.none(widget, target); }

    // dev.158: the SubGrid navigator's height is fixed (min, preferred and max), from the members' shape.
    @Hook(target = com.bitwig.flt.widget.core.device.guI.class, method = "mM_()Lcom/bitwig/base/geom/uXa;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-min")
    public static com.bitwig.base.geom.uXa navigatorMin(@Return com.bitwig.base.geom.uXa size, @This com.bitwig.flt.widget.core.device.guI widget) { return SubGridNavigator.size(widget, size, 0); }

    @Hook(target = com.bitwig.flt.widget.core.device.guI.class, method = "iI_()Lcom/bitwig/base/geom/uXa;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-preferred")
    public static com.bitwig.base.geom.uXa navigatorPreferred(@Return com.bitwig.base.geom.uXa size, @This com.bitwig.flt.widget.core.device.guI widget) { return SubGridNavigator.size(widget, size, 1); }

    @Hook(target = com.bitwig.flt.widget.core.device.guI.class, method = "nk_()Lcom/bitwig/base/geom/uXa;", at = At.WRAP_RETURN, allReturns = true, id = "subgrid-navigator-max")
    public static com.bitwig.base.geom.uXa navigatorMax(@Return com.bitwig.base.geom.uXa size, @This com.bitwig.flt.widget.core.device.guI widget) { return SubGridNavigator.size(widget, size, 2); }

    // dev.146: a click on a tab of the SubGrid Inspector's Member modulation section (dZv.beI(dZG) switches dZv.sCA,
    // the tab widget). dev.145 crashed Bitwig there: the divider had lost that link. The probe puts it back first.
    @Hook(target = bitwig.obf.dZv.class, method = "beI(LdZG;)V", at = At.ENTRY, id = "member-modulation-tab")
    public static void modulationTab(@This bitwig.obf.dZv divider) { ProbeInspector.tabClicked(divider); }

    @Hook(target = bitwig.obf.dKk.class, method = "beI(LdKW;)Lcom/bitwig/windowing_system/odK;", at = At.ENTRY, id = "drag-over")
    public static void dragOver() { ViewLayout.dragOver(); }

    @Hook(target = bitwig.obf.dKk.class, method = "beI(LdKY;)Lcom/bitwig/windowing_system/odK;", at = At.ENTRY, id = "drag-drop")
    public static void dragDrop() { ViewLayout.dropping(); }

    @Hook(target = MOm.class, method = "beI(Laaq;LdKT;)LOUi;", at = At.WRAP_RETURN, allReturns = true, id = "layout-drop-target")
    public static OUi layoutTarget(@Return OUi target, @This MOm editor, @Arg(0) bitwig.obf.aaq payload) { return ViewLayout.target(editor, target, payload); }

    // dev.89: a module widget answers a drop over it first (insert beside / onto that module, or null to let the
    // editor answer); in a probe view an insert drag always goes to the editor, so park and drag sees every cell
    @Hook(target = gIF.class, method = "beI(Laaq;LdKT;)LOUi;", at = At.WRAP_RETURN, allReturns = true, id = "module-drop-target")
    public static OUi moduleTarget(@Return OUi target, @This gIF widget, @Arg(0) bitwig.obf.aaq payload) { return ViewLayout.moduleTarget(widget, target, payload); }

    // Module drop commit (move, browser insert, copy, paste): translated when it comes from a projected probe.
    @Hook(target = ModuleGridInsertionPoint.class, method = "beI(Lcom/bitwig/flt/document/core/iface/clipboard/module/bNN;LlYN;)Lila;",
            at = At.REPLACE_CALL, callOwner = bNN.class,
            call = "beI(Lcom/bitwig/flt/document/core/iface/clipboard/module/ModuleGridInsertionPoint;LlYN;)Lila;", id = "layout-drop-commit")
    public static ila layoutCommit(bNN payload, ModuleGridInsertionPoint target, lYN context) { return ViewLayout.commit(payload, target, context); }

    /** Opens a SubGrid's contents, floating, from a block in a probe editor (double-click or its menu). */
    static void openContents(MOm editor, SubGrids.Group group) { openContentsWindow(editor, group); }

    /** As above; true when the contents window was opened. A stock editor works too (dev.73: import preview). */
    static boolean openContentsWindow(MOm editor, SubGrids.Group group) {
        try {
            for (ProbeWindow window : OPEN)
                if (window.shows(editor)) { switchView(window, new SubGrids.Role(group.grid, group), window.here()); return true; } // dev.98: in place
            if (editor != null && !ProbeWindow.owns(editor) && editor.byf(aCZ.class) instanceof aCZ owner) { // the stock Grid editor itself
                open(owner, editor, new SubGrids.Role(group.grid, group), ProbeWindow.Placement.FLOATING);
                return true;
            }
            MOD.log("SubGrid: no probe window holds editor " + describe(editor));
        } catch (RuntimeException | LinkageError failure) {
            MOD.log("Could not open " + group.name(), failure);
        }
        return false;
    }

    /**
     * dev.98: the SubGrid view opens in place of the view it was opened from (and Back returns): that window
     * closes and the other view opens in the same place, docked or floating. {@code back} is where Back goes
     * (null: nowhere, as when going back). Bitwig may place a floating window elsewhere.
     */
    static void switchView(ProbeWindow from, SubGrids.Role role, ProbeWindow.Return back) {
        ProbeWindow.Placement placement = from.isDocked() ? ProbeWindow.Placement.DOCKED : ProbeWindow.Placement.FLOATING;
        aCZ owner = from.owner();
        MOm stock = from.stock();
        MOD.log("switching " + (from.contents() == null ? "the probe" : from.contents().name()) + " to " + role + " in place (" + placement + ")");
        from.switching = true; // dev.100: this close is a switch, not the user closing the view
        try { from.FyV(); } catch (RuntimeException | LinkageError failure) { MOD.log("could not close the view being switched from", failure); }
        bitwig.obf.drf.EO().asyncExec(() -> {
            try { open(owner, stock, role, placement, back); }
            catch (RuntimeException | LinkageError failure) { MOD.log("could not open " + role + " in place", failure); }
        });
    }

    /** dev.100: a SubGrid view opened in place was closed: the view it came from opens there again. */
    static void reopen(aCZ owner, MOm stock, ProbeWindow.Return back, ProbeWindow.Placement placement) {
        try {
            for (ProbeWindow w : OPEN) if (w.grid() == stock.QDQ() && w.projected()) return; // a probe of this Grid is open already
            // not while the project closes (its windows close too) or once the stock Grid editor is gone
            if (stock.QDQ() == null || !(stock.QDQ() instanceof com.bitwig.ramona.core.jyE doc && bitwig.obf.dgR.beI(doc) != null) || !stock.TUb()) { MOD.log("SubGrid view closed; the probe is not reopened (the Grid or its project is closing)"); return; }
            open(owner, stock, back.role(), placement, back);
        } catch (RuntimeException | LinkageError failure) { MOD.log("could not reopen the probe", failure); }
    }

    /** dev.160: the SubGrid a SubGrid view's editor shows (null: not a SubGrid view). */
    static SubGrids.Group contentsOf(MOm editor) {
        try { for (ProbeWindow window : OPEN) if (window.shows(editor)) return window.contents(); }
        catch (RuntimeException | LinkageError ignored) { }
        return null;
    }

    /** dev.160: the device's own Grid editor behind a probe window's editor (null: none). */
    static MOm stockOf(MOm editor) {
        try { for (ProbeWindow window : OPEN) if (window.shows(editor)) return window.stock(); }
        catch (RuntimeException | LinkageError ignored) { }
        return null;
    }

    /** dev.161: repaints the SubGrid views showing this SubGrid (their frame and port panels use its colour and name). */
    static void repaintContents(SubGrids.Group group) {
        for (ProbeWindow window : new ArrayList<>(OPEN)) if (window.contents() == group) window.repaintViews();
    }

    /** dev.73: closes the contents windows showing this SubGrid (as their close button). */
    static void closeContents(SubGrids.Group group) {
        for (ProbeWindow window : new ArrayList<>(OPEN)) if (window.contents() == group) {
            try { window.FyV(); } catch (RuntimeException | LinkageError failure) { MOD.log("Could not close the window of " + group.name(), failure); }
        }
    }

    // SubGrids are saved with the project in a side file (SubGridStore): every save of a project tab
    // (Save, Save As, save with collect) ends in this private step, with the tab and the target file.
    @Hook(target = com.bitwig.flt.app.gEH.class, method = "Gef(LaCG;Ljava/io/File;ZZLcom/bitwig/base/async/Pv;)V",
            at = At.ENTRY, id = "subgrid-project-save")
    public static void projectSave(@Arg(0) bitwig.obf.aCG tab, @Arg(1) java.io.File target) { SubGridStore.saving(tab, target); }

    // dev.88 (audit GVP-002.1): a save task Bitwig accepted starts (EnZ.scr, for every task; only project saves
    // are taken). What the entry hook prepared is bound to this task; a save Bitwig refused never gets here.
    @Hook(target = bitwig.obf.EnZ.class, method = "scr()V", at = At.ENTRY, id = "project-save-accepted")
    public static void projectSaveAccepted(@This bitwig.obf.EnZ task) { if (task instanceof com.bitwig.flt.app.y save) SubGridStore.accepted(save, save.ymo); }

    // dev.71 (audit GVP-002): the save task finished; the side file is written only if it succeeded.
    @Hook(target = com.bitwig.flt.app.y.class, method = "Gef()V", at = At.ENTRY, id = "project-saved")
    // dev.88 (live test: first Save and Save As put the side file one folder up): the task's Heb is the file it
    // really wrote, inside the project folder it made from the chosen path (ymo is only the chosen path).
    public static void projectSaved(@This com.bitwig.flt.app.y task) { SubGridStore.saved(task, task.ymo, task.Heb, task.gNZ); }

    // A press on empty Grid space (it starts the marquee selection) deselects the probe blocks. The
    // widget press methods also answer hover queries, so they can't tell a click (dev.49-51).
    @Hook(target = dWh.class, method = "beI(LdLf;)V", at = At.ENTRY, id = "probe-empty-press")
    public static void emptyPress(@This dWh marquee, @Arg(0) bitwig.obf.dLf press) {
        boolean shift = false;
        try { shift = press != null && press.ymo() != null && press.ymo().sCA(); } catch (RuntimeException | LinkageError ignored) { } // dev.231: eqv bit 2 = Ctrl (was Shift, which is Bitwig's range select)
        ProbeSelection.emptyPress(marquee.jR_(), shift);
    }

    // Delete key on a selected probe block (dev.62): Bitwig's command, made to act on the block.
    @Hook(target = bitwig.obf.dog.class, method = "mEL()V", at = At.ENTRY, id = "probe-delete-command")
    public static void command(@This bitwig.obf.dog command) { ProbeSelection.command(command); ProbeWindow.tickSoon(); } // dev.209: a delete is seen at once

    /** The stock Grid editor: the one holding the right-clicked widget, else the first in the window. */
    private static MOm stockEditor(ActionContext context, aCZ window) {
        if (context.widget() instanceof dwF clicked && clicked.byf(MOm.class) instanceof MOm editor
                && !ProbeWindow.owns(editor) && editor.QDQ() != null) return editor;
        for (Object candidate : window.Bqk(MOm.class).toList())
            if (candidate instanceof MOm editor && !ProbeWindow.owns(editor) && editor.QDQ() != null) return editor;
        return null;
    }

    private static aCZ window(ActionContext context) {
        if (!(context.widget() instanceof dwF widget)) return null;
        if (widget instanceof aCZ window) return window;
        if (widget.byf(aCZ.class) instanceof aCZ window) return window;          // ancestor (6.1.4 TMF)
        Object child = widget.Bqk(aCZ.class).findFirst().orElse(null);          // descendant (6.1.4 lYc)
        return child instanceof aCZ window ? window : null;
    }

    static String describe(Object object) {
        return object == null ? "null" : object.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(object));
    }
}
