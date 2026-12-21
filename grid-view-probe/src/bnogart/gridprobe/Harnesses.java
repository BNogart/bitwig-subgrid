package bnogart.gridprobe;

import bitwig.obf.Cwp; // input endpoint base: beI() is its port id
import bitwig.obf.SZB; // native color
import bitwig.obf.dLg; // mouse release
import bitwig.obf.dLf; // mouse press
import bitwig.obf.dLk; // mouse drag
import bitwig.obf.dMt; // context menu builder
import bitwig.obf.dtt; // mouse gesture
import bitwig.obf.dwF; // native widget
import bitwig.obf.epr; // widget geometry helpers
import bitwig.obf.eqv; // modifiers
import bitwig.obf.eqw; // mouse button
import bitwig.obf.lIl; // Grid item model
import bitwig.obf.qVP; // Grid editor model; Gef(String) begins a transaction, mEL() commits it
import bitwig.obf.sVW; // output endpoint base: mYH() is its port id
import bitwig.obf.tRH; // native output endpoint
import bitwig.obf.zjl; // native input endpoint; byf() is its connected output, beI(tRH) connects
import com.bitwig.base.geom.DoublePoint;
import com.bitwig.base.geom.Dr3;
import com.bitwig.base.geom.Yk;
import com.bitwig.base.geom.eKb;
import com.bitwig.base.geom.uXa;
import com.bitwig.flt.document.core.master.device.ZFS; // document module: view cell via ViewLayout.cell
import com.bitwig.flt.document.core.master.device.vQq; // document module: native cell x = MgQ(), y = unz()
import com.bitwig.flt.widget.core.device.B3U; // Grid child placed by cell
import com.bitwig.flt.widget.core.device.H1Q; // cable drag: unz = output port, Anf = input port
import com.bitwig.flt.widget.core.device.MOm; // Grid editor
import com.bitwig.flt.widget.core.device.Ruz; // cable drag base; MgQ is its canvas
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import com.bitwig.flt.widget.core.device.fzc; // Grid port widget
import com.bitwig.flt.widget.core.device.gIF; // Grid module widget
import com.bitwig.graphics.ijY;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Harnesses (dev.45 design, 2026-12-14): an origin block and a destination block joined by one
 * harness cable, drawn in projected probes only.
 * - Origin: one input pin per channel on its left, plus a dormant pin below them; dropping a cable
 *   from a module output on the dormant pin adds a channel. A harness port on its right.
 * - Destination: a harness port on its left; once a harness cable joins it to an origin, one output
 *   pin per origin channel on its right (mirrored). An output pin is a ring in its colour; its centre fills once wired (dev.115).
 * - Wiring a destination output to a module input makes the real Grid cable from the channel's
 *   source to that input. Bitwig makes it: a press on the pin starts Bitwig's own cable drag from the
 *   source's port (the drag line starts at the pin), so the connection is validated and undoable.
 *   A drag from a module input dropped on the pin connects through a Grid transaction too.
 * - The blocks, channels and pending wires live only in the probe (saved in the side file); the
 *   Grid document only ever gets ordinary cables. Each real cable of a channel is drawn as
 *   source -> origin pin, the harness cable, destination pin -> input.
 * Cable styles (Native / Thick / Thick + Patterns) apply to every cable drawn in a probe.
 */
final class Harnesses {
    private Harnesses() { }

    enum CableStyle {
        NATIVE("Native"), THICK("Thick"), PATTERNS("Thick + Patterns");
        final String label;
        CableStyle(String label) { this.label = label; }
    }

    // ---- geometry (block units at zoom 1; one Grid cell is 72 px) ----------------------------------
    static final int CELL = 72;
    static final int WIDTH = CELL - 3;           // one cell wide: a vertical block
    static final int ROW0 = 34, ROW = 22;         // first pin row centre, row pitch
    static final double PIN_X = 9, PORT_X = WIDTH - 8, HIT = 7.5, PIN_RADIUS = 3.5, PORT_HALF = 5;
    static final int TAG_H = 28;                  // dev.70: a tag block, one cell wide

    private static final SZB[] PALETTE = {
            new SZB(.94, .62, .15), new SZB(.35, .76, .76), new SZB(.78, .49, .85),
            new SZB(.55, .76, .29), new SZB(.90, .45, .45), new SZB(.39, .71, .96)};
    private static final SZB BODY = new SZB(.173, .173, .173), BORDER = new SZB(.10, .10, .10);
    private static final SZB SELECTED = new SZB(.85, .85, .85); // selection outline, as SubGrid blocks
    private static final SZB GREY = new SZB(.45, .45, .45);
    private static final SZB SHADOW = new SZB(0, 0, 0), TEXT = new SZB(.80, .80, .80);
    private static final SZB RED = new SZB(.886, .294, .29), RED_TEXT = new SZB(.941, .584, .584); // dev.70: tag conflicts
    private static SZB lighter(SZB c) { return new SZB(c.MgQ() + (1 - c.MgQ()) * .45, c.BBg() + (1 - c.BBg()) * .45, c.unz() + (1 - c.unz()) * .45); }

    // ---- model -------------------------------------------------------------------------------------

    /** Where an endpoint was, for saving: its module, its port id and its index among the module's ports of that kind. */
    record PortRef(Object module, String id, int index) { }
    /** dev.236: a port as the side file keeps it (the module's native cell, port id and index). */
    static Saved toSaved(PortRef ref) {
        try { return ref != null && ref.module() instanceof vQq m ? new Saved(m.MgQ(), m.unz(), ref.id(), ref.index(), SubGridStore.typeOf(m)) : null; }
        catch (RuntimeException | LinkageError e) { return null; }
    }
    /** A saved endpoint not found yet (resolved when a probe shows its module). */
    record Saved(int x, int y, String id, int index, String type) {
        // 0.2.0: type is the module's type when known (null: any module at that cell, as side files before 0.2.0)
        Saved(int x, int y, String id, int index) { this(x, y, id, index, null); }
    }

    static final class Channel {
        volatile tRH source;                 // null: no source (yet)
        volatile PortRef sourceRef;
        volatile SZB color = GREY;
        volatile Saved savedSource;          // from the side file, until found
        final Map<Object, PortRef> targets = new IdentityHashMap<>(); // zjl -> where it is (real cables made through the harness)
        final List<Saved> savedTargets = new ArrayList<>();
        // dev.72: the destination block each real cable was made through (guarded by targets); with port
        // tags one origin can reach several destinations, and each draws only its own cables
        final Map<Object, Node> via = new IdentityHashMap<>();
        final Map<Saved, Integer> savedVia = new java.util.HashMap<>(); // from the side file: destination numbers
        boolean wired() { return source != null; }
    }

    static final class Node {
        final qVP grid;
        volatile boolean origin;             // a tag block: true while it is a sender or not wired yet (dev.70)
        final boolean tag;                   // dev.70: a port tag block (one pin, linked by name)
        volatile boolean decided;            // a tag: wired as sender (origin) or receiver (destination)
        volatile String tagName;             // a tag: its name
        volatile boolean renameWhenShown;    // a new tag: its name field opens when it first appears
        volatile boolean selectWhenShown; // just placed: selected when its block first appears (dev.61, as a new SubGrid)
        final int number;
        volatile int x, y;                   // view cell
        volatile Integer scope;              // dev.120: the SubGrid (number) whose contents view holds it; null: the probe view
        volatile Node link;                  // the block at the other end of the harness cable
        final List<Channel> channels = new ArrayList<>(); // origin only; guarded by itself
        volatile Integer savedLink;          // from the side file, until the other block exists
        // dev.72: harness tags. A tag carrying a harness cable: a sender is linked to its origin (link),
        // a receiver to its name's sender (link) and to the one destination it feeds (out).
        volatile boolean harnessTag;
        volatile Node out;
        volatile Integer savedTagLink;       // an origin's or destination's tag (its number), from the side file

        Node(qVP grid, boolean origin, int number, int x, int y) { this(grid, origin, number, x, y, false); }
        Node(qVP grid, boolean origin, int number, int x, int y, boolean tag) { this.grid = grid; this.origin = origin; this.number = number; this.x = x; this.y = y; this.tag = tag; }
        /** A tag that will receive: not wired yet, and its name has a sender. */
        boolean receiverSide() { return tag && (!origin || (!decided && tagSender(this, tagName) != null)); }
        Node originNode() {
            if (origin) return this;
            Node l = link;
            return l != null && l.tag ? l.harnessOrigin() : l; // dev.72: a destination fed by a receiver tag
        }
        /** dev.72: a harness tag's origin: sender tag, then the origin block feeding it. Null until complete. */
        Node harnessOrigin() {
            if (!tag || !harnessTag) return null;
            Node s = origin ? this : tagSender(this, tagName);
            if (s == null || !s.harnessTag || !s.origin) return null;
            Node o = s.link;
            return o != null && !o.tag && o.origin && o.link == s ? o : null;
        }
        volatile String customName, colorName; // an origin's, set in the Inspector; a destination shows its origin's
        String label() { if (tag) return tagName == null ? "Tag" : tagName; Node o = originNode(); if (o == null) return "H?"; String n = o.customName; return n != null && !n.isBlank() ? n : "H" + o.number; }
        String describe() { if (tag) return "tag \"" + label() + "\" (" + (!decided ? "not wired" : (harnessTag ? "harness " : "") + (origin ? "sender" : "receiver")) + ")"; return (origin ? "origin " : "destination ") + label() + (origin ? "" : " (#" + number + ")"); }
        SZB color() {
            if (tag && harnessTag) { // dev.72: the connection's colour, else its origin's
                Node s = origin ? this : tagSender(this, tagName);
                SZB named = s == null ? null : ProbeColors.paint(s.colorName);
                if (named == null) named = ProbeColors.paint(colorName);
                if (named != null) return named;
                Node o = harnessOrigin();
                return o == null ? GREY : o.color();
            }
            if (tag) {
                Node o = origin ? this : link;
                if (o == null) o = tagSender(this, tagName);
                if (o == null) o = this;
                SZB named = ProbeColors.paint(o.colorName);
                if (named != null) return named;
                List<Channel> cs; synchronized (o.channels) { cs = new ArrayList<>(o.channels); }
                return cs.isEmpty() || cs.get(0).source == null ? GREY : cs.get(0).color;
            }
            Node o = originNode(); if (o == null) return GREY; SZB c = ProbeColors.paint(o.colorName); return c != null ? c : PALETTE[(o.number - 1) % PALETTE.length]; }
        List<Channel> channels() { if (tag && harnessTag) { Node o = harnessOrigin(); if (o == null) return List.of(); synchronized (o.channels) { return new ArrayList<>(o.channels); } } if (tag) { synchronized (channels) { return new ArrayList<>(channels); } } Node o = originNode(); if (o == null) return List.of(); synchronized (o.channels) { return new ArrayList<>(o.channels); } }
        int rows() { if (tag) return 1; return origin ? channels().size() + 1 : Math.max(1, channels().size()); }
        // dev.116 (deferred item 25): 13 below the last pin row (was 19), so an origin with one wire (its pin and
        // the empty row for the next) stays one cell; it grows with the second wire
        int cellsH() { if (tag) return 1; return Math.max(1, (int) Math.ceil((ROW0 + (rows() - 1) * ROW + 13) / (double) CELL)); }
        int heightPx() { if (tag) return TAG_H; return cellsH() * CELL - 3; }
        /** dev.125: a tag sits in the middle of its cell, as a one-cell module's centre (others at the top). */
        double topPx() { return tag ? (CELL - 3 - TAG_H) / 2.0 : 0; }
        double portY() { return ROW0 + (rows() - 1) * ROW / 2.0; }
    }

    private static final List<Node> ALL = new ArrayList<>();
    private static final Map<qVP, CableStyle> STYLES = new WeakHashMap<>();
    static volatile boolean expanded; // Expand Harnesses: real cables drawn on their own

    static List<Node> of(qVP grid) { synchronized (ALL) { List<Node> out = new ArrayList<>(); for (Node n : ALL) if (n.grid == grid) out.add(n); return out; } }
    static List<Node> all() { synchronized (ALL) { return new ArrayList<>(ALL); } }

    private static int nextNumber(qVP grid, boolean origin) {
        int number = 1;
        for (Node n : of(grid)) if (n.origin == origin && !n.tag) number = Math.max(number, n.number + 1);
        return number;
    }

    /**
     * dev.102: a block as it looks when just placed, for the module menu's Routing tiles: same
     * shapes, sizes and colours as View.Gef/paintTag, at scale {@code s}, from (0,0). kind: "origin",
     * "destination" or "tag". Size in units of s: WIDTH wide; previewHeight(kind) tall.
     */
    static double previewHeight(String kind) { return kind.equals("tag") ? TAG_H : WIDTH; } // dev.111: a square, as Bitwig's one-cell pictures
    static void paintPreview(ijY g, String kind, double s, String title, double ox, double oy) {
        double w = WIDTH * s;
        if (kind.equals("tag")) {
            double h = TAG_H * s, tip = 11 * s, t = oy + 1.5 * s, b = oy + h - 1.5 * s, mid = oy + h / 2, l = ox + 0.5, r = ox + w - 0.5;
            for (int pass = 0; pass < 2; pass++) {
                g.Gef(l, t); g.beI(r - tip, t); g.beI(r, mid); g.beI(r - tip, b); g.beI(l, b); g.ymo();
                if (pass == 0) { g.sCA(BODY); g.scr(); continue; }
                g.BBg(1.5 * s); g.beI(new double[]{3 * s, 2.5 * s}, 0); g.sCA(GREY); g.wLf(); g.beI(new double[0], 0);
            }
            g.BBg(1.25 * s); g.beI(new double[]{2 * s, 2 * s}, 0);
            g.Gef(ox + PIN_X * s, mid, PIN_RADIUS * s); g.sCA(GREY); g.wLf(); g.beI(new double[0], 0);
            return;
        }
        boolean origin = kind.equals("origin");
        double h = previewHeight(kind) * s;
        SZB color = PALETTE[0];
        g.sCA(ox + 0.5, oy + 0.5, w - 1, h - 1, 3 * s); g.sCA(BODY); g.scr();
        icon(g, ox + w / 2, oy + ROW0 * s, s, origin, origin ? color : GREY); // dev.112: as the block
        g.beI(ox + (w - g.beI(title).sCA()) / 2, oy + 15 * s, title, origin ? color : TEXT);
        double px = ox + (origin ? PIN_X : WIDTH - PIN_X) * s, py = oy + ROW0 * s;
        g.BBg(1.25 * s); g.beI(new double[]{2 * s, 2 * s}, 0);
        g.Gef(px, py, PIN_RADIUS * s); g.sCA(GREY); g.wLf(); g.beI(new double[0], 0);
        double cx = ox + (origin ? PORT_X : WIDTH - PORT_X) * s, cy = oy + ROW0 * s, half = PORT_HALF * s;
        g.sCA(cx - half, cy - half, 2 * half, 2 * half, 1.5 * s); g.sCA(BODY); g.scr();
        g.BBg(1.25 * s); g.beI(new double[]{2 * s, 2 * s}, 0);
        g.sCA(cx - half, cy - half, 2 * half, 2 * half, 1.5 * s); g.sCA(GREY); g.wLf(); g.beI(new double[0], 0);
    }

