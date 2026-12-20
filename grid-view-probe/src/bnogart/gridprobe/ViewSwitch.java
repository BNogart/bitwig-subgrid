package bnogart.gridprobe;

import bitwig.obf.SZB; // native color
import bitwig.obf.dLf; // mouse press
import bitwig.obf.dtt; // mouse gesture
import bitwig.obf.dwF; // native widget
import bitwig.obf.eqv; // modifiers
import bitwig.obf.eqw; // mouse button
import bitwig.obf.qVP; // Grid editor model
import com.bitwig.flt.widget.core.device.MOm; // Grid editor
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import com.bitwig.graphics.ijY; // graphics
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * dev.67: the view switch, a two-button toggle in the top-right corner of every Grid view (stock and
 * probe), painted on the cable canvas after the cables. Left: the stock view; right: the probe view.
 * The lit side is the view you are in. In the stock view, the probe side opens a docked probe of that
 * Grid (none is opened twice); in a probe, the stock side closes that probe.
 */
final class ViewSwitch {
    private ViewSwitch() { }

    static final double W = 28, H = 22, MARGIN = 8, RADIUS = 6;
    static com.bitwig.graphics.ijY graphics; // the paint's graphics, kept at its entry (the hook at its return cannot read it)
    static double pressX, pressY; // the press point (fha press entry), read by the press wrap (UI thread)
    static int pressClicks; // dev.69: click count of that press (port tags: double-click jumps)

    private static final SZB FRAME_STOCK = new SZB(0.118, 0.118, 0.118), EDGE_STOCK = new SZB(0.267, 0.267, 0.267), LIT_STOCK = new SZB(0.29, 0.29, 0.29);
    private static final SZB FRAME_PROBE = new SZB(0.059, 0.11, 0.149), EDGE_PROBE = new SZB(0.18, 0.29, 0.369), LIT_PROBE = new SZB(0.18, 0.333, 0.439);
    private static final SZB ON = new SZB(0.9, 0.945, 0.984), OFF_STOCK = new SZB(0.533, 0.533, 0.533), OFF_PROBE = new SZB(0.498, 0.592, 0.659);

    private static final AtomicBoolean LOGGED = new AtomicBoolean(), FAILED = new AtomicBoolean();

    /** The canvas's Grid editor, or null when the canvas shows no Grid (or a SubGrid's contents window). */
    private static MOm editor(fha canvas) {
        MOm editor = (MOm) canvas.Bqk(MOm.class).findFirst().orElse(null);
        if (editor == null || editor.QDQ() == null) return null;
        SubGrids.Role role = SubGrids.roleOf(editor);
        if (role != null && role.contents != null) return null; // contents windows: no switch
        return editor;
    }

    private static boolean probe(fha canvas) { return ProbeWindow.owns(canvas); }

    /**
     * Top-left of the toggle in canvas coordinates: the top-right corner of the visible scroll area
     * (dev.68: the cable canvas is the whole 200000 px Grid, so its own corner is off screen), or null.
     */
    private static double[] origin(fha canvas) {
        bitwig.obf.dVg scroll = SubGridPins.ancestor(canvas, bitwig.obf.dVg.class);
        if (scroll == null || scroll.rtK() < 4 * W) return null;
        com.bitwig.base.geom.DoublePoint p = bitwig.obf.epr.beI(scroll, scroll.rtK() - MARGIN - 2 * W, MARGIN, canvas);
        if (ORIGIN_LOGGED.compareAndSet(false, true))
            GridProbe.MOD.log("View switch: visible area " + scroll.rtK() + "x" + scroll.cBV() + " px; toggle at canvas (" + Math.round(p.beI()) + "," + Math.round(p.Gef()) + ")");
        return new double[] { p.beI(), p.Gef() };
    }
    private static final AtomicBoolean ORIGIN_LOGGED = new AtomicBoolean();

