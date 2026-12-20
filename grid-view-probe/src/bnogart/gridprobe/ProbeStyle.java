package bnogart.gridprobe;

import bitwig.obf.SZB; // native color
import bitwig.obf.dwF; // native widget
import bitwig.obf.epr; // widget geometry helpers
import com.bitwig.base.geom.Dr3;
import com.bitwig.flt.widget.core.device.Lpf; // Grid canvas base; BBg(graphics) paints its background
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import com.bitwig.graphics.ijY; // graphics

/**
 * dev.97: the probe's look ("amber dots + scope frame"). Bitwig's own Grid views are never touched.
 * - Probe view: canvas #121212; the Grid lines give way to a dot grid, #E0B252 at 26 %, radius 1.1 px,
 *   pitch 18 px (scaled with the Grid zoom, so the dots move with the patch).
 * - SubGrid view: the same dots only inside the scope frame (1 px #7FD3C4, 6 px corners, inset 36 px left and
 *   right, 52 px top, 26 px bottom, in the visible area); outside it a flat #0C0C0C. A label on the frame's top
 *   line, 14 px from its left: a SubGrid icon, the SubGrid's name, and "subgrid" in muted grey.
 * - A "PROBE" tag (1 px amber outline, bold caps) at the left of the probe window's title bar.
 * Modules, cables and the module browser are Bitwig's, unchanged.
 */
final class ProbeStyle {
    private ProbeStyle() { }

    static final SZB CANVAS = SZB.beI(0x12, 0x12, 0x12);   // #121212
    static final SZB OUTSIDE = SZB.beI(0x0C, 0x0C, 0x0C);  // #0C0C0C, outside the SubGrid's scope frame
    static final SZB AMBER = SZB.beI(0xE0, 0xB2, 0x52);    // #E0B252
    static final SZB DOT = AMBER.beI(.26f);
    static final SZB FRAME = SZB.beI(0x7F, 0xD3, 0xC4);    // #7FD3C4
    static final SZB MUTED = SZB.beI(0x80, 0x80, 0x80);
    static final SZB LABEL = SZB.beI(0xE6, 0xE6, 0xE6);
    static final SZB BLACK = SZB.beI(0, 0, 0);
    static final SZB SUBGRID = SZB.beI(0x8F, 0xC2, 0xDE); // the SubGrid block's default title colour
    // dev.98: smaller margins (dev.97: 36 / 52 / 26); the top leaves room for the label on the line
    static final double INSET_X = 8, INSET_TOP = 18, INSET_BOTTOM = 8, RADIUS = 6;

    /** The probe canvas whose background is being painted (set by the colour hook, UI thread), and its kind. */
    static volatile Lpf painting;
    static volatile boolean paintingContents;

    /** The scope frame in the coordinates of {@code target}, from the scroll view's visible area; null if too small. */
    static double[] frame(dwF target) {
        bitwig.obf.dVg scroll = SubGridPins.ancestor(target, bitwig.obf.dVg.class);
        if (scroll == null) return null;
        double w = scroll.rtK(), h = scroll.cBV();
        if (w < 2 * INSET_X + 2 * SubGridInterface.W + 60 || h < INSET_TOP + INSET_BOTTOM + 80) return null;
        com.bitwig.base.geom.eKb p = epr.beI(scroll, 0, 0, target);
        return new double[] { p.MgQ() + INSET_X, p.Anf() + INSET_TOP, w - 2 * INSET_X, h - INSET_TOP - INSET_BOTTOM };
    }

