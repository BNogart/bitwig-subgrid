package bnogart.gridprobe;

import java.util.ArrayList;
import java.util.List;

import bitwig.obf.qVP;
import com.bitwig.flt.widget.core.device.MOm;
import com.bitwig.flt.widget.core.device.fha;

/**
 * The probe's own selection: one SubGrid block or harness block (dev.49, Inspector spike).
 *
 * <p>It lives here, not on the block widgets: the probe rebuilds block widgets (a SubGrid's
 * projection is detached and attached again), and a flag on the widget was lost with it, one
 * suspected cause of the block highlight that disappeared after a click (deferred bug, dev.32).
 * Every deselect names its reason in the log, so a selection that still goes can be traced.
 *
 * <p>While something is selected here, Bitwig's own module selection is empty, so Bitwig's
 * Inspector shows the Grid device; {@link ProbeInspector} adds the block's panel there and
 * rebuilds the Inspector whenever this selection changes.
 */
final class ProbeSelection {
    private ProbeSelection() { }

    /**
     * view (dev.160, approved sketch A): not a block selection but a SubGrid view's own context (the view is
     * focused with nothing selected), so the Inspector shows that SubGrid's panel. It highlights no block, makes
     * no Delete available and Delete does nothing for it.
     */
    record Sel(Object item, MOm editor, fha canvas, qVP grid, boolean view) { }

    private static volatile Sel current;

    static Sel current() { return current; }

    static boolean is(Object item) { Sel s = current; return s != null && !s.view && s.item == item || inMulti(item); }

    // ---- dev.224: several blocks selected together (user: the box selection takes only one element) -------
    // Approved: a box (marquee) selects modules and blocks; Shift-click adds or removes a block; dragging a
    // selected item moves them all by the same cells; Delete removes the modules (Bitwig) and does to each
    // block what Delete does to it alone (dev.226: SubGrid deleted; harness block or tag: removed). Bitwig's own module
    // selection holds the modules; MULTI holds the probe blocks alongside it, in one editor.

    private static final java.util.Set<Object> MULTI = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private static volatile MOm multiEditor;
    private static volatile fha multiCanvas;
    private static volatile long shiftPressAt = Long.MIN_VALUE / 2, plainPressAt = Long.MIN_VALUE / 2, marqueeAt = Long.MIN_VALUE / 2;
    private static List<Object> lastPicked = List.of();
    private static volatile boolean resync; // dev.224: Bitwig's selection is being set by the box or a Shift-click

    static boolean inMulti(Object item) { synchronized (MULTI) { return MULTI.contains(item); } }
    static List<Object> multi() { synchronized (MULTI) { return new ArrayList<>(MULTI); } }
    static MOm multiEditor() { return multiEditor; }
    static boolean multiActive(MOm editor) { synchronized (MULTI) { return !MULTI.isEmpty() && (editor == null || multiEditor == editor); } }

    /** A real press (the canvas press with a click count, or a marquee press): remembers whether Shift was held. */
    static void pressed(boolean shift) { pressed(shift, "?"); }
    /** dev.234: one press reaches several hooks; a plain record within 100 ms of a Ctrl record is the same press. */
    static void pressed(boolean shift, String from) {
        long now = System.nanoTime();
        if (shift) shiftPressAt = now;
        else if (now - shiftPressAt > 100_000_000L) plainPressAt = now;
    }


    /** True when the latest real press held Shift (within 2 s). */
    static boolean shiftHeld() { return shiftPressAt > plainPressAt && System.nanoTime() - shiftPressAt < 2_000_000_000L; }

    /** The marquee found these blocks (it asks on every mouse step): they are the block part of the selection. */
    private static volatile List<Object> marqueeBase = List.of();

    static void marquee(List<Object> found, MOm editor, fha canvas) {
        marqueeAt = System.nanoTime();
        resync = true;
        List<Object> blocks = new ArrayList<>(marqueeBase);
        for (Object o : found) if (!blocks.contains(o)) blocks.add(o);
        boolean changed;
        synchronized (MULTI) {
            changed = editor != multiEditor || MULTI.size() != blocks.size() || !MULTI.containsAll(blocks);
            if (!changed) return;
            MULTI.clear(); MULTI.addAll(blocks);
            multiEditor = blocks.isEmpty() ? null : editor; multiCanvas = blocks.isEmpty() ? null : canvas;
        }
        Sel s = current;
        if (s != null && !s.view) { current = null; repaint(s); }
        repaintAll(editor, canvas);
        if (!blocks.isEmpty()) {
            deleteAvailable(editor, true);
            GridProbe.MOD.log("Selection: the box takes " + blocks.size() + " block(s): " + describeAll(blocks));
        }
        ProbeInspector.selectionChanged();
    }

