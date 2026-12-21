package bnogart.gridprobe;

import bitwig.obf.Kpw; // file dialog filter
import bitwig.obf.OYH; // builds a detached device from a preset header and its file
import bitwig.obf.XAe; // Studio task manager
import bitwig.obf.a3u; // native writer for presets and clips
import bitwig.obf.drf; // UI queue
import bitwig.obf.dwF; // widget
import bitwig.obf.jTE; // preset snapshot
import bitwig.obf.nNB; // native preset reader (header)
import com.bitwig.base.async.PPR;
import com.bitwig.base.io.Lpf;
import com.bitwig.flt.document.core.master.Awj;
import com.bitwig.flt.document.core.master.device.WG; // module container; beI(wh2) deletes one module
import com.bitwig.flt.document.core.master.device.ZFS; // Grid module
import com.bitwig.flt.document.core.master.device.nWI; // Grid document
import com.bitwig.flt.document.core.master.device.sgH; // device
import com.bitwig.flt.document.core.master.device.wh2; // deletable module
import com.bitwig.windowing_system.JSA; // file dialog listener
import com.bitwig.windowing_system.Jpp; // native file dialog
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Save a SubGrid as a Grid preset, without touching the project.
 *
 * dev.41 lesson: the capture of Bitwig's Save Preset (sgH.beI(PPR) → jTE) refers to the LIVE device;
 * changing it changed the project. So the capture is only ever written, never changed:
 * 1. the capture is written as it is to a temporary preset (the whole Grid);
 * 2. that file is loaded back as a detached device (nNB + OYH, as Import does), which has no link to the project;
 * 3. safety checks: the copy is not the live device, its Grid and modules are not the live ones;
 * 4. in the copy, the non-members (by native cell) are deleted one by one (WG.beI(wh2), no undo transaction);
 * 5. the live Grid is checked to still hold exactly the modules it had; only then is the copy written
 *    (sgH.qbl() → jTE, Bitwig's preset writer a3u) to the chosen file.
 * polarity's agent-bridge showed the capture and writer calls.
 */
final class SubGridPresetSave {
    private SubGridPresetSave() { }

    static void choose(dwF anchor, SubGrids.Group group) {
        Jpp dialog = anchor.eRI();
        dialog.beI("Save " + group.name() + " as Grid Preset");
        try { Kpw filter = Kpw.beI("bwpreset"); if (filter != null) dialog.beI(filter); }
        catch (RuntimeException | LinkageError noFilter) { log("no .bwpreset filter"); }
        dialog.Gef(true); // save
        File presets = new File(System.getProperty("user.home"), "Documents/Bitwig Studio/Library/Presets");
        if (presets.isDirectory()) dialog.sCA(presets);
        // suggested name: the SubGrid's (Jpp.Gef(File) fills the dialog's chosen-file list, which the save dialog starts with)
        String suggested = group.name().replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (!suggested.isEmpty()) {
            try { dialog.Gef(new File(presets.isDirectory() ? presets : presets.getParentFile(), suggested + ".bwpreset")); }
            catch (RuntimeException | LinkageError | AssertionError e) { log("could not suggest the name " + suggested); }
        }
        dialog.beI((JSA) closed -> {
            // a Cancel still reports the suggested file (Jpp.PJ3 keeps the list): Jpp.iMb() is true when cancelled
            try { if (closed.iMb()) { log("cancelled"); return; } } catch (RuntimeException | LinkageError | AssertionError e) { log("could not tell Save from Cancel; nothing saved"); return; }
            File file = closed.Anf();
            if (file == null) { log("no file chosen"); return; }
            if (!file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".bwpreset")) file = new File(file.getPath() + ".bwpreset");
            File target = file;
            drf.EO().asyncExec(() -> save(group, target));
        });
        dialog.Heb();
    }

    static void save(SubGrids.Group group, File file) {
        try {
            if (file.exists()) { log(file + " already exists; choose a new name (nothing overwritten)"); return; }
            sgH live = deviceOf(group.grid);
            if (live == null) { log("no device found for " + group.name()); return; }
            Set<Long> cells = new HashSet<>();
            for (Object m : group.members) if (m instanceof ZFS module) cells.add(cell(module));
            if (cells.isEmpty()) { log(group.name() + " has no modules"); return; }
            com.google.gson.JsonObject rows = SubGridInterface.presetSide(group); // dev.88 (GVP-026): the same moment as the capture; dev.128: with its module list
            // dev.138 (B1): modulation crossing the SubGrid's boundary, read at the same moment; saved with the preset (B3)
            List<CrossingModulation.Item> crossing = CrossingModulation.of(group);
            if (rows != null) rows.add("modulation", CrossingModulation.toJson(crossing));
            if (!crossing.isEmpty()) log(group.name() + ": " + CrossingModulation.describe(crossing));
            else log(group.name() + ": no modulation crosses its boundary");
            Path work = Files.createTempDirectory("grid-view-probe-preset-");
            File full = work.resolve("full.bwpreset").toFile();
            log("1/5 capturing " + live.getClass().getSimpleName() + " for " + group.name() + " (" + cells.size() + " modules) to a temporary preset");
            live.beI(new PPR() {
                @Override public void beI(Object snapshot) {
                    if (!(snapshot instanceof jTE capture)) { log("Bitwig returned no preset snapshot"); clean(work); return; }
                    // the capture is written unchanged, and never released or modified here (it refers to the live device)
                    new Writer(capture, full, failure -> {
                        if (failure != null) { log("could not write the temporary preset", failure); clean(work); return; }
                        drf.EO().asyncExec(() -> { try { prunedCopy(group, live, cells, full, file, rows); } finally { clean(work); } });
                    }).scr();
                }
                @Override public void beI(Exception failure) { log("Bitwig could not capture the device", failure); clean(work); }
            });
        } catch (IOException | RuntimeException | LinkageError failure) {
            log("could not start", failure);
        }
    }

    private static void prunedCopy(SubGrids.Group group, sgH live, Set<Long> cells, File full, File file, com.google.gson.JsonObject rows) {
        jTE header = null;
        sgH copy = null;
        try {
            // live state before: the safety check after the prune compares against it
            Set<Object> liveModules = identitySet(group.grid.dvk());
            int liveBefore = liveModules.size();

            header = nNB.beI(full);
            copy = header == null ? null : OYH.beI(header, new Awj(new Lpf(full), null, null));
            nWI grid = copy == null ? null : copy.Qnz();
            log("2/5 temporary preset loaded back: device " + (copy == null ? "none" : copy.getClass().getSimpleName()) + ", Grid " + (grid != null));
            if (grid == null) return;

            // 3: the copy must have no link to the project
            Object liveRoot = root(live), copyRoot = root(copy);
            if (copy == live || grid == group.grid || copyRoot == liveRoot) { log("STOP: the loaded copy is linked to the project; nothing changed or written"); return; }
            List<ZFS> modules = new ArrayList<>();
            for (Object m : grid.dvk()) if (m instanceof ZFS z) modules.add(z);
            for (ZFS m : modules) if (liveModules.contains(m)) { log("STOP: the copy shares modules with the project; nothing changed or written"); return; }
            log("3/5 the copy is detached (root " + copyRoot.getClass().getSimpleName() + " vs project " + liveRoot.getClass().getSimpleName()
                    + "; " + modules.size() + " modules, the live Grid has " + liveBefore + ")");

            // 4: prune the copy
            List<ZFS> drop = new ArrayList<>();
            int kept = 0;
            for (ZFS m : modules) if (cells.contains(cell(m))) kept++; else drop.add(m);
            if (kept != cells.size()) { log("found " + kept + " of " + cells.size() + " members in the copy; not saved"); return; }
            for (ZFS m : drop) ((WG) grid).beI((wh2) m);
            int left = 0;
            for (Object m : grid.dvk()) if (m instanceof ZFS) left++;
            log("4/5 copy pruned: kept " + kept + ", deleted " + drop.size() + ", now " + left);
            if (left != kept) { log("the copy still has " + left + " modules (want " + kept + "); not saved"); return; }

            // 4b (0.2.1; user: leave out FX chains): the device's own FX chains (Pre/Post/Wet FX…) belong to the whole
            // device, not to the SubGrid; their devices are removed from the copy, so a SubGrid preset holds the Grid
            // only (a Convolution's impulse response in Post FX had blocked the save). Bitwig's remove-from-chain,
            // k3K.beI(sgH, false), takes a device off the chain's device list (vP2.y3f, as IvP() lists it); MgQ(sgH)
            // works on another list and does nothing here. The copy is detached (step 3); the project is checked in 5
            int chains = 0, removed = 0;
            if (copy instanceof com.bitwig.ramona.core.IqI copyTree)
                for (Object o : com.bitwig.ramona.core.m1k.Gef(copyTree, com.bitwig.flt.document.core.master.device.k3K.class, (String) null)) {
                    com.bitwig.flt.document.core.master.device.k3K chain = (com.bitwig.flt.document.core.master.device.k3K) o;
                    chains++;
                    for (Object d : new ArrayList<>(chain.IvP()))
                        if (d instanceof sgH device) {
                            try { chain.beI(device, false); removed++; }
                            catch (RuntimeException | LinkageError failure) { log("could not remove a device from an FX chain", failure); }
                        }
                }
            log("4b/5 FX chains left out: " + removed + " device(s) removed from " + chains + " chain(s)");

            // 5: the project must be untouched
            Set<Object> liveAfter = identitySet(group.grid.dvk());
            if (liveAfter.size() != liveBefore || !liveAfter.containsAll(liveModules)) {
                log("STOP: the live Grid changed during the prune (" + liveBefore + " → " + liveAfter.size() + " modules); nothing written. Use Undo if modules are missing.");
                return;
            }
            String name = file.getName().substring(0, file.getName().length() - ".bwpreset".length());
            jTE out = copy.qbl();
            try { out.BBg().beI(name); } catch (RuntimeException | LinkageError e) { log("could not set the preset name", e); }
            jTE heldHeader = header;
            sgH heldCopy = copy;
            Object projectRoot = liveRoot;
            int keptCount = kept;
            header = null; copy = null; // released when written
            // dev.95 (audit: lifecycle): Bitwig's writer (a3u.run) releases the preset it is given, on success and
            // on failure, so out is not released again here; only if the writer never starts
            // 0.2.1: the files the preset would embed are resolved first; a missing one stops the save with a
            // notification naming it (Bitwig's writer would refuse the whole preset). A write failure also notifies
            String missing = missingFiles(out, group.name(), liveFiles(live));
            if (missing != null) {
                release(out); release(heldHeader); disposeCopy(heldCopy, projectRoot);
                ProbeNotice.post(missing, true);
                return;
            }
            Writer writer = new Writer(out, file, failure -> {
                try {
                    if (failure != null) {
                        log("Bitwig could not write " + file, failure);
                        ProbeNotice.post("\"" + group.name() + "\" was not saved as a preset: " + (failure.getMessage() != null ? failure.getMessage() : failure.getClass().getSimpleName()), true);
                    }
                    else {
                        log("5/5 saved " + file + " (" + file.length() + " bytes, " + keptCount + " modules); the project is unchanged");
                        SubGridInterface.writePreset(rows, file); // dev.73: its Inputs/Outputs rows go with it
                    }
                } finally { release(heldHeader); disposeCopy(heldCopy, projectRoot); }
            });
            try { writer.scr(); }
            catch (RuntimeException | LinkageError failure) { release(out); release(heldHeader); disposeCopy(heldCopy, projectRoot); throw failure; }
        } catch (RuntimeException | LinkageError failure) {
            log("failed", failure);
        } finally {
            release(header);
            disposeCopy(copy, root(live));
        }
    }

    /**
     * 0.2.1: the copy is loaded back from a temporary file, so its file table holds names that resolve nowhere
     * (project-relative "samples/…", "wavetables/…"). The live device's entries resolve (Bitwig wrote them in step
     * 1): its files (file references GDs → ZRB() → Qgw.BBg()), keyed by their name (Mmq.Bqk()), else their path text
     * (XUO()), and by their own file name, because step 1 embeds a nameless file (e.g. from the Library) and renames
     * it "wavetables/<file>". A key two different files share is not used.
     */
    private static Map<String, File> liveFiles(Object live) {
        Map<String, File> files = new java.util.HashMap<>();
        if (!(live instanceof com.bitwig.ramona.core.IqI tree)) return files;
        try {
            for (Object o : com.bitwig.ramona.core.m1k.Gef(tree, com.bitwig.flt.document.core.master.GDs.class, (String) null)) {
                com.bitwig.flt.document.core.master.Qgw q = ((com.bitwig.flt.document.core.master.GDs) o).ZRB();
                File f = q == null ? null : q.BBg();
                if (f == null || !f.isFile()) continue;
                for (String k : new String[] { fileKey(q), "file:" + f.getName() }) {
                    if (k.isEmpty()) continue;
                    if (!files.containsKey(k)) files.put(k, f);
                    else if (files.get(k) != null && !files.get(k).equals(f)) files.put(k, null); // ambiguous
                }
            }
        } catch (RuntimeException | LinkageError failure) { log("could not read the live device's files", failure); }
        return files;
    }

    /** A file reference's key: its project-relative name (Mmq.Bqk()), else its path text (XUO()); "" if neither. */
    private static String fileKey(com.bitwig.flt.document.core.master.Qgw q) {
        String a = q.Bqk(), b = q.XUO();
        return a != null && !a.isEmpty() ? a : b != null ? b : "";
    }

    /**
     * 0.2.1 (user: Save as Preset did nothing): each file the preset would embed (inu.BZt()) that does not resolve is
     * pointed at the live device's file (Mmq.ZRB(String), the path Bitwig's writer reads, Qgw.BBg()). One that still
     * does not resolve is missing: the save stops, and the returned notification text names it; null when all resolve.
     */
    private static String missingFiles(jTE out, String name, Map<String, File> liveFiles) {
        List<String> missing = new ArrayList<>();
        try {
            for (Object o : out.BZt()) {
                if (!(o instanceof com.bitwig.flt.document.core.master.Qgw ref)) continue;
                File f = ref.BBg();
                if (f != null && f.isFile()) continue;
                String key = fileKey(ref);
                File liveFile = key.isEmpty() ? null : liveFiles.get(key);
                if (liveFile == null && !key.isEmpty())
                    liveFile = liveFiles.get("file:" + key.substring(Math.max(key.lastIndexOf('/'), key.lastIndexOf('\\')) + 1));
                if (liveFile != null) {
                    try {
                        ref.ZRB(liveFile.getAbsolutePath());
                        File now = ref.BBg();
                        if (now != null && now.isFile()) continue;
                    } catch (RuntimeException | LinkageError failure) { log("could not point " + key + " at the live device's file", failure); }
                }
                String file = !key.isEmpty() ? key : f != null ? f.getName() : "(no name)";
                missing.add(file);
                log("missing file for the preset: " + (f == null ? file : f.getAbsolutePath()));
            }
        } catch (RuntimeException | LinkageError failure) { log("could not check the preset's files", failure); return null; }
        if (missing.isEmpty()) return null;
        return "\"" + name + "\" was not saved as a preset: Bitwig can't find " + String.join(", ", missing)
                + ". Restore the file, or replace the module that uses it, and save again.";
    }

    private static Set<Object> identitySet(java.util.Collection<?> items) {
        Set<Object> set = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object o : items) if (o instanceof ZFS) set.add(o);
        return set;
    }

    private static long cell(ZFS module) { return ((long) module.MgQ() << 32) ^ (module.unz() & 0xffffffffL); }

    /** The device that holds this Grid: up the document's parent links (ytz.L_()). */
    static sgH deviceOf(Object grid) {
        Object o = grid;
        for (int i = 0; i < 12 && o instanceof com.bitwig.ramona.core.ytz node; i++) {
            if (node instanceof sgH device) return device;
            o = node.L_();
        }
        return null;
    }

    private static void release(jTE snapshot) {
        if (snapshot == null) return;
        try { snapshot.iz_(); } catch (RuntimeException | LinkageError e) { log("could not release a snapshot", e); }
    }

    /** The top of an object's document tree (ytz.L_() parents). */
    private static Object root(Object o) {
        Object top = o;
        for (int i = 0; i < 64 && top instanceof com.bitwig.ramona.core.ytz node && node.L_() != null; i++) top = node.L_();
        return top;
    }

    private static void disposeCopy(sgH copy, Object projectRoot) {
        if (copy == null || root(copy) == projectRoot) return; // only a copy outside the project is disposed
        try { copy.iz_(); } catch (RuntimeException | LinkageError e) { log("could not release the copy", e); }
    }

    private static void clean(Path work) {
        try (var files = Files.list(work)) {
            for (Path p : (Iterable<Path>) files::iterator) Files.deleteIfExists(p);
            Files.deleteIfExists(work);
        } catch (IOException | RuntimeException e) {
            log("could not remove the temporary folder " + work, e);
        }
    }

    private static void log(String message) { GridProbe.MOD.log("SubGrid preset save: " + message); }
    private static void log(String message, Throwable failure) { GridProbe.MOD.log("SubGrid preset save: " + message, failure); }

    /** Bitwig's preset writer; its own completion would show a dialog, so the result goes to {@code done}. */
    private static final class Writer extends a3u {
        private static final VarHandle FAILURE = failureField();
        private final Consumer<Exception> done;

        Writer(jTE preset, File file, Consumer<Exception> done) {
            // 0.2.1 (user: match how Bitwig saves presets): the Save Preset dialog's defaults (bhy: Bqk = true,
            // ymo = false, passed as wBT(), kys()). The writer (LrQ) always embeds the project's own files; a file with
            // a path text only with the second; any other file (e.g. from the Library or another drive) with the first.
            // Before 0.2.1: false, false (such files were referred to by path)
            super(XAe.Gef(), preset, file, true, false);
            this.done = done;
        }

        @Override public void Gef() {
            Exception failure = null;
            try { if (FAILURE != null && FAILURE.get(this) instanceof Exception e) failure = e; }
            catch (RuntimeException | LinkageError e) { log("could not read the writer's result", e); }
            done.accept(failure);
        }

        private static VarHandle failureField() {
            try {
                return MethodHandles.privateLookupIn(a3u.class, MethodHandles.lookup()).findVarHandle(a3u.class, "Bqk", Exception.class);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                GridProbe.MOD.log("SubGrid preset save: the writer's result field is not available", failure);
                return null;
            }
        }
    }
}
