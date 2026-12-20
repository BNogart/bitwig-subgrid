package bnogart.gridprobe;

import bitwig.obf.Kpw; // file dialog filter
import bitwig.obf.VVQ; // module drag payload (move, or copy with the "copy" flag)
import bitwig.obf.drf; // UI queue
import bitwig.obf.dwF; // widget
import bitwig.obf.ila; // drop operation
import bitwig.obf.jTE; // detached preset snapshot
import bitwig.obf.lYN; // drop context (flags)
import bitwig.obf.nNB; // native preset reader
import bitwig.obf.qVP; // Grid editor model
import bitwig.obf.rtB; // drop flag; rtB.Gef is "copy"
import com.bitwig.base.async.PPR;
import com.bitwig.flt.document.core.iface.clipboard.module.ModuleGridInsertionPoint;
import com.bitwig.flt.document.core.master.device.ZFS; // Grid module
import com.bitwig.flt.document.core.master.device.nWI; // Grid document
import com.bitwig.flt.document.core.master.device.sgH; // device
import com.bitwig.flt.widget.core.device.MOm; // Grid editor
import com.bitwig.windowing_system.JSA; // file dialog listener
import com.bitwig.windowing_system.Jpp; // native file dialog
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Import a Grid preset as a SubGrid. The preset is read as a detached snapshot (nNB, as polarity's
 * agent-bridge does) and its modules are copied into the live Grid by Bitwig's own cross-Grid
 * copy-drop (VVQ with the "copy" flag into a ModuleGridInsertionPoint): Bitwig copies the modules and
 * the cables between them and records one Undo step. The new modules then become a SubGrid named after
 * the preset. Modulators of the preset device (outside the Grid) are not imported.
 */
final class SubGridImport {
    private SubGridImport() { }

    /** Opens Bitwig's file dialog from {@code anchor}; the chosen preset is imported into {@code grid}. */
    static void choose(dwF anchor, qVP grid, MOm editor) { choose(anchor, grid, editor, null); }

    /** As above; the SubGrid block goes at {@code at} (a view cell, from the Grid's empty-space menu) or the nearest free spot. */
    static void choose(dwF anchor, qVP grid, MOm editor, int[] at) {
        Jpp dialog = anchor.eRI();
        dialog.beI("Import Grid Preset as SubGrid");
        try {
            Kpw filter = Kpw.beI("bwpreset");
            if (filter != null) dialog.beI(filter);
            GridProbe.MOD.log("SubGrid import: file dialog " + (filter != null ? "filtered to .bwpreset" : "unfiltered (no .bwpreset filter known)"));
        }
        catch (RuntimeException | LinkageError noFilter) { GridProbe.MOD.log("SubGrid import: no .bwpreset filter; the dialog shows every file"); }
        dialog.Gef(false); // open, not save
        File presets = new File(System.getProperty("user.home"), "Documents/Bitwig Studio/Library/Presets");
        if (presets.isDirectory()) dialog.sCA(presets);
        dialog.beI((JSA) closed -> {
            File file = closed.Anf();
            if (file == null) { GridProbe.MOD.log("SubGrid import: no file chosen"); return; }
            drf.EO().asyncExec(() -> run(grid, file, editor, at));
        });
        dialog.Heb();
    }

    static void run(qVP grid, File file, MOm editor) { run(grid, file, editor, null); }

