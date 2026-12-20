package bnogart.gridprobe;

import bitwig.obf.SZB; // native color
import bitwig.obf.dLf; // mouse press
import bitwig.obf.dLg; // mouse release
import bitwig.obf.dLk; // mouse drag
import bitwig.obf.dtt; // mouse gesture
import bitwig.obf.dwF; // native widget
import bitwig.obf.epr; // widget geometry helpers
import bitwig.obf.eqv; // modifiers
import bitwig.obf.eqw; // mouse button
import bitwig.obf.qVP; // Grid
import com.bitwig.base.geom.Dr3;
import com.bitwig.flt.widget.core.device.MOm; // Grid module editor
import com.bitwig.flt.widget.core.device.Tln; // the Grid's module menu (category tabs and module tiles)
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import com.bitwig.graphics.ijY; // graphics

/**
 * dev.102 (backlog item 12): a "Routing" category in the Grid's module menu, with tiles for
 * Harness origin, Harness destination and Port tag, as Bitwig's own module tiles (Vv): the name on top, a
 * picture of the block below (drawn by the probe's block paint, Harnesses.paintPreview), in one row.
 * Dragging a tile onto a Grid places the block at the cell where it is released: in a probe at once, from
 * Bitwig's own Grid view in the probe (opened docked if needed), as the right-click menu does.
 *
 * How Bitwig builds the menu (6.1.7): Tln.Gef is the static list of category names; Tln.IKw makes a tab per
 * name; choosing one stores it (Kc3.Ml2) and Tln.fBD fills the row (field ymo, a dXL) with a Vv per catalog
 * module of that category, 16 apart, then a filler (dvq). The catalog has nothing for this category, so its
 * row is filled here, after fBD.
 */
final class ModuleMenu {
    private ModuleMenu() { }

    static final String CATEGORY = "Routing";
    private static final double PREVIEW = 0.68; // dev.111: 47 px, as Bitwig's Pitch picture (dev.110: 0.62, 43 px, too small) // dev.109: about 46 px wide, as Bitwig's one-cell pictures (dev.108: 0.84, 58 px)
    private static final SZB NAME = new SZB(.72, .72, .72), GHOST = new SZB(.85, .85, .85);
    private static volatile boolean tabAdded, fillFailed, setupFailed;

    /** Hook (Tln.IKw entry): the category list gets this tab once, at the end. */
    static void addTab() {
        if (tabAdded) return;
        try {
            String[] names = Tln.Gef;
            for (String n : names) if (CATEGORY.equals(n)) { tabAdded = true; return; }
            String[] more = java.util.Arrays.copyOf(names, names.length + 1);
            more[names.length] = CATEGORY;
            Tln.Gef = more;
            tabAdded = true;
            GridProbe.MOD.log("Module menu: \"" + CATEGORY + "\" category added (" + more.length + " categories)");
        } catch (RuntimeException | LinkageError failure) {
            tabAdded = true;
            GridProbe.MOD.log("Module menu: could not add the " + CATEGORY + " category", failure);
        }
    }

    private static volatile String lastSeen = "";

    /**
     * dev.103: the tab was chosen (Tln.beI(String), before return). dev.102 log: the tab showed, the row
     * stayed empty and fill logged nothing: Bitwig did not refill the row (Tln.fBD) for a category with no
     * catalog modules. The row is filled here, and again after Bitwig's own refill at the end of the event.
     */
    static void chosen(Tln menu, String category) {
        GridProbe.MOD.log("Module menu: category \"" + category + "\" chosen");
        if (!CATEGORY.equals(category)) return;
        fill(menu, "tab");
        bitwig.obf.drf.EO().asyncExec(() -> fill(menu, "after Bitwig's refill"));
    }

    /** Hook (Tln.fBD before return): with this category chosen, the row shows the three tiles. */
    static void fill(Tln menu) { fill(menu, "row refill"); }

