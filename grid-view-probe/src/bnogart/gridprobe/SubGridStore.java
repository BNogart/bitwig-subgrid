package bnogart.gridprobe;

import bitwig.obf.aCG; // project tab
import bitwig.obf.qVP; // Grid editor model (implemented by nWI)
import com.bitwig.flt.document.core.master.CmH; // project document
import com.bitwig.flt.document.core.master.device.vQq; // device component: native Grid cell x = MgQ(), y = unz()
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * SubGrids saved with the project, in a side file next to it ({@code <project>.subgrids.json}); the
 * Grid document never changes (user decision, option A). Bitwig saves no per-module ID, so a member is
 * found again by its native Grid cell, which is unique within a Grid and which the probe never moves
 * (layout option 2). A Grid is named by its document path (track and device positions).
 * - Save: hook on Bitwig's project save (every save of a project tab), before the project is written.
 * - Load: the first time a probe shows a Grid, its SubGrids are read back.
 * Entries of Grids not seen this session are kept from the existing file.
 */
final class SubGridStore {
    static final String SUFFIX = ".subgrids.json";
    private static final int VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Set<qVP> KNOWN = Collections.newSetFromMap(new WeakHashMap<>()); // restored this session
    private static final Map<qVP, String> MOVED_FROM = new WeakHashMap<>(); // matched by content: the entry's old key

    private SubGridStore() { }