    static void run(qVP grid, File file, MOm editor, int[] blockAt) {
        SubGridStore.restore(grid); // dev.71 (audit GVP-004): saved SubGrids first, before the copy adds modules
        jTE snapshot = null;
        sgH built = null; // the device built from the preset (never part of the project); released at the end
        try {
            snapshot = nNB.beI(file);
            sgH device = snapshot == null ? null : snapshot.Bqk();
            if (device == null && snapshot != null && snapshot.MgQ() instanceof sgH d) device = d; // dev.37: Bqk() was null
            if (device == null && snapshot != null) {
                // nNB reads the preset header only (dev.39: no device, no children). Bitwig builds the device from the
                // header and the file with OYH (as gEH does for its built-in presets): a detached device with its Grid.
                device = bitwig.obf.OYH.beI(snapshot, new com.bitwig.flt.document.core.master.Awj(
                        new com.bitwig.base.io.Lpf(file), null, null));
                built = device;
                GridProbe.MOD.log("SubGrid import: device built from the preset: " + (device == null ? "none" : device.getClass().getName()));
            }
            nWI source = device == null ? null : device.Qnz();
            if (source == null && snapshot != null) { // dev.38: the snapshot keeps its content as children, not in jTE's device field
                java.util.List<?> grids = com.bitwig.ramona.core.m1k.Gef((com.bitwig.ramona.core.IqI) snapshot, nWI.class, (String) null); // Bitwig's own search (as LZO)
                GridProbe.MOD.log("SubGrid import: " + grids.size() + " Grid(s) in the preset document");
                if (!grids.isEmpty()) source = (nWI) grids.get(0);
            }
            if (source == null && snapshot != null) source = findGrid(device != null ? device : snapshot);
            if (source == null) {
                Object root = snapshot == null ? null : snapshot.MgQ();
                GridProbe.MOD.log("SubGrid import: no Grid found in " + file.getName() + " (snapshot " + GridProbe.describe(snapshot)
                        + ", device " + (device == null ? "none" : device.getClass().getName())
                        + ", MgQ() " + (root == null ? "null" : root.getClass().getName()) + ", fields:\n" + fields(snapshot) + ")");
                release(snapshot, built); return;
            }
            List<ZFS> modules = new ArrayList<>();
            for (Object m : source.dvk()) if (m instanceof ZFS module) modules.add(module);
            ModulatorImport.Plan plan = ModulatorImport.plan(device, modules); // dev.139 (option A): read now, brought on Insert
            if (modules.isEmpty()) { GridProbe.MOD.log("SubGrid import: " + file.getName() + " has no modules"); release(snapshot, built); return; }
            String name = presetName(snapshot, file);

            // anchor: the top-left module; Bitwig places the others relative to it
            modules.sort(Comparator.comparingInt((ZFS m) -> m.unz()).thenComparingInt((ZFS m) -> m.MgQ()));
            ZFS anchor = modules.get(0);
            int[] spot = nativeSpot(grid, modules, anchor);

            Set<Object> before = Collections.newSetFromMap(new IdentityHashMap<>());
            before.addAll(grid.dvk());
            // dev.88 (audit GVP-003.1): what the copy will make, cell by cell (Bitwig keeps the layout relative
            // to the anchor) with its type; only new modules matching one of these become the import
            // dev.215 (audit GVP-036): and what each is cabled to among the preset's modules (the copy keeps those cables)
            Map<Object, String> sourceLinks = Map.of();
            try { if (source instanceof qVP q) sourceLinks = GridMatch.links(modules, GridCables.of(q)); }
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid import: could not read the preset's cables; copies are matched by cell and type only", failure); }
            List<Expected> expected = new ArrayList<>();
            for (ZFS m : modules) expected.add(new Expected(spot[0] + m.MgQ() - anchor.MgQ(), spot[1] + m.unz() - anchor.unz(), SubGridStore.typeOf(m), m, sourceLinks.get(m)));
            VVQ drag = new VVQ(source, anchor, modules);
            ModuleGridInsertionPoint at = new ModuleGridInsertionPoint(grid, spot[0], spot[1], editor.ckt().MgQ(),
                    com.bitwig.flt.document.core.iface.clipboard.module.JDx.beI); // INSERT
            lYN copy = lYN.beI.beI(rtB.Gef, true);
            ila op = drag.beI(at, copy);
            if (op == null) { GridProbe.MOD.log("SubGrid import: Bitwig refused the copy into this Grid at " + spot[0] + "," + spot[1]); release(snapshot, built); return; }
            GridProbe.MOD.log(String.format("SubGrid import: copying %d modules of \"%s\" into the Grid at native cell %d,%d", modules.size(), name, spot[0], spot[1]));
            jTE held = snapshot;
            sgH heldDevice = built;
            snapshot = null; built = null; // released when the copy is done
            op.Gef(new PPR() {
                @Override public void beI(Object result) { drf.EO().asyncExec(() -> {
                    // dev.139: with device modulators to bring (option A), the preset device stays until Insert or Cancel
                    Runnable releaseNow = () -> release(held, heldDevice);
                    SubGrids.Group g = group(grid, before, expected, name, blockAt, file, editor);
                    if (g == null || plan == null) { releaseNow.run(); return; }
                    g.modulatorPlan = plan;
                    g.importRelease = releaseNow;
                    try { g.importContext = editor.ckt().MgQ(); } catch (RuntimeException | LinkageError e) { g.importContext = null; }
                    if (!g.preview) bringThenFinish(g); // no preview window: inserted at once
                }); }
                @Override public void beI(Exception failure) { GridProbe.MOD.log("SubGrid import: the copy failed", failure); release(held, heldDevice); }
            });
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid import: could not import " + file, failure);
            release(snapshot, built);
        }
    }