    /** Hook (fha.Anf(g), before return): paints the toggle over the cables. */
    static void paint(fha canvas, ijY g) {
        try {
            if (g == null) return;
            if (editor(canvas) == null) return;
            double[] at = origin(canvas);
            if (at == null) return;
            boolean inProbe = probe(canvas);
            if (LOGGED.compareAndSet(false, true))
                GridProbe.MOD.log("View switch: painted on a " + canvas.rtK() + "x" + canvas.cBV() + " px cable canvas (" + (inProbe ? "probe" : "stock") + ")");
            double x = at[0], y = at[1];
            g.sCA(x, y, 2 * W, H, RADIUS); g.sCA(inProbe ? FRAME_PROBE : FRAME_STOCK); g.scr();
            double lit = inProbe ? x + W : x;
            g.sCA(lit + 1, y + 1, W - 2, H - 2, RADIUS - 1); g.sCA(inProbe ? LIT_PROBE : LIT_STOCK); g.scr();
            g.BBg(1); g.sCA(x + .5, y + .5, 2 * W - 1, H - 1, RADIUS); g.sCA(inProbe ? EDGE_PROBE : EDGE_STOCK); g.wLf();
            SZB off = inProbe ? OFF_PROBE : OFF_STOCK;
            stockGlyph(g, x + W / 2, y + H / 2, inProbe ? off : ON);
            probeGlyph(g, x + W * 1.5, y + H / 2, inProbe ? ON : off);
        } catch (RuntimeException | LinkageError failure) {
            if (FAILED.compareAndSet(false, true)) GridProbe.MOD.log("View switch: could not paint", failure);
        }
    }

    /** Stock view: a 2 x 2 grid of small modules. */
    private static void stockGlyph(ijY g, double cx, double cy, SZB c) {
        double a = 4, gap = 1.5;
        g.sCA(c);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
            g.sCA(cx - a - gap / 2 + i * (a + gap), cy - a - gap / 2 + j * (a + gap), a, a, 1);
            g.scr();
        }
    }

    /** Probe view: a block outline with a small block inside (a SubGrid). */
    private static void probeGlyph(ijY g, double cx, double cy, SZB c) {
        g.BBg(1.25); g.sCA(cx - 5.5, cy - 5.5, 11, 11, 2); g.sCA(c); g.wLf();
        g.sCA(cx - 2, cy - 2, 4, 4, 1); g.sCA(c); g.scr();
    }

    /** Hook (fha press, returned gesture): a press on the toggle is the toggle's. */
    static dtt press(fha canvas, dtt gesture, eqw button, double x, double y) {
        try {
            if (!eqw.beI.equals(button) || editor(canvas) == null) return gesture;
            double[] at = origin(canvas);
            if (at == null || x < at[0] || x > at[0] + 2 * W || y < at[1] || y > at[1] + H) return gesture;
            return new Press(canvas, x >= at[0] + W);
        } catch (RuntimeException | LinkageError failure) {
            if (FAILED.compareAndSet(false, true)) GridProbe.MOD.log("View switch: press check failed", failure);
            return gesture;
        }
    }

    /** The click (asked on hover too, so it acts only in the real press). */
    static final class Press extends dtt {
        private final fha canvas;
        private final boolean probeSide;
        Press(fha canvas, boolean probeSide) { this.canvas = canvas; this.probeSide = probeSide; }

        // dev.89 (deferred item 6/7): Bitwig's bottom bar reads a hovered gesture's title (e_), description (i_),
        // click (beI) and drag (sCA) texts; the hover query with one click already made gives the double-click.
        @Override public String e_(double x, double y) { return probeSide ? "Projected view" : "Grid view"; }
        @Override public String i_(double x, double y) { return probeSide ? "The probe's own layout of this Grid (the Grid is not rearranged)" : "Bitwig's own Grid view"; }
        @Override public String beI(double x, double y, bitwig.obf.eqv mods) { return pressClicks >= 1 ? null : probeSide ? "Show the projected view" : "Show the Grid view"; }

        @Override public void beI(dLf press) {
            super.beI(press);
            bitwig.obf.drf.EO().asyncExec(() -> {
                try {
                    MOm editor = editor(canvas);
                    if (editor == null) return;
                    boolean inProbe = probe(canvas);
                    if (probeSide && !inProbe) GridProbe.switchToProbe(editor);
                    else if (!probeSide && inProbe) GridProbe.switchToStock(canvas);
                } catch (RuntimeException | LinkageError failure) {
                    GridProbe.MOD.log("View switch: could not switch", failure);
                }
            });
        }
    }
}
