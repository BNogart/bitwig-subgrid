package bnogart.gridprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import bitwig.obf.dwF;
import com.bitwig.flt.widget.core.device.fzc;
import com.bitwig.flt.widget.core.device.gIF;

/**
 * dev.163 (approved sketch: an exposed input's small knob on the SubGrid block). Bitwig links a module input to its
 * knob in the module's panel model: the port panel item (gAn) gives the port (uTm.beI(), as aWD builds the port
 * widget) and its related attenuator (NVp.PJ3(), a parameter such as SVF's "Drive"; dev.161/162 study). The knob
 * shown on the block is the member's own knob widget (built, hidden, in the probe's editor), so its look, drag,
 * fine adjust, double-click reset, Undo and modulation display are Bitwig's.
 */
final class InputKnobs {
    private InputKnobs() { }

    /**
     * dev.167 (user: park it): off. dev.166's own drag crashed Bitwig (an undo step opened on one event and closed
     * on another must be a long-running change), and the read value was wrong. See README Deferred.
     */
    static final boolean ENABLED = true; // dev.185: back, hosted (SUBGRID-UI-FINDINGS.md section 6)

    /** An input's attenuator parameter and the member's knob widget for it (null when not found). */
    record Knob(Object param, dwF widget) { }

    /** The knob of a member input, or null when the input has none. */
    static Knob of(gIF tile, Object endpoint) {
        if (tile == null || endpoint == null) return null;
        Object param = attenuator(tile.Fhl(), endpoint);
        if (param == null) return null;
        dwF widget = widget(tile, param);
        bind(widget, param);
        return new Knob(param, widget);
    }