    /**
     * Hook (Lpf.BBg, in place of the stroke of the Grid lines): the lines are stroked (the colour hook made
     * them transparent in probe views), then a probe view gets its dots; a SubGrid view gets the inside of
     * its frame filled and dotted.
     */
    static void gridStroke(ijY g) {
        g.wLf();
        Lpf canvas = painting;
        painting = null;
        if (canvas == null) return;
        try {
            com.bitwig.base.geom.DoubleRectangle r = g.Heb();
            double x0 = r.sCA(), x1 = r.Anf(), y0 = r.MgQ(), y1 = r.byf();
            if (paintingContents) {
                double[] f = frame(canvas);
                if (f != null) {
                    g.sCA(f[0], f[1], f[2], f[3], RADIUS); g.sCA(CANVAS); g.scr();
                    // only whole dots inside the frame (the margin added below is taken back here)
                    x0 = Math.max(x0, f[0] + RADIUS / 2 + 3); x1 = Math.min(x1, f[0] + f[2] - RADIUS / 2 - 3);
                    y0 = Math.max(y0, f[1] + RADIUS / 2 + 3); y1 = Math.min(y1, f[1] + f[3] - RADIUS / 2 - 3);
                }
            }
            if (x1 <= x0 || y1 <= y0) return;
            // dev.98: a dot on each corner of the Grid's own lines, where Lpf.BBg strokes them: the cell edge
            // (beI(cell, axis)) moved back by half the gap (-0.5 * wGt(3)); the pitch is one cell
            double off = -.5 * canvas.wGt(3L);
            double ox = canvas.beI(0L, Dr3.beI) + off, oy = canvas.beI(0L, Dr3.Gef) + off;
            double cell = canvas.beI(1L, Dr3.beI) + off - ox;
            if (!(cell > 0)) return;
            double scale = cell / 26.0; // Bitwig's Grid cell is 26 px at 100 %
            double pitch = cell, radius = Math.max(.6, 1.1 * scale);
            while (pitch < 7) pitch *= 2; // far out: every other corner, never a grey wash
            // a dot whose centre is just outside the area being repainted still has a part inside it: drawn
            // too, so a dot cut by a repaint's edge is completed (dev.97 showed half dots)
            double m = radius + 1;
            long i0 = (long) Math.ceil((x0 - m - ox) / pitch), i1 = (long) Math.floor((x1 + m - ox) / pitch);
            long j0 = (long) Math.ceil((y0 - m - oy) / pitch), j1 = (long) Math.floor((y1 + m - oy) / pitch);
            if ((i1 - i0 + 1) * (j1 - j0 + 1) > 40_000) return;
            for (long j = j0; j <= j1; j++) {
                double y = oy + j * pitch;
                for (long i = i0; i <= i1; i++) {
                    double x = ox + i * pitch;
                    g.Gef(x + radius, y); g.Gef(x, y, radius);
                }
            }
            g.sCA(DOT); g.scr();
        } catch (RuntimeException | LinkageError failure) {
            if (!dotsFailed) { dotsFailed = true; GridProbe.MOD.log("Probe style: dot grid failed; plain background kept", failure); }
        }
    }
    private static volatile boolean dotsFailed;

    /** The SubGrid view's frame line and label, on the cable canvas (screen space, above the patch). */
    static void paintFrame(fha canvas, ijY g, SubGrids.Group group) {
        double[] f = frame(canvas);
        if (f == null) return;
        SZB line = ProbeColors.paint(group.colorName); // dev.98: the SubGrid block's colour
        if (line == null) line = SUBGRID;
        g.BBg(1); g.sCA(f[0] + .5, f[1] + .5, f[2] - 1, f[3] - 1, RADIUS); g.sCA(line); g.wLf();
        // label on the top line: icon, name, "subgrid"
        SubGridInterface.font(canvas, g, 11);
        String name = group.name();
        double nameW = g.beI(name).sCA();
        SubGridInterface.font(canvas, g, 10);
        String kind = "subgrid";
        double kindW = g.beI(kind).sCA();
        double icon = 10, gap = 6, x = f[0] + 14, y = f[1];
        double w = 6 + icon + gap + nameW + gap + kindW + 6;
        g.sCA(x, y - 9, w, 18, 3); g.sCA(BLACK); g.scr(); // dev.98: black behind the label, over the line
        double ix = x + 6, iy = y - icon / 2;
        for (int k = 0; k < 4; k++) { // the SubGrid icon: four small tiles
            double tx = ix + (k % 2) * (icon / 2 + .5), ty = iy + (k / 2) * (icon / 2 + .5);
            g.sCA(tx, ty, icon / 2 - .5, icon / 2 - .5, .5); g.sCA(line); g.scr();
        }
        double tx = ix + icon + gap;
        SubGridInterface.font(canvas, g, 11);
        g.beI(tx, y + 4, name, line); // dev.135: the title follows the SubGrid's colour, as the line and icon
        g.beI(tx + .4, y + 4, name, line); // a second pass, slightly offset: semibold
        SubGridInterface.font(canvas, g, 10);
        g.beI(tx + nameW + gap, y + 4, kind, MUTED);
    }

