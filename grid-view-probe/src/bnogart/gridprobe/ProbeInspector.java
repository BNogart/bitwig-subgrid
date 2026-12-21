package bnogart.gridprobe;

import bitwig.obf.qVP;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import bitwig.obf.aZy; // the Inspector: picks and builds the panel for the selection
import bitwig.obf.dwF; // native widget
import bitwig.obf.yAn; // the selection an Inspector panel shows
import bml.inspector.BlockContext;
import bml.inspector.Blocks;
import bml.inspector.BuiltBlock;
import bml.inspector.Context;
import bml.inspector.InspectorProvider;
import bml.inspector.Rows;

/**
 * Inspector panels for the probe's own blocks (dev.49 spike), through the Inspector framework mod.
 *
 * <p>Bitwig builds a module panel only for a selected native module. While a SubGrid or harness
 * block is selected (ProbeSelection), Bitwig's module selection is empty and its Inspector shows
 * the Grid device. This provider adds the block's panel at the top of that Device Inspector and
 * hides Bitwig's device blocks below it, and asks Bitwig to build the panel again whenever the
 * probe's selection changes (Bitwig only does so when its own selection changes).
 */
public final class ProbeInspector implements InspectorProvider {

    @Override
    public void declare(Blocks blocks) {
        blocks.block("subgrid", "SubGrid").in(Context.DEVICE).top().content(ProbeInspector::subGrid);
        blocks.block("harness", "Harness").in(Context.DEVICE).top().content(ProbeInspector::harness);
        blocks.block("probe-selection", "Selection").in(Context.DEVICE).top().content(ProbeInspector::multiPanel); // dev.224
        // ... and in the module Inspector, which the probe shows when no device object was seen yet
        blocks.block("subgrid-module", "SubGrid").in(Context.MODULE).top().content(ProbeInspector::subGrid);
        blocks.block("harness-module", "Harness").in(Context.MODULE).top().content(ProbeInspector::harness);
        blocks.onBlockBuilt(ProbeInspector::built);
        GridProbe.MOD.log("Inspector: SubGrid and Harness panels declared (Device Inspector, while a probe block is selected)");
    }

    // ---- panels ----------------------------------------------------------------------------------

    /** Null (no block) unless a SubGrid is selected; the framework then leaves the block out. */
    private static Object subGrid(BlockContext context) {
        ProbeSelection.Sel sel = ProbeSelection.current();
        if (sel == null || !(sel.item() instanceof SubGrids.Group group)) return null;
        trace("Inspector: SubGrid block built for " + group.name());
        List<Object> rows = new ArrayList<>();
        // dev.151/152 (user: arrange it as a stock module panel): bold title "Name (Type)", italic description,
        // colours, user-defined name, Active, the modulation tabs, the buttons
        addNative(rows, "title", () -> title(context, group.name() + " (SubGrid)"));
        addNative(rows, "description", () -> description(context, "SubGrid of " + group.members.size() + " modules (probe view only)"));
        addNative(rows, "colour", () -> colorRow(context, () -> group.colorName, color -> {
            String before = group.colorName;
            group.colorName = color;
            GridProbe.MOD.log("SubGrid " + group.name() + " colour: " + color);
            SubGridPins.repaint(group);
            ProbeUndo.value(group.grid, "colour of " + group.name(), before, color, v -> { group.colorName = v; SubGridPins.repaint(group); }); // dev.140
        }));
        addNative(rows, "name", () -> nameField(context, () -> group.customName, name -> {
            String before = group.customName;
            group.customName = name;
            GridProbe.MOD.log("SubGrid " + group.number + " renamed to \"" + group.name() + "\" (Inspector)");
            SubGridPins.repaint(group);
            ProbeUndo.value(group.grid, "rename SubGrid " + group.number, before, name, v -> { group.customName = v; SubGridPins.repaint(group); }); // dev.140
        }));
        addNative(rows, "active", () -> activeButton(context, group)); // dev.151
        // dev.153 (user): Members and Pins lines left out (not useful for now)
        // dev.152 (user's order): modulation tabs right after Active, then the buttons, then the info
        // dev.155 (user: dividers missing): sections as a module panel (aLi): header, modulation, buttons
        List<Object> header = rows;
        List<Object> preview = new ArrayList<>();
        // dev.157 (approved): Bitwig's Grid navigator, members only (dev.156's top output panel: not useful, user)
        // dev.160 (user): no map while the SubGrid's view is open (the members are in view)
        if (!GridProbe.contentsOpen(group)) addNative(preview, "navigator", () -> SubGridNavigator.build(group, sel.editor()));
        List<Object> modulation = new ArrayList<>();
        memberModulation(context, group, modulation); // dev.144
        rows = new ArrayList<>();
        if (!GridProbe.contentsOpen(group)) rows.add(Rows.button(context, "Open contents", later(() -> GridProbe.openContents(sel.editor(), group)))); // dev.127
        // dev.160: from the SubGrid view's context, Explode also closes that view (back to the probe)
        rows.add(Rows.button(context, "Explode", later(() -> { SubGridPins.explode(group); if (sel.view()) GridProbe.closeContents(group); })));
        rows.add(Rows.button(context, "Save as Grid preset", later(() -> {
            SubGridPins.Projection now = SubGridPins.projectionOf(group, sel.editor());
            if (now != null) SubGridPresetSave.choose(now.view, group);
            else if (sel.view()) SubGridPresetSave.choose(sel.editor(), group); // dev.160: from the SubGrid view (no block there)
        })));
        // dev.154 (user): the Modulation crossing lines are left out too (dev.138-153 showed them here)
        return sections(context, header, preview, modulation, rows);
    }

    /** dev.224 (approved): several probe blocks and no module selected: how many, and which. */
    private static Object multiPanel(BlockContext context) {
        if (ProbeSelection.current() != null) return null;
        List<Object> items = ProbeSelection.multi();
        if (items.isEmpty()) return null;
        List<Object> rows = new ArrayList<>();
        rows.add(Rows.text(context, null, () -> { int n = ProbeSelection.multi().size(); return n + (n == 1 ? " block selected" : " blocks selected"); }));
        for (Object item : items) rows.add(Rows.text(context, null, () -> ProbeSelection.describe(item)));
        rows.add(Rows.text(context, null, () -> "Drag one to move them all; Delete deletes them (SubGrids with their modules)"));
        return Rows.column(rows.toArray());
    }