    /**
     * dev.164 (user: "still no knobs"): the member's tile is hidden in the projected view, and Bitwig unbinds the
     * widgets it doesn't show, so its knob had no value to paint (awo.Gef returns when mYH() is null) or to turn.
     * It is bound again to its parameter as Bitwig's knob builders do (apC.sCA(gSD)); Bitwig rebinds it the same
     * way when the tile is shown again.
     */
    static void bind(dwF widget, Object param) {
        if (!(widget instanceof bitwig.obf.apC knob) || !(param instanceof bitwig.obf.gSD value)) return;
        try {
            if (knob.mYH() == value) return;
            knob.sCA(value);
            GridProbe.MOD.log("Input knobs: knob bound to " + param + (knob.mYH() == null ? " (still no value)" : ""));
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Input knobs: could not bind a knob to " + param, failure); }
    }

    /**
     * dev.185: a fresh native knob for this parameter, as Bitwig's knob item builder (aWc.beI(VIQ, aRT)) makes one:
     * apC.mEL(), the style of the member's own knob item (aWc.beI(VIQ, dOS)), fill policy NKg, bound with sCA(gSD).
     * Null when the parameter is not a knob value.
     */
    static dwF build(Object param, Object module) { return build(param, module, null); }

    /** dev.188: as build(param, module), with the arc colour of the member's own knob (its widget, may be null). */
    static dwF build(Object param, Object module, dwF original) {
        if (!(param instanceof bitwig.obf.gSD value)) return null;
        bitwig.obf.apC knob = bitwig.obf.apC.mEL();
        Object item = knobItem(module, param);
        if (item != null) {
            try {
                java.lang.reflect.Method style = bitwig.obf.aWc.class.getDeclaredMethod("beI", bitwig.obf.VIQ.class, bitwig.obf.dOS.class);
                style.setAccessible(true);
                style.invoke(new bitwig.obf.aWc(), item, knob.CtA());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) { GridProbe.MOD.log("Input knobs: the knob item's style was not applied", failure); }
        } else if (!noItemLogged) { noItemLogged = true; GridProbe.MOD.log("Input knobs: no knob item for " + param + "; Bitwig's default knob style"); }
        // dev.186 (user: not mini knobs): Bitwig's "small" knob size (dOS styles: small, normal, large, huge); the
        // member's item gives "normal"
        try { knob.CtA().Gef("small"); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Input knobs: the small knob style was not applied", failure); }
        knob.Gef(bitwig.obf.NKg.beI());
        knob.sCA(value);
        copyColour(original, knob);
        return knob;
    }

    /**
     * dev.188 (user: the colour ring should match the original): the member knob's arc colour (dOS.hdB(): its own
     * colour, else its style's) set on the hosted knob (dOS.Gef(egG), as aXF sets "Panel Red").
     */
    private static void copyColour(dwF original, bitwig.obf.apC knob) {
        if (!(original instanceof bitwig.obf.apC from)) return;
        try {
            java.lang.reflect.Method arc = bitwig.obf.dOS.class.getDeclaredMethod("hdB");
            arc.setAccessible(true);
            Object colour = arc.invoke(from.CtA());
            if (colour instanceof bitwig.obf.egG c) {
                knob.CtA().Gef(c);
                if (!colourLogged) { colourLogged = true; GridProbe.MOD.log("Input knobs: arc colour " + c + " from the member's knob"); }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (!colourLogged) { colourLogged = true; GridProbe.MOD.log("Input knobs: the member knob's colour was not copied", failure); }
        }
    }
    private static volatile boolean colourLogged;

    // dev.228: a hosted knob's arc colour before it was greyed (null: the style's own), to give it back
    private static boolean climbLogged;
    private static final Map<Object, Object> ARC = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final bitwig.obf.egG GREY = bitwig.obf.egG.beI("pge-knob-inactive", new bitwig.obf.SZB(.36, .36, .36));
    private static volatile boolean greyLogged;

    /** dev.228: greys the knob's arc (a deactivated SubGrid), or gives it its own colour back. */
    static void grey(dwF widget, boolean off) {
        if (!(widget instanceof bitwig.obf.apC knob)) return;
        try {
            java.lang.reflect.Method arc = bitwig.obf.dOS.class.getDeclaredMethod("hdB");
            arc.setAccessible(true);
            if (off) {
                Object now = arc.invoke(knob.CtA());
                if (now != GREY) ARC.put(knob, now == null ? ARC : now); // ARC itself marks "the style's own"
                knob.CtA().Gef(GREY);
            } else {
                Object was = ARC.remove(knob);
                if (was == null) return; // never greyed
                knob.CtA().Gef(was == ARC ? null : (bitwig.obf.egG) was);
            }
            // dev.230 (user: greyed only after a click in the view; the log shows the change 12 ms after Active): the
            // style colour is read when the knob is laid out again, so its layout is renewed as well as its paint
            knob.eAJ();
            knob.OCx();
            // dev.232 (dev.231 still waited for a click): every widget up to the window is repainted, as a click does
            int depth = 0;
            for (dwF up = knob.oRH(); up != null && depth < 40; up = up.oRH(), depth++) up.OCx();
            if (!climbLogged) { climbLogged = true; GridProbe.MOD.log("Input knobs: greying repaints " + depth + " widget(s) up to the window"); }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (!greyLogged) { greyLogged = true; GridProbe.MOD.log("Input knobs: could not grey a knob's arc", failure); }
        }
    }

    private static volatile boolean noItemLogged;

    /** The member's knob panel item (VIQ) showing this parameter, or null. */
    static Object knobItem(Object module, Object param) {
        if (!(module instanceof bitwig.obf.dy3 m)) return null;
        try {
            bitwig.obf.tzZ panels = m.byf();
            for (int i = 0; i < panels.ccv(); i++) {
                List<bitwig.obf.NVp> items = new ArrayList<>();
                collectItems(panels.beI(i), 0, new IdentityHashMap<>(), items);
                for (bitwig.obf.NVp item : items) {
                    if (!(item instanceof bitwig.obf.VIQ v)) continue;
                    try { if (v.beI() == param) return item; } catch (RuntimeException | LinkageError ignored) { }
                }
            }
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Input knobs: could not read a module's panels", failure); }
        return null;
    }

    /**
     * dev.185: a right-click on a hosted knob builds the menu Bitwig gives there (as dwF.jTs): the widget under the
     * pointer adds its items (beI(dMt, x, y, eqv)), then it and its parents up to the knob (beI(dMt, eqv)).
     */
    static void menu(dwF knob, bitwig.obf.dMt menu, double x, double y, bitwig.obf.eqv modifiers) {
        try {
            dwF w = knob;
            double lx = x, ly = y;
            java.lang.reflect.Method count = method(knob.getClass(), "KkD", 0), child = method(knob.getClass(), "n_", 1);
            for (int depth = 0; depth < 16; depth++) {
                int n = (Integer) count.invoke(w);
                dwF next = null;
                for (int i = n - 1; i >= 0 && next == null; i--)
                    if (child.invoke(w, i) instanceof dwF c && c.KrW() && lx >= c.um() && ly >= c.KLw() && lx < c.um() + c.rtK() && ly < c.KLw() + c.cBV()) next = c;
                if (next == null) break;
                lx -= next.um(); ly -= next.KLw();
                w = next;
            }
            w.beI(menu, lx, ly, modifiers);
            for (dwF p = w; p != null; p = p.oRH()) { p.beI(menu, modifiers); if (p == knob) break; }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | AssertionError failure) {
            GridProbe.MOD.log("Input knobs: the knob's menu failed", failure);
        }
    }

    private static java.lang.reflect.Method method(Class<?> type, String name, int params) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass())
            for (java.lang.reflect.Method m : c.getDeclaredMethods())
                if (m.getName().equals(name) && m.getParameterCount() == params) { m.setAccessible(true); return m; }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    /** The related attenuator of this input, from the module's panel model; null when it has none. */
    static Object attenuator(Object module, Object endpoint) {
        if (!(module instanceof bitwig.obf.dy3 m)) return null;
        try {
            bitwig.obf.tzZ panels = m.byf();
            for (int i = 0; i < panels.ccv(); i++) {
                List<bitwig.obf.NVp> items = new ArrayList<>();
                collectItems(panels.beI(i), 0, new IdentityHashMap<>(), items);
                for (bitwig.obf.NVp item : items) {
                    if (!(item instanceof bitwig.obf.uTm u)) continue;
                    Object port;
                    try { port = u.beI(); } catch (RuntimeException | LinkageError e) { continue; }
                    if (port != endpoint) continue;
                    try { return item.PJ3(); } catch (RuntimeException | LinkageError e) { return null; }
                }
            }
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Input knobs: could not read a module's panels", failure); }
        return null;
    }

    /** The tile's widget bound to this parameter (a field holding it, or one field further); not a port widget. */
    static dwF widget(gIF tile, Object param) {
        dwF best = null;
        for (Object o : tile.Bqk(dwF.class).toList()) {
            if (!(o instanceof dwF w) || w == tile || w instanceof fzc) continue;
            if (!holds(w, param, 2, new IdentityHashMap<>())) continue;
            // the smallest widget holding it (the knob, not a container around it)
            if (best == null || (long) w.rtK() * w.cBV() < (long) best.rtK() * best.cBV()) best = w;
        }
        return best;
    }

    private static boolean holds(Object o, Object target, int depth, Map<Object, Boolean> seen) {
        if (o == null || seen.put(o, Boolean.TRUE) != null) return false;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            if (c.getName().startsWith("java.")) break;
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive() || f.getType() == String.class) continue;
                Object v;
                try { f.setAccessible(true); v = f.get(o); } catch (RuntimeException | ReflectiveOperationException | LinkageError e) { continue; }
                if (v == target) return true;
                if (depth > 1 && v != null && !(v instanceof dwF) && !v.getClass().getName().startsWith("java.") && holds(v, target, depth - 1, seen)) return true;
            }
        }
        return false;
    }

    // ---- dev.166: the parameter's own value (the field Bitwig's knob drags: G33.odI()) -------------------

    /** The value field, or null. */
    static com.bitwig.ramona.core.qAF field(Object param) {
        try { return param instanceof bitwig.obf.G33 p ? p.odI() : null; } catch (RuntimeException | LinkageError e) { return null; }
    }

    /** {min, max, default} of the value field (min 0, max 1, default min when not given). */
    static double[] range(com.bitwig.ramona.core.qAF f) {
        double min = 0, max = 1, def = Double.NaN;
        try {
            Object d = f.Anf();
            if (d instanceof bitwig.obf.dgn n) {
                if (n.sCA() != null) min = n.sCA().doubleValue();
                if (n.MgQ() != null) max = n.MgQ().doubleValue();
            }
            if (d instanceof bitwig.obf.dgl l && l.Anf() instanceof Number v) def = v.doubleValue();
        } catch (RuntimeException | LinkageError ignored) { }
        if (!(max > min)) { min = 0; max = 1; }
        if (Double.isNaN(def)) def = min;
        return new double[] { min, max, def };
    }

    /** The value, 0..1 over its range; NaN when unreadable. */
    static double normalized(Object param) {
        com.bitwig.ramona.core.qAF f = field(param);
        if (f == null) return Double.NaN;
        try { double[] r = range(f); return Math.max(0, Math.min(1, (f.getDoubleValue() - r[0]) / (r[1] - r[0]))); }
        catch (RuntimeException | LinkageError e) { return Double.NaN; }
    }

    /** Sets the value from 0..1 (the caller holds the undo transaction). */
    static void setNormalized(Object param, double v) {
        com.bitwig.ramona.core.qAF f = field(param);
        if (f == null) return;
        double[] r = range(f);
        f.setDoubleValue(r[0] + Math.max(0, Math.min(1, v)) * (r[1] - r[0]));
    }

    /** The default, 0..1. */
    static double defaultNormalized(Object param) {
        com.bitwig.ramona.core.qAF f = field(param);
        if (f == null) return 0;
        double[] r = range(f);
        return Math.max(0, Math.min(1, (r[2] - r[0]) / (r[1] - r[0])));
    }

    /** Every panel item (NVp) under a panel model, not into other modules or components. */
    static void collectItems(Object o, int depth, Map<Object, Boolean> seen, List<bitwig.obf.NVp> out) {
        if (o == null || depth > 8 || out.size() > 200 || seen.put(o, Boolean.TRUE) != null) return;
        if (o instanceof bitwig.obf.NVp n) out.add(n);
        if (o instanceof Iterable<?> it) { for (Object e : it) collectItems(e, depth + 1, seen, out); return; }
        if (o instanceof Object[] arr) { for (Object e : arr) collectItems(e, depth + 1, seen, out); return; }
        if (o.getClass().getName().startsWith("java.") || o instanceof bitwig.obf.dy3 && depth > 0) return;
        if (o instanceof bitwig.obf.AZT && !(o instanceof bitwig.obf.NVp) && depth > 0) return;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive() || f.getType() == String.class) continue;
                try { f.setAccessible(true); collectItems(f.get(o), depth + 1, seen, out); }
                catch (RuntimeException | ReflectiveOperationException | LinkageError ignored) { }
            }
    }
}