    static void fill(Tln menu, String why) {
        try {
            String current = menu.Ml2();
            if (!String.valueOf(current).equals(lastSeen)) { lastSeen = String.valueOf(current); GridProbe.MOD.log("Module menu: row refilled for \"" + current + "\" (" + why + ")"); }
            if (!CATEGORY.equals(current)) return;
            java.lang.reflect.Field f = Tln.class.getDeclaredField("ymo");
            f.setAccessible(true);
            if (!(f.get(menu) instanceof bitwig.obf.dXL row)) return;
            qVP grid = menu.mYH();
            row.PBq(); // the empty catalog row (its filler)
            try { row.sCA(16); } catch (RuntimeException | LinkageError ignored) { } // dev.109: Bitwig's lead gap
            for (Tile t : new Tile[] { new Tile(grid, "origin", "Harness origin", "H1"),
                    new Tile(grid, "destination", "Harness destination", "dest"), new Tile(grid, "tag", "Port tag", null) }) {
                // dev.106: set up, as Bitwig does for its own tiles (Vv.beI(uU): I_, then asserts ao_). dev.105
                // log: tiles laid out and draggable, never painted: a widget added to a live row is not set up
                try { t.I_(); } catch (RuntimeException | LinkageError | AssertionError failure) {
                    if (!setupFailed) { setupFailed = true; GridProbe.MOD.log("Module menu: tile setup failed", failure); }
                }
                t.fBD(true);
                row.IvP(t);
            }
            bitwig.obf.dvq filler = bitwig.obf.dvq.dNa();
            filler.fBD(true);
            row.IvP(filler);
            row.OCx();
            GridProbe.MOD.log("Module menu: " + CATEGORY + " tiles added (" + why + ")");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | AssertionError failure) {
            if (!fillFailed) { fillFailed = true; GridProbe.MOD.log("Module menu: could not fill the " + CATEGORY + " row", failure); }
        }
    }

    // ---- the tile -------------------------------------------------------------------------------------

    static final class Tile extends dwF {
        final qVP grid; final String kind, name, title;
        Tile(qVP grid, String kind, String name, String title) {
            this.grid = grid; this.kind = kind; this.name = name; this.title = title;
            sCA(ttX()); // dev.104: a size from the start (dev.103: added to the row, laid out at 0 x 0)
        }
        // dev.104: the row lays its children out by their size hints; a plain widget's preferred size (nk_) is
        // its current size, 0 x 0 for a new one, so the tiles were in the row but had no room
        @Override public com.bitwig.base.geom.uXa nk_() { return ttX(); }
        @Override public com.bitwig.base.geom.uXa mM_() { return ttX(); }

        @Override public dwF neH() { return this; }
        private double scale() { double s = Lna(); return s > 0 && s < 10 ? s : 1; }
        private double previewW() { return Harnesses.WIDTH * PREVIEW; }
        private double previewH() { return Harnesses.previewHeight(kind) * PREVIEW; }
        private double nameW() { return name.length() * 6.0; } // layout estimate; drawn centred
        // dev.109, from Bitwig's Pitch row (user screenshot): pictures from 32 px below the row top, names on
        // one baseline about 109 px down, the row about 120 px high
        // dev.110 (side by side with Pitch): names 3 px lower; tiles 114 high, as 120 made the menu (and so the
        // canvas below) grow a few pixels
        private static final double TOP = 32, NAME_Y = 112, HEIGHT = 114;

        @Override public com.bitwig.base.geom.uXa ttX() {
            double s = scale();
            double w = Math.max(nameW(), previewW()) + 8, h = HEIGHT; // dev.109: one height, so the names line up
            return new com.bitwig.base.geom.uXa(Math.round(w * s), Math.round(h * s));
        }