    /** A module the copy is expected to make: its native cell and type (null: any type). */
    private record Expected(int x, int y, String type, Object source, String links) { } // dev.139: source = the preset module; dev.215: links

    /** The modules added by the copy become a SubGrid, its block near their place in the view. */
    private static SubGrids.Group group(qVP grid, Set<Object> before, List<Expected> expected, String name, int[] at, File file, MOm editor) {
        Map<Object, Object> copies = new IdentityHashMap<>(); // dev.139: preset module → its copy
        Set<Object> added = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Expected> open = new ArrayList<>(expected);
        int foreign = 0;
        for (Object m : grid.dvk()) {
            if (before.contains(m) || !(m instanceof ZFS module)) continue;
            Expected match = null;
            String type = SubGridStore.typeOf(module);
            for (Expected e : open) if (e.x() == module.MgQ() && e.y() == module.unz() && (e.type() == null || type == null || e.type().equals(type))) { match = e; break; }
            if (match == null) { foreign++; continue; } // dev.88: new in the Grid, but not made by this copy
            open.remove(match);
            added.add(m);
            copies.put(match.source(), m);
        }
        // dev.215 (audit GVP-036): a module at an expected cell is the copy only if it is cabled as the preset module
        // was (among the copies); one that is not was made by something else, and Cancel must never delete it
        if (open.isEmpty() && !added.isEmpty()) {
            GridCables.stale(grid);
            Map<Object, String> copyLinks = GridMatch.links(added, GridCables.of(grid));
            if (!copyLinks.isEmpty()) {
                List<Object> wrong = new ArrayList<>();
                for (Expected e : expected) {
                    Object copy = copies.get(e.source());
                    if (copy != null && e.links() != null && !e.links().equals(copyLinks.get(copy))) wrong.add(copy);
                }
                if (!wrong.isEmpty() && wrong.size() < added.size()) {
                    for (Object m : wrong) { added.remove(m); copies.values().remove(m); foreign++; }
                    GridProbe.MOD.log("SubGrid import: " + wrong.size() + " module(s) at expected cells are not cabled as the preset's; they are not part of the import");
                } else if (!wrong.isEmpty()) GridProbe.MOD.log("SubGrid import: no copy is cabled as the preset (" + wrong.size() + "); matched by cell and type only");
            }
        } else if (!open.isEmpty()) GridProbe.MOD.log("SubGrid import: some copies are missing, so cables are not compared; matched by cell and type only");
        if (foreign > 0) GridProbe.MOD.log("SubGrid import: " + foreign + " other new module(s) in the Grid are not part of the import and are left alone");
        if (!open.isEmpty()) GridProbe.MOD.log("SubGrid import: " + open.size() + " of " + expected.size() + " copied module(s) were not found at their expected cells");
        if (added.isEmpty()) { GridProbe.MOD.log("SubGrid import: the copy finished but no new modules are in the Grid"); return null; }
        int x = Integer.MAX_VALUE, y = Integer.MAX_VALUE;
        for (Object m : added) if (m instanceof ZFS module) { int[] c = ViewLayout.cell(grid, module); x = Math.min(x, c[0]); y = Math.min(y, c[1]); }
        if (at != null) { x = at[0]; y = at[1]; } // dev.73 fix: the block goes where the user clicked (the copy lands below everything)
        SubGrids.Group group = SubGrids.add(grid, added, name, x, y);
        group.imported.addAll(added);
        group.importCopies.putAll(copies);
        group.preview = true; // dev.73: shown only in its contents window until Insert (no block, not saved)
        int[] free = freeBlockSpot(grid, group, x, y);
        group.x0 = free[0]; group.y0 = free[1];
        SubGridInterface.readPreset(file, group); // dev.73: the preset's Inputs/Outputs rows, when saved with it
        if (GridProbe.openContentsWindow(editor, group)) GridProbe.MOD.log("SubGrid import: " + group.name() + " opened for preview; Insert or Cancel at the top of its window");
        else { group.preview = false; GridProbe.MOD.log("SubGrid import: no window for a preview; " + group.name() + " inserted"); }
        GridProbe.MOD.log(String.format("SubGrid import: %s created with %d modules, block at cell (%d,%d)", group.name(), added.size(), free[0], free[1]));
        return group;
    }