    private static Object harness(BlockContext context) {
        ProbeSelection.Sel sel = ProbeSelection.current();
        if (sel == null || !(sel.item() instanceof Harnesses.Node node)) return null;
        if (node.tag) return tagBlock(context, sel, node); // dev.70
        List<Object> rows = new ArrayList<>();
        rows.add(Rows.text(context, null, () -> (node.origin ? "Origin " : "Destination ") + node.label()));
        // Name and colour belong to the harness: set on either block, kept on its origin.
        addNative(rows, "name", () -> nameField(context, () -> {
            Harnesses.Node o = node.originNode();
            return o == null ? null : o.customName;
        }, name -> {
            Harnesses.Node o = node.originNode();
            if (o == null) { GridProbe.MOD.log("Harness: connect the destination to an origin to name the harness"); return; }
            String before = o.customName;
            o.customName = name;
            GridProbe.MOD.log("Harness: " + o.describe() + " renamed (Inspector)");
            Harnesses.changed();
            ProbeUndo.value(o.grid, "rename harness", before, name, v -> { o.customName = v; Harnesses.changed(); }); // dev.140
        }));
        addNative(rows, "colour", () -> colorRow(context, () -> {
            Harnesses.Node o = node.originNode();
            return o == null ? null : o.colorName;
        }, color -> {
            Harnesses.Node o = node.originNode();
            if (o == null) { GridProbe.MOD.log("Harness: connect the destination to an origin to colour the harness"); return; }
            String before = o.colorName;
            o.colorName = color;
            GridProbe.MOD.log("Harness: " + o.describe() + " colour: " + color);
            Harnesses.changed();
            ProbeUndo.value(o.grid, "harness colour", before, color, v -> { o.colorName = v; Harnesses.changed(); }); // dev.140
        }));
        rows.add(Rows.text(context, node.origin ? "Destination" : "Origin",
                () -> node.link == null ? "not connected" : node.link.describe()));
        List<Harnesses.Channel> channels = node.channels();
        rows.add(Rows.text(context, "Channels", () -> String.valueOf(node.channels().size())));
        for (int i = 0; i < channels.size(); i++) {
            Harnesses.Channel c = channels.get(i);
            int number = i + 1;
            rows.add(Rows.text(context, String.valueOf(number), () -> {
                String source = c.sourceRef == null ? "(no source)" : c.sourceRef.id();
                int cables;
                synchronized (c.targets) { cables = c.targets.size(); }
                return source + (node.link == null ? "" : cables == 0 ? ", pending" : ", " + cables + (cables == 1 ? " cable" : " cables"));
            }));
        }
        // Cable options (were in the Grid View Probe menu): the style is per Grid, Expand for every probe.
        Harnesses.CableStyle[] styles = Harnesses.CableStyle.values();
        String[] labels = new String[styles.length];
        for (int i = 0; i < styles.length; i++) labels[i] = styles[i].label;
        rows.add(Rows.choice(context, "Other wires", labels, () -> Harnesses.style(node.grid).ordinal(), i -> {
            if (i < 0 || i >= styles.length) return;
            Harnesses.style(node.grid, styles[i]);
            GridProbe.MOD.log("Wire style: " + styles[i].label + " for this Grid (Inspector)");
        }).row());
        rows.add(Rows.choice(context, "Harness cables", new String[] { "Bundled", "Expanded" }, () -> Harnesses.expanded ? 1 : 0, i -> {
            Harnesses.expanded = i == 1;
            Harnesses.changed();
            GridProbe.MOD.log("Harness: " + (Harnesses.expanded ? "expanded: real cables drawn on their own" : "drawn through their harnesses again") + " (Inspector)");
        }).row());
        if (node.link != null) rows.add(Rows.button(context, "Disconnect harness cable", later(() -> Harnesses.unlink(node))));
        rows.add(Rows.button(context, node.origin ? "Remove origin" : "Remove destination", later(() -> Harnesses.remove(node))));
        return Rows.column(rows.toArray());
    }

    /** dev.70: a port tag block: name, colour (of its connection), state, sender and receivers (Go to), wire style. */
    private static Object tagBlock(BlockContext context, ProbeSelection.Sel sel, Harnesses.Node node) {
        List<Object> rows = new ArrayList<>();
        rows.add(Rows.text(context, null, () -> "Port tag \"" + node.label() + "\""));
        addNative(rows, "name", () -> nameField(context, () -> node.tagName, name -> Harnesses.renameTag(node, name)));
        addNative(rows, "colour", () -> colorRow(context, () -> {
            Harnesses.Node s = Harnesses.tagSender(node, node.tagName);
            return (s != null ? s : node).colorName;
        }, color -> {
            Harnesses.Node s = Harnesses.tagSender(node, node.tagName);
            Harnesses.Node owner = s != null ? s : node;
            String before = owner.colorName;
            owner.colorName = color; // the connection's colour, kept on its sender
            GridProbe.MOD.log("Port tag: " + node.describe() + " colour: " + color);
            Harnesses.changed();
            ProbeUndo.value(node.grid, "tag colour", before, color, v -> { owner.colorName = v; Harnesses.changed(); }); // dev.140
        }));
        rows.add(Rows.text(context, "State", () -> !node.decided ? (Harnesses.tagSender(node, node.tagName) != null ? "not wired: drag from its pin to a module input" : "not wired: wire a module output into it, or join a name")
                : Harnesses.tagConflict(node) ? "a second sender of this name: not passed on"
                : node.harnessTag ? (node.origin ? "harness sender (arrow to the right)" : node.harnessOrigin() == null ? "harness receiver: waiting for a sender of this name" : "harness receiver (arrow to the left)")
                : node.origin ? "sender (arrow to the right)" : "receiver (arrow to the left)"));
        if (node.harnessTag) rows.add(Rows.text(context, "Harness", () -> { // dev.72
            Harnesses.Node o = node.harnessOrigin();
            Harnesses.Node d = node.out;
            return (o == null ? "no origin yet" : o.label() + ", " + o.channels().size() + " channels") + (node.origin ? "" : d == null ? "" : " -> destination #" + d.number);
        }));
        if (!node.harnessTag) rows.add(Rows.text(context, "Source", () -> {
            List<Harnesses.Channel> cs = node.channels();
            Harnesses.Node s = Harnesses.tagSender(node, node.tagName);
            if (cs.isEmpty() && s != null) cs = s.channels();
            return cs.isEmpty() || cs.get(0).sourceRef == null ? "(none)" : cs.get(0).sourceRef.id();
        }));
        Harnesses.Node sender = Harnesses.tagSender(node, node.tagName);
        if (sender != null && sender != node) rows.add(Rows.button(context, "Go to sender", later(() -> ProbeSelection.select(sender, sel.editor(), sel.canvas(), true))));
        List<Harnesses.Node> receivers = Harnesses.tagReceivers(node, node.tagName);
        rows.add(Rows.text(context, "Receivers", () -> String.valueOf(Harnesses.tagReceivers(node, node.tagName).size())));
        int i = 0;
        for (Harnesses.Node r : receivers) {
            i++;
            if (r == node) continue;
            int number = i;
            rows.add(Rows.button(context, "Go to receiver " + number + " (" + cables(r) + ")", later(() -> ProbeSelection.select(r, sel.editor(), sel.canvas(), true))));
        }
        // dev.72: Connect to (dev.73: just above Wires): the senders this tag can receive from (built when the panel opens)
        List<String> senders = Harnesses.senderNames(node);
        if (!(node.decided && node.origin)) {
            String[] options = new String[senders.size() + 1];
            options[0] = "(none)";
            for (int k = 0; k < senders.size(); k++) {
                Harnesses.Node s = Harnesses.tagSender(node, senders.get(k));
                options[k + 1] = senders.get(k) + (s != null && s.harnessTag ? " (harness)" : " (wire)");
            }
            rows.add(Rows.choice(context, "Connect to", options, () -> {
                for (int k = 0; k < senders.size(); k++) if (senders.get(k).equalsIgnoreCase(node.tagName)) return k + 1;
                return 0;
            }, k -> {
                if (k < 0 || k > senders.size()) return;
                String name = k == 0 ? Harnesses.freeTagName(node) : senders.get(k - 1);
                if (name.equalsIgnoreCase(node.tagName)) return;
                Harnesses.renameTag(node, name);
                GridProbe.MOD.log("Port tag: " + node.describe() + (k == 0 ? ": connected to no sender (Inspector)" : ": connected to \"" + name + "\" (Inspector)"));
                Harnesses.changed();
            }).row());
        }
        Harnesses.CableStyle[] styles = Harnesses.CableStyle.values();
        String[] labels = new String[styles.length];
        for (int k = 0; k < styles.length; k++) labels[k] = styles[k].label;
        rows.add(Rows.choice(context, "Wires", labels, () -> Harnesses.style(node.grid).ordinal(), k -> {
            if (k < 0 || k >= styles.length) return;
            Harnesses.style(node.grid, styles[k]);
            GridProbe.MOD.log("Wire style: " + styles[k].label + " for this Grid (Inspector)");
        }).row());
        rows.add(Rows.button(context, "Remove tag (real cables stay)", later(() -> Harnesses.remove(node))));
        return Rows.column(rows.toArray());
    }

