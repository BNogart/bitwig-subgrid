package bnogart.gridprobe;

import bitwig.obf.dgR; // undo manager of a document; byf() disposes it (unregisters it from the document)
import bitwig.obf.qVP; // Grid editor model
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * dev.95 (audit: old state kept after closing a project). The probe's own state (SubGrids, harness blocks,
 * view cells, drag records, probe undo steps) lives in static registries that held a closed project's Grids
 * and modules for the rest of the session. Bitwig disposes a project's undo manager when the project
 * closes (dgR.byf). Then, a moment later, every Grid that belonged to that manager and no longer has one
 * is let go. A Grid that still finds a manager (the same document got a new one) is kept.
 * Saved data is not touched: a closed project's side file has what was saved.
 */
final class ProjectClose {
    private ProjectClose() { }

    private static final java.util.concurrent.ScheduledExecutorService LATER = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "grid-view-probe project close"); t.setDaemon(true); return t;
    });

    /** Hook: an undo manager is being disposed. */
    static void disposing(dgR manager) {
        try {
            Set<qVP> grids = Collections.newSetFromMap(new IdentityHashMap<>());
            for (SubGrids.Group g : SubGrids.all()) grids.add(g.grid);
            grids.addAll(Harnesses.grids());
            grids.addAll(ViewLayout.grids());
            grids.removeIf(g -> manager(g) != manager);
            ProbeUndo.evict(manager);
            if (grids.isEmpty()) return;
            LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> {
                int groups = 0, blocks = 0, kept = 0;
                for (qVP grid : grids) {
                    if (manager(grid) != null) { kept++; continue; } // still part of an open document
                    groups += SubGrids.evict(grid);
                    blocks += Harnesses.evict(grid);
                    ViewLayout.evict(grid);
                }
                GridProbe.MOD.log("Project closed: forgot " + groups + " SubGrid(s) and " + blocks + " harness block(s) of " + (grids.size() - kept)
                        + " Grid(s)" + (kept > 0 ? "; " + kept + " Grid(s) still open, kept" : "") + " (saved data unchanged)");
            }), 2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Project close: cleanup failed", failure); }
    }

    private static dgR manager(qVP grid) {
        try { return grid instanceof com.bitwig.ramona.core.jyE o ? dgR.beI(o) : null; }
        catch (RuntimeException | LinkageError failure) { return null; }
    }
}
