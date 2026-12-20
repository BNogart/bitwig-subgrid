package bnogart.gridprobe;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import bitwig.obf.dLf;
import bitwig.obf.dtt;
import bitwig.obf.qVP;
import com.bitwig.flt.widget.core.device.MOm;
import com.bitwig.flt.widget.core.device.guI;

/**
 * dev.157 (approved sketch, 2026-12-18): Bitwig's Grid navigator (guI, the module map of a Grid device) in the SubGrid
 * Inspector, showing the SubGrid's members only.
 *
 * <p>The navigator paints its tiles from its Grid's module list (qVP.dvk()) and frames them with the Grid's extents
 * (qVP.af/SQL: x end and start; fmw/nhI: y end and start), always through Nsd.frp(). For the probe's own navigators,
 * a hook on frp() hands back a stand-in Grid (a proxy) that answers those five calls from the members and passes
 * every other call to the real Grid. Bitwig's own navigators are untouched. The members keep their real cells
 * (layout option 2: nothing is moved). Without an editor the navigator draws no visible-area frame and its menu and
 * painting skip the editor parts (they check it); its own press and drag gestures, which steer an editor, are
 * replaced: a click opens the SubGrid's contents view.
 */
final class SubGridNavigator {
    private SubGridNavigator() { }

    private record Nav(SubGrids.Group group, MOm editor, qVP standIn) { }

    private static final Map<guI, Nav> OURS = Collections.synchronizedMap(new WeakHashMap<>());

    /** The navigator for a SubGrid; null when it can't be built (logged by the caller). */
    static Object build(SubGrids.Group group, MOm editor) {
        qVP real = group.grid;
        // dev.159: built from the stand-in, whose editor slot (LYs) has no editor, so the navigator never attaches to
        // the device's Grid editor (no visible-area frame; not added to that editor's navigators).
        qVP standIn = standIn(real, group);
        guI navigator = guI.beI(standIn);
        OURS.put(navigator, new Nav(group, editor, standIn));
        return navigator;
    }

    /** Hook (Nsd.frp): the Grid a navigator paints; the members-only stand-in for ours. */
    static qVP grid(Object widget, qVP grid) {
        if (!(widget instanceof guI g) || OURS.isEmpty()) return grid;
        Nav nav = OURS.get(g);
        return nav == null ? grid : nav.standIn();
    }

    /** Hook (guI press): ours opens the contents view on a click; Bitwig's own keep their gesture. */
    static dtt press(Object widget, dtt gesture) {
        if (!(widget instanceof guI g) || OURS.isEmpty()) return gesture;
        Nav nav = OURS.get(g);
        return nav == null ? gesture : new Open(nav);
    }

    /** Hook (guI drag and drop gestures): none for ours (they steer an editor it doesn't have). */
    static Object none(Object widget, Object gesture) {
        if (!(widget instanceof guI g) || OURS.isEmpty()) return gesture;
        return OURS.containsKey(g) ? null : gesture;
    }

    /**
     * dev.158 (user: "very small in one instance, too large in the other"): the navigator's own sizes are 4 px
     * minimum, 68 px preferred and unbounded maximum, so in the Inspector column it took whatever height was left.
     * Ours gets a fixed height from the members' shape (rows / columns, at the navigator's own 16 x 12 cell minimum,
     * for a ~150 px column), 56 to 120 px; the width is Bitwig's. which: 0 minimum, 1 preferred, 2 maximum.
     */
    static com.bitwig.base.geom.uXa size(Object widget, com.bitwig.base.geom.uXa size, int which) {
        if (!(widget instanceof guI g) || OURS.isEmpty() || size == null) return size;
        Nav nav = OURS.get(g);
        if (nav == null) return size;
        try {
            int cols = Math.max(16, extent(nav.group(), 0) - extent(nav.group(), 1));
            int rows = Math.max(12, extent(nav.group(), 2) - extent(nav.group(), 3));
            long px = Math.max(56, Math.min(120, Math.round(150.0 * rows / cols)));
            long h = g.BBg(4, px).sCA;
            return new com.bitwig.base.geom.uXa(size.Gef, h);
        } catch (RuntimeException | LinkageError failure) { return size; }
    }