    private static String cables(Harnesses.Node r) {
        List<Harnesses.Channel> cs = r.channels();
        int n = 0;
        if (!cs.isEmpty()) synchronized (cs.get(0).targets) { n = cs.get(0).targets.size(); }
        return n == 1 ? "1 cable" : n + " cables";
    }

    // ---- Bitwig's own name field and colour row (as the module Inspector aLi builds them) ----------

    private static final Set<String> NATIVE_FAILED = Collections.synchronizedSet(new java.util.HashSet<>());

    /** Adds a native widget; one that fails is logged once and left out, the rest of the panel stays. */
    // ---- dev.144/145: Member modulation (approved sketch, 2026-12-18) ---------------------------------
    // Bitwig's module Inspector (aLi.beI(dy3)) shows a module's modulation as a divider (dZv) and a tab widget (dZA)
    // with two icon tabs: modulations_by_source.svg (a column of pls.beI(ssE), one per modulation output, from
    // dy3.byf().ogS()) and modulations_by_destination.svg (a column of uUL.beI(Wrh), Bitwig's modulation list of a
    // parameter), in an "Inspector Section" frame (dYI in doV). dev.145 (user: as native as possible, no button or
    // dropdown): the SubGrid panel builds that same widget, with the members' sources and modulated parameters, each
    // member's group under its name. Amounts, removal and Undo are Bitwig's own.

    private static void memberModulation(BlockContext context, SubGrids.Group group, List<Object> rows) {
        readTab();
        Map<Object, CrossingModulation.MemberStats> stats = CrossingModulation.members(group);
        if (stats.isEmpty()) return; // as Bitwig: no section without modulation
        addNative(rows, "member modulation", () -> modulationTabs(context, group, stats));
    }

    private static Object modulationTabs(BlockContext context, SubGrids.Group group, Map<Object, CrossingModulation.MemberStats> stats) {
        bitwig.obf.aMZ panel = (bitwig.obf.aMZ) context.panel();
        List<Object> members = new ArrayList<>(group.members);
        members.sort(java.util.Comparator.comparingLong((Object m) -> m instanceof com.bitwig.flt.document.core.master.device.vQq v ? v.unz() : 0)
                .thenComparingLong(m -> m instanceof com.bitwig.flt.document.core.master.device.vQq v ? v.MgQ() : 0));
        boolean named = stats.size() > 1; // with one member, its name adds nothing
        // by source: each member's modulation outputs (members whose outputs modulate something)
        bitwig.obf.dXL sources = bitwig.obf.dXL.unz(1);
        int nSources = 0;
        for (Object m : members) {
            CrossingModulation.MemberStats st = stats.get(m);
            if (st == null || st.out() == 0 || !(m instanceof bitwig.obf.dy3 module) || module.byf() == null) continue;
            if (named) sources.IvP(label(m));
            for (Object c : module.byf().ogS()) if (c instanceof bitwig.obf.ssE src) { sources.IvP(com.bitwig.flt.widget.core.device.pls.beI(src)); nSources++; }
        }
        sources.unz(panel.mum().Gak());
        sources.Gef(bitwig.obf.NKg.beI());
        // by destination: each member's modulated parameters
        bitwig.obf.dXL destinations = bitwig.obf.dXL.sSO();
        destinations.byf(-1);
        destinations.tWW(true);
        int nDest = 0;
        for (Object m : members) {
            CrossingModulation.MemberStats st = stats.get(m);
            if (st == null || st.params().isEmpty()) continue;
            if (named) destinations.IvP(label(m));
            for (Object p : st.params()) if (p instanceof bitwig.obf.Wrh w) { destinations.IvP(com.bitwig.flt.widget.core.device.uUL.beI(w)); nDest++; }
        }
        destinations.unz(panel.mum().Gak());
        destinations.Gef(bitwig.obf.NKg.beI());
        bitwig.obf.dZv divider = bitwig.obf.dZv.IKw();
        bitwig.obf.dZA tabs = bitwig.obf.dZA.dNa();
        tabs.unz(panel.mum().Gak());
        tabs.wLf(0);
        tabs.fmw(3);
        tabs.beI(divider);
        tabs.Anf(false);
        tabs.Gef(bitwig.obf.NKg.beI());
        tabs.beI(panel.QDQ().EzB());
        tabs.Gef("modulations_by_source.svg", sources);
        tabs.Gef("modulations_by_destination.svg", destinations);
        // as Bitwig: open on the tab that has something; with both, on the one last chosen
        int tab = nSources > 0 && nDest == 0 ? 0 : nDest > 0 && nSources == 0 ? 1 : lastTab;
        try { tabs.FOm().setIntegerValue(tab); } catch (RuntimeException | LinkageError ignored) { }
        TABS.put(tabs, Boolean.TRUE);
        DIVIDERS.put(divider, new java.lang.ref.WeakReference<>(tabs)); // dev.146
        if (divider.sCA != tabs) GridProbe.MOD.log("Member modulation: the tab divider is not linked right after building (" + divider.sCA + ")");
        else LATER.schedule(() -> { if (divider.sCA != tabs) GridProbe.MOD.log("Member modulation: the tab divider lost its link within 2 s of building"); }, 2, java.util.concurrent.TimeUnit.SECONDS);
        bitwig.obf.dYI column = bitwig.obf.dYI.fBD();
        column.byf(0);
        column.IvP(divider);
        column.IvP(tabs);
        bitwig.obf.doV section = bitwig.obf.doV.sCA(column, 0);
        section.unz(panel.mum().iOJ());
        section.beI(panel.EO().beI("Inspector Section").BBg());
        section.Gef(bitwig.obf.NKg.beI());
        return section;
    }