    /** dev.73: the preview is accepted: the SubGrid's block appears (at the clicked cell). */
    static void insert(SubGrids.Group group) {
        if (!group.preview) return;
        group.preview = false;
        SubGrids.exposureVersion++;
        GridProbe.MOD.log("SubGrid import: " + group.name() + " inserted; its block is at cell " + group.x0 + "," + group.y0);
        bringThenFinish(group);
    }

    /** dev.139 (option A): the preset's device modulators, when chosen; then the preset device is released. */
    private static void bringThenFinish(SubGrids.Group group) {
        Runnable finish = () -> { Runnable r = group.importRelease; group.importRelease = null; if (r != null) r.run(); };
        ModulatorImport.Plan plan = group.modulatorPlan;
        if (plan == null || !group.bringModulators || group.importContext == null) {
            if (plan != null) GridProbe.MOD.log("SubGrid import: device modulators not brought (" + (group.bringModulators ? "no editor context" : "turned off") + ")");
            finish.run(); return;
        }
        try {
            ModulatorImport.bring(plan, SubGridPresetSave.deviceOf(group.grid), new IdentityHashMap<>(group.importCopies), group.importContext,
                    new ModulatorImport.qVPHolder(group.grid), finish);
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid import: could not bring the device modulators", failure);
            finish.run();
        }
    }

    /**
     * The preview is refused (Cancel, or its window closed): the modules the import's copy made are deleted in
     * one Grid transaction (one Undo step), then the SubGrid goes. dev.88 (audit GVP-003.1): only modules the
     * copy made and still in this Grid are deleted; members that joined the preview later stay in the Grid,
     * shown again. If a delete fails, the SubGrid stays (no longer a preview, so it gets its block) and the
     * leftovers can be seen and removed; nothing is lost silently.
     */
    static void cancel(SubGrids.Group group, String why) {
        if (!group.preview) return;
        Runnable keptDevice = group.importRelease; group.importRelease = null; // dev.139: the preset device kept for A goes
        if (keptDevice != null) keptDevice.run();
        qVP grid = group.grid;
        Set<Object> live = Collections.newSetFromMap(new IdentityHashMap<>());
        live.addAll(grid.dvk());
        List<Object> copied = new ArrayList<>();
        for (Object m : group.imported) if (live.contains(m) && group.members.contains(m)) copied.add(m);
        int joined = 0;
        for (Object m : group.members) if (!group.imported.contains(m)) joined++;
        int deleted = 0;
        boolean failed = false;
        grid.Gef("Cancel import of " + group.name());
        try {
            for (Object m : copied) {
                if (!(m instanceof com.bitwig.flt.document.core.master.device.wh2 module)) { failed = true; continue; }
                Object parent = grid instanceof com.bitwig.flt.document.core.master.device.WG ? grid
                        : m instanceof com.bitwig.ramona.core.ytz node ? node.L_() : null;
                if (!(parent instanceof com.bitwig.flt.document.core.master.device.WG container)) { failed = true; continue; }
                container.beI(module);
                deleted++;
            }
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            GridProbe.MOD.log("SubGrid import: could not delete all the copied modules (Undo puts back what was deleted)", failure);
        } finally { grid.mEL(); }
        GridProbe.MOD.log("SubGrid import: cancelled (" + why + "); deleted " + deleted + " of " + copied.size() + " copied module(s)"
                + (joined > 0 ? "; " + joined + " module(s) added to it during the preview stay in the Grid" : ""));
        group.preview = false;
        if (failed) {
            SubGrids.exposureVersion++;
            GridProbe.MOD.log("SubGrid import: " + group.name() + " is kept as a SubGrid with what could not be deleted");
            return;
        }
        SubGridPins.removeGroup(group);
        GridProbe.closeContents(group);
    }