    static Path sidecar(Path project) {
        if (project == null) return null;
        String name = project.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return project.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + SUFFIX);
    }

    static Path projectFile(CmH project) {
        String path = project == null ? null : project.iEE();
        return path == null || path.isBlank() ? null : Path.of(path).toAbsolutePath().normalize();
    }

    static CmH projectOf(qVP grid) {
        return grid instanceof bitwig.obf.PfS component ? component.cd_() : null;
    }

    static String gridKey(qVP grid) {
        return grid instanceof com.bitwig.ramona.core.ytz node ? node.iFq() : null;
    }

    // ---- save ---------------------------------------------------------------------------------

    /** Hook: Bitwig is about to save this project tab to {@code target}. */
    static void saving(aCG tab, File target) {
        try {
            if (tab == null || target == null || !(tab.Anf() instanceof CmH project)) return;
            Path to = target.toPath().toAbsolutePath().normalize();
            // dev.190 (audit GVP-002.2): an earlier attempt's candidate for this file goes first, so a save that
            // prepares nothing (early return, failure below) cannot pick up the earlier attempt's side file
            synchronized (STAGED) {
                if (CANDIDATES.remove(to) != null) GridProbe.MOD.log("SubGrid store: an earlier save attempt's side file for " + to.getFileName() + " was discarded");
                ATTEMPTS.merge(to, 1, Integer::sum); // dev.215 (audit GVP-002.3)
            }
            Path from = projectFile(project);
            JsonObject grids = new JsonObject();
            Path oldFile = sidecar(from != null ? from : to);
            JsonObject old = read(oldFile);
            if (old == null && oldFile != null && Files.isRegularFile(oldFile)) { // dev.71 (audit GVP-004): never replace what cannot be read
                GridProbe.MOD.log("SubGrid store: " + oldFile + " cannot be read; it is left as it is and this save does not update it");
                return;
            }
            if (old != null && old.has("version") && old.get("version").getAsInt() > VERSION) {
                GridProbe.MOD.log("SubGrid store: " + oldFile + " was written by a newer version; it is left as it is");
                return;
            }
            if (old != null && old.get("grids") instanceof JsonObject oldGrids) grids = oldGrids.deepCopy();

            // Grids of this project known this session: restored, or with SubGrids now
            Map<String, qVP> known = new HashMap<>();
            synchronized (KNOWN) { for (qVP g : KNOWN) if (projectOf(g) == project) put(known, g); }
            for (SubGrids.Group group : SubGrids.all()) if (projectOf(group.grid) == project) put(known, group.grid);
            for (Harnesses.Node h : Harnesses.all()) if (projectOf(h.grid) == project) put(known, h.grid);
            for (qVP g : Harnesses.styledGrids()) if (projectOf(g) == project) put(known, g);
            if (known.isEmpty() && old == null) return; // nothing to save, no file to carry over

            synchronized (KNOWN) { // entries found by content move to the Grid's current key
                for (Map.Entry<qVP, String> moved : MOVED_FROM.entrySet())
                    if (projectOf(moved.getKey()) == project && !known.containsKey(moved.getValue())) grids.remove(moved.getValue());
            }
            int groups = 0, harnesses = 0;
            for (Map.Entry<String, qVP> entry : known.entrySet()) {
                qVP grid = entry.getValue();
                if (failed(grid)) { GridProbe.MOD.log("SubGrid store: Grid " + entry.getKey() + " was not restored; its saved entry is kept as it was"); continue; }
                JsonArray list = new JsonArray();
                // dev.88 (audit GVP-022): the copied modules of a pending import are in the Grid, so Bitwig saves them;
                // the import is saved as a SubGrid with them, so the reopened project matches what was saved. A later
                // Cancel deletes them in the open project only (an unsaved change, as any other edit).
                for (SubGrids.Group group : SubGrids.groupsOf(grid)) {
                    if (group.preview) GridProbe.MOD.log("SubGrid store: " + group.name() + " is a pending import; it is saved as a SubGrid, as its modules are in the project");
                    list.add(write(group)); groups++;
                }
                JsonArray bundles = new JsonArray();
                for (Harnesses.Node h : Harnesses.of(grid)) { bundles.add(write(h)); harnesses++; }
                Harnesses.CableStyle style = Harnesses.style(grid);
                if (list.isEmpty() && bundles.isEmpty() && style == Harnesses.CableStyle.NATIVE) { grids.remove(entry.getKey()); continue; }
                JsonObject g = new JsonObject();
                g.add("subgrids", list);
                if (!bundles.isEmpty()) g.add("harnessBlocks", bundles);
                if (style != Harnesses.CableStyle.NATIVE) g.addProperty("cableStyle", style.name());
                g.add("modules", GridMatch.write(grid.dvk(), 0, 0, GridCables.of(grid))); // dev.128 (items 18/19): to notice a change made outside the probe
                grids.add(entry.getKey(), g);
            }
            Path file = sidecar(to);
            JsonObject root = null;
            if (grids.size() > 0) {
                root = new JsonObject();
                root.addProperty("format", "grid-view-probe subgrids");
                root.addProperty("version", VERSION);
                root.addProperty("project", to.getFileName().toString());
                root.add("grids", grids);
            }
            // dev.71 (audit GVP-002): staged now, written only when Bitwig reports this save done (saved()).
            synchronized (STAGED) { CANDIDATES.put(to, new Staged(file, root, groups + " SubGrids and " + harnesses + " harness blocks of " + known.size()
                    + " Grid(s) seen this session (" + grids.size() + " Grid entries in all)")); }
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid store: could not prepare the SubGrids for this save", failure);
        }
    }

    /** What a save in progress will write next to its project file: null root deletes the side file. */
    private record Staged(Path file, JsonObject root, String summary) { }
    // dev.88 (audit GVP-002.1): prepared at the save's entry (CANDIDATES, by target path), bound to the save task
    // when Bitwig starts it (STAGED, by task); a refused save is never bound, and the next entry replaces it
    private static final Map<Path, Staged> CANDIDATES = new HashMap<>();
    private static final Map<Object, Staged> STAGED = new java.util.IdentityHashMap<>();
    // dev.215 (audit GVP-002.3): save attempts for each file since its last finished save; the by-path fallback is
    // taken only when there was a single attempt (else the candidate may be a later, refused attempt's)
    private static final Map<Path, Integer> ATTEMPTS = new HashMap<>();

    /** Hook: Bitwig accepted a save of {@code target} and starts its task. */
    static void accepted(Object task, File target) {
        if (task == null || target == null) return;
        Path to = target.toPath().toAbsolutePath().normalize();
        synchronized (STAGED) {
            Staged staged = CANDIDATES.remove(to);
            if (staged != null) STAGED.put(task, staged);
            ATTEMPTS.remove(to); // dev.215: this attempt is bound to its task
        }
    }

    /**
     * Hook: Bitwig's save task finished (com.bitwig.flt.app.y.Gef, entry). On success the staged side file
     * is written (or deleted); on failure it is dropped, and the old side file stays with the old project.
     */
    static void saved(Object task, File target, File written, Exception error) {
        if (target == null) return;
        Staged staged;
        Path to = target.toPath().toAbsolutePath().normalize();
        synchronized (STAGED) {
            staged = STAGED.remove(task);
            Integer attempts = ATTEMPTS.remove(to);
            if (staged == null && CANDIDATES.containsKey(to)) { // the start hook did not run
                if (attempts != null && attempts == 1) {
                    staged = CANDIDATES.remove(to); // a single attempt: it is this save's (by path, as before dev.88)
                    GridProbe.MOD.log("SubGrid store: this save's task start was not seen; its side file is taken by path (the only attempt)");
                } else {
                    CANDIDATES.remove(to);
                    GridProbe.MOD.log("SubGrid store: this save's task start was not seen and " + attempts + " save attempts were made for "
                            + to.getFileName() + "; the side file is left as it was (save again to update it)");
                    ProbeNotice.post("SubGrids were not saved with this save; save the project again", true);
                }
            }
        }
        if (staged == null) return;
        // dev.88: a new project (first Save, Save As) goes into a folder Bitwig makes from the chosen path, so
        // the side file follows the file Bitwig really wrote, not the chosen path (live test, dev.87: the side
        // file landed one folder up and the harness blocks were missing on reopen)
        Path real = written == null ? null : written.toPath().toAbsolutePath().normalize();
        if (real != null && !real.equals(to) && real.getFileName().toString().endsWith(".bwproject")) {
            JsonObject root = staged.root();
            if (root != null) { root = root.deepCopy(); root.addProperty("project", real.getFileName().toString()); }
            GridProbe.MOD.log("SubGrid store: Bitwig wrote the project to " + real + " (chosen: " + to + "); the side file goes beside it");
            staged = new Staged(sidecar(real), root, staged.summary());
        }
        if (error != null) {
            GridProbe.MOD.log("SubGrid store: the project was not saved (" + error.getMessage() + "); side file left as it was: " + staged.file());
            return;
        }
        try {
            if (staged.root() == null) {
                if (Files.deleteIfExists(staged.file())) GridProbe.MOD.log("SubGrid store: no SubGrids left; removed " + staged.file());
                return;
            }
            Path tmp = staged.file().resolveSibling(staged.file().getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(staged.root()), StandardCharsets.UTF_8);
            Files.move(tmp, staged.file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            GridProbe.MOD.log("SubGrid store: saved " + staged.summary() + " to " + staged.file());
        } catch (IOException | RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("SubGrid store: the project was saved, but its side file could not be written: " + staged.file(), failure);
        }
    }

    private static void put(Map<String, qVP> known, qVP grid) {
        String key = gridKey(grid);
        if (key != null) known.put(key, grid);
    }

    /** A module's type as Bitwig names it (its menu header), or null. */
    static String typeOf(Object module) {
        try { return module instanceof bitwig.obf.dy3 d ? d.af() : null; } catch (RuntimeException | LinkageError e) { return null; }
    }

    /** True when a saved member cell describes this module (kind and type, when saved). */
    private static boolean sameModule(JsonObject saved, Object module) {
        if (saved.has("kind") && !saved.get("kind").getAsString().equals(GridProbe.describe(module).replaceAll("@.*", ""))) return false;
        if (saved.has("type")) { String t = typeOf(module); return t == null || saved.get("type").getAsString().equals(t); }
        return true;
    }

    private static JsonObject write(SubGrids.Group group) {
        JsonObject out = new JsonObject();
        out.addProperty("number", group.number);
        if (group.customName != null && !group.customName.isBlank()) out.addProperty("name", group.customName);
        if (group.colorName != null) out.addProperty("color", group.colorName);
        out.addProperty("x0", group.x0); out.addProperty("y0", group.y0);
        out.addProperty("x1", group.x1); out.addProperty("y1", group.y1);
        JsonArray members = new JsonArray();
        for (Object m : group.members) {
            if (!(m instanceof vQq module)) continue;
            JsonObject cell = new JsonObject();
            cell.addProperty("x", module.MgQ());
            cell.addProperty("y", module.unz());
            cell.addProperty("kind", GridProbe.describe(m).replaceAll("@.*", ""));
            String type = typeOf(m); // dev.71 (audit GVP-001): checked on restore
            if (type != null) cell.addProperty("type", type);
            members.add(cell);
        }
        out.add("members", members);
        JsonArray exposed = new JsonArray(); // dev.73: the boundary interface (explicit exposures, in order)
        for (SubGrids.Exposure e : group.exposures()) {
            if (e.port == null) continue;
            JsonObject x = new JsonObject();
            x.addProperty("output", e.output);
            x.addProperty("x", e.x); x.addProperty("y", e.y);
            if (e.type != null) x.addProperty("type", e.type);
            x.addProperty("port", e.port);
            if (e.name != null) x.addProperty("name", e.name); // dev.127
            if (e.viaNumber > 0) { x.addProperty("via", e.viaTag ? "tag" : "destination"); x.addProperty("viaNumber", e.viaNumber); } // dev.122
            exposed.add(x);
        }
        if (!exposed.isEmpty()) out.add("exposed", exposed);
        return out;
    }

    private static JsonObject write(Harnesses.Node h) {
        JsonObject out = new JsonObject();
        if (h.tag) { // dev.70: a port tag block
            out.addProperty("kind", "tag");
            out.addProperty("name", h.tagName);
            out.addProperty("role", !h.decided ? "unwired" : h.origin ? "sender" : "receiver");
            out.addProperty("number", h.number);
            out.addProperty("x", h.x); out.addProperty("y", h.y);
            if (h.scope != null) out.addProperty("subgrid", h.scope); // dev.120
            if (h.colorName != null) out.addProperty("color", h.colorName);
            if (h.harnessTag) { out.addProperty("harness", true); return out; } // dev.72: its links are saved on the origin and destination
            out.add("channels", channels(h));
            return out;
        }
        out.addProperty("kind", h.origin ? "origin" : "destination");
        out.addProperty("number", h.number);
        out.addProperty("x", h.x); out.addProperty("y", h.y);
        if (h.scope != null) out.addProperty("subgrid", h.scope); // dev.120: in that SubGrid's contents view
        Harnesses.Node link = h.link;
        if (link != null && link.tag) out.addProperty("tagLink", link.number); // dev.72: the sender tag it feeds, or the receiver tag feeding it
        else if (h.origin && link != null) out.addProperty("link", link.number); // the destination's number
        if (h.origin && h.customName != null && !h.customName.isBlank()) out.addProperty("name", h.customName);
        if (h.origin && h.colorName != null) out.addProperty("color", h.colorName);
        if (!h.origin) return out;
        out.add("channels", channels(h));
        return out;
    }

    private static JsonArray channels(Harnesses.Node h) {
        JsonArray channels = new JsonArray();
        for (Harnesses.Channel c : h.channels()) {
            JsonObject ch = new JsonObject();
            JsonObject source = endpoint(c.sourceRef);
            if (source == null && c.savedSource != null) source = endpoint(c.savedSource);
            if (source != null) ch.add("source", source);
            JsonArray targets = new JsonArray();
            synchronized (c.targets) {
                for (Map.Entry<Object, Harnesses.PortRef> t : c.targets.entrySet()) {
                    JsonObject e = endpoint(t.getValue());
                    if (e == null) continue;
                    Harnesses.Node via = c.via.get(t.getKey()); // dev.72: the destination it was made through
                    if (via != null && !via.tag && !via.origin) e.addProperty("via", via.number);
                    targets.add(e);
                }
            }
            for (Harnesses.Saved t : c.savedTargets) { JsonObject e = endpoint(t); Integer via = c.savedVia.get(t); if (via != null) e.addProperty("via", via); targets.add(e); }
            if (!targets.isEmpty()) ch.add("targets", targets);
            channels.add(ch);
        }
        return channels;
    }

    private static JsonObject endpoint(Harnesses.PortRef ref) {
        if (ref == null || !(ref.module() instanceof vQq module)) return null;
        return endpoint(new Harnesses.Saved(module.MgQ(), module.unz(), ref.id(), ref.index(), typeOf(module)));
    }

    private static JsonObject endpoint(Harnesses.Saved s) {
        JsonObject e = new JsonObject();
        e.addProperty("x", s.x()); e.addProperty("y", s.y());
        if (s.id() != null) e.addProperty("port", s.id());
        e.addProperty("index", s.index());
        if (s.type() != null) e.addProperty("type", s.type()); // 0.2.0: found again only on a module of that type
        return e;
    }

    private static Harnesses.Saved saved(JsonElement e) {
        if (!(e instanceof JsonObject o)) return null;
        int[] at = RELOC.at(o.get("x").getAsInt(), o.get("y").getAsInt()); // dev.128
        return new Harnesses.Saved(at[0], at[1],
                o.has("port") ? o.get("port").getAsString() : null, o.has("index") ? o.get("index").getAsInt() : -1,
                o.has("type") ? o.get("type").getAsString() : null);
    }

    /** dev.69 port tags (on module ports and harness ports) ended in dev.70 and dev.72: noted, not restored. */
    private static void restoreTags(qVP grid, JsonElement entry) {
        if (entry instanceof JsonObject o && o.get("portTags") instanceof JsonArray list && !list.isEmpty())
            GridProbe.MOD.log("SubGrid store: " + list.size() + " dev.69 port tag(s) not restored (port tags are blocks now); the next save drops them");
    }

    private static void restoreHarnesses(qVP grid, JsonElement entry) {
        if (!(entry instanceof JsonObject o)) return;
        try {
            if (o.has("cableStyle")) {
                Harnesses.style(grid, Harnesses.CableStyle.valueOf(o.get("cableStyle").getAsString()));
                GridProbe.MOD.log("SubGrid store: cable style " + o.get("cableStyle").getAsString() + " restored");
            }
        } catch (RuntimeException unknown) {
            GridProbe.MOD.log("SubGrid store: unknown cable style " + o.get("cableStyle"));
        }
        if (o.has("harnesses")) GridProbe.MOD.log("SubGrid store: harnesses saved by dev.44 (cable bundles) are not restored; dev.45 harnesses are blocks");
        if (!(o.get("harnessBlocks") instanceof JsonArray list)) return;
        if (!Harnesses.of(grid).isEmpty()) return; // placed before the first look: keep them
        int blocks = 0, channels = 0;
        for (JsonElement e : list) {
            if (!(e instanceof JsonObject h)) continue;
            if ("tag".equals(h.get("kind").getAsString())) { // dev.70
                String role = h.has("role") ? h.get("role").getAsString() : "unwired";
                Harnesses.Node t = Harnesses.restoreTag(grid, h.get("number").getAsInt(), h.get("x").getAsInt(), h.get("y").getAsInt(),
                        h.has("name") ? h.get("name").getAsString() : null, role);
                if (h.has("color")) t.colorName = h.get("color").getAsString();
                if (h.has("subgrid")) t.scope = h.get("subgrid").getAsInt(); // dev.120
                if (h.has("harness") && h.get("harness").getAsBoolean()) t.harnessTag = true; // dev.72: linked when its origin or destination is read
                if (h.get("channels") instanceof JsonArray chs) for (JsonElement ce : chs) {
                    Harnesses.Channel c = new Harnesses.Channel();
                    if (ce instanceof JsonObject co) {
                        c.savedSource = saved(co.get("source"));
                        if (co.get("targets") instanceof JsonArray ts) for (JsonElement te : ts) { Harnesses.Saved sv = saved(te); if (sv != null) c.savedTargets.add(sv); }
                    }
                    if (!"unwired".equals(role)) synchronized (t.channels) { t.channels.add(c); }
                }
                blocks++;
                continue;
            }
            boolean origin = "origin".equals(h.get("kind").getAsString());
            Harnesses.Node n = Harnesses.restore(grid, origin, h.get("number").getAsInt(), h.get("x").getAsInt(), h.get("y").getAsInt(),
                    origin && h.has("link") ? h.get("link").getAsInt() : null);
            if (h.has("tagLink")) n.savedTagLink = h.get("tagLink").getAsInt(); // dev.72
            if (h.has("subgrid")) n.scope = h.get("subgrid").getAsInt(); // dev.120
            if (origin && h.has("name")) n.customName = h.get("name").getAsString();
            if (origin && h.has("color")) n.colorName = h.get("color").getAsString();
            blocks++;
            if (origin && h.get("channels") instanceof JsonArray chs)
                for (JsonElement ce : chs) {
                    Harnesses.Channel c = new Harnesses.Channel();
                    if (ce instanceof JsonObject co) {
                        c.savedSource = saved(co.get("source"));
                        if (co.get("targets") instanceof JsonArray ts) for (JsonElement t : ts) {
                            Harnesses.Saved sv = saved(t);
                            if (sv == null) continue;
                            c.savedTargets.add(sv);
                            if (t instanceof JsonObject to && to.has("via")) c.savedVia.put(sv, to.get("via").getAsInt()); // dev.72
                        }
                    }
                    synchronized (n.channels) { n.channels.add(c); }
                    channels++;
                }
        }
        Harnesses.changed();
        GridProbe.MOD.log("SubGrid store: restored " + blocks + " harness blocks with " + channels + " channels (sources are found again when a probe shows them)");
    }

    // ---- load ---------------------------------------------------------------------------------

    /**
     * Once per Grid and session: reads its SubGrids, harness blocks and tags back from the project's side
     * file. dev.71 (audit GVP-001, GVP-004): called before anything is created in the Grid; everything is
     * checked before anything is installed; a module of another type at a saved cell is left out; an entry
     * that cannot be read or restored is marked, and saving keeps it as it was instead of replacing it.
     */
    /** dev.88 (audit GVP-025): a group's saved exposures, read in full; a malformed one fails the whole entry. */
    private static List<SubGrids.Exposure> exposures(JsonArray saved) {
        List<SubGrids.Exposure> out = new ArrayList<>();
        if (saved == null) return out;
        for (JsonElement xe : saved) {
            if (!(xe instanceof JsonObject x) || !x.has("port")) continue;
            SubGrids.Exposure e = new SubGrids.Exposure(x.get("output").getAsBoolean());
            int[] at = RELOC.at(x.get("x").getAsInt(), x.get("y").getAsInt()); // dev.128
            e.x = at[0]; e.y = at[1];
            e.type = x.has("type") ? x.get("type").getAsString() : null; e.port = x.get("port").getAsString();
            if (x.has("name")) e.name = x.get("name").getAsString(); // dev.127
            if (x.has("viaNumber")) { e.viaNumber = x.get("viaNumber").getAsInt(); e.viaTag = x.has("via") && "tag".equals(x.get("via").getAsString()); } // dev.122
            out.add(e);
        }
        return out;
    }

    static void restore(qVP grid) {
        if (grid == null) return;
        synchronized (KNOWN) { if (!KNOWN.add(grid)) return; }
        String key = gridKey(grid);
        try {
            Path file = sidecar(projectFile(projectOf(grid)));
            if (file == null || !Files.isRegularFile(file)) return; // nothing saved
            JsonObject root = read(file);
            if (root == null) { failed(grid, key, "its side file cannot be read: " + file); return; }
            if (root.has("version") && root.get("version").getAsInt() > VERSION) {
                failed(grid, key, "its side file was written by a newer version (" + root.get("version") + "): " + file);
                return;
            }
            if (key == null || !(root.get("grids") instanceof JsonObject grids)) return;
            if (!SubGrids.groupsOf(grid).isEmpty() || !Harnesses.of(grid).isEmpty()) {
                failed(grid, key, "blocks existed before its saved ones were read");
                return;
            }
            Map<Long, Object> byCell = new HashMap<>();
            for (Object m : grid.dvk()) if (m instanceof vQq module) byCell.put(cell(module.MgQ(), module.unz()), m);

            String movedFrom = null;
            JsonElement entry = grids.get(key);
            if (entry == null) { // the Grid moved (a device inserted before it, tracks reordered): match by content
                String found = byContent(grid, grids, key, byCell);
                if (found == null) return;
                entry = grids.get(found);
                movedFrom = found; // dev.88 (audit GVP-025): recorded only once the entry is installed
                GridProbe.MOD.log("SubGrid store: no entry for Grid " + key + "; its modules match the entry saved for " + found
                        + " (the Grid moved), restoring that one; the next save stores it under the new position");
            }
            // dev.128 (items 18/19): saved cells of modules moved outside the probe map to where they are now
            if (entry instanceof JsonObject withModules && withModules.has("modules")) {
                RELOC = GridMatch.match(GridMatch.read(withModules.get("modules")), GridMatch.now(grid.dvk(), 0, 0, GridCables.of(grid)));
                if (RELOC.changed()) GridProbe.MOD.log("SubGrid store: Grid " + key + " " + RELOC.summary());
            }
            JsonArray list = subgrids(entry);
            if (list == null) list = new JsonArray();
            // check every group first; install only when all could be read
            record Pending(int number, String name, String color, Set<Object> members, int x0, int y0, int x1, int y1, int missing, int other, List<SubGrids.Exposure> exposed) { }
            List<Pending> pending = new ArrayList<>();
            Set<Object> taken = Collections.newSetFromMap(new IdentityHashMap<>());
            for (JsonElement e : list) {
                if (!(e instanceof JsonObject g)) continue;
                Set<Object> members = Collections.newSetFromMap(new IdentityHashMap<>());
                int missing = 0, other = 0;
                if (g.get("members") instanceof JsonArray cells)
                    for (JsonElement c : cells) {
                        if (!(c instanceof JsonObject o)) continue;
                        int[] at = RELOC.at(o.get("x").getAsInt(), o.get("y").getAsInt()); // dev.128
                        Object m = byCell.get(cell(at[0], at[1]));
                        if (m == null) missing++;
                        else if (!sameModule(o, m)) other++;
                        else if (!taken.add(m)) other++; // already in another restored SubGrid (audit GVP-006)
                        else members.add(m);
                    }
                pending.add(new Pending(g.get("number").getAsInt(), g.has("name") ? g.get("name").getAsString() : null,
                        g.has("color") ? g.get("color").getAsString() : null, members,
                        g.get("x0").getAsInt(), g.get("y0").getAsInt(), g.get("x1").getAsInt(), g.get("y1").getAsInt(), missing, other,
                        exposures(g.get("exposed") instanceof JsonArray ex ? ex : null))); // dev.88 (GVP-025): read in full before anything is installed
            }
            int restored = 0;
            for (Pending p : pending) {
                String label = p.name() != null ? p.name() : "SubGrid " + p.number();
                if (p.members().isEmpty()) {
                    GridProbe.MOD.log("SubGrid store: " + label + " not restored: none of its modules is at its saved cell");
                    continue;
                }
                SubGrids.Group group = SubGrids.restore(grid, p.number(), p.name(), p.members(), p.x0(), p.y0(), p.x1(), p.y1());
                if (p.color() != null) group.colorName = p.color();
                synchronized (group.exposures) { group.exposures.addAll(p.exposed()); } // dev.73: bound to their ports when a view shows them
                restored++;
                GridProbe.MOD.log("SubGrid store: restored " + group.name() + " with " + p.members().size() + " modules"
                        + (p.missing() > 0 ? "; " + p.missing() + " not found at their saved cell (moved in the native Grid?) and left out" : "")
                        + (p.other() > 0 ? "; " + p.other() + " saved cell(s) now hold a different module and were left out" : ""));
            }
            if (restored > 0) GridProbe.MOD.log("SubGrid store: " + restored + " SubGrids restored for Grid " + key + " from " + file);
            restoreHarnesses(grid, entry);
            restoreTags(grid, entry);
            Harnesses.resolveLinks(Harnesses.of(grid)); // dev.190 (audit GVP-020.1): linked now, so a save before the first probe tick keeps them
            if (movedFrom != null) { String from = movedFrom; synchronized (KNOWN) { MOVED_FROM.put(grid, from); } }
        } catch (RuntimeException | LinkageError failure) {
            failed(grid, key, "restoring failed: " + failure);
            GridProbe.MOD.log("SubGrid store: could not restore SubGrids", failure);
        } finally {
            RELOC = GridMatch.NONE;
        }
    }

    /** dev.128: during one restore (Bitwig's UI thread), where saved cells are now; otherwise none. */
    private static GridMatch.Result RELOC = GridMatch.NONE;

    /** Grids whose saved entry could not be restored: saving keeps their old entry (audit GVP-004). */
    private static final Set<qVP> FAILED = Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private static void failed(qVP grid, String key, String why) {
        synchronized (KNOWN) { FAILED.add(grid); }
        GridProbe.MOD.log("SubGrid store: Grid " + key + ": " + why + "; its saved entry is kept unchanged on the next save");
    }

    static boolean failed(qVP grid) { synchronized (KNOWN) { return FAILED.contains(grid); } }

    private static JsonArray subgrids(JsonElement entry) {
        return entry instanceof JsonObject o && o.get("subgrids") instanceof JsonArray list ? list : null;
    }

    /**
     * The saved entry whose every member cell holds a module in this Grid, among entries no Grid of this
     * session has claimed. Two or more such entries: none (ambiguous), with a log line.
     */
    private static String byContent(qVP grid, JsonObject grids, String key, Map<Long, Object> byCell) {
        Set<String> claimed = new java.util.HashSet<>();
        CmH project = projectOf(grid);
        synchronized (KNOWN) { // dev.71 (audit GVP-001): only Grids of the same project claim entries
            for (qVP g : KNOWN) { String k = gridKey(g); if (k != null && !k.equals(key) && projectOf(g) == project) claimed.add(k); }
            for (Map.Entry<qVP, String> m : MOVED_FROM.entrySet()) if (projectOf(m.getKey()) == project) claimed.add(m.getValue());
        }
        List<String> matches = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : grids.entrySet()) {
            if (claimed.contains(e.getKey())) continue;
            JsonArray list = subgrids(e.getValue());
            if (list == null) continue;
            int cells = 0; boolean all = true;
            for (JsonElement g : list) {
                if (!(g instanceof JsonObject o) || !(o.get("members") instanceof JsonArray members)) continue;
                for (JsonElement c : members) {
                    cells++;
                    Object at = c instanceof JsonObject m ? byCell.get(cell(m.get("x").getAsInt(), m.get("y").getAsInt())) : null;
                    if (at == null || !sameModule((JsonObject) c, at)) { all = false; break; }
                }
                if (!all) break;
            }
            if (all && cells > 0) matches.add(e.getKey());
        }
        if (matches.size() > 1) GridProbe.MOD.log("SubGrid store: Grid " + key + " matches " + matches.size()
                + " saved entries by content " + matches + "; restoring none (ambiguous)");
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static long cell(int x, int y) { return ((long) x << 32) ^ (y & 0xffffffffL); }

    private static JsonObject read(Path file) {
        if (file == null || !Files.isRegularFile(file)) return null;
        try {
            return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)) instanceof JsonObject o ? o : null;
        } catch (IOException | RuntimeException failure) {
            GridProbe.MOD.log("SubGrid store: could not read " + file, failure);
            return null;
        }
    }
}