        // dev.107: the content paint. dev.106 overrode Gef(ijY), which Bitwig calls only when iD_() is true
        // (an overlay; false by default), so the tiles were never drawn.
        @Override public void beI(ijY g) {
            try {
                double s = scale(), w = rtK();
                // dev.109: was %.0f on long sizes: threw on the first tile's first paint (Harness origin not shown)
                if (!paintLogged) { paintLogged = true; GridProbe.MOD.log("Module menu: tile painted (" + name + ", " + rtK() + " x " + cBV() + " px)"); }
                // dev.108: the picture on top, the name below it, as Bitwig's tiles
                double ps = PREVIEW * s, pw = Harnesses.WIDTH * ps, ph = Harnesses.previewHeight(kind) * ps;
                font(g, 9 * ps);
                Harnesses.paintPreview(g, kind, ps, title == null ? "" : title, (w - pw) / 2, TOP * s);
                font(g, 10.5 * s);
                double tw = g.beI(name).sCA();
                g.beI((w - tw) / 2, NAME_Y * s, name, NAME);
            } catch (RuntimeException | LinkageError | AssertionError failure) {
                if (!paintFailed) { paintFailed = true; GridProbe.MOD.log("Module menu: tile paint failed", failure); }
            }
        }
        private void font(ijY g, double px) {
            try {
                com.bitwig.graphics.iiG font = kJ_().beI(MXz().JTf(), this);
                com.bitwig.graphics.iiG fixed = SubGridInterface.fixedFont(this, font, px);
                g.beI(fixed != null ? fixed : font);
            } catch (RuntimeException | LinkageError | AssertionError ignored) { }
        }
        private static volatile boolean paintLogged;
        private static volatile boolean paintFailed;

        @Override public dtt beI(eqw button, double x, double y, eqv modifiers, int clicks) {
            return eqw.beI.equals(button) ? new TileDrag(this) : null;
        }
    }

    // ---- dragging a tile onto a Grid ----------------------------------------------------------------------

    /** Where a dragged tile would land: an editor of its Grid and a cell there. */
    private record Target(MOm editor, int column, int row, boolean probe) { }

    private static volatile Tile DRAGGING;  // shared: the release can come to another gesture object (dev.101)
    private static volatile Target TARGET;
    private static volatile fha GHOST_CANVAS;

    static final class TileDrag extends dtt {
        private final Tile tile;
        TileDrag(Tile tile) { this.tile = tile; }
        @Override public String e_(double x, double y) { return tile.name; }
        @Override public String i_(double x, double y) {
            return switch (tile.kind) {
                case "origin" -> "Collects cables into one harness";
                case "destination" -> "Fans a harness out to real cables again";
                default -> "A named, wireless connection";
            };
        }
        @Override public String sCA(double x, double y, eqv mods) { return "Place in the Grid"; }
        @Override public boolean jD_() { return true; }

        @Override public void beI(dLf press) { super.beI(press); DRAGGING = tile; TARGET = null; }

        @Override public void beI(dLk drag) {
            super.beI(drag);
            if (DRAGGING == null) DRAGGING = tile;
            Target before = TARGET;
            TARGET = targetAt(tile, drag.wLf(), drag.dvk());
            if (!same(before, TARGET)) repaint(before, TARGET);
        }

        @Override public void beI(dLg release) { super.beI(release); finish("release"); }
        @Override public void unz() { super.unz(); finish("end"); }

        private void finish(String how) {
            Tile t = DRAGGING;
            Target at = TARGET;
            DRAGGING = null; TARGET = null;
            repaint(at, null);
            if (t == null) return; // the other gesture object finished it
            if (at == null) { GridProbe.MOD.log("Module menu: " + t.name + " released away from a Grid; nothing placed"); return; }
            int[] cell = {at.column(), at.row()};
            bitwig.obf.drf.EO().asyncExec(() -> place(t, at, cell, how));
        }
    }

    private static boolean same(Target a, Target b) {
        return a == b || (a != null && b != null && a.editor() == b.editor() && a.column() == b.column() && a.row() == b.row());
    }

    private static void repaint(Target a, Target b) {
        for (Target t : new Target[] { a, b }) {
            if (t == null) continue;
            // dev.107: the cable canvas holds the editor (dev.106 looked among its children: no repaint)
            try { fha canvas = SubGridPins.ancestor(t.editor(), fha.class); if (canvas != null) Harnesses.repaint(canvas); } catch (RuntimeException | LinkageError ignored) { }
        }
    }