    /** Hook (the marquee's module search): the probe blocks inside the box, as the marquee's block selection. */
    static void marqueeBlocks(bitwig.obf.dwF root, com.bitwig.base.geom.Yk box, boolean a, boolean b, boolean c) {
        try {
            List<Object> items = new ArrayList<>();
            MOm editor = null; fha canvas = null;
            for (Object w : root.beI(box, SubGridPins.Block.class, a, b, c))
                if (w instanceof SubGridPins.Block block) { items.add(block.group()); editor = block.editor(); canvas = block.canvas(); }
            for (Object w : root.beI(box, Harnesses.View.class, a, b, c))
                if (w instanceof Harnesses.View view && !items.contains(view.node)) { items.add(view.node); editor = view.editor; canvas = view.canvas; }
            if (editor == null) editor = ViewLayout.editorOf(root);
            if (editor == null) for (Object o : root.Bqk(MOm.class).toList()) if (o instanceof MOm m) { editor = m; break; }
            if (editor == null) return; // not a Grid editor's box
            if (!boxLogged && !items.isEmpty()) { boxLogged = true; GridProbe.MOD.log("Selection: the box searches " + root.getClass().getSimpleName() + " and finds probe blocks in it"); }
            if (canvas == null) canvas = SubGridPins.ancestor(editor, fha.class);
            if (canvas == null) for (Object o : editor.Bqk(fha.class).toList()) if (o instanceof fha f) { canvas = f; break; }
            marquee(items, editor, canvas);
        } catch (RuntimeException | LinkageError failure) {
            if (marqueeFailures++ == 0) GridProbe.MOD.log("Selection: the box could not take probe blocks", failure);
        }
    }

    private static int marqueeFailures;

    private static boolean boxLogged;

    /** Shift-click on a block: adds it to the selection, or takes it out (Bitwig's modules stay selected). */
    static void toggle(Object item, MOm editor, fha canvas) {
        resync = true;
        Sel s = current;
        // dev.225 (dev.224 log: Shift-click on the one selected SubGrid kept it selected): it is taken out, as in Bitwig
        if (s != null && !s.view && s.item == item && !multiActive(editor)) { clear(null, "Ctrl-click on the selected block"); return; }
        boolean added;
        synchronized (MULTI) {
            if (multiEditor != editor) { MULTI.clear(); multiEditor = editor; multiCanvas = canvas; }
            if (s != null && !s.view && s.editor == editor && s.item != item) MULTI.add(s.item); // the single block joins
            added = MULTI.add(item);
            if (!added) MULTI.remove(item);
            if (MULTI.isEmpty()) { multiEditor = null; multiCanvas = null; }
        }
        if (s != null && !s.view) current = null;
        repaint(s);
        repaintAll(editor, canvas);
        deleteAvailable(editor, true);
        GridProbe.MOD.log("Selection: Ctrl-click " + (added ? "adds " : "takes out ") + describe(item) + "; " + multi().size() + " block(s) selected" + modulesNote(editor));

        ProbeInspector.selectionChanged();
    }

    /** Ends the multi-selection (blocks only; Bitwig's modules are left as they are). */
    static void clearMulti(String reason) {
        MOm editor; fha canvas;
        synchronized (MULTI) {
            if (MULTI.isEmpty()) return;
            MULTI.clear(); editor = multiEditor; canvas = multiCanvas; multiEditor = null; multiCanvas = null;
        }
        repaintAll(editor, canvas);
        GridProbe.MOD.log("Selection: blocks deselected (" + reason + ")");
        if (editor != null && current == null) deleteAvailable(editor, false);
        ProbeInspector.selectionChanged();
    }

    /** A selected item went away: it leaves the multi-selection. */
    private static void forgetMulti(Object item) {
        boolean was;
        synchronized (MULTI) { was = MULTI.remove(item); if (MULTI.isEmpty()) { multiEditor = null; multiCanvas = null; } }
        if (was) ProbeInspector.selectionChanged();
    }