    private static qVP standIn(qVP real, SubGrids.Group group) {
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();
            int n = args == null ? 0 : args.length;
            if (n == 0) switch (name) {
                case "dvk": return members(group);
                case "af": return extent(group, 0);
                case "SQL": return extent(group, 1);
                case "fmw": return extent(group, 2);
                case "nhI": return extent(group, 3);
                case "LYs": return noEditor(real.LYs());
                case "hashCode": return System.identityHashCode(proxy);
                case "toString": return "SubGrid navigator Grid of " + group.name();
                default: break;
            }
            if (n == 1 && name.equals("equals")) return proxy == args[0];
            try { return method.invoke(real, args); }
            catch (InvocationTargetException e) { throw e.getCause(); }
        };
        return (qVP) Proxy.newProxyInstance(qVP.class.getClassLoader(), new Class<?>[] { qVP.class }, handler);
    }

    /** The Grid's editor slot, reporting no editor and taking no editor-change listeners; the rest is the real slot's. */
    private static bitwig.obf.WjQ noEditor(bitwig.obf.WjQ slot) {
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();
            int n = args == null ? 0 : args.length;
            if (n == 0 && name.equals("scr")) return null;
            if (n == 1 && args[0] instanceof bitwig.obf.NVD && (name.equals("beI") || name.equals("Gef"))) return null;
            if (n == 0 && name.equals("hashCode")) return System.identityHashCode(proxy);
            if (n == 0 && name.equals("toString")) return "SubGrid navigator editor slot";
            if (n == 1 && name.equals("equals")) return proxy == args[0];
            if (slot == null) return null;
            try { return method.invoke(slot, args); }
            catch (InvocationTargetException e) { throw e.getCause(); }
        };
        return (bitwig.obf.WjQ) Proxy.newProxyInstance(bitwig.obf.WjQ.class.getClassLoader(), new Class<?>[] { bitwig.obf.WjQ.class }, handler);
    }

    private static List<Object> members(SubGrids.Group group) {
        List<Object> out = new ArrayList<>();
        for (Object m : group.members) if (m instanceof bitwig.obf.dy3) out.add(m);
        return out;
    }

    /** 0: x end, 1: x start, 2: y end, 3: y start, in cells (as the Grid's own af/SQL/fmw/nhI). */
    private static int extent(SubGrids.Group group, int which) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        for (Object m : group.members) {
            if (!(m instanceof bitwig.obf.dy3 d)) continue;
            try {
                int x = d.MgQ(), y = d.unz();
                x0 = Math.min(x0, x); y0 = Math.min(y0, y);
                x1 = Math.max(x1, x + Math.max(1, d.IvP())); y1 = Math.max(y1, y + Math.max(1, d.CtA()));
            } catch (RuntimeException | LinkageError ignored) { }
        }
        if (x0 == Integer.MAX_VALUE) return 0;
        return switch (which) { case 0 -> x1; case 1 -> x0; case 2 -> y1; default -> y0; };
    }

    /** A click on our navigator: the SubGrid's contents view (as "Open contents"). */
    private static final class Open extends dtt {
        private final Nav nav;
        Open(Nav nav) { this.nav = nav; }

        @Override public String e_(double x, double y) { return nav.group().name(); }
        @Override public String i_(double x, double y) { return "The SubGrid's modules, in their cells"; }
        @Override public String beI(double x, double y, bitwig.obf.eqv mods) { return "Open contents"; }

        @Override public void beI(dLf press) {
            super.beI(press);
            bitwig.obf.drf.EO().asyncExec(() -> {
                try {
                    if (nav.editor() != null && !GridProbe.contentsOpen(nav.group())) GridProbe.openContents(nav.editor(), nav.group());
                } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid navigator: could not open contents", failure); }
            });
        }
    }
}