    /**
     * dev.112: the harness icon, drawn in the middle of origin and destination blocks: three pins whose
     * lines join into one thick harness line, to the right on an origin (towards its harness port),
     * mirrored on a destination. In the harness colour (grey while a destination is unlinked).
     */
    static void icon(ijY g, double cx, double cy, double s, boolean origin, SZB color) {
        double d = origin ? 1 : -1; // mirror for a destination
        double pinX = cx - d * 12 * s, joinX = cx + d * 4 * s, endX = cx + d * 13 * s, r = 2.2 * s;
        g.BBg(1.4 * s); g.sCA(color);
        for (int i = -1; i <= 1; i++) {
            double y = cy + i * 10.5 * s; // dev.114: circles 10.5 apart (dev.113: 8.5; dev.112: 6.5)
            g.Gef(pinX, y, r); g.wLf();
            double from = pinX + d * r;
            if (i == 0) { g.Gef(from, y); g.beI(joinX, cy); g.wLf(); continue; }
            path(g, from, y, from + d * 6 * s, y, joinX - d * 5 * s, cy, joinX, cy); g.wLf();
        }
        g.BBg(2.6 * s); g.Gef(joinX, cy); g.beI(endX, cy); g.wLf();
    }

    /** Place Harness Origin / Destination: a new block right of the view's modules (or of its origin). */
    static Node place(qVP grid, boolean origin) { return place(grid, origin, null); }

    /** Places a block at a view cell (the Grid's right-click menu), or beside the modules when null. */
    static Node place(qVP grid, boolean origin, int[] cell) { return place(grid, origin, cell, null); }

    /** dev.120: in a SubGrid's contents view (scope: its number), or the probe view (null). */
    static Node place(qVP grid, boolean origin, int[] cell, Integer scope) {
        SubGridStore.restore(grid); // dev.71 (audit GVP-004): saved blocks first, so a save cannot drop them
        int[] at = cell != null ? nearFree(grid, cell[0], cell[1]) : freeSpot(grid, origin);
        Node n = new Node(grid, origin, nextNumber(grid, origin), at[0], at[1]);
        n.scope = scope;
        n.selectWhenShown = true;
        synchronized (ALL) { ALL.add(n); }
        changed();
        GridProbe.MOD.log("Harness: placed " + n.describe() + " at view cell (" + n.x + "," + n.y + ")" + (scope == null ? "" : " in SubGrid " + scope + "'s view"));
        recordPlaced(n);
        return n;
    }

    /** dev.120: the SubGrid (number) whose contents an editor shows, or null for the probe view. */
    static Integer scopeOf(MOm editor) {
        SubGrids.Role r = SubGrids.roleOf(editor);
        return r != null && r.contents != null ? r.contents.number : null;
    }

    /** dev.120: the view a block shows in; one of a SubGrid that no longer exists falls back to the probe view. */
    static Integer effectiveScope(Node n) {
        Integer s = n.scope;
        if (s == null) return null;
        for (SubGrids.Group g : SubGrids.groupsOf(n.grid)) if (g.number == s) return s;
        return null;
    }

    /** dev.120: a probe view harness blocks can live in: the probe's own, or a SubGrid's contents. */
    static boolean blockView(MOm editor) { return ViewLayout.projected(editor) || scopeOf(editor) != null; }

    /** Restores a block from the side file (SubGridStore). */
    static Node restore(qVP grid, boolean origin, int number, int x, int y, Integer link) {
        Node n = new Node(grid, origin, number, x, y);
        n.savedLink = link;
        synchronized (ALL) { ALL.add(n); }
        return n;
    }

    /** dev.70: a tag block from the side file. */
    static Node restoreTag(qVP grid, int number, int x, int y, String name, String role) {
        boolean receiver = "receiver".equals(role);
        Node n = new Node(grid, !receiver, number, x, y, true);
        n.tagName = name == null ? "Tag " + number : name;
        n.decided = !"unwired".equals(role);
        synchronized (ALL) { ALL.add(n); }
        return n;
    }

    static void remove(Node n) {
        Runnable back = snapshot(n.grid); // dev.95 (item 8): before anything lets go
        String what = n.describe();
        ProbeSelection.forget(n);
        unlink(n); // dev.72: a tag lets go of its origin or destination too
        synchronized (ALL) { ALL.remove(n); }
        changed();
        GridProbe.MOD.log("Harness: removed " + what + " (real cables unchanged)");
        ProbeUndo.record(n.grid, "remove " + what, back, () -> remove(n));
    }

    /**
     * dev.95 (item 8): the harness blocks of a Grid as they are now (which exist, their links, roles and the
     * real cables each channel drew); running the result puts them back. Probe Undo runs it only while
     * Bitwig's history is where it was, so the cables it names are still the same.
     */
    static Runnable snapshot(qVP grid) {
        record NodeState(Node node, Node link, Node out, boolean origin, boolean decided, boolean harnessTag, List<Channel> channels) { }
        record ChannelState(Channel channel, tRH source, Map<Object, PortRef> targets, Map<Object, Node> via) { }
        List<NodeState> nodes = new ArrayList<>();
        List<ChannelState> chans = new ArrayList<>();
        for (Node n : of(grid)) {
            List<Channel> cs; synchronized (n.channels) { cs = new ArrayList<>(n.channels); }
            nodes.add(new NodeState(n, n.link, n.out, n.origin, n.decided, n.harnessTag, cs));
            for (Channel c : cs) synchronized (c.targets) { chans.add(new ChannelState(c, c.source, new IdentityHashMap<>(c.targets), new IdentityHashMap<>(c.via))); }
        }
        return () -> {
            synchronized (ALL) { for (NodeState st : nodes) if (!ALL.contains(st.node())) ALL.add(st.node()); }
            for (NodeState st : nodes) {
                Node n = st.node();
                n.link = st.link(); n.out = st.out(); n.origin = st.origin(); n.decided = st.decided(); n.harnessTag = st.harnessTag();
                synchronized (n.channels) { n.channels.clear(); n.channels.addAll(st.channels()); }
            }
            for (ChannelState st : chans) {
                Channel c = st.channel();
                c.source = st.source();
                synchronized (c.targets) { c.targets.clear(); c.targets.putAll(st.targets()); c.via.clear(); c.via.putAll(st.via()); }
            }
            changed();
            GridProbe.MOD.log("Harness: " + nodes.size() + " harness block(s) of this Grid as they were (undo)");
        };
    }

    /** dev.95 (audit: project close): the Grid's project closed; its blocks are saved in its side file. */
    static int evict(qVP grid) {
        int n;
        synchronized (ALL) { int before = ALL.size(); ALL.removeIf(x -> x.grid == grid); n = before - ALL.size(); }
        synchronized (STYLES) { STYLES.remove(grid); }
        return n;
    }

    static Set<qVP> grids() { synchronized (ALL) { Set<qVP> s = identitySet(); for (Node n : ALL) s.add(n.grid); return s; } }

    static int removeAll(qVP grid) {
        int count = 0;
        for (Node n : of(grid)) { ProbeSelection.forget(n); unlink(n); synchronized (ALL) { ALL.remove(n); } count++; }
        changed();
        return count;
    }

    /**
     * 0.2.2 (user: wiring H1's harness port to a sender tag, then a receiver tag of that name to the same destination,
     * left H1's 5 real cables as ordinary cables): a harness cable taken apart parks each channel's targets (the real
     * cables made through it) with the destination they went through, as Undo keeps them (Saved, savedVia), instead
     * of forgetting them. tend() takes a parked cable back only when that destination is fed by this origin again
     * (directly or through tags) and the real cable from the channel's source is still there; until then it stays an
     * ordinary cable, as before.
     */
    private static void parkAll(Channel c, Node fallback) {
        synchronized (c.targets) {
            for (Map.Entry<Object, PortRef> e : c.targets.entrySet()) { Node d = c.via.get(e.getKey()); park(c, e.getValue(), d != null ? d : fallback); }
            c.targets.clear(); c.via.clear();
        }
    }

    private static void park(Channel c, PortRef target, Node dest) {
        Saved s = toSaved(target);
        if (s == null || dest == null) return; // no destination to wait for: forgotten, as before
        synchronized (c.targets) {
            if (!c.savedTargets.contains(s)) c.savedTargets.add(s);
            c.savedVia.put(s, dest.number);
        }
    }

    /** dev.72: a tag lets go: a harness sender of its origin, a harness receiver of its destination. */
    private static void unlinkTag(Node t) {
        if (t.harnessTag) {
            if (t.origin) { Node o = t.link; if (o != null && o.link == t) unlink(o); }
            else { Node d = t.out; if (d != null && d.link == t) unlink(d); }
        }
        t.link = null; t.out = null;
    }

    /** dev.72: the real cables made through this destination stop being drawn through it (they stay). */
    private static void forgetVia(Node dest) {
        Node o = dest.originNode();
        if (o == null) return;
        for (Channel c : o.channels()) synchronized (c.targets) {
            c.via.entrySet().removeIf(e -> { if (e.getValue() != dest) return false; park(c, c.targets.remove(e.getKey()), dest); return true; });
        }
    }

    /**
     * dev.72: a harness cable dropped from one block on another. Origin to destination as before; an
     * origin into a tag makes it a harness sender; a tag into a destination makes it a harness receiver
     * (one destination each; many receivers per name). Never tag to tag.
     */
    static void connectHarness(Node a, Node b) {
        if (a.grid != b.grid || a == b) return;
        if (a.tag && b.tag) { GridProbe.MOD.log("Port tag: tags connect by name, not by a harness cable"); return; }
        if (!a.tag && !b.tag) {
            if (a.origin == b.origin) { GridProbe.MOD.log("Harness: a harness cable joins an origin and a destination"); return; }
            link(a, b);
            return;
        }
        Node t = a.tag ? a : b, block = a.tag ? b : a;
        if (t.decided && !t.harnessTag) { GridProbe.MOD.log("Port tag: " + t.describe() + " carries a wire; a harness cable needs a tag of its own"); return; }
        Node sender = tagSender(t, t.tagName);
        if (block.origin) { // into the tag: it sends the harness
            if (t.decided && !t.origin) { GridProbe.MOD.log("Port tag: " + t.describe() + " receives; a harness goes into a sender tag"); return; }
            if (sender != null && sender != t) { GridProbe.MOD.log("Port tag: \"" + t.label() + "\" already has a sender; rename this tag to make it another sender"); return; }
            unlink(block); unlinkTag(t);
            synchronized (t.channels) { t.channels.clear(); }
            t.harnessTag = true; t.origin = true; t.decided = true;
            block.link = t; t.link = block;
            changed();
            GridProbe.MOD.log("Port tag: harness " + block.label() + " -> " + t.describe() + " (arrow to the right)");
        } else { // out of the tag: it receives the harness and feeds this destination
            if (t.decided && t.origin) { GridProbe.MOD.log("Port tag: " + t.describe() + " sends; a destination is fed by a receiver tag"); return; }
            if (sender != null && !sender.harnessTag) { GridProbe.MOD.log("Port tag: \"" + t.label() + "\" carries a wire; it cannot feed a harness destination"); return; }
            unlink(block); unlinkTag(t);
            synchronized (t.channels) { t.channels.clear(); }
            t.harnessTag = true; t.origin = false; t.decided = true;
            t.link = sender; t.out = block; block.link = t;
            changed();
            GridProbe.MOD.log("Port tag: " + t.describe() + " -> destination #" + block.number + (sender == null ? " (waiting for a sender of this name)" : " (" + block.channels().size() + " channels)") + " (arrow to the left)");
        }
    }

    static void link(Node a, Node b) {
        Node origin = a.origin ? a : b, dest = a.origin ? b : a;
        if (origin.link == dest) return;
        unlink(origin); unlink(dest);
        origin.link = dest; dest.link = origin;
        changed();
        GridProbe.MOD.log("Harness: harness cable " + origin.label() + " -> destination #" + dest.number + " (" + origin.channels().size() + " channels mirrored)");
    }

    static void unlink(Node n) {
        if (n.tag) { unlinkTag(n); return; }
        Node other = n.link;
        if (other == null) return;
        if (other.tag) { // dev.72: an origin into a sender tag, or a destination fed by a receiver tag
            if (n.origin) {
                synchronized (n.channels) { for (Channel c : n.channels) parkAll(c, null); }
                n.link = null; if (other.link == n) other.link = null;
            } else {
                forgetVia(n);
                n.link = null; if (other.out == n) other.out = null;
            }
            changed();
            GridProbe.MOD.log("Harness: harness cable between " + n.describe() + " and " + other.describe() + " disconnected (real cables stay as ordinary cables)");
            return;
        }
        Node origin = n.origin ? n : other;
        Node dest = n.origin ? other : n;
        synchronized (origin.channels) { for (Channel c : origin.channels) parkAll(c, dest); }
        n.link = null; other.link = null;
        changed();
        GridProbe.MOD.log("Harness: harness cable of " + origin.label() + " disconnected (real cables stay as ordinary cables)");
    }

    // ---- port tag blocks (dev.70) ----------------------------------------------------------------------
    // A tag is a one-pin block. Wired from a module output it is a sender (an origin with one channel,
    // arrow to the right); its name's other tags are receivers (each a destination with its own channel,
    // arrow to the left), linked to the sender by name, not by a drawn harness cable. Each receiver's
    // cables are real Bitwig cables from the sender's source, drawn from the receiver's pin.

    /** Add Port Tag: a new, unwired tag at a view cell; its name field opens when it appears. */
    static Node placeTag(qVP grid, int[] cell) { return placeTag(grid, cell, null); }

    static Node placeTag(qVP grid, int[] cell, Integer scope) {
        SubGridStore.restore(grid); // dev.71 (audit GVP-004)
        int number = 1;
        for (Node n : of(grid)) if (n.tag) number = Math.max(number, n.number + 1);
        int[] at = cell != null ? nearFree(grid, cell[0], cell[1]) : freeSpot(grid, true);
        Node n = new Node(grid, true, number, at[0], at[1], true);
        n.tagName = "Tag " + number;
        n.scope = scope; // dev.120
        n.selectWhenShown = true; // dev.125: no name field at once (double-click the name to rename)
        synchronized (ALL) { ALL.add(n); }
        changed();
        GridProbe.MOD.log("Port tag: placed " + n.describe() + " at view cell (" + n.x + "," + n.y + ")");
        recordPlaced(n);
        return n;
    }

    /** dev.140: a block just placed: Undo takes it away again (nothing is wired to it yet), Redo puts it back. */
    private static void recordPlaced(Node n) {
        String what = n.describe();
        ProbeUndo.record(n.grid, "place " + what, () -> {
            ProbeSelection.forget(n);
            unlink(n);
            synchronized (ALL) { ALL.remove(n); }
            changed();
            GridProbe.MOD.log("Harness: " + what + " taken away (undo of its placing)");
        }, () -> { synchronized (ALL) { if (!ALL.contains(n)) ALL.add(n); } changed(); });
    }

    private static volatile boolean movedCables; // dev.140: syncTag moved real cables (a Bitwig step of its own)