    private static void repaintAll(MOm editor, fha canvas) {
        try { if (canvas != null) canvas.OCx(); if (editor != null) { editor.OCx(); for (Object b : editor.Bqk(bitwig.obf.dwF.class).toList()) if (b instanceof SubGridPins.Block || b instanceof Harnesses.View) ((bitwig.obf.dwF) b).OCx(); } }
        catch (RuntimeException | LinkageError ignored) { }
    }

    /** dev.225: ", and N module(s)" when Bitwig has modules selected in this editor (log wording). */
    private static String modulesNote(MOm editor) {
        try { int n = editor == null ? 0 : SubGrids.selectedModules(editor.ckt()).size(); return n == 0 ? "" : ", and " + n + " module(s)"; }
        catch (RuntimeException | LinkageError failure) { return ""; }
    }

    static String describeAll(List<Object> items) {
        List<String> names = new ArrayList<>();
        for (Object o : items) names.add(describe(o));
        return String.join(", ", names);
    }

    /** dev.160: a SubGrid view is focused with nothing selected: the Inspector shows its SubGrid (no block selected). */
    static void selectView(SubGrids.Group group, MOm editor, fha canvas, String reason) {
        Sel old = current;
        if (old != null && old.view && old.item == group && old.editor == editor) return;
        try { if (!SubGrids.selectedModules(editor.ckt()).isEmpty()) return; } // a module is selected there: Bitwig's panel
        catch (RuntimeException | LinkageError ignored) { }
        current = new Sel(group, editor, canvas, editor.QDQ(), true);
        if (old != null && !old.view) deleteAvailable(old.editor, false);
        repaint(old);
        GridProbe.MOD.log("Selection: the view of " + describe(group) + " (" + reason + "): Inspector shows the SubGrid");
        ProbeInspector.selectionChanged();
    }

    /** Selects a SubGrid group or a harness node shown in this editor; clears Bitwig's module selection. */
    static void select(Object item, MOm editor, fha canvas) { select(item, editor, canvas, false); }