    /** The editor of the tile's Grid under the pointer (tile coordinates), and the cell there. */
    private static Target targetAt(Tile tile, double x, double y) {
        try {
            dwF root = tile;
            while (root.oRH() != null) root = root.oRH();
            java.util.List<Object> editors = new java.util.ArrayList<>(root.Bqk(MOm.class).toList());
            editors.sort(java.util.Comparator.comparingInt(c -> c instanceof MOm e && Harnesses.blockView(e) ? 0 : 1)); // dev.105: the probe's first (dev.120: or a SubGrid view)
            for (Object c : editors) {
                if (!(c instanceof MOm editor) || editor.QDQ() != tile.grid || !editor.TUb()) continue;
                boolean probe = Harnesses.blockView(editor); // dev.120: a SubGrid's contents view too
                bitwig.obf.dVg scroll = SubGridPins.ancestor(editor, bitwig.obf.dVg.class);
                dwF area = scroll != null ? scroll : editor;
                com.bitwig.base.geom.DoublePoint a = epr.beI(tile, x, y, area);
                if (a.beI() < 0 || a.Gef() < 0 || a.beI() > area.rtK() || a.Gef() > area.cBV()) continue;
                com.bitwig.base.geom.DoublePoint e = epr.beI(tile, x, y, editor);
                double x0 = editor.beI(0L, Dr3.beI), y0 = editor.beI(0L, Dr3.Gef);
                double cw = editor.beI(1L, Dr3.beI) - x0, ch = editor.beI(1L, Dr3.Gef) - y0;
                if (!(cw > 0) || !(ch > 0)) continue;
                return new Target(editor, (int) Math.floor((e.beI() - x0) / cw), (int) Math.floor((e.Gef() - y0) / ch), probe);
            }
        } catch (RuntimeException | LinkageError failure) {
            if (!targetFailed) { targetFailed = true; GridProbe.MOD.log("Module menu: drop target lookup failed", failure); }
        }
        return null;
    }
    private static volatile boolean targetFailed;

    private static void place(Tile t, Target at, int[] cell, String how) {
        try {
            GridProbe.MOD.log(String.format("Module menu: %s dropped at cell (%d,%d) in %s (%s)", t.name, cell[0], cell[1], at.probe() ? "the probe" : "Bitwig's Grid view, placed in the probe", how));
            if (at.probe()) {
                Integer scope = Harnesses.scopeOf(at.editor()); // dev.120
                if (t.kind.equals("tag")) Harnesses.placeTag(t.grid, cell, scope); else Harnesses.place(t.grid, t.kind.equals("origin"), cell, scope);
            } else if (t.kind.equals("tag")) GridProbe.placeTagFromStock(at.editor(), t.grid, cell);
            else GridProbe.placeFromStock(at.editor(), t.grid, t.kind.equals("origin"), cell);
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Module menu: could not place " + t.name, failure); }
    }

    /** Hook (cable canvas paint): while a tile is dragged over this Grid, a dashed outline at the cell. */
    static void paintGhost(fha canvas, ijY g) {
        Tile t = DRAGGING;
        Target at = TARGET;
        if (t == null || at == null || g == null) return;
        try {
            MOm editor = at.editor();
            if (SubGridPins.ancestor(editor, fha.class) != canvas) return;
            double x0 = editor.beI((long) at.column(), Dr3.beI), y0 = editor.beI((long) at.row(), Dr3.Gef);
            double cw = editor.beI((long) at.column() + 1, Dr3.beI) - x0, ch = editor.beI((long) at.row() + 1, Dr3.Gef) - y0;
            double cells = 1; // dev.108: one cell (dev.107: up to three)
            com.bitwig.base.geom.DoublePoint p = epr.beI(editor, x0, y0, canvas);
            g.BBg(1.5); g.beI(new double[] { 4, 3 }, 0);
            g.sCA(p.beI() + 1, p.Gef() + 1, cw - 2, ch * cells - 2, 3); g.sCA(GHOST); g.wLf();
            g.beI(new double[0], 0);
        } catch (RuntimeException | LinkageError ignored) { }
    }
}