    /** The sender of a tag name: the wired sender with the lowest number (others are conflicts). */
    // dev.121: tag names link only within one view (the probe view, or one SubGrid's view): the lookups take
    // the tag (or block) they are asked for and match tags in its view only
    static boolean sameView(Node a, Node b) { return a.grid == b.grid && java.util.Objects.equals(effectiveScope(a), effectiveScope(b)); }

    static Node tagSender(Node ctx, String name) {
        if (name == null) return null;
        Node best = null;
        synchronized (ALL) { for (Node n : ALL) if (n.tag && sameView(n, ctx) && n.decided && n.origin && name.equalsIgnoreCase(n.tagName) && (best == null || n.number < best.number)) best = n; }
        return best;
    }

    static List<Node> tagReceivers(Node ctx, String name) {
        List<Node> out = new ArrayList<>();
        synchronized (ALL) { for (Node n : ALL) if (n.tag && sameView(n, ctx) && n.decided && !n.origin && name != null && name.equalsIgnoreCase(n.tagName)) out.add(n); }
        return out;
    }

    /** dev.72: a tag that takes harness cables, not wires: a harness tag, or an unwired one whose name sends a harness. */
    static boolean carriesHarness(Node n) {
        if (!n.tag) return false;
        if (n.harnessTag) return true;
        if (n.decided) return false;
        Node s = tagSender(n, n.tagName);
        return s != null && s.harnessTag;
    }

    /** A second sender of a name: drawn red, its wire in is not passed on. */
    static boolean tagConflict(Node n) {
        if (!n.tag || !n.decided) return false;
        Node s = tagSender(n, n.tagName);
        if (n.origin) return s != n;
        return s != null && s.harnessTag != n.harnessTag; // dev.72: a receiver of the other kind (wire or harness)
    }

    /**
     * dev.72: can this tag take that name? A sender only a name with no sender; a receiver only a name whose
     * sender carries the same kind (wire or harness); an unwired tag any name.
     */
    static boolean joinable(Node n, String name) {
        if (!n.tag || name == null) return false;
        Node s = tagSender(n, name);
        if (!n.decided) return true;
        if (n.origin) return s == null || s == n;
        return s == null || s.harnessTag == n.harnessTag;
    }

    /** dev.72: names with a sender this tag can receive from (the Inspector's Connect to), sorted. */
    static List<String> senderNames(Node n) {
        List<String> out = new ArrayList<>();
        if (!n.tag || (n.decided && n.origin)) return out;
        for (String name : tagNames(n)) { Node s = tagSender(n, name); if (s != null && s != n && joinable(n, name)) out.add(name); }
        return out;
    }

    /** dev.72: a name no tag of this Grid uses ("Tag N"). */
    static String freeTagName(Node ctx) {
        List<String> used = tagNames(ctx);
        for (int i = 1; ; i++) { String name = "Tag " + i; boolean taken = false; for (String u : used) if (u.equalsIgnoreCase(name)) taken = true; if (!taken) return name; }
    }

