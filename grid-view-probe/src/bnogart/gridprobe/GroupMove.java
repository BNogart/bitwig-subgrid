package bnogart.gridprobe;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import bitwig.obf.qVP;
import com.bitwig.flt.document.core.master.device.ZFS;
import com.bitwig.flt.widget.core.device.MOm;

/**
 * dev.224 (user: the box selection takes only one element; approved: Move and Delete): moves a multi-selection
 * (the selected probe blocks and native modules) by the same cells, in the view only (the Grid is unchanged,
 * as every probe move). A step that would put a module or SubGrid block over one that stays is refused and the
 * selection stays where it was. One Undo step puts everything back.
 */
final class GroupMove {
    private final MOm editor;
    private final qVP grid;
    private final Set<Object> only; // a SubGrid view's members (blocks do not count there), else null
    private final Map<ZFS, int[]> modules = new IdentityHashMap<>();
    private final Map<SubGrids.Group, int[]> groups = new IdentityHashMap<>();
    private final Map<Harnesses.Node, int[]> nodes = new IdentityHashMap<>();
    private int dx, dy;
    private String lastRefusal = "";

    private GroupMove(MOm editor) {
        this.editor = editor;
        this.grid = editor.QDQ();
        SubGrids.Group contents = GridProbe.contentsOf(editor);
        if (contents == null) only = null;
        else { only = java.util.Collections.newSetFromMap(new IdentityHashMap<>()); only.addAll(contents.members); }
        for (Object item : ProbeSelection.multi()) add(item);
    }

    /** A drag on a selected block: every selected block and Bitwig's selected modules move with it. */
    static GroupMove forBlock(MOm editor, Object leader) {
        GroupMove move = new GroupMove(editor);
        move.add(leader);
        try {
            for (Object m : SubGrids.selectedModules(editor.ckt()))
                if (m instanceof ZFS z) move.modules.put(z, ViewLayout.cell(move.grid, z));
        } catch (RuntimeException | LinkageError ignored) { }
        return move;
    }

    /** A drag of selected modules (Bitwig's): the selected blocks move with them. */
    static GroupMove forModules(MOm editor, Map<ZFS, int[]> start) {
        GroupMove move = new GroupMove(editor);
        start.forEach((m, at) -> move.modules.put(m, at.clone()));
        return move;
    }

    private void add(Object item) {
        if (item instanceof SubGrids.Group g && g.grid == grid) groups.putIfAbsent(g, new int[] { g.x0, g.y0 });
        else if (item instanceof Harnesses.Node n && n.grid == grid) nodes.putIfAbsent(n, new int[] { n.x, n.y });
    }

    boolean hasBlocks() { return !groups.isEmpty() || !nodes.isEmpty(); }

    String describe() {
        List<String> parts = new ArrayList<>();
        if (!modules.isEmpty()) parts.add(modules.size() + " module(s)");
        if (!groups.isEmpty()) parts.add(groups.size() + " SubGrid block(s)");
        if (!nodes.isEmpty()) parts.add(nodes.size() + " harness block(s) or tag(s)");
        return String.join(", ", parts);
    }

    /** Places everything at its start + (x, y) cells; false when refused (an overlap), nothing then moves. */
    boolean to(int x, int y) {
        if (x == dx && y == dy) return true;
        Map<ZFS, int[]> nextModules = new IdentityHashMap<>();
        modules.forEach((m, at) -> nextModules.put(m, new int[] { at[0] + x, at[1] + y }));
        Map<SubGrids.Group, int[]> nextGroups = new IdentityHashMap<>();
        groups.forEach((g, at) -> nextGroups.put(g, new int[] { at[0] + x, at[1] + y }));
        String blocker = ViewLayout.groupOverlap(grid, nextModules, nextGroups, only);
        if (blocker != null) {
            if (!blocker.equals(lastRefusal)) { lastRefusal = blocker; GridProbe.MOD.log("Selection: the selection can't move there, it would overlap " + blocker); }
            return false;
        }
        lastRefusal = "";
        dx = x; dy = y;
        place(x, y);
        return true;
    }

    private void place(int x, int y) {
        Map<ZFS, int[]> cells = new IdentityHashMap<>();
        modules.forEach((m, at) -> cells.put(m, new int[] { at[0] + x, at[1] + y }));
        if (!cells.isEmpty()) ViewLayout.apply(editor, grid, cells);
        groups.forEach((g, at) -> { g.x0 = at[0] + x; g.y0 = at[1] + y; SubGridPins.place(g); });
        nodes.forEach((n, at) -> { n.x = at[0] + x; n.y = at[1] + y; Harnesses.moveNow(n); });
    }

    /** The drag ended: logs the move and records one Undo step for all of it. */
    void finish() {
        if (dx == 0 && dy == 0) return;
        int x = dx, y = dy;
        GridProbe.MOD.log("Selection: moved " + describe() + " by (" + x + "," + y + ") in the view; the Grid is unchanged");
        ProbeUndo.record(grid, "move " + describe(), () -> place(0, 0), () -> place(x, y));
    }

    int dx() { return dx; }
    int dy() { return dy; }
}