    /**
     * dev.221 (user: dropping a harness or a port tag still makes the view jump): a new block is selected the moment
     * its widget is attached, before Bitwig has laid it out, so its position read as off screen and the view was
     * scrolled to it. Only the Inspector's Go to scrolls now (reveal true); a drop or a click never does.
     */
    static void select(Object item, MOm editor, fha canvas, boolean reveal) {
        clearMulti("one block selected"); // dev.224
        Sel old = current;
        if (old != null && old.item == item && old.editor == editor) return;
        current = new Sel(item, editor, canvas, editor.QDQ(), false);
        // dev.16: as a click on a module in the OG Grid, the Grid's device becomes its track's selected device again
        // (after another device was selected in Bitwig); nothing changes when it is selected already
        try { if (ProbeInspector.otherDeviceSelected(current.grid())) ProbeInspector.selectGridDevice(current.grid()); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Selection: could not select the Grid device again", failure); }
        // As a press on empty Grid space clears it (dWh -> dWk.qaW): the Inspector then shows the Grid
        // device, where the probe panel lives; an empty list left it showing nothing (dev.57 log).
        ProbeInspector.beforeClear(); // what the Inspector showed, to show it again for the block
        try { editor.ckt().qaW(); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Selection: could not clear the module selection", failure); }
        deleteAvailable(editor, true);
        repaint(old);
        repaint(current);
        GridProbe.MOD.log("Selection: " + describe(item) + " selected");
        // dev.73: a block selected from elsewhere (Inspector Go to) is scrolled into view when off screen
        try { if (reveal && item instanceof Harnesses.Node node && Harnesses.viewOn(canvas, node) instanceof Harnesses.View v) ProbeWindow.reveal(editor, v); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Selection: could not scroll to the block", failure); }
        ProbeInspector.selectionChanged();
    }

    /** Deselects when the selection is shown on this canvas (null: any); logs why. */
    static void clear(fha canvas, String reason) {
        Sel old = current;
        if (old == null || (canvas != null && old.canvas != canvas)) return;
        current = null;
        repaint(old);
        GridProbe.MOD.log("Selection: " + describe(old.item) + " deselected (" + reason + ")");
        if (!old.view) deleteAvailable(old.editor, false);
        ProbeInspector.selectionChanged();
    }

    // ---- a block gesture (press, drag, release) in progress ---------------------------------------
    // While the mouse is held on a block, Bitwig keeps calling press methods (about 14 a frame, with
    // a click count above 0: dev.50 log), so canvas "presses" then are not clicks; and building the
    // Inspector again mid-gesture stopped blocks from moving (dev.49/50). Both wait for the release.

    private static volatile long gestureStartedAt, gestureEndedAt;
    private static volatile boolean gesture;

    static void gestureStarted() { gesture = true; gestureStartedAt = System.nanoTime(); }

    static void gestureEnded() {
        if (!gesture) return;
        gesture = false;
        gestureEndedAt = System.nanoTime();
        ProbeInspector.flush();
    }

    /** True during a block gesture (at most 60 s, in case its end was missed) and 400 ms after it. */
    static boolean busy() {
        long now = System.nanoTime();
        if (gesture && now - gestureStartedAt < 60_000_000_000L) return true;
        return now - gestureEndedAt < 400_000_000L;
    }

    static boolean gestureActive() { return gesture && System.nanoTime() - gestureStartedAt < 60_000_000_000L; }

    /** A real press on empty space of a Grid (its marquee gesture): deselects that canvas's block. */
    static void emptyPress(bitwig.obf.dwF widget, boolean shift) {
        // dev.224: a box selection starts here: with Shift it adds to the blocks already selected, else it starts afresh
        pressed(shift, "box");
        marqueeBase = shift ? multi() : List.of();
        if (!shift && !gestureActive()) clearMulti("press on empty space");
        try {
            MOm pressed = null;
            for (bitwig.obf.dwF w = widget; w != null; w = w.oRH()) if (w instanceof MOm e) { ProbeInspector.gridPressed(e.QDQ()); pressed = e; break; }
            // dev.160: empty space of a SubGrid view: its SubGrid in the Inspector (once Bitwig has cleared its own
            // selection); anywhere else, a view context ends
            SubGrids.Group contents = pressed == null ? null : GridProbe.contentsOf(pressed);
            if (contents != null && !gestureActive()) {
                MOm editor = pressed;
                fha canvas = SubGridPins.ancestor(editor, fha.class);
                bitwig.obf.drf.EO().asyncExec(() -> selectView(contents, editor, canvas, "press on empty space"));
                return;
            }
            Sel s = current;
            if (s != null && s.view && widget != null && !gestureActive()) { clear(null, "press in another view"); return; }
            if (s == null || widget == null || gestureActive()) return;
            boolean same = false;
            for (bitwig.obf.dwF w = widget; w != null && !same; w = w.oRH()) same = w == s.canvas() || w == s.editor();
            for (bitwig.obf.dwF w = s.canvas(); w != null && !same; w = w.oRH()) same = w == widget;
            if (same) clear(s.canvas(), "press on empty space");
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("Selection: empty-space press check failed", failure);
        }
    }

    /** A selected item went away (exploded, removed). */
    static void forget(Object item) {
        Sel old = current;
        if (old != null && old.item == item) clear(null, "it was removed");
        forgetMulti(item); // dev.224
    }

    /** A probe closed: its selection goes with it. */
    static void forgetEditors(java.util.List<MOm> editors) {
        Sel s = current;
        if (s != null && editors.contains(s.editor)) clear(null, "its probe closed");
        if (multiEditor != null && editors.contains(multiEditor)) clearMulti("its probe closed"); // dev.224
    }

    /** Probe tick, per editor: a module selected in Bitwig ends the probe's selection. */
    static void tick(MOm editor) {
        multiTick(editor); // dev.224
        Sel s = current;
        if (s == null || s.editor != editor) return;
        try {
            List<Object> picked = SubGrids.selectedModules(editor.ckt());
            // dev.224: Shift-click on a module while a block is selected: both stay selected
            if (!picked.isEmpty() && !s.view && shiftHeld()) {
                synchronized (MULTI) { MULTI.clear(); MULTI.add(s.item); multiEditor = s.editor; multiCanvas = s.canvas; }
                current = null; resync = true;
                deleteAvailable(s.editor, true);
                GridProbe.MOD.log("Selection: Ctrl-click on a module keeps " + describe(s.item) + " selected with it");
                ProbeInspector.selectionChanged();
                return;
            }
            // dev.165: a block's input knob selects its (hidden) module in Bitwig: the block stays selected instead
            if (!picked.isEmpty() && SubGridPins.knobInUse() && s.item() instanceof SubGrids.Group g && g.members.containsAll(picked)) {
                editor.ckt().qaW();
                return;
            }
            if (!picked.isEmpty()) clear(null, "a module was selected");
            // dev.160: a view context also ends when a module is selected in the device's own Grid view
            else if (s.view && GridProbe.stockOf(editor) instanceof MOm stock && stock != editor
                    && !SubGrids.selectedModules(stock.ckt()).isEmpty()) clear(null, "a module was selected in the Grid view");
        } catch (RuntimeException | LinkageError ignored) { }
    }

    /**
     * dev.224: Bitwig's module selection changed without Shift, a box or a probe gesture (a plain click on a
     * module, Select All, Undo...): the blocks are deselected, as Bitwig deselects the other modules.
     */
    private static void multiTick(MOm editor) {
        if (!multiActive(editor)) { lastPicked = List.of(); return; }
        try {
            List<Object> picked = SubGrids.selectedModules(editor.ckt());
            long now = System.nanoTime();
            // the box (or a Shift-click) sets Bitwig's selection itself: take it as the new reference once it is over
            if (resync) { lastPicked = picked; if (!SubGridPins.mouseGestureActive() && now - marqueeAt > 300_000_000L) resync = false; return; }
            if (SubGridPins.mouseGestureActive() || busy()) return; // compared when the click or drag is over
            boolean same = picked.size() == lastPicked.size();
            if (same) for (Object o : picked) if (!lastPicked.contains(o)) { same = false; break; }
            List<Object> before = lastPicked;
            lastPicked = picked;
            if (same || shiftHeld()) return;
            if (picked.containsAll(before) && now - plainPressAt > 1_500_000_000L) return; // grown by Bitwig itself (an insert, explode)
            clearMulti("Bitwig's module selection changed (" + before.size() + " -> " + picked.size() + " module(s))");
        } catch (RuntimeException | LinkageError ignored) { }
    }

    private static void repaint(Sel s) {
        if (s == null) return;
        try { s.canvas.OCx(); s.editor.OCx(); } catch (RuntimeException | LinkageError ignored) { }
    }


    // ---- Delete key (dev.62) -------------------------------------------------------------------------
    // Bitwig's Delete command (dvz.PJ3) runs on the editor's module selection, which a selected probe
    // block leaves empty. Hook (dog.mEL entry): for a SubGrid, its members become Bitwig's selection
    // just before, so Bitwig deletes them itself (one Undo step) and the block goes with them (dev.226;
    // dev.64-225 exploded it); for a harness block, the block is removed (real cables stay).
    private static volatile String lastCommandNote = "";

    private static volatile String enableNote = "";

    /** Bitwig keeps Delete unavailable while its selection is empty (dev.63 log): it is made available for a selected block. */
    static void deleteAvailable(MOm editor, boolean on) {
        try {
            Object selection = editor.ckt();
            for (bitwig.obf.dwF w = editor; w != null; w = w.oRH())
                for (Object o : w.Uaa())
                    if (o instanceof bitwig.obf.dog d && d.BCC() == bitwig.obf.dvz.PJ3 && d.BBg() == selection) {
                        if (on || ((java.util.List<?>) editor.ckt().TaR().getValue()).isEmpty()) d.beI(on);
                        note("Selection: Delete " + (on ? "made available" : "back to Bitwig") + " (command on " + w.getClass().getSimpleName() + ")");
                        return;
                    }
            note("Selection: no Delete command found for this probe's Grid editor");
        } catch (RuntimeException | LinkageError failure) {
            note("Selection: could not make Delete available: " + failure);
        }
    }

    private static void note(String line) { if (!line.equals(enableNote)) { enableNote = line; GridProbe.MOD.log(line); } }

    static void command(bitwig.obf.dog command) {
        try {
            if (current != null) { Object o = command.BBg(); note("Selection: command \"" + command.BCC() + "\" ran for " + (o == null ? "nothing" : o.getClass().getSimpleName()) + " while " + describe(current.item()) + " is selected"); }
            if (command.BCC() != bitwig.obf.dvz.PJ3) return;
            // dev.224: a multi-selection: Bitwig deletes its modules (this command, one Undo step); each block gets
            // what Delete does to it alone (dev.226: SubGrid deleted with its modules; harness block or tag: removed)
            MOm multiOwner = multiEditor;
            if (multiActive(null) && multiOwner != null && command.BBg() == multiOwner.ckt()) {
                List<Object> items = multi();
                String modules = modulesNote(multiOwner);
                // dev.226: the SubGrids' modules join Bitwig's selection now, so this Delete removes them with the
                // selected modules (one Undo step); the harness blocks and tags are removed after it
                List<Object> doomed = new ArrayList<>();
                try { doomed.addAll(SubGrids.selectedModules(multiOwner.ckt())); } catch (RuntimeException | LinkageError ignored) { }
                for (Object item : items) if (item instanceof SubGrids.Group group) for (Object m : group.members) if (!doomed.contains(m)) doomed.add(m);
                deleteModules(multiOwner, doomed);
                clearMulti("Delete"); // after: Delete stays available while Bitwig's selection holds the modules
                GridProbe.MOD.log("Selection: Delete on " + items.size() + " block(s)" + modules + ": " + describeAll(items)
                        + "; Bitwig deletes " + doomed.size() + " module(s), SubGrids included");
                bitwig.obf.drf.EO().asyncExec(() -> {
                    for (Object item : items) {
                        try { if (item instanceof Harnesses.Node node) Harnesses.remove(node); }
                        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Selection: Delete on " + describe(item) + " failed", failure); }
                    }
                    ProbeInspector.selectionChanged();
                });
                return;
            }
            Sel s = current;
            if (s == null || s.view) return; // dev.160: Delete does nothing for a SubGrid view's context
            Object owner = command.BBg();
            if (owner != s.editor().ckt()) {
                String note = "Selection: Delete ran for " + (owner == null ? "nothing" : owner.getClass().getSimpleName()) + ", not this probe's Grid; " + describe(s.item()) + " kept";
                if (!note.equals(lastCommandNote)) { lastCommandNote = note; GridProbe.MOD.log(note); }
                return;
            }
            lastCommandNote = "";
            if (s.item() instanceof SubGrids.Group group) {
                // dev.226 (user: Delete should delete a SubGrid; Explode is for exploding): its modules become Bitwig's
                // selection now, before this Delete runs, so Bitwig deletes them (one Undo step, their cables too). The
                // block is parked once they are gone (dev.63) with its rows, name, colour and the harness blocks and
                // tags of its view; Undo brings the modules back and the SubGrid with them.
                List<Object> members = new ArrayList<>(group.members);
                deleteModules(s.editor(), members);
                clear(null, "Delete"); // after: Delete stays available while Bitwig's selection holds the modules
                GridProbe.MOD.log("Selection: Delete on " + describe(group) + ": Bitwig deletes its " + members.size() + " module(s); Undo brings the SubGrid back");
            } else if (s.item() instanceof Harnesses.Node node) {
                GridProbe.MOD.log("Selection: Delete on " + describe(node) + ": block removed");
                bitwig.obf.drf.EO().asyncExec(() -> { Harnesses.remove(node); ProbeInspector.selectionChanged(); });
            }
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("Selection: Delete handling failed", failure);
        }
    }

    /** dev.226: makes these modules Bitwig's selection, for the Delete command about to run on it. */
    private static void deleteModules(MOm editor, List<Object> modules) {
        if (modules.isEmpty()) return;
        try { editor.ckt().Gef(new ArrayList<Object>(modules)); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Selection: could not hand the SubGrid's modules to Bitwig's Delete", failure); }
        bitwig.obf.drf.EO().asyncExec(() -> { // check: they should be gone now
            try {
                int left = 0; java.util.Set<Object> now = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()); now.addAll(editor.QDQ().dvk());
                for (Object m : modules) if (now.contains(m)) left++;
                if (left > 0) GridProbe.MOD.log("Selection: after Delete " + left + " of " + modules.size() + " module(s) are still in the Grid");
            } catch (RuntimeException | LinkageError ignored) { }
        });
    }

    static String describe(Object item) {
        if (item instanceof SubGrids.Group g) return "SubGrid " + g.name() + " (#" + g.number + ")"; // dev.229: two can share a name
        if (item instanceof Harnesses.Node n) return "harness " + n.describe();
        return String.valueOf(item);
    }
}