    /** Tag names in use in a Grid, for Join. */
    static List<String> tagNames(Node ctx) {
        java.util.TreeSet<String> out = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Node n : of(ctx.grid)) if (n.tag && n.tagName != null && sameView(n, ctx)) out.add(n.tagName); // dev.121: its view only
        return new ArrayList<>(out);
    }

    /** A tag becomes a receiver (its first cable out): one channel of its own, linked to the sender. */
    static void makeReceiver(Node n) {
        if (!n.tag || (n.decided && !n.origin) || n.harnessTag) return;
        n.origin = false; n.decided = true;
        synchronized (n.channels) { n.channels.clear(); n.channels.add(new Channel()); }
        syncTag(n);
        GridProbe.MOD.log("Port tag: " + n.describe() + " (arrow to the left)");
    }

    /** A tag whose wires are all gone is unwired again (it can become either kind). */
    static void unwireTag(Node n) {
        if (!n.tag) return;
        n.decided = false; n.origin = true; n.link = null; n.out = null; n.harnessTag = false;
        synchronized (n.channels) { n.channels.clear(); }
        GridProbe.MOD.log("Port tag: " + n.describe());
    }

    /**
     * A receiver follows its name's sender: link, source and colour. When the sender's source changes,
     * the receiver's real cables move to it (one Undo step), so the tag and its cables agree.
     */
    static void syncTag(Node n) {
        if (!n.tag || n.origin) return;
        Node s = tagSender(n, n.tagName);
        if (n.harnessTag) { // dev.72: linked to a harness sender only; its destination follows (originNode)
            Node want = s != null && s.harnessTag ? s : null;
            if (n.link != want) { n.link = want; changed(); }
            return;
        }
        if (s != null && s.harnessTag) s = null; // a wire receiver never follows a harness sender
        n.link = s;
        Channel own;
        synchronized (n.channels) { if (n.channels.isEmpty()) n.channels.add(new Channel()); own = n.channels.get(0); }
        Channel from = null;
        if (s != null) synchronized (s.channels) { if (!s.channels.isEmpty()) from = s.channels.get(0); }
        tRH src = from == null ? null : from.source;
        if (src == own.source) { if (from != null) own.color = from.color; return; }
        List<zjl> ins = new ArrayList<>();
        synchronized (own.targets) { for (Object k : own.targets.keySet()) if (k instanceof zjl in && own.source != null && in.byf() == own.source) ins.add(in); }
        if (!ins.isEmpty() && src != null) {
            n.grid.Gef("Port tag " + n.label());
            try { for (zjl in : ins) in.beI(src); } finally { n.grid.mEL(); }
            movedCables = true;
            GridProbe.MOD.log("Port tag: " + ins.size() + " cable(s) of " + n.describe() + " moved to the sender's source");
        } else if (!ins.isEmpty()) {
            GridProbe.MOD.log("Port tag: the name of " + n.describe() + " has no sender; its " + ins.size() + " cable(s) stay as ordinary cables");
        }
        own.source = src; own.sourceRef = from == null ? null : from.sourceRef; own.color = from == null ? GREY : from.color;
        if (src == null) synchronized (own.targets) { own.targets.clear(); }
        else synchronized (own.targets) { for (zjl in : ins) if (!own.targets.containsKey(in)) own.targets.put(in, null); }
        changed();
    }

    /**
     * Renames a tag. A sender renames its whole connection (its receivers follow, cables unchanged); a
     * receiver moves to the new name's sender (its cables follow); with no sender its cables stay as ordinary cables.
     */
    static void renameTag(Node n, String name) {
        name = name == null ? null : name.strip();
        if (!n.tag || name == null || name.isEmpty() || name.equals(n.tagName)) return;
        String old = n.tagName;
        if (n.decided && n.origin) {
            Node taken = tagSender(n, name);
            if (taken != null && taken != n) { GridProbe.MOD.log("Port tag: \"" + name + "\" already has a sender; " + n.describe() + " kept its name"); return; }
            List<Node> followers = new ArrayList<>();
            if (tagSender(n, old) == n) for (Node r : of(n.grid)) if (r.tag && r != n && sameView(r, n) && old != null && old.equalsIgnoreCase(r.tagName)) { r.tagName = name; followers.add(r); }
            n.tagName = name;
            GridProbe.MOD.log("Port tag: connection \"" + old + "\" renamed \"" + name + "\"");
            String now = name; // dev.140: names only (cables unchanged): Undo puts the old names back
            ProbeUndo.record(n.grid, "rename tag " + old, () -> { n.tagName = old; for (Node r : followers) r.tagName = old; changed(); },
                    () -> { n.tagName = now; for (Node r : followers) r.tagName = now; changed(); });
        } else {
            n.tagName = name;
            GridProbe.MOD.log("Port tag: " + n.describe() + " (was \"" + old + "\")");
            movedCables = false;
            syncTag(n);
            // dev.140: a rename that moved no cables is a probe step; one that did is Bitwig's own step (its cables)
            // and is left to Bitwig's Undo, as the tag follows its cables
            String now = name;
            if (!movedCables) ProbeUndo.record(n.grid, "rename tag " + old, () -> { n.tagName = old; syncTag(n); changed(); }, () -> { n.tagName = now; syncTag(n); changed(); });
        }
        changed();
    }

    static CableStyle style(qVP grid) { synchronized (STYLES) { return grid == null ? CableStyle.NATIVE : STYLES.getOrDefault(grid, CableStyle.NATIVE); } } // dev.64: stock wires; the harness cable has its own pattern
    static void style(qVP grid, CableStyle style) { synchronized (STYLES) { STYLES.put(grid, style); } changed(); }
    static Set<qVP> styledGrids() { synchronized (STYLES) { Set<qVP> s = identitySet(); s.addAll(STYLES.keySet()); return s; } }

    /** Every probe view resizes or repaints on the next tick. */
    /** Bumped on every harness change; SubGrid blocks rebuild their pins when it moves (dev.61). */
    static volatile int version;

    static void changed() {
        version++;
        List<View> views;
        synchronized (VIEWS) { views = new ArrayList<>(); for (List<View> l : VIEWS.values()) views.addAll(l); }
        for (View v : views) { v.dirty = true; try { v.OCx(); } catch (RuntimeException | LinkageError ignored) { } }
        Set<fha> canvases = identitySet();
        for (View v : views) canvases.add(v.canvas);
        for (fha c : canvases) repaint(c);
    }

    /**
     * Repaints the whole cable canvas now and once more after Bitwig's layout pass: a moved block
     * only repaints its own area, which left stale pieces of the harness cable (dev.45 report).
     */
    static void repaint(fha canvas) {
        try {
            canvas.OCx();
            bitwig.obf.drf.EO().asyncExec(() -> { try { canvas.OCx(); } catch (RuntimeException | LinkageError ignored) { } });
        } catch (RuntimeException | LinkageError ignored) { }
    }

    // ---- placing ---------------------------------------------------------------------------------

    /** The free view spot nearest x,y for a new block (one cell wide, two high): no module, SubGrid or harness block there (dev.62). */
    private static int[] nearFree(qVP grid, int x, int y) {
        final int w = 1, h = 2;
        for (int r = 0; r <= 64; r++) {
            int[] best = null;
            long bestD = Long.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) {
                if (Math.max(Math.abs(dx), Math.abs(dy)) != r) continue;
                long d = (long) dx * dx + (long) dy * dy;
                if (d >= bestD || !areaFree(grid, x + dx, y + dy, w, h)) continue;
                best = new int[] { x + dx, y + dy }; bestD = d;
            }
            if (best != null) {
                if (r > 0) GridProbe.MOD.log("Harness: cell (" + x + "," + y + ") is taken; placed at the nearest free cell (" + best[0] + "," + best[1] + ")");
                return best;
            }
        }
        return new int[] { x, y };
    }

    static boolean areaFree(qVP grid, int x, int y, int w, int h) {
        if (ViewLayout.areaTaken(grid, x, y, w, h, null) != null) return false;
        for (Node n : of(grid)) if (x < n.x + 1 && n.x < x + w && y < n.y + n.cellsH() && n.y < y + h) return false;
        return true;
    }

    private static int[] freeSpot(qVP grid, boolean origin) {
        int right = 0, top = Integer.MAX_VALUE;
        Set<Object> hidden = SubGrids.hiddenMembers(grid);
        for (Object o : grid.dvk()) {
            if (!(o instanceof ZFS m) || hidden.contains(m)) continue;
            int[] c = ViewLayout.cell(grid, m);
            right = Math.max(right, c[0] + m.IvP());
            top = Math.min(top, c[1]);
        }
        for (SubGrids.Group g : SubGrids.groupsOf(grid)) { right = Math.max(right, g.x0 + g.cellsW); top = Math.min(top, g.y0); }
        if (top == Integer.MAX_VALUE) top = 0;
        int x = right + 1, y = top;
        if (!origin) { // beside the latest origin with no destination yet
            for (Node n : of(grid)) if (n.origin && n.link == null) { x = n.x + 3; y = n.y; }
        }
        for (int i = 0; i < 64; i++) { // below other harness blocks in that column
            boolean taken = false;
            for (Node n : of(grid)) if (n.x == x && y < n.y + n.cellsH() && n.y < y + 1) { taken = true; y = n.y + n.cellsH(); }
            if (!taken) break;
        }
        return new int[]{x, y};
    }

    // ---- views (one per block and projected editor) ---------------------------------------------------

    private static final Map<fha, List<View>> VIEWS = new WeakHashMap<>();

    private static List<View> viewsOn(fha canvas) {
        synchronized (VIEWS) { List<View> l = VIEWS.get(canvas); return l == null ? List.of() : new ArrayList<>(l); }
    }

    static View viewOn(fha canvas, Node node) { return viewOf(canvas, node); }

    private static View viewOf(fha canvas, Node node) {
        for (View v : viewsOn(canvas)) if (v.node == node) return v;
        return null;
    }

    /** Probe tick, per projected editor: blocks attached, sized and placed; channels resolved and pruned. */
    static void refresh(MOm editor, qVP grid) {
        try {
            fha canvas = SubGridPins.ancestor(editor, fha.class);
            if (canvas == null) return;
            List<Node> all = of(grid);
            resolveLinks(all);
            // dev.120: each view shows its own blocks: the probe view those of no SubGrid, a SubGrid's contents its own
            Integer scope = scopeOf(editor);
            List<Node> nodes = new ArrayList<>();
            for (Node n : all) if (java.util.Objects.equals(effectiveScope(n), scope)) nodes.add(n);
            List<View> mine = new ArrayList<>();
            for (View v : viewsOn(canvas)) if (v.editor == editor) mine.add(v);
            // detach blocks that were removed
            for (View v : mine) if (!nodes.contains(v.node)) {
                if (v.oRH() == editor) editor.neH(v);
                synchronized (VIEWS) { VIEWS.getOrDefault(canvas, new ArrayList<>()).remove(v); }
                canvas.OCx();
            }
            if (nodes.isEmpty()) return;
            List<gIF> modules = new ArrayList<>();
            List<fzc> ports = new ArrayList<>();
            SubGridPins.collect(editor, modules, ports);
            for (Node n : nodes) {
                View v = null;
                for (View m : mine) if (m.node == n) v = m;
                if (v == null) {
                    v = new View(n, editor, canvas);
                    editor.IvP(v);
                    synchronized (VIEWS) { VIEWS.computeIfAbsent(canvas, c -> new ArrayList<>()).add(v); }
                    v.dirty = true;
                    GridProbe.MOD.log("Harness: " + n.describe() + " attached in editor " + GridProbe.describe(editor));
                }
                if (n.selectWhenShown && blockView(editor)) { n.selectWhenShown = false; ProbeSelection.select(n, editor, canvas); }
                if (v.dirty || v.builtRows != n.rows() || Math.abs(v.z() - v.builtZoom) > 1e-3 || v.builtX != n.x || v.builtY != n.y) {
                    v.dirty = false;
                    v.builtRows = n.rows(); v.builtX = n.x; v.builtY = n.y;
                    v.sCA(v.ttX());
                    v.sCA(editor.beI((long) n.x, Dr3.beI), editor.beI((long) n.y, Dr3.Gef) + Math.round(n.topPx() * v.z()));
                    v.OCx();
                    repaint(canvas);
                }
                if (n.renameWhenShown && blockView(editor)) { // dev.70: a new tag is named at once
                    n.renameWhenShown = false;
                    View named = v;
                    PortTags.askName(named, canvas, n.tagName, name -> renameTag(n, name));
                }
                if (n.tag) tendTag(n, grid, canvas, modules, ports);
                else if (n.origin) tend(n, grid, canvas, modules, ports);
            }
        } catch (RuntimeException | LinkageError failure) {
            once("refresh", failure);
        }
    }

    static void forget(List<MOm> editors) {
        synchronized (VIEWS) { for (List<View> l : VIEWS.values()) l.removeIf(v -> editors.contains(v.editor)); }
    }

    static void resolveLinks(List<Node> nodes) { // dev.190: also right after a restore (SubGridStore)
        for (Node n : nodes) { // dev.72: an origin into a sender tag, a destination fed by a receiver tag
            Integer want = n.savedTagLink;
            if (want == null || n.tag) continue;
            n.savedTagLink = null;
            for (Node t : nodes) if (t.tag && t.number == want) {
                t.harnessTag = true; t.decided = true;
                if (n.origin) { t.origin = true; t.link = n; n.link = t; }
                else { t.origin = false; t.out = n; n.link = t; }
            }
        }
        for (Node n : nodes) {
            Integer want = n.savedLink;
            if (want == null || !n.origin) continue;
            for (Node d : nodes) if (!d.origin && !d.tag && d.number == want) { n.link = d; d.link = n; }
            n.savedLink = null;
            for (Node d : nodes) if (!d.origin) d.savedLink = null;
        }
    }

    /** A tag: a receiver follows its sender; channels tended as an origin's; with no wires left it is unwired again. */
    private static void tendTag(Node n, qVP grid, fha canvas, List<gIF> modules, List<fzc> ports) {
        if (!n.decided) return;
        if (!n.origin) syncTag(n);
        if (n.harnessTag) { // dev.72: wired while its harness cable is there (sender: from an origin; receiver: to a destination)
            boolean wired = n.origin ? n.link != null && n.link.link == n : n.out != null && n.out.link == n;
            if (!wired) { unwireTag(n); changed(); }
            return;
        }
        tend(n, grid, canvas, modules, ports);
        List<Channel> cs = n.channels();
        Channel c = cs.isEmpty() ? null : cs.get(0);
        boolean wired;
        if (n.origin) wired = c != null && (c.source != null || c.savedSource != null);
        else { boolean made; synchronized (c == null ? n.channels : c.targets) { made = c != null && !c.targets.isEmpty(); } wired = made || (c != null && !c.savedTargets.isEmpty()) || exposedThrough(n); }
        if (!wired) { unwireTag(n); changed(); }
    }

    /**
     * dev.124: a receiver tag that passes its port on to a SubGrid's Outputs row (exposed through it, dev.122) is
     * wired, though no real cable leaves it (dev.123 log: it became a receiver, then "not wired" 0.4 s later, and
     * the row's line went back to the module's port).
     */
    static boolean exposedThrough(Node n) {
        if (!n.tag) return false;
        for (SubGrids.Group g : SubGrids.groupsOf(n.grid))
            for (SubGrids.Exposure e : g.exposures()) if (e.viaTag && e.viaNumber == n.number) return true;
        return false;
    }

    /**
     * dev.206 (GRID-IS-TRUTH-SKETCH.md): a channel's real cables are held by both ends. A target now fed by another
     * output (Bitwig moved an end: an insert on the cable, a delete that reconnects, Undo, Redo, an edit in the stock
     * Grid): when the source now feeds an input of that output's module, a module was inserted on the receiving side
     * and its input becomes the target; otherwise that output becomes the source (a module inserted on the sending
     * side, or the source's module gone and the cable reconnected). A target whose module is gone, while the source
     * now feeds a new input outside its SubGrid, gives its place to that input. True when the channel changed.
     */
    private static boolean follow(Node origin, Channel c, qVP grid, List<fzc> ports) {
        tRH s = c.source;
        if (s == null) return false;
        GridCables cables = GridCables.of(grid);
        if (!cables.complete) return false; // dev.213 (audit GVP-042): never on a failed read
        Map<Object, PortRef> targets; Map<Object, Node> via;
        synchronized (c.targets) { targets = new IdentityHashMap<>(c.targets); via = new IdentityHashMap<>(c.via); }
        if (targets.isEmpty()) return false;
        boolean changed = false;
        Map<Object, Integer> votes = new IdentityHashMap<>();
        List<Object> gone = new ArrayList<>();
        for (Map.Entry<Object, PortRef> t : targets.entrySet()) {
            Object in = t.getKey();
            Object y = cables.feeds(in);
            if (y == s) continue;
            if (y == null) { if (t.getValue() != null && !cables.present(t.getValue().module())) gone.add(in); continue; }
            Object ym = cables.owner(y);
            // dev.207 (user: dev.206 did not respect the harness): the side is the inserted module's SubGrid, not the
            // wiring alone (an insert on the sending side also leaves the source feeding the new module's input).
            // The source's SubGrid: the sending side (that output becomes the source); else the target's SubGrid:
            // the receiving side (the new module's input fed by the source becomes the target); neither yet: wait
            SubGrids.Group yg = groupOf(grid, ym), sg = groupOf(grid, cables.ownerOf(s)), tg = groupOf(grid, cables.owner(in));
            boolean sourceGone = !cables.present(cables.ownerOf(s));
            if (yg == null && !sourceGone) { WAITING.putIfAbsent(in, System.currentTimeMillis()); continue; } // not joined yet: the next tick
            Object x = null; // the source now feeds an input of the module feeding this target: inserted on the receiving side
            if (!sourceGone && yg != sg && yg == tg)
                for (Object i : cables.fed(s)) if (i != in && cables.owner(i) == ym && !targets.containsKey(i) && cables.isNew(i)) { x = i; break; } // dev.213: a cable made by that edit
            if (x != null) {
                synchronized (c.targets) {
                    c.targets.remove(in); c.via.remove(in);
                    fzc w = widget(ports, x);
                    c.targets.put(x, w != null ? ref(w) : new PortRef(ym, id(x), 0));
                    Node d = via.get(in); if (d != null) c.via.put(x, d);
                }
                GridProbe.MOD.log("Harness: a channel of " + origin.label() + " follows its cable onto the inserted " + SubGridStore.typeOf(ym) + " (its input is the target now)");
                changed = true;
                continue;
            }
            if (sourceGone || yg == sg) votes.merge(y, 1, Integer::sum);
        }
        Object best = null; int most = 0;
        for (Map.Entry<Object, Integer> v : votes.entrySet()) if (v.getValue() > most) { best = v.getKey(); most = v.getValue(); }
        if (best instanceof tRH next) {
            Object sm = cables.ownerOf(s), nm = cables.owner(next);
            if (true) { // the votes are from the source's own side (or its module is gone)
                c.source = next;
                fzc w = widget(ports, next);
                if (w != null) { c.sourceRef = ref(w); c.color = w.Gak(); } else c.sourceRef = new PortRef(nm, id(next), 0);
                GridProbe.MOD.log("Harness: a channel of " + origin.label() + " follows its cable onto " + SubGridStore.typeOf(nm) + " (its output is the source now)");
                changed = true;
                s = next;
            }
        }
        if (!gone.isEmpty()) { // a target's module was deleted and Bitwig reconnected the source to another input
            Object sg = groupOf(grid, cables.ownerOf(s));
            for (Object i : cables.fed(s)) {
                if (gone.isEmpty()) break;
                Object o = cables.owner(i);
                if (targets.containsKey(i) || o == null || groupOf(grid, o) == sg) continue;
                // dev.213 (audit GVP-039): only a cable Bitwig made by that delete takes the target's place; a branch
                // that was already there is an ordinary cable, never the harness's (disconnecting the harness would cut it)
                if (!cables.isNew(i)) continue;
                Object old = gone.remove(0);
                synchronized (c.targets) {
                    // dev.237 (user: Delete on SG2, then Undo, bypassed the destination harness): the deleted target is
                    // kept by cell and port; when Undo brings its module and cable back it is found again, and the
                    // reconnected cable (gone again with Undo) leaves the channel
                    Saved kept = toSaved(targets.get(old));
                    if (kept != null && !c.savedTargets.contains(kept)) { c.savedTargets.add(kept); Node d0 = via.get(old); if (d0 != null) c.savedVia.put(kept, d0.number); }
                    c.targets.remove(old); c.via.remove(old);
                    fzc w = widget(ports, i);
                    c.targets.put(i, w != null ? ref(w) : new PortRef(o, id(i), 0));
                    Node d = via.get(old); if (d != null) c.via.put(i, d);
                }
                GridProbe.MOD.log("Harness: a channel of " + origin.label() + " follows its cable back onto " + SubGridStore.typeOf(o) + " (the module on its target was deleted)");
                changed = true;
            }
        }
        return changed;
    }

    // dev.207: targets fed by a module that has not joined a SubGrid yet: kept up to 2 s (the side is not known yet)
    private static final Map<Object, Long> WAITING = Collections.synchronizedMap(new WeakHashMap<>());

    private static boolean waiting(Object in) {
        Long since = WAITING.get(in);
        if (since == null) return false;
        if (System.currentTimeMillis() - since < 2000) return true;
        WAITING.remove(in);
        return false;
    }

    private static fzc widget(List<fzc> ports, Object endpoint) {
        for (fzc w : ports) if (w.frp() == endpoint) return w;
        return null;
    }

    private static SubGrids.Group groupOf(qVP grid, Object module) {
        if (module == null) return null;
        for (SubGrids.Group g : SubGrids.groupsOf(grid)) if (g.members.contains(module)) return g;
        return null;
    }

    /** Channels of an origin: saved endpoints found, deleted sources dropped, removed cables back to pending. */
    private static void tend(Node origin, qVP grid, fha canvas, List<gIF> modules, List<fzc> ports) {
        boolean repaint = false;
        Set<Object> present = identitySet();
        present.addAll(grid.dvk());
        for (Channel c : origin.channels()) {
            if (c.source == null && c.savedSource != null) {
                fzc port = find(c.savedSource, modules, ports, true);
                if (port != null && port.frp() instanceof tRH out) {
                    c.source = out; c.sourceRef = ref(port); c.color = port.Gak(); c.savedSource = null; repaint = true;
                    GridProbe.MOD.log("Harness: " + origin.label() + " channel source found again: " + describe(port));
                }
            }
            if (c.source != null && !c.savedTargets.isEmpty()) {
                for (Saved s : new ArrayList<>(c.savedTargets)) {
                    fzc port = find(s, modules, ports, false);
                    if (port != null && port.frp() instanceof zjl in) {
                        Integer through = c.savedVia.get(s);
                        Node dest = null;
                        if (through != null) for (Node d : of(grid)) if (!d.tag && !d.origin && d.number == through) dest = d;
                        // 0.2.2: a cable parked through a destination waits until that destination is fed by this origin
                        if (through != null && in.byf() == c.source && (dest == null || dest.originNode() != origin)) continue;
                        c.savedTargets.remove(s);
                        c.savedVia.remove(s);
                        if (in.byf() == c.source) synchronized (c.targets) {
                            c.targets.put(in, ref(port)); repaint = true;
                            if (dest != null) c.via.put(in, dest); // dev.72
                            GridProbe.MOD.log("Harness: " + origin.label() + " takes back its cable to " + describe(port) + (dest != null ? " (through destination #" + dest.number + ")" : ""));
                        }
                    }
                }
            }
            PortRef src = c.sourceRef;
            if (c.source != null && src != null && !present.contains(src.module()) && replacedSource(origin, c, present, ports)) repaint = true;
            src = c.sourceRef;
            if (follow(origin, c, grid, ports)) { repaint = true; src = c.sourceRef; } // dev.206: the Grid is the truth
            if (c.source != null && src != null && !present.contains(src.module())) {
                GridProbe.MOD.log("Harness: the source module of a channel of " + origin.label() + " was deleted; the channel is empty until Undo brings it back");
                synchronized (c.targets) {
                    // dev.236 (dev.235 log: nothing came back; Undo restores the modules as new objects): kept as the side
                    // file keeps them, by cell and port, so the find-again code (as after a reload) takes them back
                    Saved from = toSaved(src);
                    if (from != null) {
                        c.savedSource = from;
                        for (Map.Entry<Object, PortRef> t : c.targets.entrySet()) {
                            Saved to = toSaved(t.getValue());
                            if (to == null || c.savedTargets.contains(to)) continue;
                            c.savedTargets.add(to);
                            Node d = c.via.get(t.getKey()); if (d != null) c.savedVia.put(to, d.number);
                        }
                    }
                }
                c.source = null; c.sourceRef = null; c.color = GREY;
                synchronized (c.targets) { c.targets.clear(); c.via.clear(); }
                repaint = true;
                continue;
            }
            if (replacedTargets(origin, c, present, ports)) repaint = true;
            synchronized (c.targets) {
                int before = c.targets.size();
                for (Map.Entry<Object, PortRef> t : c.targets.entrySet()) // dev.235: a deleted target module may come back (Undo)
                    if (t.getValue() != null && !present.contains(t.getValue().module())) {
                        Node d = c.via.get(t.getKey());
                        Saved to = toSaved(t.getValue()); // dev.236: found again by cell and port after Undo
                        if (to != null && !c.savedTargets.contains(to)) { c.savedTargets.add(to); if (d != null) c.savedVia.put(to, d.number); }
                    }
                c.targets.entrySet().removeIf(t -> !(t.getKey() instanceof zjl in) || (in.byf() != c.source && !waiting(in))
                        || (t.getValue() != null && !present.contains(t.getValue().module()))); // unplugged, or its module deleted
                c.via.keySet().retainAll(c.targets.keySet());
                if (c.targets.size() != before) {
                    repaint = true;
                    GridProbe.MOD.log("Harness: " + (before - c.targets.size()) + " cable(s) of " + origin.label() + " removed in the Grid"
                            + (c.targets.isEmpty() ? "; that output is pending again" : ""));
                }
            }
        }
        if (repaint) changed();
    }

    /**
     * dev.89 (deferred item 13): a module replaced from its right-click menu (ADSR to AD) is a new module at the
     * same cell, and Bitwig moves its cables to it. The channel's source left the Grid, but its targets are
     * still fed, all by one output of a module at the old source's cell: that output is the source now.
     */
    private static boolean replacedSource(Node origin, Channel c, Set<Object> present, List<fzc> ports) {
        Object old = c.sourceRef.module();
        if (!(old instanceof vQq was)) return false;
        tRH now = null;
        synchronized (c.targets) {
            for (Object t : c.targets.keySet()) {
                if (!(t instanceof zjl in) || in.byf() == null) continue;
                tRH feed = in.byf();
                if (now == null) now = feed; else if (now != feed) return false; // fed from different outputs: not one replacement
            }
        }
        if (now == null || now == c.source) return false;
        for (fzc port : ports) {
            if (port.frp() != now) continue;
            PortRef ref = ref(port);
            if (ref == null || !present.contains(ref.module()) || !(ref.module() instanceof vQq is) || is.MgQ() != was.MgQ() || is.unz() != was.unz()) return false;
            c.source = now; c.sourceRef = ref; c.color = port.Gak();
            GridProbe.MOD.log("Harness: the source module of a channel of " + origin.label() + " was replaced; the channel follows it to " + describe(port));
            return true;
        }
        return false;
    }

    /**
     * dev.89 (deferred item 13): a target module replaced: a new module at the old target's cell has an input
     * fed by the channel's source, with the same port id (else the same port index). That input is the target.
     */
    private static boolean replacedTargets(Node origin, Channel c, Set<Object> present, List<fzc> ports) {
        if (c.source == null) return false;
        boolean changed = false;
        synchronized (c.targets) {
            for (Map.Entry<Object, PortRef> t : new ArrayList<>(c.targets.entrySet())) {
                PortRef was = t.getValue();
                if (was == null || present.contains(was.module()) || !(was.module() instanceof vQq old)) continue;
                fzc best = null; boolean byId = false;
                for (fzc port : ports) {
                    if (!(port.frp() instanceof zjl in) || in.byf() != c.source || c.targets.containsKey(in)) continue;
                    PortRef ref = ref(port);
                    if (ref == null || !(ref.module() instanceof vQq is) || is.MgQ() != old.MgQ() || is.unz() != old.unz()) continue;
                    boolean sameId = was.id() != null && was.id().equals(ref.id());
                    if (best == null || (sameId && !byId) || (!byId && ref.index() == was.index())) { best = port; byId = sameId; }
                }
                if (best == null) continue;
                Node through = c.via.remove(t.getKey());
                c.targets.remove(t.getKey());
                zjl in = (zjl) best.frp();
                c.targets.put(in, ref(best));
                if (through != null) c.via.put(in, through);
                changed = true;
                GridProbe.MOD.log("Harness: a target module of " + origin.label() + " was replaced; the cable follows it to " + describe(best));
            }
        }
        return changed;
    }

    // ---- endpoints ----------------------------------------------------------------------------------

    static String id(Object endpoint) {
        try {
            if (endpoint instanceof sVW out) return out.mYH();
            if (endpoint instanceof Cwp in) return in.beI();
        } catch (RuntimeException | LinkageError ignored) { }
        return null;
    }

    /** Where a port widget's endpoint is: module, id, index among that module's ports of its kind. */
    static PortRef ref(fzc port) {
        gIF owner = SubGridPins.ancestor(port, gIF.class);
        if (owner == null) return null;
        boolean output = port.frp() instanceof tRH;
        List<gIF> none = new ArrayList<>();
        List<fzc> own = new ArrayList<>();
        SubGridPins.collect(owner, none, own);
        int index = 0, at = -1;
        for (fzc p : own) {
            if ((p.frp() instanceof tRH) != output || !(p.frp() instanceof tRH || p.frp() instanceof zjl)) continue;
            if (p == port) { at = index; break; }
            index++;
        }
        return new PortRef(owner.Fhl(), id(port.frp()), at);
    }

    private static fzc find(Saved s, List<gIF> modules, List<fzc> ports, boolean output) {
        for (gIF m : modules) {
            if (!(m.Fhl() instanceof vQq v) || v.MgQ() != s.x() || v.unz() != s.y()) continue;
            if (s.type() != null) { String t = SubGridStore.typeOf(v); if (t != null && !t.equals(s.type())) continue; } // 0.2.0: another module on that cell is not it
            List<gIF> none = new ArrayList<>();
            List<fzc> own = new ArrayList<>();
            SubGridPins.collect(m, none, own);
            List<fzc> kind = new ArrayList<>();
            for (fzc p : own) if (output ? p.frp() instanceof tRH : p.frp() instanceof zjl) kind.add(p);
            if (s.id() != null) for (fzc p : kind) if (s.id().equals(id(p.frp()))) return p;
            return s.index() >= 0 && s.index() < kind.size() ? kind.get(s.index()) : null;
        }
        return null;
    }

    static String describe(fzc port) {
        gIF owner = SubGridPins.ancestor(port, gIF.class);
        return (owner == null ? "?" : GridProbe.describe(owner.Fhl()).replaceAll("@.*", "")) + "." + id(port.frp());
    }

    // ---- wiring (hooks: press pick, drop pick, release) --------------------------------------------------

    /** A harness pin under the pointer: a block view, its row, which side. */
    record Spot(View view, int row, boolean port) { }

    private static volatile Spot HOVER;     // during a cable drag: the harness pin under the pointer
    private static volatile Spot PRESSED;   // a cable drag started on a destination pin
    private static volatile fzc PRESSED_PORT;
    private static volatile long DRAG_AT = Long.MIN_VALUE / 2; // last dropPick (a cable drag is under way)

    // dev.89 (deferred item 6): the harness pin under the pointer (pressPick is asked on hover), for the bottom bar
    private static volatile String HOVER_TITLE;
    private static volatile fha HOVER_CANVAS;
    private static volatile long HOVER_TITLE_AT;
    private static void hoverSpot(fha canvas, Spot s) {
        if (s == null) { if (HOVER_CANVAS == canvas) HOVER_TITLE = null; return; }
        Node n = s.view.node;
        String side = s.port ? "harness port" : n.tag ? "port tag" : n.origin ? "origin input" : "destination output";
        HOVER_TITLE = n.label() + " " + side + (s.port || n.tag ? "" : " " + (s.row + 1));
        HOVER_CANVAS = canvas; HOVER_TITLE_AT = System.currentTimeMillis();
    }
    /** dev.94: the hovered harness pin's title on any canvas (the hover bottom bar), or null. */
    static String hoverTitleAny() {
        String t = HOVER_TITLE;
        return t != null && System.currentTimeMillis() - HOVER_TITLE_AT < 400 ? t : null;
    }

    /** The hovered harness pin's title on this canvas, or null. */
    static String hoverTitle(Object widget) {
        String t = HOVER_TITLE;
        return t != null && widget == HOVER_CANVAS && System.currentTimeMillis() - HOVER_TITLE_AT < 600 ? t : null;
    }

    private static Spot spotAt(fha canvas, double x, double y) {
        for (View v : viewsOn(canvas)) {
            if (v.oRH() != v.editor) continue;
            DoublePoint local = epr.beI(canvas, x, y, v);
            Spot s = v.spot(local.beI(), local.Gef());
            if (s != null) return s;
        }
        return null;
    }

    /** Press on the canvas: a wired destination pin answers with its source's port, so Bitwig drags a cable from the source. */
    static Object pressPick(dwF root, double x, double y, Class<?> type) {
        // Bitwig also calls this on hover and many times a frame during a cable drag: while a drag is
        // under way the pin it came from must stay (else the cable jumps to the real source port).
        if (System.nanoTime() - DRAG_AT < 250_000_000L) return SubGridPins.pick(root, x, y, type);
        // dev.123: a drag that paused (no move for 250 ms) is still under way until its release: what it came from stays
        if (DRAGGING && System.nanoTime() - DRAG_AT < 30_000_000_000L) return SubGridPins.pick(root, x, y, type);
        PRESSED = null; PRESSED_PORT = null; REVERSE = null; REVERSE_PROXY = null;
        LAST_VIA = null; LAST_VIA_PORT = null; // dev.122
        if (root instanceof fha canvas && type == fzc.class) {
            try {
                Spot s = spotAt(canvas, x, y);
                lastPick = s; lastPickCanvas = canvas; lastPickX = x; lastPickY = y; lastPickAt = System.nanoTime(); // dev.118: for realPress
                hoverSpot(canvas, s); // dev.89: the bottom bar's title over a harness pin
                if (s != null) {
                    if (s.port) return null;
                    if (carriesHarness(s.view.node)) return null; // dev.72: its pin takes a harness cable (the block's own drag)
                    if (CLICKS >= 2) { doubleClick(s); return null; } // never Bitwig's own double-click on the stand-in or source port
                    if (s.view.node.origin && !s.view.node.receiverSide()) {
                        // An origin input: Bitwig drags from a stand-in input (drawn at the pin); the release
                        // wires the origin and the stand-in is never connected (commit hook).
                        fzc proxy = proxyInput(canvas);
                        if (proxy == null) return null;
                        REVERSE = s; REVERSE_PROXY = proxy;
                        return proxy;
                    }
                    Node pn = s.view.node;
                    Node named = pn.tag && pn.origin ? tagSender(pn, pn.tagName) : null; // dev.70: an unwired tag of a sent name
                    List<Channel> channels = named != null ? named.channels() : pn.channels();
                    Channel c = s.row < channels.size() ? channels.get(s.row) : null;
                    fzc source = c == null || c.source == null ? null : SubGridPins.registered(canvas, c.source);
                    if (source == null) { GridProbe.MOD.log("Harness: that output has no source yet (wire the origin's input first)"); return null; }
                    PRESSED = s; PRESSED_PORT = source;
                    LAST_VIA = pn; LAST_VIA_PORT = source; // dev.122: kept past the release, for an exposure made by this drag
                    return source;
                }
                if (CLICKS >= 2 && SubGridPins.doubleClickPin(canvas, x, y)) return null; // only the wires leaving the SubGrid
            } catch (RuntimeException | LinkageError failure) { once("press", failure); }
        }
        return SubGridPins.pick(root, x, y, type);
    }

    // dev.122: the block a cable drag came from (a receiver tag or a destination output), and the source port
    // Bitwig drags from; not cleared at the release, so the SubGrid panel's own release hook can read it
    private static volatile Node LAST_VIA;
    private static volatile fzc LAST_VIA_PORT;

    /** dev.126: after Bitwig's child layout, port tags go back to the middle of their cell. */
    static void centreTags(Object editor) {
        if (!(editor instanceof MOm e)) return;
        try {
            for (Object c : e.jn_()) {
                if (!(c instanceof View v) || !v.node.tag) continue;
                v.sCA(e.beI((long) v.node.x, Dr3.beI), e.beI((long) v.node.y, Dr3.Gef) + Math.round(v.node.topPx() * v.z()));
            }
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Port tag: centring after layout failed: " + failure); }
    }

    /** dev.122: the receiver tag or destination a drag from this source port came through, or null. */
    static String viaNote() { Node n = LAST_VIA; fzc p = LAST_VIA_PORT; return (n == null ? "none" : n.describe()) + (p == null ? "" : " from " + describe(p)); }

    static Node via(fzc from) {
        fzc p = LAST_VIA_PORT;
        return from != null && p != null && (from == p || from.frp() == p.frp()) ? LAST_VIA : null;
    }

    /** dev.122: the pin of an exposure's via block on this canvas, where it still passes on that endpoint; or null. */
    static double[] viaPin(fha canvas, qVP grid, boolean tag, int number, Object endpoint) {
        if (number <= 0 || endpoint == null) return null;
        for (Node n : of(grid)) {
            if (n.tag != tag || n.number != number || n.origin) continue;
            View v = viewOf(canvas, n);
            if (v == null || v.oRH() != v.editor) return null;
            List<Channel> chs = n.channels();
            for (int i = 0; i < chs.size(); i++) if (chs.get(i).source == endpoint) return v.pin(i, false);
            return null;
        }
        return null;
    }

    /** During a cable drag: over a harness pin, no native port (the pin is remembered for the release). */
    static volatile boolean DRAGGING; // dev.123: a cable drag under way (from its first move to its release)

    static Object dropPick(dwF root, double x, double y, Class<?> type) {
        DRAG_AT = System.nanoTime();
        DRAGGING = true;
        if (root instanceof fha canvas && type == fzc.class) {
            try {
                Spot s = spotAt(canvas, x, y);
                Spot before = HOVER;
                HOVER = s == null || s.port || carriesHarness(s.view.node) ? null : s; // dev.72: no wire into a harness tag
                if (before != HOVER && (before == null || HOVER == null || before.view != HOVER.view || before.row != HOVER.row)) {
                    if (before != null) before.view.OCx();
                    if (HOVER != null) HOVER.view.OCx();
                }
                if (s != null) return null;
            } catch (RuntimeException | LinkageError failure) { once("drop", failure); }
        }
        return SubGridPins.pick(root, x, y, type);
    }

    private static volatile boolean DRAG_PAINT; // the drag gesture is painting its cable (UI thread)

    /** The drag gesture's snapped cable (port to port): its ends are read through anchor(). */
    static void dragCable(fha canvas, ijY g, fzc from, fzc to, boolean flag) {
        DRAG_PAINT = true;
        try { canvas.beI(g, from, to, flag); } finally { DRAG_PAINT = false; }
    }

    // A stand-in input port: Bitwig's drag needs a real port to draw a snapped cable (with its arrow)
    // or to start from an input; the stand-in is drawn at a harness pin and never connected.
    private static volatile Spot REVERSE;       // a cable drag started on an origin input pin
    private static volatile fzc REVERSE_PROXY;  // ... from this stand-in input
    private static volatile fzc SNAP_PROXY;     // while painting: the stand-in drawn at SNAP_AT
    private static volatile double[] SNAP_AT;
    private static volatile zjl SKIP_COMMIT;    // the stand-in's commit to skip (after a release)

    /** An input port of the canvas to stand in for a harness pin: an unconnected one when possible. */
    static fzc proxyInput(fha canvas) {
        fzc any = null;
        try {
            for (Object o : canvas.byf) {
                if (!(o instanceof fzc p) || !(p.frp() instanceof zjl in)) continue;
                if (in.byf() == null) return p;
                if (any == null) any = p;
            }
        } catch (RuntimeException | LinkageError failure) { once("proxy", failure); }
        return any;
    }

    private static eKb at(double[] c, fzc port) {
        return new eKb(Math.round(c[0] - port.rtK() * .5), Math.round(c[1] - port.cBV() * .5));
    }

    /**
     * A cable end while the drag gesture paints: the destination pin a drag was pulled from, the
     * origin pin a reverse drag started on, the harness pin a drag is snapped to; else the SubGrid
     * pin or the port itself.
     */
    static eKb anchor(fha canvas, fzc port) {
        if (DRAG_PAINT) {
            try {
                Spot s = PRESSED, r = REVERSE;
                double[] snap = SNAP_AT;
                if (s != null && port == PRESSED_PORT) return at(s.view.pin(s.row, false), port);
                if (r != null && port == REVERSE_PROXY) return at(r.view.pin(r.row, true), port);
                if (snap != null && port == SNAP_PROXY) return at(snap, port);
            } catch (RuntimeException | LinkageError failure) { once("drag", failure); }
        }
        return SubGridPins.anchor(canvas, port);
    }

    /**
     * The drag gesture's free cable end: over an origin input pin, the cable is drawn snapped (with
     * Bitwig's arrow) to a stand-in input placed at the pin; over another harness pin it ends there.
     */
    static void dragToPoint(fha canvas, ijY g, fzc from, double x, double y, boolean a, boolean b) {
        Spot h = HOVER;
        if (h != null) {
            try {
                double[] p = h.view.pin(h.row, false);
                fzc proxy = h.view.node.origin && !h.view.node.receiverSide() && from != null && from.frp() instanceof tRH ? proxyInput(canvas) : null;
                if (proxy != null) {
                    SNAP_PROXY = proxy; SNAP_AT = p;
                    try { dragCable(canvas, g, from, proxy, true); return; }
                    finally { SNAP_PROXY = null; SNAP_AT = null; }
                }
                x = p[0]; y = p[1];
            } catch (RuntimeException | LinkageError failure) { once("snap", failure); }
        }
        canvas.beI(g, from, x, y, a, b);
    }

    /** Hook: Bitwig connects a dropped cable (H1Q.Gef(eqv)); the stand-in of an origin drag is skipped. */
    static void commit(zjl in, tRH out) {
        zjl skip = SKIP_COMMIT;
        SKIP_COMMIT = null;
        if (skip != null && in == skip) return;
        in.beI(out);
    }

    /** Where a dragged cable starts: at the destination pin it was pulled from. */
    static Yk dragBounds(dwF port, dwF root) {
        Spot s = PRESSED;
        Spot r = REVERSE;
        if (r != null && port == REVERSE_PROXY && port instanceof fzc p) {
            try {
                double[] c = r.view.pin(r.row, true);
                return new Yk(Math.round(c[0] - p.rtK() * .5), Math.round(c[1] - p.cBV() * .5), p.rtK(), p.cBV());
            } catch (RuntimeException | LinkageError failure) { once("drag", failure); }
        }
        if (s != null && port == PRESSED_PORT && root instanceof fha canvas && port instanceof fzc p) {
            try {
                double[] c = s.view.pin(s.row, false);
                return new Yk(Math.round(c[0] - p.rtK() * .5), Math.round(c[1] - p.cBV() * .5), p.rtK(), p.cBV());
            } catch (RuntimeException | LinkageError failure) { once("drag", failure); }
        }
        return SubGridPins.dragBounds(port, root);
    }

    /** Hook: a cable drag is released (Ruz.beI(dLg) ENTRY, before Bitwig commits it). */
    static void release(Ruz gesture) {
        Spot hover = HOVER, pressed = PRESSED;
        fzc pressedPort = PRESSED_PORT;
        Spot reverse = REVERSE; fzc proxy = REVERSE_PROXY;
        HOVER = null; PRESSED = null; PRESSED_PORT = null; REVERSE = null; REVERSE_PROXY = null;
        DRAG_AT = Long.MIN_VALUE / 2;
        DRAGGING = false;
        if (hover != null) hover.view.OCx();
        if (!(gesture instanceof H1Q drag)) return;
        try {
            fzc from = drag.unz, to = drag.Anf; // output port (or null), input port (or null)
            if (reverse != null && proxy != null && to == proxy) {
                if (proxy.frp() instanceof zjl standIn) { // Bitwig commits right after this hook (same call): skipped
                    SKIP_COMMIT = standIn;
                    bitwig.obf.drf.EO().asyncExec(() -> { if (SKIP_COMMIT == standIn) SKIP_COMMIT = null; }); // never left armed
                }
                if (from != null && from.frp() instanceof tRH out) wireOrigin(reverse.view.node, reverse.row, from, out);
                else GridProbe.MOD.log("Harness: cable from an origin input dropped away from an output; nothing changed");
            } else if (hover != null && hover.view.node.origin && from != null && to == null && from.frp() instanceof tRH out) {
                wireOrigin(hover.view.node, hover.row, from, out);
            } else if (hover != null && (!hover.view.node.origin || hover.view.node.receiverSide()) && from == null && to != null && to.frp() instanceof zjl in) {
                makeReceiver(hover.view.node); // dev.70: an unwired tag becomes a receiver (no-op otherwise)
                connectFromDestination(hover.view, hover.row, to, in);
            } else if (pressed != null && hover == null && from != null && from == pressedPort && to != null && to.frp() instanceof zjl in) {
                makeReceiver(pressed.view.node); // dev.70: no-op unless an unwired tag
                List<Channel> channels = pressed.view.node.channels();
                if (pressed.row < channels.size()) {
                    Channel c = channels.get(pressed.row);
                    synchronized (c.targets) { c.targets.put(in, ref(to)); c.via.put(in, pressed.view.node); } // Bitwig connects it right after this hook
                    GridProbe.MOD.log("Harness: " + pressed.view.node.label() + " output " + (pressed.row + 1) + " -> " + describe(to) + " (real cable from " + describe(from) + ")");
                    changed();
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            once("release", failure);
        }
    }

    /**
     * dev.116 (deferred item 23): a port tag's "Connect to" submenu, a menu alternative to dragging a wire.
     * A sender (or an unwired tag) lists module outputs to feed it; a receiver (or an unwired tag whose
     * name has a sender) lists module inputs it can feed. Same connections as the drags.
     */
    static void connectMenu(View view, bitwig.obf.dMt menu) {
        Node n = view.node;
        if (!n.tag || n.harnessTag) return;
        List<gIF> modules = new ArrayList<>();
        List<fzc> ports = new ArrayList<>();
        SubGridPins.collect(view.editor, modules, ports);
        boolean asSender = !n.decided || n.origin;
        Node sender = n.tagName == null ? null : tagSender(n, n.tagName);
        boolean asReceiver = !n.decided ? sender != null && sender != n : !n.origin;
        List<Channel> channels = n.channels();
        Channel ch = channels.isEmpty() ? null : channels.get(0);
        java.util.TreeMap<String, fzc> outs = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER), ins = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (fzc p : ports) {
            Object frp = p.frp();
            String label = describe(p);
            if (asSender && frp instanceof tRH out) { if (ch == null || ch.source != out) outs.putIfAbsent(label, p); }
            else if (asReceiver && frp instanceof zjl in) {
                boolean already = false;
                if (ch != null) synchronized (ch.targets) { already = ch.targets.containsKey(in); }
                if (!already) ins.putIfAbsent(label, p);
            }
        }
        if (outs.isEmpty() && ins.isEmpty()) return;
        bitwig.obf.dMt sub = bitwig.obf.dMt.MgQ(view);
        if (!outs.isEmpty()) {
            if (!ins.isEmpty()) sub.Gef("Module outputs (send)");
            for (var e : outs.entrySet()) {
                fzc p = e.getValue();
                sub.beI(e.getKey(), () -> { if (p.frp() instanceof tRH out) { wireOrigin(n, 0, p, out); GridProbe.MOD.log("Port tag: " + n.describe() + " connected from " + describe(p) + " (menu)"); } });
            }
        }
        if (!ins.isEmpty()) {
            if (!outs.isEmpty()) sub.Gef("Module inputs (receive)");
            for (var e : ins.entrySet()) {
                fzc p = e.getValue();
                sub.beI(e.getKey(), () -> {
                    if (!(p.frp() instanceof zjl in)) return;
                    makeReceiver(n);
                    syncTag(n); // the sender's current source
                    connectFromDestination(view, 0, p, in);
                    GridProbe.MOD.log("Port tag: " + n.describe() + " connected to " + describe(p) + " (menu)");
                });
            }
        }
        menu.Anf(bitwig.obf.dMT.beI("Connect to", sub));
    }

    private static void wireOrigin(Node origin, int row, fzc port, tRH out) {
        Channel c;
        if (origin.tag) { // dev.70: one wire in; one sender per name
            if (origin.harnessTag) { GridProbe.MOD.log("Port tag: " + origin.describe() + " carries a harness; a wire needs a tag of its own"); return; }
            Node other = tagSender(origin, origin.tagName);
            if (other != null && other != origin) { GridProbe.MOD.log("Port tag: \"" + origin.label() + "\" already has a sender; rename this tag to make it another sender"); return; }
            synchronized (origin.channels) { origin.channels.clear(); }
            row = 0; origin.origin = true; origin.decided = true;
        }
        synchronized (origin.channels) {
            for (Channel other : origin.channels) if (other.source == out) {
                GridProbe.MOD.log("Harness: " + describe(port) + " already feeds " + origin.label() + " channel " + (origin.channels.indexOf(other) + 1));
                return;
            }
            if (row >= origin.channels.size()) { c = new Channel(); origin.channels.add(c); row = origin.channels.size() - 1; }
            else c = origin.channels.get(row);
        }
        c.source = out; c.sourceRef = ref(port); c.color = port.Gak(); c.savedSource = null;
        synchronized (c.targets) { c.targets.clear(); }
        changed();
        GridProbe.MOD.log("Harness: " + origin.label() + " channel " + (row + 1) + " <- " + describe(port)
                + (origin.link == null ? " (no destination yet)" : " (pending until its destination output is wired)"));
    }

    /** Click count of the canvas press under way (hook on fha's press method, ENTRY). */
    static volatile int CLICKS;

    /**
     * dev.118: double-clicks on probe pins, counted on real presses only. dev.117 counted the press queries
     * Bitwig also sends on hover and after a drag, so a fresh connection was taken for a double-click and
     * removed again (log: "channel 1 <- ..." then "double-click on H1 input 1"). Real presses come to every
     * gesture's press event (hook on dtt.beI(dLf); Bitwig's cable gestures do not override it); the pin is
     * the one picked last for that press (pressPick). Bitwig's own count (CLICKS >= 2) still stops its own
     * double-click on the stand-in or source port, as before dev.117.
     */
    private static final long DOUBLE_NS = 450_000_000L;
    private static volatile Spot lastPick;
    private static volatile fha lastPickCanvas;
    private static volatile double lastPickX, lastPickY;
    private static volatile long lastPickAt;
    private static Object lastPressKey;
    private static long lastPressAt;

    /** A real press on a key: 2 when it follows a real press on the same key within 450 ms. */
    static synchronized int realClicks(Object key) {
        long now = System.nanoTime();
        boolean again = key != null && key.equals(lastPressKey) && now - lastPressAt <= DOUBLE_NS;
        lastPressKey = again ? null : key; // a third press starts over
        lastPressAt = now;
        return again ? 2 : 1;
    }

    /** Hook (dtt.beI(dLf) entry): a real press. On one of Bitwig's cable gestures from a probe pin, count it. */
    static void realPress(Object gesture) {
        if (!(gesture instanceof Ruz)) return;
        DRAGGING = false; // dev.123: a new press: no drag is under way (one cancelled without a release included)
        try {
            if (System.nanoTime() - lastPickAt > 1_000_000_000L) return;
            Spot s = lastPick;
            fha canvas = lastPickCanvas;
            if (s != null) {
                if (realClicks(java.util.List.of(s.view(), s.row())) < 2) return;
                PRESSED = null; PRESSED_PORT = null; REVERSE = null; REVERSE_PROXY = null; // the drag that follows changes nothing
                doubleClick(s);
            } else if (canvas != null) {
                double x = lastPickX, y = lastPickY;
                if (realClicks(java.util.List.of(canvas, Math.round(x / 8), Math.round(y / 8))) < 2) return;
                SubGridPins.doubleClickPin(canvas, x, y);
            }
        } catch (RuntimeException | LinkageError failure) { once("press count", failure); }
    }
    private static volatile long lastDoubleAt;
    private static volatile Spot lastDouble;

    /**
     * Double-click on a harness pin, as on a port in the Grid: its wire goes. On a destination output,
     * the real cables of that channel are removed; on an origin input, the wire in is removed too:
     * the channel's real cables and the channel (one undo step).
     */
    static void doubleClick(Spot s) {
        long now = System.nanoTime();
        Spot last = lastDouble;
        if (last != null && last.view() == s.view() && last.row() == s.row() && now - lastDoubleAt < 600_000_000L) return; // same double-click, asked again
        lastDouble = s; lastDoubleAt = now;
        try {
            bitwig.obf.drf.EO().asyncExec(() -> {
                try {
                    Node node = s.view().node;
                    List<Channel> channels = node.channels();
                    if (s.row() >= channels.size()) return;
                    Channel c = channels.get(s.row());
                    List<zjl> ins = new ArrayList<>();
                    // dev.88 (audit GVP-019, confirmed live): a destination removes only the cables made through it
                    // (the ownership rule the drawing uses); the whole channel goes only from its origin
                    synchronized (c.targets) {
                        for (Object k : c.targets.keySet()) {
                            if (!(k instanceof zjl in) || c.source == null || in.byf() != c.source) continue;
                            Node by = c.via.get(in);
                            if (!node.origin && by != null && by != node) continue; // a sibling destination's cable
                            ins.add(in);
                        }
                    }
                    // dev.117: a sender tag's wire in also carries its receivers' cables (each receiver keeps its own)
                    if (node.tag && node.origin && !node.harnessTag && c.source != null) {
                        for (Node r : tagReceivers(node, node.tagName)) {
                            List<Channel> rc = r.channels();
                            if (rc.isEmpty()) continue;
                            Channel own = rc.get(0);
                            synchronized (own.targets) {
                                for (Object k : own.targets.keySet()) if (k instanceof zjl in && in.byf() == c.source && !ins.contains(in)) ins.add(in);
                            }
                        }
                    }
                    if (ins.isEmpty() && !node.origin) { GridProbe.MOD.log("Harness: " + node.label() + " output " + (s.row() + 1) + " has no cables"); return; }
                    qVP grid = s.view().canvas.scr;
                    if (grid == null) grid = node.grid;
                    if (!ins.isEmpty()) {
                        grid.Gef("Remove cables through " + node.label());
                        try { for (zjl in : ins) in.beI((tRH) null); } finally { grid.mEL(); }
                    }
                    synchronized (c.targets) {
                        if (node.origin) { c.targets.clear(); c.via.clear(); }
                        else for (zjl in : ins) { c.targets.remove(in); c.via.remove(in); }
                    }
                    GridProbe.MOD.log("Harness: double-click on " + node.label() + (node.origin ? " input " : " output ") + (s.row() + 1)
                            + ": " + ins.size() + " real cable(s) removed");
                    if (node.origin) removeChannel(node, s.row()); else changed();
                } catch (RuntimeException | LinkageError failure) { once("double-click", failure); }
            });
        } catch (RuntimeException | LinkageError failure) { once("double-click", failure); }
    }

    /** A drag from a module input dropped on a destination output: connect the channel's source to it (undoable). */
    private static void connectFromDestination(View view, int row, fzc port, zjl in) {
        List<Channel> channels = view.node.channels();
        Channel c = row < channels.size() ? channels.get(row) : null;
        if (c == null || c.source == null) { GridProbe.MOD.log("Harness: that output has no source yet"); return; }
        qVP grid = view.canvas.scr;
        if (grid == null) grid = view.node.grid;
        grid.Gef("Connect through " + view.node.label());
        try { in.beI(c.source); } finally { grid.mEL(); }
        synchronized (c.targets) { c.targets.put(in, ref(port)); c.via.put(in, view.node); }
        changed();
        GridProbe.MOD.log("Harness: " + view.node.label() + " output " + (row + 1) + " -> " + describe(port) + " (real cable made)");
    }

    // ---- drawing (paint path: no logging per frame) ----------------------------------------------------

    /** Hook: fha.Anf(g) ENTRY. Harness cables and the stubs into origin pins, under the cables. */
    static void frame(fha canvas, ijY g) {
        List<View> views = viewsOn(canvas);
        if (views.isEmpty() && LINKING == null) return;
        try {
            double s = scale(g);
            CableStyle style = CableStyle.NATIVE;
            for (View v : views) {
                if (v.oRH() != v.editor) continue;
                style = style(v.node.grid);
                if (v.node.tag && v.node.harnessTag) { // dev.72: a receiver tag's harness cable to its destination
                    View out = v.node.origin || v.node.out == null ? null : viewOf(canvas, v.node.out);
                    if (out != null && out.oRH() == out.editor && !expanded) trunk(g, v.port(), out.port(), v.node.color(), s);
                    continue;
                }
                if (!v.node.origin) continue;
                List<Channel> channels = v.node.channels();
                for (int i = 0; i < channels.size(); i++) {
                    Channel c = channels.get(i);
                    if (c.source == null) continue;
                    boolean made; synchronized (c.targets) { made = !c.targets.isEmpty(); }
                    if (expanded && made) continue; // drawn as the real cables
                    fzc src = SubGridPins.registered(canvas, c.source);
                    double[] from = src == null ? null : Harnesses.point(canvas, src), to = v.pin(i, true);
                    if (from != null) stub(g, from, to, c.color, style, s);
                }
                View dest = v.node.link == null ? null : viewOf(canvas, v.node.link);
                if (dest != null && dest.oRH() == dest.editor && !expanded) trunk(g, v.port(), dest.port(), v.node.color(), s);
            }
            LinkDrag drag = LINKING;
            if (drag != null && drag.moved && drag.from.canvas == canvas) trunk(g, drag.from.port(), new double[]{drag.cx, drag.cy}, drag.from.node.color(), s);
        } catch (RuntimeException | LinkageError failure) {
            once("frame", failure);
        }
    }

    /**
     * Hook: one native cable. True when drawn here (a harness channel's stub from its destination pin,
     * or the probe's cable style); false: the caller draws it natively.
     */
    static boolean cable(fha canvas, ijY g, fzc source, fzc target, boolean flag) {
        if (flag) return false; // a cable being dragged
        try {
            List<View> views = viewsOn(canvas);
            qVP grid = canvas.scr;
            double s = scale(g);
            if (!expanded && source.frp() instanceof tRH out && target.frp() instanceof zjl in) {
                for (View v : views) {
                    if (v.node.origin || v.node.link == null || v.oRH() != v.editor || (v.node.tag && v.node.harnessTag)) continue;
                    List<Channel> channels = v.node.channels();
                    for (int i = 0; i < channels.size(); i++) {
                        Channel c = channels.get(i);
                        if (c.source != out) continue;
                        boolean through; synchronized (c.targets) { Node by = c.via.get(in); through = c.targets.containsKey(in) && (by == null || by == v.node); }
                        if (!through) continue;
                        double[] to = point(canvas, target);
                        if (to == null) return false;
                        stub(g, v.pin(i, false), to, c.color, style(v.node.grid), s);
                        return true;
                    }
                }
            }
            CableStyle style = style(grid);
            if (style == CableStyle.NATIVE) return false;
            double[] p1 = point(canvas, source), p2 = point(canvas, target);
            if (p1 == null || p2 == null) return false;
            double dx = p2[0] - p1[0], dist = Math.hypot(dx, p2[1] - p1[1]);
            double sag = Math.min(dist * .33, 40 * s) + 6 * s;
            curve(g, p1[0], p1[1], p1[0] + dx * .25, p1[1] + sag, p2[0] - dx * .25, p2[1] + sag, p2[0], p2[1], source.Gak(), style, s);
            return true;
        } catch (RuntimeException | LinkageError failure) {
            once("cable", failure);
            return false;
        }
    }

    /** A stub leaving and arriving horizontally (outputs to the right, inputs from the left). */
    private static void stub(ijY g, double[] from, double[] to, SZB color, CableStyle style, double s) {
        double k = Math.max(Math.abs(to[0] - from[0]) * .5, 24 * s);
        curve(g, from[0], from[1], from[0] + k, from[1], to[0] - k, to[1], to[0], to[1], color, style, s);
    }

    /** The harness cable: thick, in the harness colour, with a dark edge and a dashed centre line. */
    private static void trunk(ijY g, double[] a, double[] b, SZB color, double s) {
        double k = Math.max(Math.abs(b[0] - a[0]) * .45, 30 * s);
        double c1x = a[0] + k, c1y = a[1], c2x = b[0] - k, c2y = b[1];
        buttCaps(g);
        // dev.65: the Thick + Patterns look of the channel wires, always dashed (whatever the colour), wider
        g.BBg(9 * s); g.sCA(SHADOW.beI(.35f)); path(g, a[0] + s, a[1] + 1.5 * s, c1x + s, c1y + 1.5 * s, c2x + s, c2y + 1.5 * s, b[0] + s, b[1] + 1.5 * s); g.wLf();
        g.BBg(7 * s); g.sCA(shade(color, .5)); path(g, a[0], a[1], c1x, c1y, c2x, c2y, b[0], b[1]); g.wLf();
        g.beI(new double[]{12 * s, 6 * s}, 0); g.sCA(color); path(g, a[0], a[1], c1x, c1y, c2x, c2y, b[0], b[1]); g.wLf();
        g.beI(new double[0], 0);
    }

    /** A cable-like curve: a dark edge, then the colour; patterns by colour in Thick + Patterns. */
    private static void curve(ijY g, double x1, double y1, double c1x, double c1y, double c2x, double c2y, double x2, double y2,
                              SZB color, CableStyle style, double s) {
        double width = (style == CableStyle.NATIVE ? 2.5 : 4.25) * s;
        buttCaps(g);
        g.BBg(width + 2 * s); g.sCA(SHADOW.beI(.35f)); path(g, x1 + s, y1 + s, c1x + s, c1y + s, c2x + s, c2y + s, x2 + s, y2 + s); g.wLf();
        double[] dash = style == CableStyle.PATTERNS ? dash(color, s) : null;
        if (dash == null) { g.BBg(width); g.sCA(color); path(g, x1, y1, c1x, c1y, c2x, c2y, x2, y2); g.wLf(); return; }
        g.BBg(width); g.sCA(shade(color, .5)); path(g, x1, y1, c1x, c1y, c2x, c2y, x2, y2); g.wLf();
        g.beI(dash, 0); g.sCA(color); path(g, x1, y1, c1x, c1y, c2x, c2y, x2, y2); g.wLf();
        g.beI(new double[0], 0);
    }

    /** One pattern per signal colour (Bitwig colours ports by signal kind): by hue band. Null: solid. */
    private static double[] dash(SZB color, double s) {
        float r = color.MgQ(), gr = color.BBg(), b = color.unz();
        float max = Math.max(r, Math.max(gr, b)), min = Math.min(r, Math.min(gr, b));
        if (max - min < .08f) return new double[]{2 * s, 3 * s}; // grey: dotted
        double hue;
        if (max == r) hue = ((gr - b) / (max - min) + 6) % 6;
        else if (max == gr) hue = (b - r) / (max - min) + 2;
        else hue = (r - gr) / (max - min) + 4;
        int band = (int) Math.floor(hue / 1.5) % 4; // four bands of 90 degrees
        return switch (band) {
            case 0 -> null;                                       // solid
            case 1 -> new double[]{10 * s, 5 * s};                // long dash
            case 2 -> new double[]{4 * s, 4 * s};                 // short dash
            default -> new double[]{10 * s, 3 * s, 2 * s, 3 * s}; // dot-dash
        };
    }

    private static void path(ijY g, double x1, double y1, double c1x, double c1y, double c2x, double c2y, double x2, double y2) {
        g.Gef(x1, y1);                        // move to
        g.beI(c1x, c1y, c2x, c2y, x2, y2);    // curve to
    }

    private static void buttCaps(ijY g) {
        try { g.beI(com.bitwig.graphics.Tlo.beI); } catch (RuntimeException | LinkageError ignored) { } // BUTT, as the native cable
    }

    private static SZB shade(SZB c, double f) { return new SZB(c.MgQ() * f, c.BBg() * f, c.unz() * f); }

    private static double scale(ijY g) { double s = g.sCA(); return s > 0 && s < 100 ? s : 1; }

    /** Centre of a port where its cable starts: at its SubGrid pin when it has one. */
    static double[] point(fha canvas, fzc port) {
        eKb a = SubGridPins.anchor(canvas, port);
        if (a == null) return null;
        return new double[]{a.MgQ() + port.rtK() * .5, a.Anf() + port.cBV() * .5};
    }

    // ---- gestures on the blocks ----------------------------------------------------------------------

    private static volatile LinkDrag LINKING;

    /** Drag from a harness port to the other kind of block: the harness cable. */
    static final class LinkDrag extends dtt {
        final View from;
        volatile double cx, cy; // pointer, canvas coordinates
        volatile boolean moved;

        LinkDrag(View from) { this.from = from; double[] p = from.port(); cx = p[0]; cy = p[1]; }

        /** A block under a canvas point that takes this harness cable (the drop test, also used to snap). */
        View target(double x, double y) {
            for (View v : viewsOn(from.canvas)) {
                if (v == from || v.oRH() != v.editor || v.node.grid != from.node.grid) continue;
                if (v.node.tag ? from.node.tag : !from.node.tag && v.node.origin == from.node.origin) continue; // dev.72: tags take harness cables
                if (v.node.tag && v.node.decided && !v.node.harnessTag) continue; // a wire tag
                DoublePoint local = epr.beI(from.canvas, x, y, v);
                double s = v.z(), h = v.node.tag ? TAG_H : v.node.heightPx();
                if (local.beI() >= -6 * s && local.Gef() >= -6 * s && local.beI() <= (WIDTH + 6) * s && local.Gef() <= (h + 6) * s) return v;
            }
            return null;
        }
        // dev.89 (deferred item 6): bottom-bar texts
        @Override public String e_(double x, double y) { return from.node.label(); }
        @Override public String i_(double x, double y) { return "Harness port of " + from.node.describe(); }
        @Override public String sCA(double x, double y, bitwig.obf.eqv mods) { return "Connect a harness"; }

        private volatile boolean cancelled; // dev.118: a double-click, not a drag

        // The real press (Bitwig picked this gesture during a hover query, before any click).
        // dev.117/118: a double-click on a harness port (or a harness tag's pin) removes its harness cable, as a
        // double-click on a port removes its wire; counted here, on real presses only.
        @Override public void beI(dLf press) {
            super.beI(press);
            ProbeSelection.gestureStarted();
            Node node = from.node;
            if (realClicks(java.util.List.of(from, "harness port")) >= 2) {
                cancelled = true;
                LINKING = null;
                boolean linked = node.tag ? (node.origin ? node.link != null : node.out != null) : node.link != null;
                if (linked) bitwig.obf.drf.EO().asyncExec(() -> {
                    try { unlink(node); GridProbe.MOD.log("Harness: double-click on the harness port of " + node.label() + ": harness cable removed"); }
                    catch (RuntimeException | LinkageError failure) { once("port double-click", failure); }
                });
                return;
            }
            LINKING = this;
        }

        @Override public boolean jD_() { return true; }

        /** The gesture ends (released or cancelled): no rubber band left behind. */
        @Override public void unz() {
            super.unz();
            if (LINKING == this) { LINKING = null; repaint(from.canvas); }
            ProbeSelection.gestureEnded();
        }

        @Override public void beI(dLk drag) {
            super.beI(drag);
            if (cancelled) return;
            try {
                DoublePoint at = epr.beI(from, drag.wLf(), drag.dvk(), from.canvas);
                cx = at.beI(); cy = at.Gef();
                LINKING = this; // dev.117: the gesture being dragged, for the release
                // dev.116 (deferred item 24): over a block that takes this harness cable, it snaps to its port
                View target = target(cx, cy);
                if (target != null) { double[] p = target.port(); cx = p[0]; cy = p[1]; }
                moved = true;
                from.canvas.OCx();
            } catch (RuntimeException | LinkageError failure) { once("link drag", failure); }
        }

        @Override public void beI(dLg release) {
            super.beI(release);
            // dev.117: the release can come to another gesture object than the drag (dev.101): use the one dragged
            LinkDrag d = LINKING != null && LINKING.moved ? LINKING : this;
            LINKING = null;
            if (d.cancelled || !d.moved) { repaint(from.canvas); return; } // dev.118: a click or double-click, no drag
            try {
                View v = d.target(d.cx, d.cy);
                if (v != null) { connectHarness(d.from.node, v.node); return; }
                GridProbe.MOD.log("Harness: harness cable dropped away from a " + (from.node.tag ? "harness" : from.node.origin ? "destination or tag" : "origin or tag") + " block; nothing changed");
            } catch (RuntimeException | LinkageError failure) {
                once("link", failure);
            } finally {
                repaint(from.canvas);
            }
        }
    }

    /** dev.224: moves a node's block widgets to its cell now (a multi-selection move), as a block drag does. */
    static void moveNow(Node n) {
        List<View> views = new ArrayList<>();
        synchronized (VIEWS) { for (List<View> l : VIEWS.values()) for (View o : l) if (o.node == n) views.add(o); }
        for (View v : views) {
            try {
                v.builtX = n.x; v.builtY = n.y;
                v.sCA(v.editor.beI((long) n.x, Dr3.beI), v.editor.beI((long) n.y, Dr3.Gef) + Math.round(n.topPx() * v.z()));
                v.OCx();
                repaint(v.canvas);
            } catch (RuntimeException | LinkageError failure) { once("group move", failure); }
        }
    }

    /** Drag on the block body: moves it cell by cell (probe only). */
    static final class Move extends dtt {
        private final View view;
        private final DoublePoint press;
        private final int startX, startY;

        @Override public String e_(double x, double y) { return view.node.label(); } // dev.89: bottom-bar texts
        @Override public String i_(double x, double y) { return view.node.tag ? "Port tag: " + view.node.describe() : "Harness " + view.node.describe(); }
        @Override public String beI(double x, double y, bitwig.obf.eqv mods) { return "Select"; }
        @Override public String sCA(double x, double y, bitwig.obf.eqv mods) { return "Move"; }

        Move(View view, double x, double y) {
            this.view = view;
            this.press = epr.beI(view, x, y, view.editor);
            this.startX = view.node.x; this.startY = view.node.y;
        }

        private GroupMove group; // dev.224: a press on a block of a multi-selection moves them all
        private boolean toggled;  // dev.224: Shift-click: added or taken out, no move

        // The real press: select now (the press method also answers hover queries).
        @Override public void beI(dLf press) {
            super.beI(press);
            SubGridPins.blockGesture();
            if (SubGridPins.shift(press)) { toggled = true; ProbeSelection.toggle(view.node, view.editor, view.canvas); }
            else if (ProbeSelection.inMulti(view.node)) group = GroupMove.forBlock(view.editor, view.node);
            else ProbeSelection.select(view.node, view.editor, view.canvas);
            ProbeSelection.gestureStarted();
        }

        @Override public boolean jD_() { return true; }

        @Override public void unz() { super.unz(); ProbeSelection.gestureEnded(); }

        @Override public void beI(dLk drag) {
            super.beI(drag);
            if (toggled) return;
            try {
                DoublePoint at = epr.beI(view, drag.wLf(), drag.dvk(), view.editor);
                double cellW = view.editor.beI(1L, Dr3.beI) - view.editor.beI(0L, Dr3.beI);
                double cellH = view.editor.beI(1L, Dr3.Gef) - view.editor.beI(0L, Dr3.Gef);
                int x = startX + (int) Math.round((at.beI() - press.beI()) / Math.max(1, cellW));
                int y = startY + (int) Math.round((at.Gef() - press.Gef()) / Math.max(1, cellH));
                if (group != null) { group.to(x - startX, y - startY); return; }
                if (x == view.node.x && y == view.node.y) return;
                view.node.x = x; view.node.y = y;
                // Move the widget now, in the same step as the cable (which is drawn from the cell);
                // waiting for the probe tick made the block lag behind its cable (dev.47 report).
                view.builtX = x; view.builtY = y;
                view.sCA(view.editor.beI((long) x, Dr3.beI), view.editor.beI((long) y, Dr3.Gef) + Math.round(view.node.topPx() * view.z())); // dev.125
                view.OCx();
                repaint(view.canvas);
                synchronized (VIEWS) { for (List<View> l : VIEWS.values()) for (View o : l) if (o != view && o.node == view.node) o.dirty = true; }
            } catch (RuntimeException | LinkageError failure) { once("move", failure); }
        }

        @Override public void beI(dLg release) {
            super.beI(release);
            ProbeSelection.gestureEnded();
            if (toggled) return;
            if (group != null) { // dev.224: moved together; a plain click (no move) selects just this block
                if (group.dx() != 0 || group.dy() != 0) group.finish();
                else ProbeSelection.select(view.node, view.editor, view.canvas);
                return;
            }
            if (view.node.x != startX || view.node.y != startY) {
                GridProbe.MOD.log("Harness: moved " + view.node.describe() + " to view cell (" + view.node.x + "," + view.node.y + ") (probe only)");
                Node n = view.node; int[] from = { startX, startY }, to = { n.x, n.y }; // dev.140: Undo puts it back
                ProbeUndo.record(n.grid, "move " + n.describe(), () -> { n.x = from[0]; n.y = from[1]; changed(); }, () -> { n.x = to[0]; n.y = to[1]; changed(); });
            }
        }
    }

    /** A harness block in one projected editor: a Grid child placed by cell, painting its pins. */
    static final class View extends dwF implements B3U {
        final Node node;
        final MOm editor;
        final fha canvas;
        volatile boolean dirty;
        int builtRows = -1, builtX = Integer.MIN_VALUE, builtY = Integer.MIN_VALUE;
        double builtZoom = 1;

        View(Node node, MOm editor, fha canvas) { this.node = node; this.editor = editor; this.canvas = canvas; iz_(); }

        @Override public int Gef() { return node.x; }
        @Override public int sCA() { return node.y; }
        @Override public uXa ttX() { double s = z(); builtZoom = s; return new uXa(Math.round(WIDTH * s), Math.round(node.heightPx() * s)); }
        @Override public void beI(boolean selected) { }
        @Override public lIl MgQ() { return null; }
        @Override public dwF neH() { return this; }
        @Override public boolean iD_() { return true; }
        @Override public boolean c_(double x, double y) { return true; }

        double z() { double s = Lna(); return s > 0 && s < 100 ? s : 1; }

        /** The pin or port at a local (zoomed) point, or null. */
        Spot spot(double x, double y) {
            double s = z(); x /= s; y /= s;
            if (node.tag) { // dev.70: one pin, on the flat end; the rest is the body (move, menu)
                double px = node.receiverSide() ? WIDTH - PIN_X : PIN_X;
                return Math.abs(x - px) <= HIT && Math.abs(y - TAG_H / 2.0) <= HIT ? new Spot(this, 0, false) : null;
            }
            double portX = node.origin ? PORT_X : WIDTH - PORT_X;
            if (Math.abs(x - portX) <= PORT_HALF + 3 && Math.abs(y - node.portY()) <= PORT_HALF + 3) return new Spot(this, -1, true);
            double pinX = node.origin ? PIN_X : WIDTH - PIN_X;
            if (Math.abs(x - pinX) > HIT) return null;
            int rows = node.rows();
            for (int i = 0; i < rows; i++) if (Math.abs(y - (ROW0 + i * ROW)) <= HIT) return new Spot(this, i, false);
            return null;
        }

        /**
         * A block-unit point in canvas coordinates, from the block's cell (where it is going), not from
         * the widget's current bounds: Bitwig moves the widget in a later layout pass.
         */
        double[] toCanvas(double bx, double by) {
            double s = z();
            long ex = editor.beI((long) node.x, Dr3.beI), ey = editor.beI((long) node.y, Dr3.Gef);
            DoublePoint c = epr.beI(editor, ex + bx * s, ey + (node.topPx() + by) * s, canvas);
            return new double[]{c.beI(), c.Gef()};
        }

        /** A pin centre in canvas coordinates. */
        double[] pin(int row, boolean originSide) {
            if (node.tag) return toCanvas(node.receiverSide() ? WIDTH - PIN_X : PIN_X, TAG_H / 2.0);
            return toCanvas(node.origin ? PIN_X : WIDTH - PIN_X, ROW0 + row * ROW);
        }

        /** The harness port centre in canvas coordinates (the outer edge of the port square). */
        double[] port() {
            if (node.tag) return pin(0, false); // dev.72: a tag's one pin is its harness port too
            return toCanvas(node.origin ? PORT_X + PORT_HALF : WIDTH - PORT_X - PORT_HALF, node.portY());
        }

        @Override public dtt beI(eqw button, double x, double y, eqv modifiers, int clicks) {
            try {
                if (!eqw.beI.equals(button)) return null;
                // Bitwig asks this on every mouse move too (clicks 0) and uses the answer for the next
                // press, so the gesture is returned either way; it selects only on a real press (Move).
                Spot s = spot(x, y);
                if (s != null && s.port) return new LinkDrag(this);
                if (s != null && carriesHarness(node)) return new LinkDrag(this); // dev.72: a harness tag's pin drags a harness cable
                if (s != null) return null; // a pin: the press reaches the cable canvas (pressPick)
                return new Move(this, x, y);
            } catch (RuntimeException | LinkageError failure) {
                once("press", failure);
                return null;
            }
        }

        @Override public void beI(dMt menu, double x, double y, eqv modifiers) {
            try {
                SubGridPins.blockGesture();
                ProbeSelection.select(node, editor, canvas);
                Spot s = spot(x, y);
                if (node.tag) { PortTags.tagMenu(this, menu); return; } // dev.70
                if (node.origin && s != null && !s.port && s.row < node.channels().size()) {
                    int row = s.row;
                    menu.beI("Remove Channel " + (row + 1), () -> removeChannel(node, row));
                }
                if (node.link != null) menu.beI("Disconnect Harness Cable", () -> unlink(node));
                menu.beI(node.origin ? "Remove Origin " + node.label() : "Remove Destination", () -> remove(node));
            } catch (RuntimeException | LinkageError failure) {
                once("menu", failure);
            }
        }

        private void font(ijY g) {
            try { g.beI(kJ_().beI(MXz().XnJ(), this)); } catch (RuntimeException | LinkageError ignored) { }
        }

        @Override public void Gef(ijY g) {
            try {
                if (node.tag) { paintTag(g); return; }
                double s = z(), w = WIDTH * s, h = node.heightPx() * s;
                SZB color = node.color();
                g.sCA(0.5, 0.5, w - 1, h - 1, 3 * s); g.sCA(BODY); g.scr();
                // dev.112: no outline (was the harness colour); the harness icon in the middle instead
                icon(g, WIDTH / 2.0 * s, node.portY() * s, s, node.origin, node.link != null || node.origin ? color : GREY);
                if (ProbeSelection.is(node)) { g.BBg(2 * s); g.sCA(2.5, 2.5, w - 5, h - 5, 2 * s); g.sCA(SELECTED); g.wLf(); }
                font(g);
                String title = node.origin ? node.label() : node.link == null ? "dest" : node.link.tag && node.originNode() == null ? node.link.label() : node.label(); // dev.72
                g.beI((w - g.beI(title).sCA()) / 2, 15 * s, title, node.link != null || node.origin ? color : TEXT);
                List<Channel> channels = node.channels();
                Spot hover = HOVER;
                for (int i = 0; i < node.rows(); i++) {
                    double px = (node.origin ? PIN_X : WIDTH - PIN_X) * s, py = (ROW0 + i * ROW) * s;
                    Channel c = i < channels.size() ? channels.get(i) : null;
                    boolean hot = hover != null && hover.view == this && hover.row == i;
                    g.BBg((hot ? 2 : 1.25) * s);
                    if (c == null || c.source == null) { // dormant or empty: a dashed grey ring
                        g.beI(new double[]{2 * s, 2 * s}, 0);
                        g.Gef(px, py, PIN_RADIUS * s); g.sCA(hot ? TEXT : GREY); g.wLf();
                        g.beI(new double[0], 0);
                        continue;
                    }
                    g.Gef(px, py, PIN_RADIUS * s); g.sCA(BODY); g.scr();
                    if (node.origin) { g.Gef(px, py, PIN_RADIUS * s); g.sCA(c.color); g.scr(); continue; }
                    // dev.115: the ring in the port's colour (was amber until wired); the centre dot once a cable leaves it
                    boolean made; synchronized (c.targets) { made = !c.targets.isEmpty(); }
                    g.Gef(px, py, PIN_RADIUS * s); g.sCA(c.color); g.wLf();
                    if (made) { g.Gef(px, py, 1.6 * s); g.sCA(c.color); g.scr(); }
                }
                // harness port: a square on the edge facing the harness cable
                double cx = (node.origin ? PORT_X : WIDTH - PORT_X) * s, cy = node.portY() * s, half = PORT_HALF * s;
                if (node.link != null) { // joined: a filled square in the harness colour
                    g.sCA(cx - half, cy - half, 2 * half, 2 * half, 1.5 * s); g.sCA(color); g.scr();
                } else { // free: an empty dashed square, like the dormant pin (dev.45: it looked pre-wired)
                    g.sCA(cx - half, cy - half, 2 * half, 2 * half, 1.5 * s); g.sCA(BODY); g.scr();
                    g.BBg(1.25 * s); g.beI(new double[]{2 * s, 2 * s}, 0);
                    g.sCA(cx - half, cy - half, 2 * half, 2 * half, 1.5 * s); g.sCA(GREY); g.wLf();
                    g.beI(new double[0], 0);
                }
            } catch (RuntimeException | LinkageError failure) {
                once("block paint", failure);
            }
        }

        /**
         * dev.70: a tag block. The pin sits on the flat end; the arrow points away from it: to the right
         * on a sender (wired from a module output), to the left on a receiver (wired to module inputs).
         * Unwired: dashed grey; a second sender of its name: dashed red.
         */
        private void paintTag(ijY g) {
            double s = z(), w = WIDTH * s, h = TAG_H * s, tip = 11 * s;
            boolean left = node.receiverSide(); // arrow to the left, pin on the right
            boolean red = tagConflict(node), unwired = !node.decided;
            SZB color = red ? RED : node.color();
            double t = 1.5 * s, b = h - 1.5 * s, mid = h / 2;
            for (int pass = 0; pass < 2; pass++) {
                if (left) { g.Gef(0.5 + tip, t); g.beI(w - 0.5, t); g.beI(w - 0.5, b); g.beI(0.5 + tip, b); g.beI(0.5, mid); g.ymo(); }
                else { g.Gef(0.5, t); g.beI(w - 0.5 - tip, t); g.beI(w - 0.5, mid); g.beI(w - 0.5 - tip, b); g.beI(0.5, b); g.ymo(); }
                if (pass == 0) { g.sCA(BODY); g.scr(); continue; }
                boolean dashed = red || unwired;
                g.BBg((ProbeSelection.is(node) ? 2.25 : 1.5) * s);
                if (dashed) g.beI(new double[]{3 * s, 2.5 * s}, 0);
                g.sCA(ProbeSelection.is(node) ? SELECTED : unwired ? GREY : color); g.wLf();
                if (dashed) g.beI(new double[0], 0);
            }
            // the pin
            double px = (left ? WIDTH - PIN_X : PIN_X) * s, py = mid;
            List<Channel> channels = node.channels();
            Channel c = channels.isEmpty() ? null : channels.get(0);
            Spot hover = HOVER;
            boolean hot = hover != null && hover.view == this;
            g.BBg((hot ? 2 : 1.25) * s);
            if (carriesHarness(node)) { // dev.72: a harness pin, square as on a harness block
                double half = PORT_HALF * s;
                boolean joined = node.harnessTag && (node.origin ? node.link != null : node.out != null);
                g.sCA(px - half, py - half, 2 * half, 2 * half, 1.5 * s); g.sCA(joined ? color : BODY); g.scr();
                if (!joined) {
                    g.beI(new double[]{2 * s, 2 * s}, 0);
                    g.sCA(px - half, py - half, 2 * half, 2 * half, 1.5 * s); g.sCA(GREY); g.wLf();
                    g.beI(new double[0], 0);
                }
            } else if (c == null || c.source == null) {
                g.beI(new double[]{2 * s, 2 * s}, 0);
                g.Gef(px, py, PIN_RADIUS * s); g.sCA(hot ? TEXT : GREY); g.wLf();
                g.beI(new double[0], 0);
            } else if (node.origin) { g.Gef(px, py, PIN_RADIUS * s); g.sCA(c.color); g.scr(); }
            else {
                boolean made; synchronized (c.targets) { made = !c.targets.isEmpty(); } // dev.115: as the destination pins
                g.Gef(px, py, PIN_RADIUS * s); g.sCA(c.color); g.wLf();
                if (made) { g.Gef(px, py, 1.6 * s); g.sCA(c.color); g.scr(); }
            }
            // the name, between the pin and the arrow
            font(g);
            String text = node.label();
            double from = left ? tip + 3 * s : (PIN_X + PIN_RADIUS + 3) * s;
            double to = left ? (WIDTH - PIN_X - PIN_RADIUS - 3) * s : w - tip - 3 * s;
            double tw = g.beI(text).sCA();
            while (tw > to - from && text.length() > 2) { text = text.substring(0, text.length() - 2) + "\u2026"; tw = g.beI(text).sCA(); }
            g.beI(from + Math.max(0, (to - from - tw) / 2), mid + 4 * s, text, red ? RED_TEXT : unwired ? TEXT : lighter(color));
        }
    }

    static void removeChannel(Node origin, int row) {
        synchronized (origin.channels) { if (row < origin.channels.size()) origin.channels.remove(row); }
        changed();
        GridProbe.MOD.log("Harness: removed channel " + (row + 1) + " of " + origin.label() + " (real cables unchanged)");
    }

    /** Context menu over a harness block: the block answers (hook on dwF.gNZ via SubGridPins.menuTarget). */
    static dwF menuTarget(dwF root, double x, double y) {
        List<View> views;
        synchronized (VIEWS) { views = new ArrayList<>(); for (List<View> l : VIEWS.values()) views.addAll(l); }
        for (View v : views) {
            if (v.oRH() != v.editor || !isAncestor(root, v)) continue;
            DoublePoint local = epr.beI(root, x, y, v);
            if (local.beI() >= 0 && local.Gef() >= 0 && local.beI() <= v.rtK() && local.Gef() <= v.cBV()) return v;
        }
        return null;
    }

    private static boolean isAncestor(dwF root, dwF widget) {
        for (dwF w = widget; w != null; w = w.oRH()) if (w == root) return true;
        return false;
    }

    private static final Set<String> REPORTED = Collections.synchronizedSet(new java.util.HashSet<>());
    private static void once(String where, Throwable failure) {
        if (REPORTED.add(where)) GridProbe.MOD.log("Harness: failed in " + where + " (reported once)", failure);
    }

    static <T> Set<T> identitySet() { return Collections.newSetFromMap(new IdentityHashMap<>()); }
}
