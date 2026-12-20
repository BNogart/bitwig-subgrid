package bnogart.gridprobe;

import bitwig.obf.SZB; // native color
import bitwig.obf.dLf; // mouse press
import bitwig.obf.dLg; // mouse release
import bitwig.obf.dLk; // mouse drag
import bitwig.obf.dtt; // mouse gesture
import bitwig.obf.dwF; // native widget
import bitwig.obf.eqw; // mouse button
import bitwig.obf.tRH; // native output endpoint
import bitwig.obf.zjl; // native input endpoint; byf() is its connected output
import com.bitwig.flt.document.core.master.device.vQq; // document module: cell x = MgQ(), y = unz()
import com.bitwig.flt.widget.core.device.H1Q; // cable drag: unz = output port, Anf = input port
import com.bitwig.flt.widget.core.device.MOm; // Grid editor
import com.bitwig.flt.widget.core.device.Ruz; // cable drag gesture base
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import com.bitwig.flt.widget.core.device.fzc; // port widget
import com.bitwig.flt.widget.core.device.gIF; // module widget
import com.bitwig.graphics.ijY; // graphics
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * dev.73: the SubGrid boundary interface. In a SubGrid's contents view, an Inputs panel docked to the left
 * edge and an Outputs panel docked to the right edge of the visible area list the member ports published
 * on the SubGrid block: those the user exposed, and those wired across the boundary (automatic).
 * - Exposing creates nothing: the row is the member's own port, and the block's pin hands Bitwig that port,
 *   so Bitwig makes, validates and undoes every cable. A dashed line joins a row to its port ("same port").
 * - Expose: drag a cable from a member port onto the panel's add slot (outputs onto Outputs, inputs onto
 *   Inputs); nothing is connected. Unexpose: double-click the dashed line. Cables are never touched.
 *   A port wired across the boundary cannot be unexposed (dev.95): its row stays while that cable exists.
 * - An exposure ends only when unexposed, or when its module leaves the SubGrid.
 * - The panels are painted on the cable canvas in screen space (as the view switch), so they stay at the
 *   edges while the patch pans and zooms; they take presses inside their own area only.
 */
final class SubGridInterface {
    private SubGridInterface() { }

    static final double W = 150, COLLAPSED = 26, HEADER = 22, ROW = 22, MARGIN = 10, PAGER = 18;
    static final double FRAME_GAP = 3; // dev.99: between the scope frame's side line and a panel (was MARGIN)
    // dev.135: the panels' accent (outline, header, chevrons, pager, Insert button, row-drag marks) is the SubGrid's
    // colour (Inspector), as its frame line; with none picked, the frame's default
    static SZB accent(SubGrids.Group group) {
        SZB c = group == null ? null : ProbeColors.paint(group.colorName);
        return c != null ? c : ProbeStyle.SUBGRID;
    }
    private static volatile SZB ACCENT = ProbeStyle.SUBGRID;
    private static final SZB BODY = new SZB(.169, .169, .169), TEXT = new SZB(.86, .86, .86),
            DIM = new SZB(.55, .55, .55), GREY = new SZB(.5, .5, .5), HOT = new SZB(.95, .95, .95);
    private static final AtomicBoolean FAILED = new AtomicBoolean();

    // ---- model ------------------------------------------------------------------------------------------

