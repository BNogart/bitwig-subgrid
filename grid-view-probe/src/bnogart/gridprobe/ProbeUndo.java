package bnogart.gridprobe;

import bitwig.obf.dgR; // undo manager of a document: mEL() = Undo, LYs() = Redo, Hqm() = its history
import bitwig.obf.dhb; // one undo step
import bitwig.obf.diF; // undo history: wGt() = the step Undo would undo next (null: none), Heb() = the step Redo would redo
import bitwig.obf.qVP; // Grid editor model
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * dev.95 (deferred item 8): Undo and Redo for probe-only deletes (explode a SubGrid, remove a harness or tag
 * block). These change no Bitwig document, so Bitwig's Undo never held them. A probe step remembers where
 * Bitwig's undo history stood when it was made (the step Undo would undo next, by identity). While the
 * history still stands there, the probe step is the most recent action, so Bitwig's Undo restores it
 * instead of undoing a document step. Redo likewise, while the history is where the probe Undo left it.
 * A new document change moves the history on and the probe step simply waits (it comes back into turn when
 * that change is undone); a project closed takes its history, and its probe steps, with it.
 */
final class ProbeUndo {
    private ProbeUndo() { }

    private static final class Step {
        final diF history; final dhb at; final String label; final Runnable undo, redo;
        dhb redoNext; // when undone: the step Bitwig's Redo would redo then (a new change clears it)
        Step(diF history, dhb at, String label, Runnable undo, Runnable redo) { this.history = history; this.at = at; this.label = label; this.undo = undo; this.redo = redo; }
    }

    private static final int MAX = 50;
    private static final Deque<Step> UNDO = new ArrayDeque<>(), REDO = new ArrayDeque<>(); // UI thread
    private static volatile boolean replaying;

    static boolean replaying() { return replaying; }

    /** A probe-only change was just made on this Grid: Undo runs undo, Redo runs redo. */
    static void record(qVP grid, String label, Runnable undo, Runnable redo) {
        if (replaying) return;
        try {
            diF history = history(grid);
            if (history == null) { GridProbe.MOD.log("Undo: no undo history found for this Grid; \"" + label + "\" cannot be undone"); return; }
            synchronized (UNDO) {
                UNDO.push(new Step(history, history.wGt(), label, undo, redo));
                while (UNDO.size() > MAX) UNDO.removeLast();
                REDO.removeIf(s -> s.history == history);
            }
        } catch (RuntimeException | LinkageError failure) { failed(failure); }
    }

    /** dev.140: a probe-only value change: Undo sets the old value back, Redo the new one. */
    static <T> void value(qVP grid, String label, T before, T after, java.util.function.Consumer<T> set) {
        if (java.util.Objects.equals(before, after)) return;
        record(grid, label, () -> set.accept(before), () -> set.accept(after));
    }

    /** dev.141: the name Bitwig shows for Undo (or Redo): the probe step's while it is the next one, else Bitwig's own. */
    static String name(diF h, String bitwig, boolean redo) {
        try {
            Step s = redo ? nextRedo(h) : nextUndo(h);
            if (s == null || s.label == null || s.label.isEmpty()) return bitwig;
            return Character.toUpperCase(s.label.charAt(0)) + s.label.substring(1);
        } catch (RuntimeException | LinkageError f) { failed(f); return bitwig; }
    }

    static diF history(qVP grid) { // dev.213: also SubGrids' per-project Undo count
        if (!(grid instanceof com.bitwig.ramona.core.jyE object)) return null;
        dgR manager = dgR.beI(object);
        return manager == null ? null : manager.Hqm();
    }

    private static Step nextUndo(diF h) {
        synchronized (UNDO) { Step s = first(UNDO, h); return s != null && s.at == h.wGt() ? s : null; }
    }

    private static Step nextRedo(diF h) {
        synchronized (UNDO) { Step s = first(REDO, h); return s != null && s.at == h.wGt() && s.redoNext == h.Heb() ? s : null; }
    }

    /** The latest step of this history (several projects can be open, each with its own). */
    private static Step first(Deque<Step> steps, diF h) { for (Step s : steps) if (s.history == h) return s; return null; }

    // ---- hooks (GridProbe) ------------------------------------------------------------------------------

    static boolean canUndo(diF h) { try { return nextUndo(h) != null; } catch (RuntimeException | LinkageError f) { failed(f); return false; } }
    static boolean canRedo(diF h) { try { return nextRedo(h) != null; } catch (RuntimeException | LinkageError f) { failed(f); return false; } }

    /** Bitwig's Undo is about to undo a document step: true when a probe step went instead. */
    static boolean undo(diF h) {
        Step s;
        try { s = nextUndo(h); } catch (RuntimeException | LinkageError f) { failed(f); return false; }
        if (s == null) return false;
        synchronized (UNDO) { UNDO.remove(s); }
        replaying = true;
        boolean ok = false;
        try { s.undo.run(); ok = true; GridProbe.MOD.log("Undo: " + s.label + " (probe only; Bitwig's history unchanged)"); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Undo: " + s.label + " failed", failure); }
        finally { replaying = false; }
        if (!ok) { failedReplay(s, "Undo"); return true; } // dev.190 (audit GVP-035): not counted as undone; no Bitwig step instead
        try { s.redoNext = h.Heb(); } catch (RuntimeException | LinkageError f) { s.redoNext = null; }
        synchronized (UNDO) { REDO.push(s); }
        return true;
    }

    /** Bitwig's Redo is about to redo a document step: true when a probe step went instead. */
    static boolean redo(diF h) {
        Step s;
        try { s = nextRedo(h); } catch (RuntimeException | LinkageError f) { failed(f); return false; }
        if (s == null) return false;
        synchronized (UNDO) { REDO.remove(s); }
        replaying = true;
        boolean ok = false;
        try { s.redo.run(); ok = true; GridProbe.MOD.log("Redo: " + s.label + " (probe only)"); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Redo: " + s.label + " failed", failure); }
        finally { replaying = false; }
        if (!ok) { failedReplay(s, "Redo"); return true; } // dev.190 (audit GVP-035)
        synchronized (UNDO) { UNDO.push(s); }
        return true;
    }

    /**
     * dev.190 (audit GVP-035): a probe step whose Undo or Redo threw may be half applied, so it is not moved to the
     * other list (no Redo offered for an Undo that did not happen), nor kept to fail again: it leaves the history,
     * and the user is told. The command is still taken, so Bitwig does not undo an unrelated step of its own.
     */
    private static void failedReplay(Step s, String what) {
        GridProbe.MOD.log(what + ": " + s.label + " left the probe's history after failing; the view may need a check");
        ProbeNotice.post(what + " of \"" + s.label + "\" failed; it was removed from the history", true);
    }

    /** dev.95: a project closed: its undo manager goes, and the probe steps of its history with it. */
    static void evict(dgR manager) {
        synchronized (UNDO) { UNDO.removeIf(s -> s.history.beI() == manager); REDO.removeIf(s -> s.history.beI() == manager); }
    }

    private static volatile boolean loggedFailure;
    private static void failed(Throwable failure) {
        if (!loggedFailure) { loggedFailure = true; GridProbe.MOD.log("Undo hook failed; Bitwig's own Undo used", failure); }
    }
}