    /** Native cells for the copy: below everything in the Grid (the Grid document's own layout). */
    private static int[] nativeSpot(qVP grid, List<ZFS> modules, ZFS anchor) {
        int srcMinX = Integer.MAX_VALUE;
        for (ZFS m : modules) srcMinX = Math.min(srcMinX, m.MgQ());
        int minX = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (Object o : grid.dvk()) if (o instanceof ZFS m) { minX = Math.min(minX, m.MgQ()); maxY = Math.max(maxY, m.unz()); }
        if (maxY == Integer.MIN_VALUE) return new int[] { anchor.MgQ() - srcMinX, 0 };
        return new int[] { minX + (anchor.MgQ() - srcMinX), maxY + 4 }; // +4: room below the tallest modules
    }

    private static int[] freeBlockSpot(qVP grid, SubGrids.Group group, int x, int y) {
        for (int r = 0; r <= 40; r++)
            for (int dy = -r; dy <= r; dy++) for (int dx = -r; dx <= r; dx++) {
                if (Math.max(Math.abs(dx), Math.abs(dy)) != r) continue;
                if (ViewLayout.areaTaken(grid, x + dx, y + dy, group.cellsW, group.cellsH, group) == null) return new int[] { x + dx, y + dy };
            }
        return new int[] { x, y };
    }

    /**
     * The Grid inside a detached device: Qnz() looks it up in the device's component list (utt.edx().ogS()),
     * which may not be built for a snapshot (dev.36: a Poly Grid preset gave null). Searches the device's
     * object fields instead, breadth first, for an nWI.
     */
    static nWI findGrid(Object device) {
        java.util.ArrayDeque<Object> queue = new java.util.ArrayDeque<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        queue.add(device); seen.add(device);
        int visited = 0;
        while (!queue.isEmpty() && visited < 5000) {
            Object o = queue.poll(); visited++;
            if (o instanceof nWI grid) { GridProbe.MOD.log("SubGrid import: Grid found by searching the preset's device (" + visited + " objects)"); return grid; }
            if (o instanceof java.util.Collection<?> items) { for (Object i : items) if (i != null && seen.add(i)) queue.add(i); continue; }
            if (o instanceof java.util.Map<?, ?> map) { for (Object i : map.values()) if (i != null && seen.add(i)) queue.add(i); continue; }
            String pkg = o.getClass().getName();
            if (pkg.startsWith("java.") || o.getClass().isArray() || o instanceof String || o instanceof Number) continue;
            for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try { f.setAccessible(true); Object v = f.get(o); if (v != null && seen.add(v)) queue.add(v); }
                    catch (ReflectiveOperationException | RuntimeException ignored) { }
                }
        }
        GridProbe.MOD.log("SubGrid import: no Grid in the preset's device after " + visited + " objects");
        return null;
    }

    private static String fields(Object owner) {
        if (owner == null) return "  (none)";
        StringBuilder out = new StringBuilder();
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                Object v;
                try { f.setAccessible(true); v = f.get(owner); } catch (ReflectiveOperationException | RuntimeException e) { v = "?"; }
                out.append("  ").append(c.getSimpleName()).append('.').append(f.getName()).append(" = ")
                        .append(v == null ? "null" : v instanceof java.util.Collection<?> col ? "collection(" + col.size() + ")" : v.getClass().getName()).append('\n');
            }
        return out.toString();
    }

    private static String presetName(jTE snapshot, File file) {
        try { String n = snapshot.BBg().MgQ(); if (n != null && !n.isBlank()) return n; }
        catch (RuntimeException | LinkageError ignored) { }
        String n = file.getName();
        return n.endsWith(".bwpreset") ? n.substring(0, n.length() - ".bwpreset".length()) : n;
    }

    private static void release(jTE snapshot, sgH built) {
        if (built != null) {
            try { built.iz_(); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid import: could not release the built device", failure); }
        }
        if (snapshot == null) return;
        try { snapshot.iz_(); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("SubGrid import: could not release the preset snapshot", failure); }
    }
}
