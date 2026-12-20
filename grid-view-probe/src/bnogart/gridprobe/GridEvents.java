package bnogart.gridprobe;

import bitwig.obf.NVD; // document listener: eventOccurred(Object)
import bitwig.obf.qVP; // Grid editor model; its qoB part has the "Grid changed" list: beI(NVD) adds, Gef(NVD) removes
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bitwig's "Grid changed" event drives the probe (dev.211): while a probe shows a Grid, the probe listens to the
 * Grid's own change list (qoB.beI(NVD); dev.210 log: of the document's six lists, only this one fired, 5 times for a
 * port insert and once for a delete) and each burst gives the probe one catch-up (ProbeWindow.gridChanged).
 * Listening only: nothing in the document is changed.
 *
 * dev.213 (audit GVP-044): only that list is listened to (the five diagnostic ones are gone); a Grid counts as
 * listened only once its listener was added, so a failed add is tried again on a later tick (at most every 5 s);
 * a Grid is forgotten only once its listener was removed, so a failed removal can never leave two listeners on it.
 * Nothing here may throw into Bitwig: callbacks and scheduling catch every failure.
 */
final class GridEvents {
    private GridEvents() { }

    private static final Map<qVP, NVD> ATTACHED = new IdentityHashMap<>();
    private static final Map<qVP, Long> FAILED_AT = new IdentityHashMap<>();
    private static long events, failures;

    /** Listens to the Grid's change list once (each probe tick calls it). */
    static void attach(qVP grid) {
        if (grid == null) return;
        synchronized (ATTACHED) {
            if (ATTACHED.containsKey(grid)) return;
            Long failed = FAILED_AT.get(grid);
            if (failed != null && System.currentTimeMillis() - failed < 5000) return;
        }
        NVD listener = event -> fired(grid); // dev.222: the event carries only its source, the Grid (dev.220 diagnostic)
        try {
            grid.beI(listener);
        } catch (RuntimeException | LinkageError failure) {
            synchronized (ATTACHED) { FAILED_AT.put(grid, System.currentTimeMillis()); }
            if (failures++ % 20 == 0) GridProbe.MOD.log("Grid events: could not listen to the Grid's changes (" + failures + " time(s)); the probe follows on its 500 ms tick", failure);
            return;
        }
        synchronized (ATTACHED) { ATTACHED.put(grid, listener); FAILED_AT.remove(grid); }
        GridProbe.MOD.log("Grid events: listening to the Grid's changes (" + grid.getClass().getSimpleName() + ")");
    }

    /** Stops listening to Grids no probe shows any more. */
    static void detachExcept(Set<qVP> shown) {
        try {
            List<Object[]> gone = new ArrayList<>(); // { grid, listener }
            synchronized (ATTACHED) {
                for (Map.Entry<qVP, NVD> e : ATTACHED.entrySet()) if (!shown.contains(e.getKey())) gone.add(new Object[] { e.getKey(), e.getValue() });
            }
            for (Object[] g : gone) {
                qVP grid = (qVP) g[0];
                try {
                    grid.Gef((NVD) g[1]);
                    synchronized (ATTACHED) { if (ATTACHED.get(grid) == g[1]) ATTACHED.remove(grid); }
                    GridProbe.MOD.log("Grid events: stopped listening to a Grid no probe shows");
                } catch (RuntimeException | LinkageError failure) {
                    // kept: it is still listening, and a probe opened on this Grid again uses it, never a second one
                    GridProbe.MOD.log("Grid events: could not stop listening to a Grid; its listener is kept for the next probe", failure);
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("Grid events: could not stop listening", failure);
        }
    }

    private static void fired(qVP grid) {
        try {
            ProbeWindow.gridChanged(grid);
            if (++events <= 3) GridProbe.MOD.log("Grid events: the Grid changed (event " + events + " on " + Thread.currentThread().getName() + ")");
        } catch (RuntimeException | LinkageError failure) {
            if (failures++ % 20 == 0) GridProbe.MOD.log("Grid events: could not handle a Grid change", failure);
        }
    }
}