    /** dev.146: our dividers and their tab widgets, to put a lost link back before Bitwig uses it. */
    private static final Map<bitwig.obf.dZv, java.lang.ref.WeakReference<bitwig.obf.dZA>> DIVIDERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    static void tabClicked(bitwig.obf.dZv divider) {
        try {
            if (divider.sCA != null) return;
            java.lang.ref.WeakReference<bitwig.obf.dZA> ref = DIVIDERS.get(divider);
            bitwig.obf.dZA tabs = ref == null ? null : ref.get();
            if (tabs == null) { if (ref != null) GridProbe.MOD.log("Member modulation: a tab was clicked after its section was dropped"); return; }
            divider.sCA = tabs;
            GridProbe.MOD.log("Member modulation: the tab divider had lost its link at the click; put back");
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Member modulation: tab click check failed", failure); }
    }

    private static volatile int lastTab = 1; // by destination, as most SubGrids have modulated knobs
    private static final Map<bitwig.obf.dZA, Boolean> TABS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    /** The tab last chosen (read when the panel is built again). */
    private static void readTab() {
        synchronized (TABS) { for (bitwig.obf.dZA t : TABS.keySet()) try { lastTab = t.FOm().getIntegerValue(); } catch (RuntimeException | LinkageError ignored) { } }
    }

    /** A member's name over its group, in Bitwig's label style. */
    private static bitwig.obf.dwF label(Object member) {
        String type = SubGridStore.typeOf(member);
        return bitwig.obf.dvR.wGt(type == null ? "module" : type).beI(com.bitwig.base.geom.JDx.beI); // LEFT, as Bitwig's labels (dev.147)
    }

    /**
     * dev.155: the panel as Bitwig stacks a module panel's parts (aLi.iMb): the panel's column (aMZ.sBA) holding
     * framed sections, each made by the panel's section builder (aMZ.beI(dXL, dwF...)), so Bitwig draws its
     * dividers between them. The modulation section is already framed ("Inspector Section", as Bitwig's).
     */
    private static Object sections(BlockContext context, List<Object> header, List<Object> preview, List<Object> modulation, List<Object> buttons) {
        try {
            bitwig.obf.aMZ panel = (bitwig.obf.aMZ) context.panel();
            bitwig.obf.dXL column = panel.sBA();
            panel.beI(column, widgets(header));
            if (!preview.isEmpty()) panel.beI(column, widgets(preview)); // dev.156/157
            for (Object m : modulation) column.IvP((dwF) m);
            if (!buttons.isEmpty()) panel.beI(column, widgets(buttons));
            return column;
        } catch (RuntimeException | LinkageError failure) { // one column, as before dev.155
            if (NATIVE_FAILED.add("sections")) GridProbe.MOD.log("Inspector: the panel's sections could not be built; one column instead", failure);
            List<Object> all = new ArrayList<>(header); all.addAll(preview); all.addAll(modulation); all.addAll(buttons);
            return Rows.column(all.toArray());
        }
    }

    private static dwF[] widgets(List<Object> list) {
        return list.stream().map(o -> (dwF) o).toArray(dwF[]::new);
    }

    // ---- dev.151: the stock module panel's header and Active button (aLi.iMb) --------------------------

    /** Bold title, as a module's "LFO (LFO)": dwy in dvU.MgQ, padded 3,3,3,0. */
    private static Object title(BlockContext context, String text) {
        bitwig.obf.dwy label = bitwig.obf.dwy.LYs(text);
        label.Gef(bitwig.obf.dvU.MgQ);
        return bitwig.obf.doV.beI(label, 3, 3, 3, 0);
    }

    /** Italic description under the title: edR in the panel's description styles, padded 3,3,0,3. */
    private static Object description(BlockContext context, String text) {
        bitwig.obf.aMZ panel = (bitwig.obf.aMZ) context.panel();
        bitwig.obf.edR d = bitwig.obf.edR.Gef(new ProbeValue(() -> text, v -> { }));
        d.beI(panel.mum().dYz());
        d.beI(panel.QDQ().jao().PJ3());
        return bitwig.obf.doV.beI(d, 3, 3, 0, 3);
    }

    /**
     * Active: Bitwig's "Device active button" (dAW), as a module's. On when every member is active; a click sets
     * every member to the new state (vQq.beI(boolean), what Bitwig does for a selection of modules: OwN), in one
     * Grid transaction, so Bitwig's Undo takes it back.
     */
    private static Object activeButton(BlockContext context, SubGrids.Group group) {
        bitwig.obf.aMZ panel = (bitwig.obf.aMZ) context.panel();
        ProbeBool value = new ProbeBool(() -> {
            boolean any = false;
            for (Object m : group.members) if (m instanceof com.bitwig.flt.document.core.master.device.vQq v) { any = true; if (!v.JrT()) return false; }
            return any;
        }, on -> {
            group.grid.Gef((on ? "Activate " : "Deactivate ") + group.name());
            int n = 0;
            try { for (Object m : group.members) if (m instanceof com.bitwig.flt.document.core.master.device.vQq v && v.JrT() != on) { v.beI(on); n++; } }
            finally { group.grid.mEL(); }
            GridProbe.MOD.log("SubGrid " + group.name() + ": " + n + " member(s) " + (on ? "activated" : "deactivated"));
            SubGridPins.repaint(group);
        });
        bitwig.obf.dAW button = bitwig.obf.dAW.beI("Active", value); // dev.152: the label (a module's comes from its value's name)
        button.Gef(bitwig.obf.yQC.beI());
        button.beI(panel.QDQ().SKU().beI("Device active button"));
        button.Bqk(0.5f);
        return button;
    }

    private static void addNative(List<Object> rows, String what, java.util.function.Supplier<Object> build) {
        try {
            Object widget = build.get();
            if (widget != null) rows.add(widget);
        } catch (RuntimeException | LinkageError failure) {
            if (NATIVE_FAILED.add(what)) GridProbe.MOD.log("Inspector: the " + what + " row could not be built; left out", failure);
        }
    }

    /** "User-defined name": Bitwig's text field (aMZ.Gef(Vyh) and aLi's settings), bound to a probe value. */
    private static Object nameField(BlockContext context, java.util.function.Supplier<String> get, java.util.function.Consumer<String> set) {
        bitwig.obf.aMZ panel = (bitwig.obf.aMZ) context.panel();
        ProbeValue value = new ProbeValue(() -> { String s = get.get(); return s == null ? "" : s; }, v -> {
            String s = v == null ? "" : String.valueOf(v).strip();
            set.accept(s.isEmpty() ? null : s);
        }, false);
        bitwig.obf.eey field = bitwig.obf.eey.sCA(value);
        field.beI(panel.QDQ().IHE().BBg()); // the Inspector's text field style
        field.Iba().VCp();
        field.Gef(bitwig.obf.Xyf.Gef);     // row height, as the module Inspector
        field.beI(true);
        field.BBg("User-defined name");    // placeholder while empty
        return field;
    }

    /** The colour dots: Bitwig's colour row (aRX.beI(uB1, colours, style)) over the ten module colours. */
    private static Object colorRow(BlockContext context, java.util.function.Supplier<String> get, java.util.function.Consumer<String> set) {
        bitwig.obf.aMZ panel = (bitwig.obf.aMZ) context.panel();
        ProbeValue value = new ProbeValue(() -> ProbeColors.choice(get.get()), v -> set.accept(ProbeColors.name(v)));
        dwF row = bitwig.obf.aRX.beI(value, ProbeColors.CHOICES, bitwig.obf.aRX.Gef(panel.mum()));
        row.beI(com.bitwig.base.geom.JDx.Bqk); // centred, as the module Inspector
        return row;
    }

    /** A button's action runs after Bitwig's handling of the click (it may rebuild this panel). */
    private static Runnable later(Runnable action) {
        return () -> {
            try { bitwig.obf.drf.EO().asyncExec(() -> {
                try { action.run(); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: action failed", failure); }
            }); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: could not run the action", failure); }
        };
    }

    // ---- Bitwig's own device blocks ----------------------------------------------------------------

    private static final AtomicBoolean HIDE_FAILED = new AtomicBoolean();

    /** While a probe block is selected, Bitwig's device blocks are hidden: the panel is the block's. */
    private static void built(BuiltBlock block) {
        if (!block.bitwigBlock() || (block.context() != Context.DEVICE && block.context() != Context.MODULE) || ProbeSelection.current() == null) return;
        try {
            if (block.widget() instanceof dwF widget) widget.t_(false);
        } catch (RuntimeException | LinkageError failure) {
            if (HIDE_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("Inspector: could not hide Bitwig's " + block.title() + " block", failure);
        }
    }

    // ---- building the panel again ------------------------------------------------------------------

    private static final Set<aZy> INSPECTORS = Collections.newSetFromMap(new WeakHashMap<>());
    private static Method rebuild;   // aZy.beI(yAn): builds the panel for the selection again
    private static Field selection;  // aZz.BBg: the selection the Inspector shows
    private static final AtomicBoolean REBUILD_FAILED = new AtomicBoolean();
    private static volatile boolean queued;

    /** Hook (aZy.beI(yAn) entry): an Inspector handles a selection; remember it. */
    static void seen(aZy inspector, Object shown) {
        synchronized (INSPECTORS) {
            if (INSPECTORS.add(inspector)) GridProbe.MOD.log("Inspector: found " + GridProbe.describe(inspector));
        }
        remember(shown); // the device object of a Grid, once Bitwig shows it
        // Diagnostics (dev.57): every panel build while a probe block is selected, with what Bitwig
        // shows, and (below) whether the probe's block was part of it.
        if (ProbeSelection.current() != null) {
            String what = shown == null ? "nothing" : shown.getClass().getSimpleName();
            try { if (shown instanceof bitwig.obf.yAn y) what += " " + y; } catch (RuntimeException ignored) { }
            trace("Inspector: panel build for " + (what.length() > 120 ? what.substring(0, 120) + "..." : what)
                    + (rebuilding ? " (probe)" : " (Bitwig)"));
        }
    }

    private static String lastTrace = "";
    private static long lastTraceAt;

    /** A diagnostics line, not repeated within a second. */
    static void trace(String line) {
        long now = System.nanoTime();
        if (line.equals(lastTrace) && now - lastTraceAt < 1_000_000_000L) return;
        lastTrace = line; lastTraceAt = now;
        GridProbe.MOD.log(line);
    }

    private static volatile boolean rebuilding;

    // ---- what the Inspector shows for a probe block (dev.59) ----------------------------------------
    // The panel lives in Bitwig's device or module Inspector, which shows a document object: the
    // Grid device (lCP, a DHx) or the Grid's module selection (fOH, a ViU). Selecting a block clears
    // Bitwig's module selection (so keys and menus never act on hidden members), and the Inspector
    // then shows nothing (dev.57/58 logs, the "No item selected" of the dev.58 report). The probe
    // remembers what it showed before and sets it again with aZz.sCA(yAn), the setter Bitwig's own
    // binding uses (the aZy.beI(yAn) called by rebuildAll only builds from what is already shown).

    private static final Map<String, java.lang.ref.WeakReference<Object>> DEVICES = new java.util.HashMap<>(); // per Grid key
    private static final Map<aZy, Object> BEFORE = new WeakHashMap<>(); // shown before the probe cleared it

    /** The Grid part of a document path (".../device_contents/child_components#N"), or null. */
    private static String gridKey(Object shown) {
        if (shown == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?/device_contents/child_components#\\d+)").matcher(String.valueOf(shown));
        return m.find() ? m.group(1) : null;
    }

    private static void remember(Object shown) {
        if (!(shown instanceof bitwig.obf.DHx) || !alive(shown)) return; // dev.192: never a disposed device (an import's preset device)
        if (!PATH_LOGGED) { // dev.195 diagnostic: where the device object Bitwig shows sits in the document
            PATH_LOGGED = true;
            StringBuilder chain = new StringBuilder();
            Object o = shown;
            for (int i = 0; i < 8 && o instanceof com.bitwig.ramona.core.ytz y; i++) { chain.append(i == 0 ? "" : " < ").append(o.getClass().getSimpleName()); try { o = y.L_(); } catch (RuntimeException | LinkageError e) { break; } }
            GridProbe.MOD.log("Inspector: the device object Bitwig shows: " + shown + "; parents: " + chain);
        }
        linkToGrid(shown);
        String key = gridKey(shown);
        if (key != null) synchronized (DEVICES) { DEVICES.put(key, new java.lang.ref.WeakReference<>(shown)); }
    }

    private static boolean usable(Object shown) { return (shown instanceof bitwig.obf.DHx || shown instanceof bitwig.obf.ViU) && alive(shown); }

    /**
     * dev.192 (user: selecting a SubGrid or harness no longer showed the Inspector, after a preset import with device
     * modulators): Bitwig showed the import's preset device, the probe kept it as the Grid's device, and the import then
     * disposed it; every panel was built for "device_properties(DISPOSED!!)". A disposed document object (ytz.M_(), the
     * check behind that text) is never remembered or shown.
     */
    static boolean alive(Object o) {
        try { return !(o instanceof com.bitwig.ramona.core.ytz y) || !y.M_(); }
        catch (RuntimeException | LinkageError failure) { return true; }
    }

    // ---- the device object per Grid (dev.61) ----------------------------------------------------
    // A harness placed with nothing selected had nothing to fall back on (dev.60 log: "nothing of
    // this Grid was seen yet"). The device object Bitwig shows is now linked to its Grid object:
    // by a field that leads to the Grid, else by the Grid just pressed or the probe just opened.

    private static final Map<qVP, java.lang.ref.WeakReference<Object>> BY_GRID = new WeakHashMap<>();
    private static volatile java.lang.ref.WeakReference<qVP> pressedGrid;
    private static volatile long pressedAt;

    /** An empty-space press (or a probe opening) on this Grid: the device Bitwig shows next is its own. */
    static void gridPressed(qVP grid) {
        if (grid == null) return;
        pressedGrid = new java.lang.ref.WeakReference<>(grid);
        pressedAt = System.nanoTime();
    }

    /** A probe opens on this Grid: what the Inspector shows now (if a device) is this Grid's. */
    static void probeOpened(qVP grid) {
        gridPressed(grid);
        try {
            if (!fields()) return;
            synchronized (INSPECTORS) { for (aZy inspector : INSPECTORS) remember(selection.get(inspector)); }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
    }

    private static final AtomicBoolean SCAN_LOGGED = new AtomicBoolean();

    /** The Grid a device object belongs to, from its fields (two levels), or null. */
    private static qVP gridOf(Object shown) {
        java.util.ArrayDeque<Object[]> todo = new java.util.ArrayDeque<>();
        todo.add(new Object[] { shown, 0 });
        Set<Object> seenObjects = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        while (!todo.isEmpty()) {
            Object[] next = todo.poll();
            Object o = next[0];
            int depth = (Integer) next[1];
            if (o == null || !seenObjects.add(o)) continue;
            if (o instanceof qVP g) return g;
            if (o instanceof com.bitwig.flt.document.core.master.device.sgH d) { try { if (d.Qnz() != null) return d.Qnz(); } catch (RuntimeException ignored) { } }
            if (depth >= 2 || o.getClass().getName().startsWith("java.")) continue;
            for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive() || f.getType() == String.class) continue;
                    try { f.setAccessible(true); todo.add(new Object[] { f.get(o), depth + 1 }); }
                    catch (RuntimeException | ReflectiveOperationException | LinkageError ignored) { }
                }
        }
        return null;
    }

    private static void linkToGrid(Object shown) {
        qVP grid = gridOf(shown);
        String how = "its fields";
        if (grid == null) {
            java.lang.ref.WeakReference<qVP> ref = pressedGrid;
            if (ref != null && System.nanoTime() - pressedAt < 2_000_000_000L) { grid = ref.get(); how = "the Grid just pressed or opened"; }
        }
        if (grid == null) return;
        synchronized (BY_GRID) {
            java.lang.ref.WeakReference<Object> old = BY_GRID.get(grid);
            if (old != null && old.get() == shown) return;
            BY_GRID.put(grid, new java.lang.ref.WeakReference<>(shown));
        }
        if (SCAN_LOGGED.compareAndSet(false, true) || !how.equals("its fields")) GridProbe.MOD.log("Inspector: device object linked to its Grid (by " + how + ")");
    }

    private static Object deviceOf(qVP grid) {
        if (grid == null) return null;
        java.lang.ref.WeakReference<Object> ref;
        synchronized (BY_GRID) { ref = BY_GRID.get(grid); }
        Object device = ref == null ? null : ref.get();
        if (device != null && !alive(device)) { synchronized (BY_GRID) { BY_GRID.remove(grid); } device = null; } // dev.192
        if (device == null) device = ancestorDevice(grid); // dev.193
        return device;
    }

    /**
     * dev.193 (user: no Inspector right after opening a project): Bitwig had not shown this Grid's device yet, so none
     * was remembered. The device object the Inspector shows (lCP, a DHx: ".../device_contents/child_components#N") is
     * an ancestor of the Grid in the document: found by walking up (ytz.L_()), never made. Remembered as if shown.
     */
    private static Object ancestorDevice(qVP grid) {
        Object o = grid;
        try {
            for (int depth = 0; depth < 12 && o instanceof com.bitwig.ramona.core.ytz y; depth++) {
                // dev.195: the device object is not an ancestor (dev.194 log) but held by one (its path is below the
                // Grid device): the ancestor itself, else a field of it (or an element of a list field) that is a live
                // DHx whose fields lead back to this Grid (gridOf, as when Bitwig shows it)
                Object found = o != grid && o instanceof bitwig.obf.DHx && alive(o) ? o : heldDevice(o, grid);
                if (found != null) {
                    synchronized (BY_GRID) { BY_GRID.put(grid, new java.lang.ref.WeakReference<>(found)); }
                    String key = gridKey(found);
                    if (key != null) synchronized (DEVICES) { DEVICES.put(key, new java.lang.ref.WeakReference<>(found)); }
                    GridProbe.MOD.log("Inspector: this Grid's device found in the document (" + found.getClass().getSimpleName() + ", " + depth + " level(s) up)");
                    return found;
                }
                o = y.L_();
            }
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: could not look up this Grid's device", failure); }
        if (!ANCESTOR_LOGGED) {
            ANCESTOR_LOGGED = true;
            StringBuilder chain = new StringBuilder();
            Object c = grid;
            for (int i = 0; i < 8 && c instanceof com.bitwig.ramona.core.ytz y; i++) { chain.append(i == 0 ? "" : " < ").append(c.getClass().getSimpleName()); try { c = y.L_(); } catch (RuntimeException | LinkageError e) { break; } }
            GridProbe.MOD.log("Inspector: no device object of this Grid in the document yet (Bitwig may make it only when it shows it); Grid's parents: " + chain);
        }
        return null;
    }
    private static volatile boolean ANCESTOR_LOGGED;
    private static volatile boolean PATH_LOGGED;

    /** dev.195: a live DHx held by {@code holder} (a field, or an element of an Iterable field) that belongs to {@code grid}. */
    private static Object heldDevice(Object holder, qVP grid) {
        for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive() || f.getType() == String.class) continue;
                Object v;
                try { f.setAccessible(true); v = f.get(holder); } catch (RuntimeException | ReflectiveOperationException | LinkageError e) { continue; }
                if (v instanceof bitwig.obf.DHx && alive(v) && gridOf(v) == grid) return v;
                if (v instanceof Iterable<?> list) {
                    int n = 0;
                    try { for (Object e : list) { if (++n > 64) break; if (e instanceof bitwig.obf.DHx && alive(e) && gridOf(e) == grid) return e; } }
                    catch (RuntimeException | LinkageError ignored) { }
                }
            }
        return null;
    }



    /** Called by ProbeSelection just before it clears Bitwig's module selection. */
    static void beforeClear() {
        try {
            if (!fields()) return;
            synchronized (INSPECTORS) {
                for (aZy inspector : INSPECTORS) {
                    Object shown = selection.get(inspector);
                    if (usable(shown)) BEFORE.put(inspector, shown);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (REBUILD_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("Inspector: could not read what it shows", failure);
        }
    }

    /** What to show for a probe block when the Inspector shows nothing usable: this Grid's device, else what it showed before. */
    private static Object target(aZy inspector) {
        ProbeSelection.Sel sel = ProbeSelection.current();
        Object own = sel == null ? null : deviceOf(sel.grid());
        if (own != null) return own;
        Object before = BEFORE.get(inspector);
        String key = gridKey(before);
        if (key != null) {
            java.lang.ref.WeakReference<Object> ref;
            synchronized (DEVICES) { ref = DEVICES.get(key); }
            Object device = ref == null ? null : ref.get();
            if (device != null && alive(device)) return device; // dev.192
        }
        return alive(before) ? before : null;
    }

    private static boolean fields() {
        if (rebuild != null) return true;
        for (Method m : aZy.class.getDeclaredMethods())
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class
                    && m.getParameterCount() == 1 && m.getParameterTypes()[0] == yAn.class) rebuild = m;
        for (Field f : aZy.class.getSuperclass().getDeclaredFields())
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == yAn.class) selection = f;
        if (rebuild == null || selection == null) throw new IllegalStateException("Inspector rebuild method or selection field not found");
        rebuild.setAccessible(true);
        selection.setAccessible(true);
        return true;
    }

    /** Builds one Inspector's panel for the probe selection: re-targeted when it shows nothing usable. */
    private static void build(aZy inspector) throws ReflectiveOperationException {
        Object shown = selection.get(inspector);
        // dev.17 (user: a delay before the Arpeggiator's panel; dev.16 checked on the probe's 500 ms tick): Bitwig
        // rebuilds the Inspector at once when another device is selected; the probe stands aside in that rebuild and
        // drops its block selection right after it
        ProbeSelection.Sel current = ProbeSelection.current();
        com.bitwig.flt.widget.core.device.MOm multi = ProbeSelection.multiEditor();
        qVP grid = current != null ? current.grid() : multi != null && ProbeSelection.multiActive(multi) ? multi.QDQ() : null;
        if (grid != null && otherDeviceSelected(grid)) {
            rebuild.invoke(inspector, shown);
            bitwig.obf.drf.EO().asyncExec(() -> {
                try {
                    if (!otherDeviceSelected(grid)) return;
                    ProbeSelection.Sel now = ProbeSelection.current();
                    if (now != null && now.grid() == grid) ProbeSelection.clear(null, "another device selected in Bitwig");
                    com.bitwig.flt.widget.core.device.MOm m = ProbeSelection.multiEditor();
                    if (m != null && ProbeSelection.multiActive(m) && m.QDQ() == grid) ProbeSelection.clearMulti("another device selected in Bitwig");
                } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Selection: could not deselect after another device was selected", failure); }
            });
            return;
        }
        if (ProbeSelection.current() != null && !usable(shown)) {
            Object target = target(inspector);
            if (target instanceof yAn y) {
                trace("Inspector: it showed " + (shown == null ? "nothing" : shown.getClass().getSimpleName())
                        + "; showing " + target.getClass().getSimpleName() + " of this Grid again");
                inspector.sCA(y); // sets, observes and builds (as Bitwig's binding does)
                return;
            }
            trace("Inspector: it shows nothing and Bitwig has not shown this Grid's device yet (it makes that object only when it shows it); select a native module or the Grid device once");
            ProbeSelection.Sel sel = ProbeSelection.current();
            Object made = sel == null ? null : selectGridDevice(sel.grid()); // dev.15 (also when the probe opens)
            if (made instanceof yAn y) { inspector.sCA(y); return; }
            rebuild.invoke(inspector, shown); // as 0.2.x: Bitwig's own panel until its device is selected
            return;
        }
        rebuild.invoke(inspector, shown);
    }

    // ---- dev.15: the Grid device selected in its track, as a click on the device does ----------------------------
    // dev.14 log (after the user's click on the device): the Grid's Inspector object Bitwig shows (lCP) is the target of
    // the track's device selection, ".../owned_main_tracks#N/display_settings(display …)/device_selection" (its
    // selection_properties). dev.11–14 aimed at the Grid editor's module selection (".../child_components#7/
    // display_settings(…)/selection", owned by the Grid patch nWI, not a device): wrong selection, removed.
    // User: select the actual Grid device when the probe opens. The probe puts the Grid's device (the sgH whose Grid
    // is this one) in that track's device selection with the public method Bitwig's selection code uses
    // (Eoh.beI(Collection)), unless Bitwig already shows this device; Bitwig makes lCP itself (Eoh.cHh: the device
    // kind TDZ). Visible effect: the device becomes the selected device of its track, as after a click on it.

    private static final java.util.regex.Pattern DEVICE_SELECTION = java.util.regex.Pattern.compile(".*/display_settings\\([^/]*\\)/device_selection");

    /** Selects this Grid's device in its track unless it is selected there already; returns lCP or null. UI thread. */
    static Object selectGridDevice(qVP grid) {
        if (grid == null) return null;
        try {
            com.bitwig.flt.document.core.master.device.sgH device = null;
            java.util.List<Object> ancestors = new java.util.ArrayList<>();
            Object o = grid;
            for (int i = 0; i < 24 && o instanceof com.bitwig.ramona.core.ytz y; i++) {
                if (device == null && o instanceof com.bitwig.flt.document.core.master.device.sgH d && d.Qnz() == grid) device = d;
                else if (device != null) ancestors.add(o);
                o = y.L_();
            }
            if (device == null) { GridProbe.MOD.log("Inspector: this Grid's device not found among its parents; not selected"); return null; }
            bitwig.obf.Eoh chosen = null; int found = 0;
            for (Object a : ancestors) { // the nearest ancestor (the track) with a device selection of its own
                if (!(a instanceof com.bitwig.ramona.core.IqI tree)) continue;
                for (Object e : com.bitwig.ramona.core.m1k.Gef(tree, bitwig.obf.Eoh.class, (String) null)) {
                    if (!(e instanceof bitwig.obf.Eoh eoh) || !alive(eoh) || !DEVICE_SELECTION.matcher(String.valueOf(eoh)).matches()) continue;
                    Object settings = eoh.L_();
                    if (settings instanceof com.bitwig.ramona.core.ytz st && st.L_() == a) { found++; if (chosen == null) chosen = eoh; }
                }
                if (chosen != null) break;
            }
            if (chosen == null) { GridProbe.MOD.log("Inspector: no device selection found for this Grid's track; device not selected"); return null; }
            if (found > 1) GridProbe.MOD.log("Inspector: " + found + " device selections on this track (one per display); using " + chosen);
            synchronized (TRACK_SELECTION) { TRACK_SELECTION.put(grid, new Object[] { chosen, device }); } // dev.16
            Object existing = targetOf(chosen);
            // dev.16: the track's Inspector object is shared (it follows the selected device), so "already selected"
            // is read from the selection's items, not from the object
            java.util.List<?> held = items(chosen);
            if (existing instanceof bitwig.obf.lCP && alive(existing) && held != null && held.contains(device)) {
                synchronized (BY_GRID) { BY_GRID.put(grid, new java.lang.ref.WeakReference<>(existing)); }
                return existing;
            }
            chosen.beI(java.util.List.of(device)); // as a click on the device
            Object made = targetOf(chosen);
            boolean ok = made instanceof bitwig.obf.lCP && alive(made);
            GridProbe.MOD.log(ok ? "Inspector: Grid device \"" + device + "\" selected in its track (as a click); Bitwig made its Inspector object " + made
                    : "Inspector: Grid device \"" + device + "\" selected in its track, but Bitwig made no Inspector object (" + GridProbe.describe(made) + "; " + chosen + ")");
            if (!ok) return null;
            synchronized (BY_GRID) { BY_GRID.put(grid, new java.lang.ref.WeakReference<>(made)); }
            return made;
        } catch (RuntimeException | LinkageError failure) {
            GridProbe.MOD.log("Inspector: could not select the Grid device in its track", failure);
            return null;
        }
    }

    /** dev.16: per Grid, its track's device selection and its device (from selectGridDevice). */
    private static final java.util.Map<qVP, Object[]> TRACK_SELECTION = new WeakHashMap<>();

    /** The items a selection holds (Muq.CMT; null when it holds none), or null. */
    private static java.util.List<?> items(bitwig.obf.Eoh selection) {
        try {
            java.lang.reflect.Field f = bitwig.obf.Muq.class.getDeclaredField("CMT");
            f.setAccessible(true);
            return f.get(selection) instanceof java.util.List<?> l ? l : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return null; }
    }

    /**
     * dev.16 (user: the Arpeggiator's Inspector does not show while the probe is open): true when the track's device
     * selection holds devices but not this Grid's (the user selected another device in Bitwig). Unknown is false.
     */
    static boolean otherDeviceSelected(qVP grid) {
        Object[] known;
        synchronized (TRACK_SELECTION) { known = TRACK_SELECTION.get(grid); }
        if (known == null || !(known[0] instanceof bitwig.obf.Eoh selection) || !alive(selection)) return false;
        java.util.List<?> held = items(selection);
        return held != null && !held.isEmpty() && !held.contains(known[1]);
    }

    /** The selection's current target (its field of type zJr), read by reflection: not in the compile jar. */
    private static Object targetOf(bitwig.obf.Eoh selection) {
        for (Class<?> c = selection.getClass(); c != null && c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields())
                if (!Modifier.isStatic(f.getModifiers()) && f.getType().getSimpleName().equals("zJr")) {
                    try { f.setAccessible(true); return f.get(selection); } catch (ReflectiveOperationException | RuntimeException e) { return null; }
                }
        return null;
    }

    /** The probe's selection changed: every known Inspector builds its panel again (once per UI turn). */
    static void selectionChanged() {
        if (queued) return;
        queued = true;
        try {
            bitwig.obf.drf.EO().asyncExec(() -> { queued = false; rebuildAll(); });
        } catch (RuntimeException | LinkageError failure) {
            queued = false;
            if (REBUILD_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("Inspector: could not queue the rebuild", failure);
        }
    }

    private static volatile boolean pending;

    /** A block gesture ended: a rebuild held back during it runs now. */
    static void flush() {
        if (!pending) return;
        pending = false;
        selectionChanged();
    }

    private static final java.util.concurrent.ScheduledExecutorService LATER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "grid-view-probe inspector"); t.setDaemon(true); return t; });

    /**
     * dev.193 (user: no Inspector after opening a file until a native module was selected once): Bitwig had built no
     * Inspector panel yet, so the hook (seen) had found none. The Inspectors are widgets (aZy) of the main window: found
     * there, in each open probe window's owner, with what they show remembered as Bitwig's own builds do.
     */
    private static void discover() {
        int found = 0;
        for (ProbeWindow window : GridProbe.openWindows()) {
            try {
                bitwig.obf.aCZ owner = window.owner();
                if (owner == null) continue;
                for (Object candidate : owner.Bqk(aZy.class).toList()) {
                    if (!(candidate instanceof aZy inspector)) continue;
                    synchronized (INSPECTORS) { if (INSPECTORS.add(inspector)) found++; }
                    try { if (fields()) remember(selection.get(inspector)); } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
                }
            } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: could not look for the Inspector in the main window", failure); }
        }
        GridProbe.MOD.log("Inspector: " + (found == 0 ? "none found in the main window" : found + " found in the main window") + " (none had built a panel yet)");
    }

    private static void rebuildAll() {
        if (ProbeSelection.gestureActive()) { pending = true; return; } // after the release (flush)
        boolean none;
        synchronized (INSPECTORS) { none = INSPECTORS.isEmpty(); }
        if (none) discover(); // dev.193
        List<aZy> inspectors;
        synchronized (INSPECTORS) { inspectors = new ArrayList<>(INSPECTORS); }
        if (inspectors.isEmpty()) { GridProbe.MOD.log("Inspector: none seen yet; select a track or device once so the probe finds it"); return; }
        try {
            fields();
            rebuilding = true;
            try { for (aZy inspector : inspectors) build(inspector); } finally { rebuilding = false; }
            GridProbe.MOD.log("Inspector: panel built again for " + describeSelection() + " (" + inspectors.size() + " inspector(s))");
            // Bitwig may update the Inspector itself just after: check once more a moment later, quietly.
            Object item = ProbeSelection.current() == null ? null : ProbeSelection.current().item();
            if (item != null) LATER.schedule(() -> bitwig.obf.drf.EO().asyncExec(() -> {
                ProbeSelection.Sel now = ProbeSelection.current();
                if (now == null || now.item() != item || ProbeSelection.gestureActive()) return;
                rebuilding = true;
                try { for (aZy i : inspectors) if (!usable(selection.get(i))) build(i); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
                finally { rebuilding = false; }
            }), 250, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (REBUILD_FAILED.compareAndSet(false, true)) GridProbe.MOD.log("Inspector: could not build the panel again", failure);
        }
    }

    private static String describeSelection() {
        ProbeSelection.Sel s = ProbeSelection.current();
        return s == null ? "no probe block" : ProbeSelection.describe(s.item());
    }
}