    /** dev.98: "‹ Back" at the left of a SubGrid view's title bar, when it was opened in place of another view. */
    static final class Back extends dwF {
        private final ProbeWindow window;
        private long pressedAt;
        Back(ProbeWindow window) { this.window = window; }
        @Override public dwF neH() { return this; }
        private double scale() { double s = Lna(); return s > 0 && s < 10 ? s : 1; }
        @Override public com.bitwig.base.geom.uXa ttX() { double s = scale(); return new com.bitwig.base.geom.uXa(Math.round(58 * s), Math.round(18 * s)); }
        @Override public bitwig.obf.dtt beI(bitwig.obf.eqw button, double x, double y, bitwig.obf.eqv modifiers, int clicks) {
            // asked on every pointer move too (clicks 0); acts once per press
            if (clicks >= 1 && bitwig.obf.eqw.beI.equals(button)) {
                long now = System.currentTimeMillis();
                if (now - pressedAt > 600) { pressedAt = now; bitwig.obf.drf.EO().asyncExec(window::goBack); }
            }
            return null;
        }
        @Override public void Gef(ijY g) {
            try {
                double s = scale(), h = cBV(), bw = 50 * s, bh = 14 * s, x = 4 * s, y = (h - bh) / 2;
                g.BBg(1); g.sCA(x + .5, y + .5, bw - 1, bh - 1, 2 * s); g.sCA(MUTED); g.wLf();
                try {
                    com.bitwig.graphics.iiG font = kJ_().beI(MXz().JTf(), this);
                    com.bitwig.graphics.iiG fixed = SubGridInterface.fixedFont(this, font, 9.5 * s);
                    g.beI(fixed != null ? fixed : font);
                } catch (RuntimeException | LinkageError | AssertionError ignored) { }
                String t = "\u2039 Back";
                double tw = g.beI(t).sCA();
                g.beI(x + (bw - tw) / 2, y + bh / 2 + 3.4 * s, t, LABEL);
            } catch (RuntimeException | LinkageError failure) {
                if (!backFailed) { backFailed = true; GridProbe.MOD.log("Probe style: Back paint failed", failure); }
            }
        }
        private static volatile boolean backFailed;
    }

    /** dev.97: the "PROBE" tag at the left of the probe window's title bar. */
    static final class Tag extends dwF {
        private static final double W = 46, H = 16;
        @Override public dwF neH() { return this; }
        @Override public com.bitwig.base.geom.uXa ttX() { double s = scale(); return new com.bitwig.base.geom.uXa(Math.round((W + 8) * s), Math.round(H * s)); }
        private double scale() { double s = Lna(); return s > 0 && s < 10 ? s : 1; }
        @Override public void Gef(ijY g) {
            try {
                double s = scale(), h = cBV(), bw = W * s, bh = 14 * s, x = 4 * s, y = (h - bh) / 2;
                g.BBg(1); g.sCA(x + .5, y + .5, bw - 1, bh - 1, 2 * s); g.sCA(AMBER); g.wLf();
                try {
                    com.bitwig.graphics.iiG font = kJ_().beI(MXz().JTf(), this);
                    com.bitwig.graphics.iiG fixed = SubGridInterface.fixedFont(this, font, 9.5 * s);
                    g.beI(fixed != null ? fixed : font);
                } catch (RuntimeException | LinkageError | AssertionError ignored) { }
                String t = "PROBE";
                double tw = g.beI(t).sCA();
                g.beI(x + (bw - tw) / 2, y + bh / 2 + 3.4 * s, t, AMBER);
                g.beI(x + (bw - tw) / 2 + .4, y + bh / 2 + 3.4 * s, t, AMBER); // bold
            } catch (RuntimeException | LinkageError failure) {
                if (!tagFailed) { tagFailed = true; GridProbe.MOD.log("Probe style: PROBE tag paint failed", failure); }
            }
        }
        private static volatile boolean tagFailed;
    }
}