    /**
     * Binds exposures to the member ports of an editor (memberPorts: {fzc, endpoint, gIF owner, Boolean
     * output}): drops those whose module left the SubGrid; finds read-back ones by cell, module type and port
     * id (never by position or index alone); an ambiguous one stays unresolved.
     */
    static void resolve(SubGrids.Group group, List<Object[]> memberPorts) {
        synchronized (group.exposures) {
            // dev.206 (the Grid is the truth): each row follows its cable across the boundary from the end that stayed
            GridCables cables = GridCables.of(group.grid);
            boolean restored = false;
            for (SubGrids.Exposure e : group.exposures) if (follow(group, e, cables)) restored = true;
            if (restored) SubGrids.exposureVersion++;
            boolean changed = group.exposures.removeIf(e -> {
                if (!e.resolved() || group.members.contains(e.module)) return false;
                GridProbe.MOD.log("SubGrid interface: " + group.name() + ": " + e.port + " left the interface (its module left the SubGrid)");
                return true;
            });
            // dev.88 (audits GVP-024/025): a bound row keeps its saved description current (cell, type, port id,
            // from the live module, so a save after a native move writes where it is now), and is let go when
            // its module's ports are shown here without its endpoint (replaced or gone): it is then found again
            // by that description, or shows as not found
            Map<Object, java.util.Set<Object>> shown = new java.util.IdentityHashMap<>();
            for (Object[] mp : memberPorts) shown.computeIfAbsent(((gIF) mp[2]).Fhl(), k -> java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>())).add(mp[1]);
            for (SubGrids.Exposure e : group.exposures) {
                if (!e.resolved()) continue;
                Object m = e.module;
                if (m instanceof vQq v) { e.x = v.MgQ(); e.y = v.unz(); }
                String type = SubGridStore.typeOf(m); if (type != null) e.type = type;
                String id = Harnesses.id(e.endpoint); if (id != null) e.port = id;
                java.util.Set<Object> ports = shown.get(m);
                if (ports != null && !ports.contains(e.endpoint)) {
                    GridProbe.MOD.log("SubGrid interface: " + group.name() + ": " + e.port + " is no longer on its module; looking for it again");
                    e.endpoint = null; e.module = null; changed = true;
                }
            }
            for (SubGrids.Exposure e : group.exposures) {
                if (e.resolved() || e.port == null) continue;
                Object found = null, module = null;
                int hits = 0;
                for (Object[] mp : memberPorts) {
                    Object m = ((gIF) mp[2]).Fhl();
                    if ((Boolean) mp[3] != e.output || !(m instanceof vQq v) || v.MgQ() != e.x || v.unz() != e.y) continue;
                    if (e.type != null && !e.type.equals(SubGridStore.typeOf(m))) continue;
                    if (!e.port.equals(Harnesses.id(mp[1]))) continue;
                    if (found != mp[1]) { found = mp[1]; module = m; hits++; }
                }
                if (hits == 1 && !exposed(group, found)) {
                    e.endpoint = found; e.module = module; changed = true;
                    if (e.savedInputs > 0) { // dev.74: did Bitwig drop this channel when the copy went in?
                        int now = 0;
                        for (Object[] mp : memberPorts) if (!(Boolean) mp[3] && ((gIF) mp[2]).Fhl() == module) now++;
                        if (now < e.savedInputs) {
                            e.reset = true;
                            GridProbe.MOD.log("SubGrid interface: " + group.name() + ": " + e.type + " has " + now + " inputs, " + e.savedInputs + " when saved: Bitwig dropped the unplugged channel of "
                                    + e.port + " (it was fed from outside the SubGrid); wiring that row makes a new channel with default settings");
                        }
                    }
                    GridProbe.MOD.log("SubGrid interface: " + group.name() + ": " + e.port + " found again (" + e.type + " at " + e.x + "," + e.y + ")");
                }
            }
            if (changed) SubGrids.exposureVersion++;
        }
    }

    /**
     * dev.206 (GRID-IS-TRUTH-SKETCH.md): a row wired across the boundary is a cable held by both ends. While its port
     * still feeds (or is fed from) outside, its outside ends are read again; when it no longer does, the member port
     * that now holds those outside ends takes the row (Bitwig moved the inside end: an insert on the cable, a delete
     * that reconnects, Undo, Redo, an edit in the stock Grid). With no outside end left, the row stays on its port, as
     * a row exposed by hand. True when the row moved. The caller holds group.exposures.
     */
    static boolean follow(SubGrids.Group group, SubGrids.Exposure e, GridCables cables) {
        Object ep = e.endpoint;
        if (ep == null || e.viaTag || !cables.complete) return false; // dev.213 (audit GVP-042): never on a failed read
        if (e.output) {
            List<Object> now = new ArrayList<>();
            for (Object in : cables.fed(ep)) { Object o = cables.owner(in); if (o != null && !group.members.contains(o)) now.add(in); }
            List<Object> was = e.outside;
            if (was.isEmpty()) { if (!now.isEmpty()) e.outside = List.copyOf(now); return false; }
            // dev.213 (audit GVP-041; the approved sketch): the row follows the member output that now feeds most of
            // the outside inputs it fed, counted in one read; the ones it still feeds vote for staying, and a tie stays.
            // Only a new cable counts as moved (audit GVP-039/040): one that was already there is another branch.
            int stay = 0;
            Map<Object, Integer> votes = new java.util.IdentityHashMap<>();
            List<Object> pending = new ArrayList<>(); // dev.214: moved just now, to a module not placed yet
            for (Object in : was) {
                Object io = cables.owner(in);
                if (io != null && group.members.contains(io)) continue; // dev.214: inside now (a module that joined)
                Object src = cables.feeds(in);
                if (src == ep) { stay++; continue; }
                if (src != null && cables.isNew(in) && !grouped(group.grid, cables.owner(src))) pending.add(in);
                if (src == null || exposedElsewhere(group, e, src) || !cables.isNew(in)) continue;
                Object o = cables.owner(src);
                if (o != null && group.members.contains(o)) votes.merge(src, 1, Integer::sum);
            }
            Object best = null; int most = 0; boolean tie = false;
            for (Map.Entry<Object, Integer> v : votes.entrySet()) {
                if (v.getValue() > most) { best = v.getKey(); most = v.getValue(); tie = false; }
                else if (v.getValue() == most) tie = true;
            }
            if (best == null || tie || most <= stay) {
                if (best != null && (tie || most == stay)) GridProbe.MOD.log("SubGrid interface: " + group.name() + ": the row of " + e.type + " " + e.port
                        + " stays: its outside cables are now split evenly between member outputs");
                // dev.214 (user: with dev.213 the cable did not draw after the insert; log: the Grid-changed tick ran
                // 25 ms before the drop's module joined, saw its input as an outside end and lost the moved cable):
                // outside inputs moved just now to a module in no SubGrid yet are kept until it joins (or for 5 s)
                List<Object> keep = new ArrayList<>(now);
                for (Object in : pending) if (!keep.contains(in)) keep.add(in);
                if (!keep.isEmpty()) e.outside = List.copyOf(keep);
                else if (cables.present(e.module) && best == null) e.outside = List.of(); // no outside end left: an unwired row (kept while its module is gone: Bitwig may reconnect)
                return false;
            }
            List<Object> outs = new ArrayList<>();
            for (Object in : cables.fed(best)) { Object o = cables.owner(in); if (o != null && !group.members.contains(o)) outs.add(in); }
            return move(group, e, best, cables.owner(best), outs);
        }
        Object src = cables.feeds(ep);
        Object so = cables.owner(src);
        if (src != null && so != null && !group.members.contains(so)) {
            // dev.214: fed just now by a module in no SubGrid yet (a drop not joined yet): the old outside end is kept
            // until it joins (or for 5 s), so the row can follow onto it
            if (!e.outside.isEmpty() && e.outside.get(0) != src && cables.isNew(ep) && !grouped(group.grid, so)) return false;
            e.outside = List.of(src); return false;
        }
        List<Object> was = e.outside;
        if (was.isEmpty()) return false;
        Object s = was.get(0);
        Object next = null;
        for (Object in : cables.fed(s)) {
            // dev.213 (audit GVP-040): only an input that got this cable just now takes the row; a sibling already fed
            // by the same output is not where the cable went (the row stays on its port, unwired)
            if (in == ep || exposedElsewhere(group, e, in) || !cables.isNew(in)) continue;
            Object o = cables.owner(in);
            if (o != null && group.members.contains(o)) { next = in; break; }
        }
        if (next == null) { if (cables.present(e.module)) e.outside = List.of(); return false; }
        return move(group, e, next, cables.owner(next), List.of(s));
    }

    /** dev.214: the module is a member of some SubGrid of the Grid. */
    private static boolean grouped(Object grid, Object module) {
        if (module == null || !(grid instanceof bitwig.obf.qVP g)) return false;
        for (SubGrids.Group x : SubGrids.groupsOf(g)) if (x.members.contains(module)) return true;
        return false;
    }

    private static boolean exposedElsewhere(SubGrids.Group group, SubGrids.Exposure self, Object endpoint) {
        for (SubGrids.Exposure x : group.exposures) if (x != self && x.endpoint == endpoint) return true;
        return false;
    }

    private static boolean move(SubGrids.Group group, SubGrids.Exposure e, Object endpoint, Object module, List<Object> outside) {
        String was = e.port, wasType = e.type;
        e.endpoint = endpoint; e.module = module; e.outside = List.copyOf(outside);
        if (module instanceof vQq v) { e.x = v.MgQ(); e.y = v.unz(); }
        String type = SubGridStore.typeOf(module); if (type != null) e.type = type;
        String id = Harnesses.id(endpoint); if (id != null) e.port = id;
        java.util.Set<Object> crossing = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        crossing.addAll(group.crossing); crossing.add(endpoint);
        group.crossing = crossing;
        SubGrids.exposureVersion++;
        GridProbe.MOD.log("SubGrid interface: " + group.name() + ": the row of " + wasType + " " + was + " follows its cable across the boundary onto "
                + e.type + " " + e.port + " (the Grid moved that end)");
        return true;
    }

    private static boolean exposed(SubGrids.Group group, Object endpoint) {
        for (SubGrids.Exposure e : group.exposures) if (e.endpoint == endpoint) return true;
        return false;
    }

    /** A row label: the port id, with the module's name when another member port has the same id. */
    static String label(Object endpoint, Object module, List<Object[]> memberPorts) {
        String id = Harnesses.id(endpoint);
        if (id == null) id = endpoint instanceof tRH ? "out" : "in";
        boolean twice = false;
        if (memberPorts != null) for (Object[] mp : memberPorts)
            if (mp[1] != endpoint && ((gIF) mp[2]).Fhl() != module && id.equals(Harnesses.id(mp[1]))) twice = true;
        String type = SubGridStore.typeOf(module);
        return twice && type != null ? type + ": " + id : id;
    }

    /** Publishes a member port. False (logged) when it is not a member port, or already published. */
    /** dev.89 (deferred item 16): right-click on an Inputs/Outputs row: Locate, Unexpose or Remove. */
    static void panelMenu(fha canvas, bitwig.obf.dMt menu, double x, double y) {
        try {
            Layout layout = LAYOUT.get(canvas);
            if (layout == null || groupOf(canvas) != layout.group() || visible(canvas) == null) return;
            Hit hit = null;
            for (Hit h : layout.hits()) if (h.in(x, y) && h.what().equals("row")) hit = h;
            if (hit == null) return;
            SubGrids.Group group = layout.group();
            SubGrids.Row row = hit.row();
            SubGrids.Exposure e = row.exposure();
            menu.Gef(row.label());
            if (row.endpoint() != null) menu.beI("Locate", () -> { locate(canvas, row); canvas.OCx(); });
            if (pinned(group, e)) menu.beI("Unexpose: " + PINNED, () -> unexpose(group, e)); // only logs why
            else if (e != null && e.resolved()) menu.beI("Unexpose (cables stay)", () -> { unexpose(group, e); canvas.OCx(); });
            else if (e != null) {
                menu.beI("Remove Not-Found Row", () -> { unexpose(group, e); canvas.OCx(); });
                // dev.128 (item 18): ways out for a preset changed outside the probe (or any not-found rows)
                menu.beI("Keep Matching Rows (remove all not found)", () -> { keepMatching(group); canvas.OCx(); });
                menu.beI("Rebuild Interface From Crossing Wires", () -> { rebuild(group, true); canvas.OCx(); });
                menu.beI("Clear Interface", () -> { rebuild(group, false); canvas.OCx(); });
            }
            if (e != null && e.resolved()) { // dev.127 (item 16)
                Hit at = hit;
                menu.beI("Rename Row...", () -> renameRow(canvas, group, e, at));
                if (e.name != null) menu.beI("Reset Name", () -> { setName(group, e, null); canvas.OCx(); });
            }
        } catch (RuntimeException | LinkageError failure) { failed("panel menu", failure); }
    }

    /** dev.128 (item 18): removes every row whose port is not found; the others stay. */
    static void keepMatching(SubGrids.Group group) {
        int n = 0;
        List<SubGrids.Exposure> before = group.exposures();
        synchronized (group.exposures) { for (var it = group.exposures.iterator(); it.hasNext(); ) if (!it.next().resolved()) { it.remove(); n++; } SubGrids.exposureVersion++; }
        List<SubGrids.Exposure> after = group.exposures(); String changed = group.presetChanged; // dev.140
        if (n > 0) ProbeUndo.record(group.grid, "remove not-found rows", () -> { group.exposures(before); group.presetChanged = changed; SubGridPins.repaint(group); },
                () -> { group.exposures(after); group.presetChanged = null; SubGridPins.repaint(group); });
        group.presetChanged = null;
        GridProbe.MOD.log("SubGrid interface: " + group.name() + ": " + n + " not-found row(s) removed; matching rows kept");
        SubGridPins.repaint(group);
    }

    /** dev.128 (item 18): removes every row; with {@code adopt}, the ports wired across the boundary are exposed again. */
    static void rebuild(SubGrids.Group group, boolean adopt) {
        int n;
        synchronized (group.exposures) { n = group.exposures.size(); group.exposures.clear(); SubGrids.exposureVersion++; }
        group.presetChanged = null;
        group.adoptCrossings = adopt;
        GridProbe.MOD.log("SubGrid interface: " + group.name() + ": " + n + " row(s) removed" + (adopt ? "; ports wired across the boundary are exposed again" : "; the interface is empty"));
        SubGridPins.repaint(group);
    }

    /** dev.127 (item 16): the name an exposed port shows on its row and pin: its own, or the port's. */
    static String nameOf(SubGrids.Group group, Object endpoint) {
        if (group == null || endpoint == null) return null;
        for (SubGrids.Exposure e : group.exposures()) if (e.endpoint == endpoint && e.name != null) return e.name;
        return null;
    }

    static void setName(SubGrids.Group group, SubGrids.Exposure e, String name) {
        String before = e.name;
        e.name = name == null || name.isBlank() ? null : name.strip();
        ProbeUndo.value(group.grid, "rename row of " + group.name(), before, e.name, v -> { e.name = v; SubGrids.exposureVersion++; SubGridPins.repaint(group); }); // dev.140
        SubGrids.exposureVersion++;
        GridProbe.MOD.log("SubGrid interface: row " + (before != null ? "\"" + before + "\"" : Harnesses.id(e.endpoint)) + " on " + group.name()
                + (e.name == null ? " back to its port's name" : " renamed to \"" + e.name + "\""));
        SubGridPins.repaint(group);
    }

    /** dev.127 (item 16): Bitwig's inline name field over the row; an empty name goes back to the port's. */
    private static void renameRow(fha canvas, SubGrids.Group group, SubGrids.Exposure e, Hit at) {
        rename(canvas, group, e, at.x(), at.y(), at.w(), at.h());
    }

    /**
     * dev.149: the name field for an exposed port, over any widget: a panel row (contents view), the member's port
     * (its right-click menu, contents view) or the SubGrid block's pin (the block's menu). x, y, w, h in the widget.
     */
    static void rename(dwF over, SubGrids.Group group, SubGrids.Exposure e, double ax, double ay, double aw, double ah) {
        SubGridPins.renaming(true);
        GridProbe.MOD.log("SubGrid interface: rename field opened for " + (e.name != null ? "\"" + e.name + "\"" : e.port) + " on " + group.name()); // dev.149
        try { bitwig.obf.dMz.beI(new bitwig.obf.dMX() {
            @Override public dwF beI() { return over; }
            @Override public java.util.concurrent.CompletionStage Gef() {
                String now = e.name != null ? e.name : label(e.endpoint, e.module, LABELS.get(group));
                return java.util.concurrent.CompletableFuture.completedStage(now == null ? "" : now);
            }
            @Override public void beI(String text) {
                SubGridPins.renaming(false);
                if (text != null) setName(group, e, text);
                else GridProbe.MOD.log("SubGrid interface: rename field closed without a name"); // dev.149
                over.OCx();
            }
            @Override public com.bitwig.base.geom.Yk sCA() {
                return new com.bitwig.base.geom.Yk(Math.round(ax), Math.round(ay), Math.round(Math.max(aw, 110)), Math.round(Math.max(ah, 18)));
            }
        }); } catch (RuntimeException | LinkageError failure) { SubGridPins.renaming(false); failed("rename row", failure); }
    }

    /** dev.89 (deferred item 15): a member port's right-click menu in a contents view: Expose / Unexpose. */
    static void portMenu(fzc port, bitwig.obf.dMt menu) {
        try {
            MOm editor = ViewLayout.editorOf(port);
            SubGrids.Role role = editor == null ? null : SubGrids.roleOf(editor);
            if (role == null || role.contents == null) return;
            SubGrids.Group group = role.contents;
            if (group.preview) return; // an import preview: Insert or Cancel first
            Object endpoint = port.frp();
            gIF owner = SubGridPins.ancestor(port, gIF.class);
            if (owner == null || !group.members.contains(owner.Fhl()) || !(endpoint instanceof tRH || endpoint instanceof zjl)) return;
            SubGrids.Exposure existing = null;
            synchronized (group.exposures) { for (SubGrids.Exposure e : group.exposures) if (e.endpoint == endpoint) existing = e; }
            menu.Gef(group.name());
            if (existing != null) { SubGrids.Exposure e = existing; menu.beI(pinned(group, e) ? "Unexpose from " + group.name() + ": " + PINNED : "Unexpose from " + group.name(), () -> unexpose(group, e));
                if (e.resolved()) { // dev.149 (user): rename where the port is right-clicked too
                    menu.beI("Rename Exposed Port...", () -> rename(port, group, e, 0, 0, 110, 18));
                    if (e.name != null) menu.beI("Reset Exposed Port Name", () -> setName(group, e, null));
                } }
            else menu.beI("Expose on " + group.name(), () -> expose(group, port, null));
        } catch (RuntimeException | LinkageError failure) { failed("port menu", failure); }
    }

    static boolean expose(SubGrids.Group group, fzc port, SubGrids.Exposure rebind) {
        Object endpoint = port.frp();
        gIF owner = SubGridPins.ancestor(port, gIF.class);
        Object module = owner == null ? null : owner.Fhl();
        if (module == null || !group.members.contains(module)) { GridProbe.MOD.log("SubGrid interface: that port is not on a module of " + group.name() + "; nothing exposed"); return false; }
        boolean output = endpoint instanceof tRH;
        if (!output && !(endpoint instanceof zjl)) return false;
        synchronized (group.exposures) {
            if (exposed(group, endpoint)) { GridProbe.MOD.log("SubGrid interface: " + Harnesses.id(endpoint) + " is already exposed on " + group.name()); return false; }
            SubGrids.Exposure e = rebind != null && rebind.output == output && !rebind.resolved() ? rebind : new SubGrids.Exposure(output);
            e.endpoint = endpoint; e.module = module;
            if (module instanceof vQq v) { e.x = v.MgQ(); e.y = v.unz(); }
            e.type = SubGridStore.typeOf(module); e.port = Harnesses.id(endpoint);
            if (e != rebind) group.exposures.add(e);
            group.appendOrder(endpoint); // below the rows already there
            SubGrids.exposureVersion++;
            if (e != rebind) { // dev.140: Undo takes the row away again (cables unchanged), Redo brings it back
                SubGrids.Exposure row = e;
                ProbeUndo.record(group.grid, "expose " + e.port, () -> { synchronized (group.exposures) { group.exposures.remove(row); SubGrids.exposureVersion++; } SubGridPins.repaint(group); },
                        () -> { synchronized (group.exposures) { if (!group.exposures.contains(row)) group.exposures.add(row); SubGrids.exposureVersion++; } SubGridPins.repaint(group); });
            }
        }
        String uuid = "?";
        try { if (module instanceof com.bitwig.flt.document.core.master.device.JDx d) uuid = String.valueOf(d.iFu()); } catch (RuntimeException | LinkageError ignored) { }
        GridProbe.MOD.log("SubGrid interface: " + (rebind != null ? "bound again " : "exposed ") + (output ? "output " : "input ") + Harnesses.id(endpoint)
                + " of " + SubGridStore.typeOf(module) + " on " + group.name() + " (module id " + uuid + ": same id for two modules of one type = a type id)");
        return true;
    }

    /**
     * dev.95 (deferred item 17): a new SubGrid's ports wired across its boundary become exposures, in canvas
     * order, so its interface does not lose a row when such a wire is removed later. Before, they were
     * automatic rows, which go with their cable; only a port exposed by hand stayed.
     */
    static void adopt(fha canvas, SubGrids.Group group, List<Object[]> memberPorts, java.util.Set<Object> crossingIn, java.util.Set<Object> crossingOut) {
        int n = 0;
        List<Object[]> sorted = new ArrayList<>(memberPorts); // top to bottom, then left to right, as the pins were
        Map<Object, long[]> at = new java.util.IdentityHashMap<>();
        for (Object[] mp : sorted) { com.bitwig.base.geom.eKb a = canvas.MgQ((fzc) mp[0]); at.put(mp, a == null ? new long[] { Long.MAX_VALUE, Long.MAX_VALUE } : new long[] { a.Anf(), a.MgQ() }); }
        sorted.sort((a, b) -> { long[] p = at.get(a), q = at.get(b); int y = Long.compare(p[0], q[0]); return y != 0 ? y : Long.compare(p[1], q[1]); });
        synchronized (group.exposures) {
            for (Object[] mp : sorted) {
                boolean output = (Boolean) mp[3];
                Object endpoint = mp[1], module = ((gIF) mp[2]).Fhl();
                if (!(output ? crossingOut : crossingIn).contains(endpoint) || exposed(group, endpoint)) continue;
                SubGrids.Exposure e = new SubGrids.Exposure(output);
                e.endpoint = endpoint; e.module = module;
                if (module instanceof vQq v) { e.x = v.MgQ(); e.y = v.unz(); }
                e.type = SubGridStore.typeOf(module); e.port = Harnesses.id(endpoint);
                group.exposures.add(e);
                n++;
            }
            if (n > 0) SubGrids.exposureVersion++;
        }
        GridProbe.MOD.log("SubGrid interface: " + group.name() + " created: " + n + " port(s) wired across its boundary are now exposed (they stay when their wire is removed)");
    }

    /**
     * dev.95: an exposed port wired across the boundary keeps its row: the block's pin and the outside cable
     * hang on it, so unexposing it would only bring it back as an automatic row that looks the same.
     */
    static boolean pinned(SubGrids.Group group, SubGrids.Exposure e) {
        return e != null && e.resolved() && group.crossing.contains(e.endpoint);
    }
    static final String PINNED = "Wired across the boundary: remove the cable outside first";

    static void unexpose(SubGrids.Group group, SubGrids.Exposure e) {
        if (pinned(group, e)) {
            GridProbe.MOD.log("SubGrid interface: " + e.port + " of " + group.name() + " is wired across the boundary; not unexposed (remove the cable outside the SubGrid first)");
            return;
        }
        int at;
        synchronized (group.exposures) { at = group.exposures.indexOf(e); if (!group.exposures.remove(e)) return; SubGrids.exposureVersion++; }
        int place = at; // dev.140: Undo puts the row back where it was (its name included)
        ProbeUndo.record(group.grid, "unexpose " + e.port, () -> { synchronized (group.exposures) { if (!group.exposures.contains(e)) group.exposures.add(Math.min(place, group.exposures.size()), e); SubGrids.exposureVersion++; } SubGridPins.repaint(group); },
                () -> { synchronized (group.exposures) { group.exposures.remove(e); SubGrids.exposureVersion++; } SubGridPins.repaint(group); });
        GridProbe.MOD.log("SubGrid interface: " + (e.resolved() ? "unexposed " : "removed the not-found row ") + e.port + " of " + group.name() + " (cables unchanged)");
    }

    /** Contents view tick: exposures bound to this editor's member ports (as the projected block does). */
    static void tick(MOm editor, SubGrids.Group group) {
        try {
            List<gIF> modules = new ArrayList<>();
            List<fzc> ports = new ArrayList<>();
            SubGridPins.collect(editor, modules, ports);
            List<Object[]> memberPorts = new ArrayList<>();
            for (fzc w : ports) {
                gIF o = SubGridPins.ancestor(w, gIF.class);
                Object ep = w.frp();
                if (o != null && group.members.contains(o.Fhl()) && (ep instanceof tRH || ep instanceof zjl)) memberPorts.add(new Object[] { w, ep, o, ep instanceof tRH });
            }
            resolve(group, memberPorts);
            LABELS.put(group, memberPorts);
            synchronized (PORTS) { PORTS.put(editor, memberPorts); }
        } catch (RuntimeException | LinkageError failure) { failed("tick", failure); }
    }
    private static final Map<SubGrids.Group, List<Object[]>> LABELS = new WeakHashMap<>(); // labels (the same in every window)
    // dev.88 (audit GVP-023): port widgets per contents editor; geometry is taken only from the canvas's own editor
    private static final Map<MOm, List<Object[]>> PORTS = new WeakHashMap<>();

    static void forget(java.util.Collection<MOm> editors) {
        synchronized (PORTS) { for (MOm e : editors) PORTS.remove(e); }
    }

    /**
     * The rows of one side, in the order they first appeared on the interface (fix: a new exposure goes
     * below the rows already there; the block's pins use the same order); not-found rows last.
     */
    static List<SubGrids.Row> rows(SubGrids.Group group, boolean output) {
        Map<Object, SubGrids.Row> by = new java.util.IdentityHashMap<>();
        List<SubGrids.Row> unresolved = new ArrayList<>();
        List<Object[]> mp = LABELS.get(group);
        for (SubGrids.Exposure e : group.exposures()) {
            if (e.output != output) continue;
            if (!e.resolved()) { unresolved.add(new SubGrids.Row(null, output, e, (e.name != null ? e.name : e.port == null ? "port" : e.port) + (group.presetChanged != null ? " (not found: preset changed)" : " (not found)"), null)); continue; }
            String label = (e.name != null ? e.name : label(e.endpoint, e.module, mp)) + (e.reset && !group.crossing.contains(e.endpoint) ? " (new channel)" : "");
            by.putIfAbsent(e.endpoint, new SubGrids.Row(e.endpoint, output, e, label, e.module));
        }
        for (SubGrids.Row r : group.autoRows) if (r.output() == output) by.putIfAbsent(r.endpoint(), r);
        List<SubGrids.Row> out = new ArrayList<>();
        for (Object ep : group.order()) { SubGrids.Row r = by.remove(ep); if (r != null) out.add(r); }
        for (SubGrids.Exposure e : group.exposures()) { SubGrids.Row r = e.resolved() ? by.remove(e.endpoint) : null; if (r != null) out.add(r); }
        out.addAll(by.values());
        out.addAll(unresolved);
        return out;
    }

    // ---- panels: layout ---------------------------------------------------------------------------------

    private static final class State { boolean inCollapsed, outCollapsed; int inPage, outPage; volatile long inHint, outHint; } // dev.88: hint shown until (ms)
    private static final Map<fha, State> STATE = new WeakHashMap<>();
    private static final long HINT_MS = 3000;

    private record Hit(double x, double y, double w, double h, String what, boolean output, SubGrids.Row row, int page) {
        boolean in(double px, double py) { return px >= x && px <= x + w && py >= y && py <= y + h; }
    }
    private record Link(double[] pts, SubGrids.Exposure exposure) { }
    private record Layout(SubGrids.Group group, List<Hit> hits, List<Link> links) { }
    private static final Map<fha, Layout> LAYOUT = new WeakHashMap<>();

    private static volatile Hit DROP; // during a cable drag: the panel slot or row under the pointer
    private static volatile fha DROP_CANVAS;

    /** The SubGrid whose contents this canvas shows, while it exists; else null. */
    static SubGrids.Group groupOf(fha canvas) {
        MOm editor = (MOm) canvas.Bqk(MOm.class).findFirst().orElse(null);
        SubGrids.Role role = SubGrids.roleOf(editor);
        if (role == null || role.contents == null) return null;
        return SubGrids.all().contains(role.contents) ? role.contents : null; // removed or exploded: no interface
    }

    /** Visible area in canvas coordinates: x, y, width, height. */
    private static double[] visible(fha canvas) {
        bitwig.obf.dVg scroll = SubGridPins.ancestor(canvas, bitwig.obf.dVg.class);
        if (scroll == null || scroll.rtK() < 2 * W + 60) return null;
        com.bitwig.base.geom.eKb p = bitwig.obf.epr.beI(scroll, 0, 0, canvas);
        return new double[] { p.MgQ(), p.Anf(), scroll.rtK(), scroll.cBV() };
    }

    // ---- panels: paint (hook: cable canvas paint, after the cables) ----------------------------------------

    static void paint(fha canvas, ijY g) {
        if (g == null) return;
        try {
            SubGrids.Group group = groupOf(canvas);
            if (group == null) { LAYOUT.remove(canvas); return; }
            ACCENT = accent(group); // dev.135: the panels follow the SubGrid's colour
            double[] v = visible(canvas);
            if (v == null) { LAYOUT.remove(canvas); return; } // dev.88 (audit GVP-029): nothing drawn, nothing to hit
            State st; synchronized (STATE) { st = STATE.computeIfAbsent(canvas, c -> new State()); }
            // fix (2nd): Bitwig sizes a widget's font by that widget's zoom (dou.beI(ehb, w): w.Lna() * size), and
            // the zoom comes from the nearest zoom-carrying ancestor (duV); the scroll view is inside it. The font
            // is taken from the widget just outside the outermost duV, so the text keeps its size at every zoom.
            // fix (3rd, dev.75): the font comes from the canvas's own display (the widget outside the window may
            // have none: the call failed quietly and Bitwig's last, zoomed font stayed), sized for the unzoomed
            // widget, then the size is set explicitly (Cairo setFontSize), so the text cannot follow the Grid zoom
            ProbeStyle.paintFrame(canvas, g, group); // dev.97: the scope frame and its label
            dwF fontOwner = unzoomed(canvas);
            panelFont(canvas, fontOwner, g);
            List<Hit> hits = new ArrayList<>();
            List<Link> links = new ArrayList<>();
            panel(canvas, g, group, v, false, st, hits, links);
            panel(canvas, g, group, v, true, st, hits, links);
            paintRowDrag(canvas, g, hits);
            if (group.preview) previewBar(g, group, v, hits);
            LAYOUT.put(canvas, new Layout(group, hits, links));
        } catch (RuntimeException | LinkageError failure) { failed("paint", failure); }
    }

    private static final AtomicBoolean FONT_LOGGED = new AtomicBoolean(), FONT_FAILED = new AtomicBoolean();
    private static volatile String fontState = "";

    /** The probe view's own Grid zoom (1 = 100 %); 1 when unknown. */
    private static double gridZoom(fha canvas) {
        com.bitwig.flt.widget.core.device.KSR view = SubGridPins.ancestor(canvas, com.bitwig.flt.widget.core.device.KSR.class);
        bitwig.obf.uWn own = view == null ? null : GridProbe.own(view);
        double z = own == null ? 1 : own.ymo().getDoubleValue();
        return z > 0.05 && z < 20 ? z : 1;
    }

    private static final Map<String, com.bitwig.graphics.iiG> FIXED_FONTS = new java.util.HashMap<>();

    /** The zoomed font's face and options, at this size; null (logged once) when Bitwig's font is not as expected. */
    /** dev.97: Bitwig's panel font at a fixed size in px (UI scale applied, Grid zoom not). */
    static void font(fha canvas, ijY g, double px) {
        try {
            bitwig.obf.ehb desc = canvas.MXz().XnJ();
            double size = px * canvas.Lna() / gridZoom(canvas);
            com.bitwig.graphics.iiG zoomed = canvas.kJ_().beI(desc, unzoomed(canvas));
            com.bitwig.graphics.iiG fixed = size > 4 && size < 60 ? fixedFont(canvas, zoomed, size) : null;
            g.beI(fixed != null ? fixed : zoomed);
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            if (FONT_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid interface: frame label font failed; " + failure);
        }
    }

    static com.bitwig.graphics.iiG fixedFont(dwF canvas, com.bitwig.graphics.iiG zoomed, double size) {
        double rounded = Math.round(size * 4) / 4.0;
        try {
            Object face = null, options = null;
            for (java.lang.reflect.Field f : zoomed.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (com.bitwig.graphics.B3U.class.isAssignableFrom(f.getType())) { f.setAccessible(true); face = f.get(zoomed); }
                else if (com.bitwig.graphics.Yk.class.isAssignableFrom(f.getType())) { f.setAccessible(true); options = f.get(zoomed); }
            }
            if (!(face instanceof com.bitwig.graphics.B3U b) || !(options instanceof com.bitwig.graphics.Yk o)) {
                if (FONT_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid interface: panel font: no face/options in " + zoomed.getClass().getName() + "; Bitwig's zoomed font used");
                return null;
            }
            String key = System.identityHashCode(b) + "@" + rounded;
            synchronized (FIXED_FONTS) {
                com.bitwig.graphics.iiG font = FIXED_FONTS.get(key);
                if (font == null) {
                    font = canvas.kJ_().MgQ().sCA().beI(b, rounded, o);
                    FIXED_FONTS.put(key, font);
                    GridProbe.MOD.log(String.format("SubGrid interface: panel font made at %.2f (face %s)", rounded, b.getClass().getSimpleName()));
                }
                return font;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (FONT_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid interface: panel font: could not make a fixed-size font; " + failure);
            return null;
        }
    }

    private static void panelFont(fha canvas, dwF owner, ijY g) {
        double size = 0, zoom = 1;
        try {
            bitwig.obf.ehb desc = canvas.MXz().XnJ();
            // dev.76: during the canvas paint every widget's scale is Grid zoom x UI scale (log: 0.50..2.50 for
            // zoom 0.4..2.0 at 125 %), so the probe's own Grid zoom is divided out: UI scale only
            zoom = gridZoom(canvas);
            size = desc.SQL() * canvas.Lna() / zoom;
            // dev.77: the size is baked into Bitwig's font object (render_commands.Jpp: face, size, options), and
            // Cairo's setFontSize did not change it (dev.76 log: size fixed, text width still followed the zoom).
            // So the same face is asked for a font of the fixed size (VcC.beI(face, size, options), Bitwig's own factory).
            com.bitwig.graphics.iiG zoomed = canvas.kJ_().beI(desc, owner);
            com.bitwig.graphics.iiG fixed = size > 4 && size < 60 ? fixedFont(canvas, zoomed, size) : null;
            g.beI(fixed != null ? fixed : zoomed);
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            if (FONT_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid interface: panel font failed; " + failure);
        }
        // diagnostic: one line per change of the values that could make the text follow the zoom
        String state = String.format("size %.1f, Grid zoom %.2f, canvas scale %.2f, text 'Inputs' %.1f px wide",
                size, zoom, canvas.Lna(), g.beI("Inputs").sCA());
        if (!state.equals(fontState)) { fontState = state; GridProbe.MOD.log("SubGrid interface: panel font: " + state); }
    }

    /** The nearest widget above the canvas that no Grid zoom applies to. */
    private static dwF unzoomed(fha canvas) {
        dwF zoomed = null;
        for (dwF w = canvas; w != null; w = w.oRH()) if (w instanceof bitwig.obf.duV) zoomed = w;
        dwF owner = zoomed != null && zoomed.oRH() != null ? zoomed.oRH() : null;
        if (owner == null) { com.bitwig.flt.widget.core.device.KSR view = SubGridPins.ancestor(canvas, com.bitwig.flt.widget.core.device.KSR.class); owner = view != null && view.oRH() != null ? view.oRH() : canvas; }
        if (FONT_LOGGED.compareAndSet(false, true))
            GridProbe.MOD.log(String.format("SubGrid interface: panel font from %s (scale %.2f; canvas %.2f; zoom carrier %s)",
                    owner.getClass().getSimpleName(), owner.Lna(), canvas.Lna(), zoomed == null ? "none" : zoomed.getClass().getSimpleName()));
        return owner;
    }

    private static void panel(fha canvas, ijY g, SubGrids.Group group, double[] v, boolean output, State st,
                              List<Hit> hits, List<Link> links) {
        boolean collapsed = output ? st.outCollapsed : st.inCollapsed;
        List<SubGrids.Row> rows = rows(group, output);
        int total = rows.size() + 1; // + the add slot
        // dev.97: the panels keep their look, inside the scope frame (the visible area if the frame is too small)
        double[] f = ProbeStyle.frame(canvas);
        if (f == null) f = new double[] { v[0] + MARGIN, v[1] + MARGIN, v[2] - 2 * MARGIN, v[3] - 2 * MARGIN };
        int fit = Math.max(1, (int) ((f[3] - 2 * MARGIN - HEADER - PAGER - 6) / ROW));
        boolean paged = total > fit;
        int pages = paged ? (total + fit - 1) / fit : 1;
        int page = Math.min(output ? st.outPage : st.inPage, pages - 1);
        int from = page * fit, to = Math.min(total, from + fit);
        double w = collapsed ? COLLAPSED : W;
        // dev.78: a collapsed panel keeps its ports and dashed lines (a narrow strip, no names)
        double h = HEADER + (to - from) * ROW + (paged ? PAGER : 0) + 6;
        double x = output ? f[0] + f[2] - FRAME_GAP - w : f[0] + FRAME_GAP; // dev.99: close to the frame line
        double y = f[1] + (f[3] - h) / 2;
        // body: charcoal, thin outline and header in the SubGrid colour (dev.135; was orange)
        g.sCA(x, y, w, h, 4); g.sCA(BODY); g.scr();
        g.BBg(1); g.sCA(x + .5, y + .5, w - 1, h - 1, 4); g.sCA(ACCENT); g.wLf();
        hits.add(new Hit(x, y, w, h, "body", output, null, page));
        String chevron = collapsed ? (output ? "‹" : "›") : (output ? "›" : "‹");
        double cbx = output ? x + 4 : x + w - 18;
        if (collapsed) cbx = x + (w - 14) / 2;
        g.beI(cbx + 3, y + 15, chevron, ACCENT);
        hits.add(new Hit(cbx, y, 16, HEADER, "collapse", output, null, page));
        if (!collapsed) g.beI(output ? x + 22 : x + 8, y + 15, output ? "Outputs" : "Inputs", ACCENT);
        g.BBg(1); g.Gef(x + 1, y + HEADER); g.beI(x + w - 1, y + HEADER); g.sCA(ACCENT.beI(.5f)); g.wLf();
        Hit drop = DROP;
        for (int i = from; i < to; i++) {
            double ry = y + HEADER + 3 + (i - from) * ROW, cy = ry + ROW / 2;
            double mx = collapsed ? x + w / 2 : output ? x + 12 : x + w - 12; // the marker faces the patch
            boolean slot = i == rows.size();
            SubGrids.Row row = slot ? null : rows.get(i);
            boolean hot = drop != null && drop.output == output && (slot ? drop.row == null : drop.row == row);
            hits.add(new Hit(x, ry, w, ROW, slot ? "slot" : "row", output, row, page));
            if (slot) {
                g.BBg(hot ? 2 : 1.25); g.beI(new double[] { 2, 2 }, 0);
                g.Gef(mx, cy, 4); g.sCA(hot ? HOT : GREY); g.wLf(); g.beI(new double[0], 0);
                // dev.88 (audit GVP-031): a click on the slot shows how to expose, in the panel, for a few seconds
                long hint = output ? st.outHint : st.inHint;
                boolean hinting = System.currentTimeMillis() < hint;
                if (!collapsed) text(g, output ? x + 22 : x + 8, cy + 4, hinting ? (output ? "Drag a member output here" : "Drag a member input here") : output ? "Expose output…" : "Expose input…", hinting ? TEXT : DIM, w - 30);
                continue;
            }
            SubGrids.Exposure e = row.exposure();
            fzc port = row.endpoint() == null ? null : widget(canvas, row.endpoint());
            boolean wired = row.endpoint() != null && wired(canvas, group, row.endpoint());
            // dev.88 (audit GVP-031): an exposed port has its signal colour, unwired too (fainter); dashed grey is
            // kept for the empty slot and not-found rows
            SZB color = port == null ? GREY : wired ? port.Gak() : port.Gak().beI(.55f);
            g.BBg(hot ? 2 : 1.25);
            if (e != null && !e.resolved()) { g.beI(new double[] { 2, 2 }, 0); g.Gef(mx, cy, 4); g.sCA(GREY); g.wLf(); g.beI(new double[0], 0); }
            else {
                g.Gef(mx, cy, 4); g.sCA(BODY); g.scr();
                g.Gef(mx, cy, 4); g.sCA(color); g.wLf();
                if (output) { g.Gef(mx, cy, 1.6); g.sCA(color); g.scr(); }
            }
            String label = row.label() + (row.automatic() ? " (auto)" : "");
            if (!collapsed) text(g, output ? x + 22 : x + 8, cy + 4, label, e != null && !e.resolved() ? DIM : TEXT, w - 30);
            // the "same port" line to the member's port; dev.148 (user): solid when the port is fully connected (a
            // cable crosses the boundary), dashed when it is exposed but not connected through
            if (port != null) {
                double[] p = e != null && e.viaNumber > 0 ? Harnesses.viaPin(canvas, group.grid, e.viaTag, e.viaNumber, row.endpoint()) : null; // dev.122
                if (p == null) p = Harnesses.point(canvas, port);
                if (p != null) {
                    double k = Math.max(Math.abs(p[0] - mx) * .4, 30);
                    double c1x = output ? mx - k : mx + k, c2x = output ? p[0] + k : p[0] - k;
                    g.BBg(1.5); if (!wired) g.beI(new double[] { 5, 4 }, 0);
                    g.Gef(mx, cy); g.beI(c1x, cy, c2x, p[1], p[0], p[1]); g.sCA(wired ? color : GREY); g.wLf();
                    g.beI(new double[0], 0);
                    if (e != null) links.add(new Link(sample(mx, cy, c1x, cy, c2x, p[1], p[0], p[1]), e));
                }
            }
        }
        if (paged) { // page arrows
            double py = y + h - PAGER;
            if (collapsed) { // two arrows side by side, no page count
                g.beI(x + 2, py + 13, "▲", page > 0 ? ACCENT : DIM);
                g.beI(x + w - 12, py + 13, "▼", page < pages - 1 ? ACCENT : DIM);
                hits.add(new Hit(x, py, w / 2, PAGER, "up", output, null, page));
                hits.add(new Hit(x + w / 2, py, w / 2, PAGER, "down", output, null, page));
            } else {
                g.beI(x + 10, py + 13, "▲", page > 0 ? ACCENT : DIM);
                g.beI(x + w / 2 - 12, py + 13, (page + 1) + "/" + pages, DIM);
                g.beI(x + w - 20, py + 13, "▼", page < pages - 1 ? ACCENT : DIM);
                hits.add(new Hit(x, py, w / 3, PAGER, "up", output, null, page));
                hits.add(new Hit(x + w * 2 / 3, py, w / 3, PAGER, "down", output, null, page));
            }
        }
    }

    /**
     * dev.73: an imported preset in preview: Insert or Cancel, at the top of the visible area.
     * dev.139: with option A's checkbox ("Bring N device modulators") and the modulations not kept as a note that
     * opens a list under the bar (click the note again, Insert or Cancel to close it).
     */
    private static void previewBar(ijY g, SubGrids.Group group, double[] v, List<Hit> hits) {
        int n = group.members.size();
        String label = "Preview: \u201c" + group.name() + "\u201d (" + n + (n == 1 ? " module)" : " modules)");
        ModulatorImport.Plan plan = group.modulatorPlan;
        int bring = plan == null ? 0 : plan.modulators();
        String box = bring == 0 ? "" : (group.bringModulators ? "\u2611 " : "\u2610 ") + "Bring " + bring + (bring == 1 ? " device modulator" : " device modulators");
        List<CrossingModulation.Item> items = group.importModulation;
        long lost = items.stream().filter(i -> i.kind() != CrossingModulation.Kind.DEVICE_MODULATOR || !group.bringModulators || bring == 0).count();
        String note = lost == 0 ? "" : lost + (lost == 1 ? " modulation won't be kept " : " modulations won't be kept ") + (group.showLost ? "\u25B4" : "\u25BE");
        double bxw = box.isEmpty() ? 0 : g.beI(box).sCA() + 14, nw = note.isEmpty() ? 0 : g.beI(note).sCA() + 14;
        double bw = 70, gap = 8, tw = g.beI(label).sCA(), w = tw + bxw + nw + 2 * bw + 4 * gap + 8, h = 28;
        double x = v[0] + (v[2] - w) / 2, y = v[1] + MARGIN;
        g.sCA(x, y, w, h, 4); g.sCA(BODY); g.scr();
        g.BBg(1); g.sCA(x + .5, y + .5, w - 1, h - 1, 4); g.sCA(ACCENT); g.wLf();
        g.beI(x + gap + 4, y + 18, label, TEXT);
        double px = x + gap + 4 + tw + 14;
        hits.add(new Hit(x, y, w, h, "body", false, null, 0));
        if (!box.isEmpty()) { g.beI(px, y + 18, box, group.bringModulators ? ACCENT : DIM); hits.add(new Hit(px - 4, y + 2, bxw, h - 4, "bring", false, null, 0)); px += bxw; }
        if (!note.isEmpty()) { g.beI(px, y + 18, note, ProbeStyle.AMBER); hits.add(new Hit(px - 4, y + 2, nw, h - 4, "lost", false, null, 0)); }
        double ix = x + tw + bxw + nw + 2 * gap + 4 + 14, cx = ix + bw + gap, by = y + 4, bh = h - 8;
        g.sCA(ix, by, bw, bh, 3); g.sCA(ACCENT); g.scr();
        g.beI(ix + (bw - g.beI("Insert").sCA()) / 2, by + 14, "Insert", BODY);
        g.BBg(1); g.sCA(cx + .5, by + .5, bw - 1, bh - 1, 3); g.sCA(GREY); g.wLf();
        g.beI(cx + (bw - g.beI("Cancel").sCA()) / 2, by + 14, "Cancel", TEXT);
        hits.add(new Hit(ix, by, bw, bh, "insert", false, null, 0));
        hits.add(new Hit(cx, by, bw, bh, "cancel", false, null, 0));
        if (group.showLost && !items.isEmpty()) lostList(g, group, items, x, y + h + 4, Math.max(w, 360), hits);
    }

    /** dev.139: under the preview bar, each modulation the preset could not bring and what to do about it. */
    private static void lostList(ijY g, SubGrids.Group group, List<CrossingModulation.Item> items, double x, double y, double w, List<Hit> hits) {
        double line = 16, h = 10 + items.size() * 2 * line + 4;
        g.sCA(x, y, w, h, 4); g.sCA(BODY); g.scr();
        g.BBg(1); g.sCA(x + .5, y + .5, w - 1, h - 1, 4); g.sCA(ACCENT.beI(.6f)); g.wLf();
        double ty = y + 6 + 12;
        for (CrossingModulation.Item i : items) {
            boolean brought = i.kind() == CrossingModulation.Kind.DEVICE_MODULATOR && group.bringModulators && group.modulatorPlan != null && group.modulatorPlan.modulators() > 0;
            text(g, x + 12, ty, i.text(), TEXT, w - 24);
            text(g, x + 24, ty + line, brought ? "comes with \u201cBring device modulators\u201d" : i.kind() == CrossingModulation.Kind.DEVICE_MODULATOR
                    ? "turn on \u201cBring device modulators\u201d to keep it" : i.kind().advice, brought ? ACCENT : ProbeStyle.AMBER, w - 36);
            ty += 2 * line;
        }
        hits.add(new Hit(x, y, w, h, "body", false, null, 0));
    }

    private static void text(ijY g, double x, double y, String s, SZB c, double max) {
        double tw = g.beI(s).sCA();
        while (tw > max && s.length() > 2) { s = s.substring(0, s.length() - 2) + "…"; tw = g.beI(s).sCA(); }
        g.beI(x, y, s, c);
    }

    private static double[] sample(double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3) {
        double[] out = new double[34];
        for (int i = 0; i <= 16; i++) {
            double t = i / 16.0, u = 1 - t;
            out[2 * i] = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3;
            out[2 * i + 1] = u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3;
        }
        return out;
    }

    private static fzc widget(fha canvas, Object endpoint) {
        // fix: inputs are not in the canvas registry; the member port widgets found by the tick come first
        MOm editor = ViewLayout.editorOf(canvas);
        if (editor == null) editor = (MOm) canvas.Bqk(MOm.class).findFirst().orElse(null);
        List<Object[]> ports;
        synchronized (PORTS) { ports = editor == null ? null : PORTS.get(editor); }
        if (ports != null) for (Object[] mp : ports)
            if (mp[1] == endpoint && mp[0] instanceof fzc f && f.KrW() && ViewLayout.editorOf(f) == editor) return f;
        Object w = canvas.unz.get(endpoint);
        if (!(w instanceof fzc)) w = canvas.Anf.get(endpoint);
        return w instanceof fzc f ? f : null;
    }

    /** Wired across the boundary: an input fed from outside the SubGrid, or a crossing the block found. */
    private static boolean wired(fha canvas, SubGrids.Group group, Object endpoint) {
        if (endpoint instanceof zjl in) {
            tRH src = in.byf();
            if (src == null) return false;
            fzc w = widget(canvas, src); // a member's output has a widget in the contents view; an outside one has none
            gIF o = w == null ? null : SubGridPins.ancestor(w, gIF.class);
            if (o == null || !group.members.contains(o.Fhl())) return true;
        }
        if (endpoint instanceof tRH) { // dev.206: from the Grid's cables, not the block's last count
            GridCables cables = GridCables.cached(group.grid); // dev.217: drawing never reads the Grid
            for (Object in : cables.fed(endpoint)) { Object o = cables.owner(in); if (o != null && !group.members.contains(o)) return true; }
        }
        return group.crossing.contains(endpoint);
    }

    // ---- panels: presses (hook: cable canvas press, returned gesture) --------------------------------------

    static dtt press(fha canvas, dtt gesture, eqw button, double x, double y, int clicks) {
        try {
            if (!eqw.beI.equals(button)) return gesture;
            Layout layout = LAYOUT.get(canvas);
            if (layout == null || groupOf(canvas) != layout.group()) return gesture;
            if (visible(canvas) == null) { LAYOUT.remove(canvas); return gesture; } // dev.88 (audit GVP-029): panels hidden since the last paint
            Press held = HELD; // dev.100: a row is held: the pointer moves it, and the same gesture stays
            if (held != null && System.currentTimeMillis() - HELD_AT > 30_000) { HELD = null; held = null; } // a release never came
            if (held != null && held.canvas == canvas && held.group == layout.group()) { held.dragTo(y, "pointer queries"); return held; }
            Hit hit = null;
            for (Hit h : layout.hits()) if (h.in(x, y) && (hit == null || !h.what().equals("body"))) hit = h;
            if (hit != null) return new Press(canvas, layout.group(), hit, clicks);
            // fix: Bitwig asks for the gesture on pointer moves (clicks 0) and uses it for the next press, so a
            // double-click is told by the press itself (dLe.Gef(): its click count), not by this query
            for (Link l : layout.links()) if (near(l.pts(), x, y, 6)) return new Unexpose(canvas, layout.group(), l.exposure());
        } catch (RuntimeException | LinkageError failure) { failed("press", failure); }
        return gesture;
    }

    /**
     * The press's click count. dev.75: Bitwig's count (dLe.Gef()) missed some double-clicks (log: two presses
     * 130 ms apart both counted as single), so a second press on the same target within DOUBLE_MS counts too.
     */
    private static final long DOUBLE_MS = 450;
    private static volatile long lastPressAt;
    private static volatile Object lastPressTarget;
    private static int clicks(dLf press, Object target) {
        int bitwig = 1;
        try { bitwig = press.Gef(); } catch (RuntimeException | LinkageError e) { }
        long now = System.currentTimeMillis();
        boolean again = target != null && target.equals(lastPressTarget) && now - lastPressAt <= DOUBLE_MS;
        lastPressTarget = again ? null : target; // a third press starts over
        lastPressAt = now;
        return again ? Math.max(2, bitwig) : bitwig;
    }

    private static boolean near(double[] pts, double x, double y, double d) {
        for (int i = 0; i + 3 < pts.length; i += 2) {
            double ax = pts[i], ay = pts[i + 1], bx = pts[i + 2], by = pts[i + 3];
            double dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / len));
            if (Math.hypot(x - (ax + t * dx), y - (ay + t * dy)) <= d) return true;
        }
        return false;
    }

    /** A press on a panel (asked on hover too, so it acts only in the real press). */
    private static final class Press extends dtt {
        private final fha canvas; private final SubGrids.Group group; private final Hit hit; private final int clicks;
        Press(fha canvas, SubGrids.Group group, Hit hit, int clicks) { this.canvas = canvas; this.group = group; this.hit = hit; this.clicks = clicks; }

        // dev.89 (deferred item 6/7): Bitwig's bottom bar reads a hovered gesture's title (e_), description (i_),
        // click (beI) and drag (sCA) texts; the hover query with one click already made gives the double-click.
        @Override public String e_(double x, double y) {
            return switch (hit.what()) {
                case "row" -> hit.row().label();
                case "insert", "cancel", "body", "lost", "bring" -> group.preview ? "Import preview" : (hit.output() ? "Outputs" : "Inputs");
                default -> hit.output() ? "Outputs" : "Inputs";
            };
        }
        @Override public String i_(double x, double y) {
            return switch (hit.what()) {
                case "row" -> hit.row().automatic() ? "Wired across the boundary of " + group.name()
                        : hit.row().exposure() != null && !hit.row().exposure().resolved() ? "Exposed port not found"
                        : pinned(group, hit.row().exposure()) ? "Exposed port of " + group.name() + ", wired across its boundary" : "Exposed port of " + group.name();
                case "slot" -> "Drag a member " + (hit.output() ? "output" : "input") + " here to expose it";
                default -> group.name() + " interface";
            };
        }
        @Override public String beI(double x, double y, bitwig.obf.eqv mods) {
            boolean second = clicks >= 1;
            return switch (hit.what()) {
                case "collapse" -> second ? null : (hit.output() ? "Collapse or expand Outputs" : "Collapse or expand Inputs");
                case "up" -> second ? null : "Previous page";
                case "down" -> second ? null : "Next page";
                case "insert" -> second ? null : "Insert the import";
                case "cancel" -> second ? null : "Cancel the import";
                case "lost" -> second ? null : "Show or hide the modulations not kept";
                case "bring" -> second ? null : "Bring the preset's device modulators with Insert, or not";
                case "slot" -> second ? null : "Show how to expose";
                case "row" -> { // dev.150 (user): the bottom bar tells about Ctrl+click (Bitwig asks with the keys held)
                    SubGrids.Exposure e = hit.row().exposure();
                    boolean renamable = e != null && e.resolved();
                    boolean ctrl = false;
                    try { ctrl = mods != null && mods.scr(); } catch (RuntimeException | LinkageError ignored) { }
                    if (second) yield pinned(group, e) ? PINNED : e != null ? "Unexpose (cables stay)" : null;
                    if (ctrl) yield renamable ? "Rename the exposed port" : null;
                    yield e != null && !e.resolved() ? null : renamable ? "Locate the port (Ctrl+click: rename)" : "Locate the port";
                }
                default -> null;
            };
        }

        // dev.99 (item 22): a row with a port can be dragged to a new place in its panel
        private boolean draggable() { return hit.what().equals("row") && hit.row().endpoint() != null && !group.preview; }
        @Override public boolean jD_() { return draggable(); }
        @Override public String sCA(double x, double y, bitwig.obf.eqv mods) { return draggable() ? "Reorder" : null; }
        private boolean dragged, locatePending;

        @Override public void beI(dLk drag) {
            super.beI(drag);
            if (!draggable()) return;
            dragTo(drag.dvk(), "drag events");
        }

        /**
         * dev.100: the pointer while the row is held. dev.99 used only Bitwig's drag events (beI(dLk)), which a
         * gesture picked by the cable canvas never got (log: every drag ended as a click, "located"). Bitwig
         * keeps asking the canvas for a gesture while the button is down; press() passes those positions here.
         */
        void dragTo(double y, String source) {
            try {
                if (!dragged && Math.abs(y - (hit.y() + hit.h() / 2)) < ROW / 3) return; // not yet a drag
                if (!dragged) GridProbe.MOD.log(String.format("SubGrid interface: dragging %s (pointer from %s; y %.0f, row at %.0f..%.0f)", hit.row().label(), source, y, hit.y(), hit.y() + hit.h()));
                ROW_DRAGGED = true;
                dragged = true;
                Layout layout = LAYOUT.get(canvas);
                if (layout == null) return;
                List<Hit> rows = new ArrayList<>();
                for (Hit h : layout.hits()) if (h.output() == hit.output() && h.what().equals("row") && h.row().endpoint() != null) rows.add(h);
                if (rows.isEmpty()) return;
                int index = 0; // the gap before rows[index]
                for (Hit h : rows) if (y > h.y() + h.h() / 2) index++;
                double gapY = index < rows.size() ? rows.get(index).y() : rows.get(rows.size() - 1).y() + rows.get(rows.size() - 1).h();
                RowDrag before = ROW_DRAG;
                ROW_DRAG = new RowDrag(canvas, hit, rows, index, gapY);
                if (before == null || before.index() != index) canvas.OCx();
            } catch (RuntimeException | LinkageError failure) { failed("row drag", failure); }
        }

        @Override public void beI(dLg release) { super.beI(release); finish("release"); }
        @Override public void unz() { super.unz(); finish("end"); } // gesture over: released or cancelled

        /**
         * dev.101: the drop. dev.100 log: drag events came ("dragging ... (pointer from drag events)") but the
         * release still located the row: the drag state was this object's, and the release or end that came
         * went to another Press of the same row (Bitwig picks a gesture per pointer query), or the end came
         * first and cleared it. The drag is now shared (ROW_DRAG, ROW_DRAGGED): whichever comes first drops
         * the row; a click locates only when no drag happened (or was just dropped).
         */
        private void finish(String how) {
            if (HELD == this) HELD = null;
            RowDrag d = ROW_DRAG;
            boolean wasDrag = dragged || (ROW_DRAGGED && d != null && d.canvas() == canvas);
            if (wasDrag) {
                ROW_DRAG = null; ROW_DRAGGED = false;
                if (d != null && d.canvas() == canvas) {
                    LAST_DROP_AT = System.currentTimeMillis();
                    GridProbe.MOD.log("SubGrid interface: row dropped (" + how + ")");
                    bitwig.obf.drf.EO().asyncExec(() -> { dropRow(group, d); canvas.OCx(); });
                }
            } else if (locatePending && how.equals("release") && System.currentTimeMillis() - LAST_DROP_AT > 1000) {
                bitwig.obf.drf.EO().asyncExec(() -> locate(canvas, hit.row())); // a click, not a drag: Locate
            }
            locatePending = false;
            dragged = false;
        }

        @Override public void beI(dLf press) {
            super.beI(press);
            // dev.149 (user): Ctrl+click (Cmd on a Mac: eqv.scr(), Bitwig's shortcut key) on an exposed row renames it
            boolean ctrl = false;
            try { ctrl = press.ymo() != null && press.ymo().scr(); } catch (RuntimeException | LinkageError ignored) { }
            if (ctrl && hit.what().equals("row") && hit.row().exposure() != null) {
                SubGrids.Exposure e = hit.row().exposure();
                if (HELD == this) HELD = null;
                if (!e.resolved()) GridProbe.MOD.log("SubGrid interface: Ctrl+click on " + e.port + ": not found, so it cannot be renamed");
                else bitwig.obf.drf.EO().asyncExec(() -> renameRow(canvas, group, e, hit));
                return;
            }
            if (ctrl && hit.what().equals("row")) GridProbe.MOD.log("SubGrid interface: " + hit.row().label() + " is automatic (wired across the boundary); expose it to rename it");
            int n = Math.max(clicks, clicks(press, hit.row() != null ? (hit.row().exposure() != null ? (Object) hit.row().exposure() : hit.row().endpoint()) : hit.what() + hit.output()));
            if (draggable() && n < 2) { locatePending = true; HELD = this; HELD_AT = System.currentTimeMillis(); } // dev.100: held now, before any pointer query
            bitwig.obf.drf.EO().asyncExec(() -> {
                try {
                    State st; synchronized (STATE) { st = STATE.computeIfAbsent(canvas, c -> new State()); }
                    switch (hit.what()) {
                        case "collapse" -> { if (hit.output()) st.outCollapsed = !st.outCollapsed; else st.inCollapsed = !st.inCollapsed; }
                        case "up" -> { if (hit.output()) st.outPage = Math.max(0, hit.page() - 1); else st.inPage = Math.max(0, hit.page() - 1); }
                        case "down" -> { if (hit.output()) st.outPage = hit.page() + 1; else st.inPage = hit.page() + 1; }
                        case "insert" -> { group.showLost = false; SubGridImport.insert(group); }
                        case "cancel" -> { group.showLost = false; SubGridImport.cancel(group, "Cancel"); }
                        case "lost" -> { group.showLost = !group.showLost; canvas.OCx(); } // dev.139
                        case "bring" -> { group.bringModulators = !group.bringModulators; canvas.OCx(); // dev.139
                            GridProbe.MOD.log("SubGrid import: bring device modulators " + (group.bringModulators ? "on" : "off")); }
                        case "slot" -> {
                            long until = System.currentTimeMillis() + HINT_MS;
                            if (hit.output()) st.outHint = until; else st.inHint = until;
                            java.util.concurrent.CompletableFuture.delayedExecutor(HINT_MS + 50, java.util.concurrent.TimeUnit.MILLISECONDS)
                                    .execute(() -> bitwig.obf.drf.EO().asyncExec(canvas::OCx)); // the hint goes
                            GridProbe.MOD.log("SubGrid interface: drag a cable from a member " + (hit.output() ? "output" : "input") + " onto this slot to expose it");
                        }
                        case "row" -> {
                            SubGrids.Exposure e = hit.row().exposure();
                            if (n >= 2 && e != null) unexpose(group, e); // double-click: the row (and its dashed line) goes; cables stay
                            else if (n >= 2) GridProbe.MOD.log("SubGrid interface: " + hit.row().label() + " is automatic (wired across the boundary): it goes when that cable is removed");
                            else if (e != null && !e.resolved()) GridProbe.MOD.log("SubGrid interface: " + e.port + " was not found; drag a member port onto this row to bind it again, or double-click it to remove it");
                            else if (draggable()) { } // dev.99: Locate on release, unless the row was dragged (set below)
                            else locate(canvas, hit.row());
                        }
                        default -> { }
                    }
                    canvas.OCx();
                } catch (RuntimeException | LinkageError failure) { failed("panel press", failure); }
            });
        }
    }

    // ---- dev.99 (item 22): reorder rows by drag and drop -------------------------------------------------

    private record RowDrag(fha canvas, Hit from, List<Hit> rows, int index, double gapY) { }
    private static volatile RowDrag ROW_DRAG;
    private static volatile Press HELD; // dev.100: the row pressed and not yet released
    private static volatile long HELD_AT;
    private static volatile boolean ROW_DRAGGED; // dev.101: a row drag is under way (shared by every Press)
    private static volatile long LAST_DROP_AT;

    /** While a row is dragged: the row is outlined and a line in the SubGrid colour marks where it goes. */
    private static void paintRowDrag(fha canvas, ijY g, List<Hit> hits) {
        RowDrag d = ROW_DRAG;
        if (d == null || d.canvas() != canvas) return;
        Hit from = d.from();
        g.BBg(1); g.sCA(from.x() + 2.5, from.y() + .5, from.w() - 5, from.h() - 1, 3); g.sCA(ACCENT.beI(.6f)); g.wLf();
        g.BBg(2); g.Gef(from.x() + 6, d.gapY()); g.beI(from.x() + from.w() - 6, d.gapY()); g.sCA(ACCENT); g.wLf();
    }

    /** The dragged row takes its new place among the rows shown in its panel (this page). */
    private static void dropRow(SubGrids.Group group, RowDrag d) {
        List<Object> sequence = new ArrayList<>();
        Object moved = d.from().row().endpoint();
        int at = d.index();
        for (int i = 0; i < d.rows().size(); i++) {
            if (i == at) sequence.add(moved);
            Object e = d.rows().get(i).row().endpoint();
            if (e != moved) sequence.add(e);
        }
        if (at >= d.rows().size()) sequence.add(moved);
        List<Object> before = new ArrayList<>();
        for (Hit h : d.rows()) before.add(h.row().endpoint());
        if (before.equals(sequence)) { GridProbe.MOD.log("SubGrid interface: " + d.from().row().label() + " dropped where it was (gap " + at + ")"); return; }
        List<Object> orderBefore = group.order(); List<SubGrids.Exposure> rowsBefore = group.exposures(); // dev.140
        group.reorder(sequence);
        List<Object> orderAfter = group.order(); List<SubGrids.Exposure> rowsAfter = group.exposures();
        ProbeUndo.record(group.grid, "reorder rows of " + group.name(), () -> { group.order(orderBefore); group.exposures(rowsBefore); SubGridPins.repaint(group); },
                () -> { group.order(orderAfter); group.exposures(rowsAfter); SubGridPins.repaint(group); });
        GridProbe.MOD.log("SubGrid interface: " + d.from().row().label() + " moved to place " + (sequence.indexOf(moved) + 1) + " of " + (d.from().output() ? "Outputs" : "Inputs") + " in " + group.name());
    }

    /** Double-click on a dashed line: the port is no longer exposed (its cables stay). */
    private static final class Unexpose extends dtt {
        private final fha canvas; private final SubGrids.Group group; private final SubGrids.Exposure exposure;
        Unexpose(fha canvas, SubGrids.Group group, SubGrids.Exposure exposure) { this.canvas = canvas; this.group = group; this.exposure = exposure; }
        private final boolean second = ViewSwitch.pressClicks >= 1; // dev.89: the hover query for the second click
        @Override public String e_(double x, double y) { return exposure.port == null ? "Exposed port" : exposure.port; }
        @Override public String i_(double x, double y) { return "Same port: the row and its member port in " + group.name(); }
        @Override public String beI(double x, double y, bitwig.obf.eqv mods) { return second ? (pinned(group, exposure) ? PINNED : "Unexpose (cables stay)") : null; }
        @Override public void beI(dLf press) {
            super.beI(press);
            if (clicks(press, exposure) < 2) return; // a single click on the line does nothing
            bitwig.obf.drf.EO().asyncExec(() -> { unexpose(group, exposure); canvas.OCx(); });
        }
    }

    /** Locate: the row's module is selected and, when off screen, scrolled into view (never moved). */
    private static void locate(fha canvas, SubGrids.Row row) {
        fzc port = widget(canvas, row.endpoint());
        gIF owner = port == null ? null : SubGridPins.ancestor(port, gIF.class);
        MOm editor = (MOm) canvas.Bqk(MOm.class).findFirst().orElse(null);
        if (owner == null || editor == null) return;
        try { editor.ckt().Gef(new ArrayList<Object>(List.of(owner.Fhl()))); } catch (RuntimeException | LinkageError ignored) { }
        ProbeWindow.reveal(editor, owner);
        GridProbe.MOD.log("SubGrid interface: located " + row.label());
    }

    // ---- expose by dropping a cable on a panel (hooks: drop pick, release) ---------------------------------

    /** During a cable drag: over a panel's add slot or a not-found row, no port is picked there. */
    static boolean dropOver(dwF root, double x, double y) {
        if (!(root instanceof fha canvas)) return false;
        Hit before = DROP, now = null;
        boolean overPanel = false;
        Layout layout = LAYOUT.get(canvas);
        if (layout != null && groupOf(canvas) == layout.group() && visible(canvas) != null)
            for (Hit h : layout.hits()) {
                if (!h.in(x, y)) continue;
                overPanel = true; // dev.88 (audit GVP-029): the whole panel is opaque to cable drops
                if (h.what().equals("slot") || (h.what().equals("row") && h.row().exposure() != null && !h.row().exposure().resolved())) now = h;
            }
        if (now == null && before != null && DROP_CANVAS == canvas) { DROP = null; canvas.OCx(); }
        if (now != null) { if (before != now) canvas.OCx(); DROP = now; DROP_CANVAS = canvas; return true; }
        return overPanel;
    }

    /** Hook: a cable drag is released; over a slot, its member port is exposed and no cable is made. */
    static void release(Ruz gesture) {
        Hit h = DROP; fha canvas = DROP_CANVAS;
        DROP = null; DROP_CANVAS = null;
        if (h == null || canvas == null || !(gesture instanceof H1Q drag)) return;
        try {
            SubGrids.Group group = groupOf(canvas);
            if (group == null) return; // the SubGrid went during the drag
            fzc from = drag.unz, to = drag.Anf;
            fzc port = h.output() ? (to == null ? from : null) : (from == null ? to : null);
            if (port == null || (port.frp() instanceof tRH) != h.output()) {
                GridProbe.MOD.log("SubGrid interface: " + (h.output() ? "Outputs takes a member output" : "Inputs takes a member input") + "; nothing exposed");
                return;
            }
            boolean done = expose(group, port, h.row() == null ? null : h.row().exposure());
            // dev.122: dragged from a receiver tag or a destination output: the row's line starts at that pin
            Harnesses.Node via = h.output() ? Harnesses.via(from) : null;
            if (done && via != null) {
                Object endpoint = port.frp();
                if (via.tag && !via.decided) Harnesses.makeReceiver(via); // dev.123: an unwired tag of a sent name becomes its receiver
                for (SubGrids.Exposure e : group.exposures()) if (e.endpoint == endpoint) { e.viaTag = via.tag; e.viaNumber = via.number; }
                GridProbe.MOD.log("SubGrid interface: " + Harnesses.id(endpoint) + " exposed through " + via.describe());
            } else if (done && h.output()) GridProbe.MOD.log("SubGrid interface: exposed from " + Harnesses.describe(from) + " (drag not from a tag or destination; last picked: " + Harnesses.viaNote() + ")");
            canvas.OCx();
        } catch (RuntimeException | LinkageError failure) { failed("release", failure); }
    }

    // ---- presets: the interface travels with a SubGrid saved as a preset ----------------------------------

    /**
     * Writes the SubGrid's interface rows (exposed and wired across, in their order) next to a preset saved
     * from it ({@code <preset>.bwpreset.pge.json}): each port by its module's cell relative to the top-left
     * member (the import places the copy by that module), module type and port id. The .bwpreset itself is
     * Bitwig's and stays unchanged; without this file a preset imports with an empty interface.
     */
    /**
     * dev.88 (audit GVP-026): the interface rows as they are when the device is captured, so the side file
     * describes the same moment as the preset (they were read after the asynchronous write before).
     */
    static com.google.gson.JsonArray presetRows(SubGrids.Group group) {
        try {
            int[] anchor = anchor(group.members);
            if (anchor == null) return null;
            com.google.gson.JsonArray rows = new com.google.gson.JsonArray();
            for (boolean output : new boolean[] { false, true })
                for (SubGrids.Row r : rows(group, output)) {
                    Object m = r.module();
                    if (r.endpoint() == null || !(m instanceof com.bitwig.flt.document.core.master.device.ZFS z)) continue;
                    String port = Harnesses.id(r.endpoint());
                    if (port == null) continue;
                    com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                    o.addProperty("output", output);
                    o.addProperty("dx", z.MgQ() - anchor[0]); o.addProperty("dy", z.unz() - anchor[1]);
                    String type = SubGridStore.typeOf(m);
                    if (type != null) o.addProperty("type", type);
                    o.addProperty("port", port);
                    if (r.exposure() != null && r.exposure().name != null) o.addProperty("name", r.exposure().name); // dev.127
                    // dev.74: an input fed from outside: its module's input count, so the import can tell when Bitwig
                    // dropped that unplugged channel (it does so when the copy is inserted, not when the preset is saved)
                    Integer inputs = group.inputCounts.get(m);
                    if (!output && inputs != null && group.crossing.contains(r.endpoint())) o.addProperty("inputs", inputs);
                    rows.add(o);
                }
            return rows;
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid interface: could not read the interface for the preset", failure);
            return null;
        }
    }

    /** dev.128 (item 18): the interface rows and the SubGrid's modules (cells from the same anchor), or null. */
    static com.google.gson.JsonObject presetSide(SubGrids.Group group) {
        com.google.gson.JsonArray rows = presetRows(group);
        int[] anchor = anchor(group.members);
        if (rows == null || anchor == null) return null;
        com.google.gson.JsonObject side = new com.google.gson.JsonObject();
        side.add("interface", rows);
        side.add("modules", GridMatch.write(group.members, anchor[0], anchor[1], GridCables.of(group.grid)));
        return side;
    }

    static void writePreset(com.google.gson.JsonObject side, java.io.File preset) {
        com.google.gson.JsonArray rows = side == null ? null : side.getAsJsonArray("interface");
        if (rows == null) { GridProbe.MOD.log("SubGrid interface: no interface rows were read at capture; the preset is saved without them"); return; }
        try {
            com.google.gson.JsonObject root = new com.google.gson.JsonObject();
            root.addProperty("pge", "subgrid-interface"); root.addProperty("version", 1);
            root.add("interface", rows);
            root.add("modules", side.get("modules")); // dev.128
            if (side.has("modulation")) root.add("modulation", side.get("modulation")); // dev.138
            java.nio.file.Path file = sideFile(preset);
            java.nio.file.Files.writeString(file, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(root), java.nio.charset.StandardCharsets.UTF_8);
            GridProbe.MOD.log("SubGrid interface: " + rows.size() + " interface row(s) saved with the preset in " + file.getFileName());
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid interface: could not save the interface with the preset (the preset is saved)", failure);
        }
    }

    /** Imported preset: its saved interface rows become exposures of the new SubGrid, bound when shown. */
    static void readPreset(java.io.File preset, SubGrids.Group group) {
        java.nio.file.Path side = sideFile(preset);
        if (!java.nio.file.Files.isRegularFile(side)) return;
        try {
            if (!(com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(side, java.nio.charset.StandardCharsets.UTF_8)) instanceof com.google.gson.JsonObject root)
                    || !(root.get("interface") instanceof com.google.gson.JsonArray rows)) return;
            group.importModulation = CrossingModulation.fromJson(root.get("modulation")); // dev.138 (B3)
            if (!group.importModulation.isEmpty()) GridProbe.MOD.log("SubGrid import: " + group.name() + ": " + CrossingModulation.describe(group.importModulation));
            int[] anchor = anchor(group.members);
            if (anchor == null) return;
            // dev.128 (item 18): a preset edited and saved again outside the probe: saved cells to where its modules are now
            GridMatch.Result moved = GridMatch.NONE;
            if (root.has("modules")) {
                moved = GridMatch.match(GridMatch.read(root.get("modules")), GridMatch.now(group.members, anchor[0], anchor[1], GridCables.of(group.grid)));
                if (moved.changed()) {
                    group.presetChanged = moved.summary();
                    GridProbe.MOD.log("SubGrid interface: " + side.getFileName() + ": the preset " + moved.summary()
                            + "; rows not found can be removed, rebuilt from crossing wires or cleared from a row's menu");
                }
            } else GridProbe.MOD.log("SubGrid interface: " + side.getFileName() + " has no module list (saved before dev.128): a change made outside the probe cannot be noticed");
            int n = 0;
            synchronized (group.exposures) {
                for (com.google.gson.JsonElement el : rows) {
                    if (!(el instanceof com.google.gson.JsonObject o) || !o.has("port")) continue;
                    SubGrids.Exposure e = new SubGrids.Exposure(o.get("output").getAsBoolean());
                    int[] at = moved.at(o.get("dx").getAsInt(), o.get("dy").getAsInt()); // dev.128
                    e.x = anchor[0] + at[0]; e.y = anchor[1] + at[1];
                    e.type = o.has("type") ? o.get("type").getAsString() : null;
                    e.port = o.get("port").getAsString();
                    e.savedInputs = o.has("inputs") ? o.get("inputs").getAsInt() : 0;
                    e.name = o.has("name") ? o.get("name").getAsString() : null; // dev.127
                    group.exposures.add(e); n++;
                }
                SubGrids.exposureVersion++;
            }
            GridProbe.MOD.log("SubGrid interface: " + n + " interface row(s) read from " + side.getFileName());
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid interface: could not read " + side.getFileName() + "; the SubGrid has an empty interface", failure);
        }
    }

    private static java.nio.file.Path sideFile(java.io.File preset) { return preset.toPath().resolveSibling(preset.getName() + ".pge.json"); }

    /** The native cell of the top-left module (by row, then column), as the import anchors the copy. */
    private static int[] anchor(java.util.Collection<Object> modules) {
        int[] best = null;
        for (Object m : modules)
            if (m instanceof com.bitwig.flt.document.core.master.device.ZFS z && (best == null || z.unz() < best[1] || (z.unz() == best[1] && z.MgQ() < best[0])))
                best = new int[] { z.MgQ(), z.unz() };
        return best;
    }

    static void failed(String what, Throwable failure) {
        if (FAILED.compareAndSet(false, true)) GridProbe.MOD.log("SubGrid interface: " + what + " failed (logged once)", failure);
    }
}
