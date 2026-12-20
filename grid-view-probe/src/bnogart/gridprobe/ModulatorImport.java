package bnogart.gridprobe;

import bitwig.obf.Ae2; // parameter (value atom); aH_(): its id
import com.bitwig.flt.document.core.master.SZB; // routing target
import com.bitwig.flt.document.core.master.device.QFr; // modulator slot
import com.bitwig.flt.document.core.master.device.QNo; // modulator: its source atoms
import com.bitwig.flt.document.core.master.device.aoy; // modulation source atom
import com.bitwig.flt.document.core.master.device.dr2; // routing
import com.bitwig.flt.document.core.master.device.itZ; // a device's modulator grid
import com.bitwig.flt.document.core.master.device.tIb; // device base
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * dev.139: option A (design "A and B", approved 2026-12-18; the user's refinement: add the routing ourselves).
 * A SubGrid preset keeps the device's slot modulators and their routings to members, but the import copies only
 * the Grid modules. On Insert, with "Bring device modulators" on, each preset slot modulator that modulates a
 * member is pasted into the importing device's modulator section (Bitwig's own modulator paste, a copy that keeps
 * its settings), then each of its routings to a member is made again, from the pasted modulator's matching source
 * to the same parameter of the new module, with the same amount and mode, through the source's own set-modulation
 * method (aoy.beI(SZB, …), where a knob drag ends) in one transaction. Nothing is looked up by name: the pasted
 * modulator is the one new slot, and the module is the import's own copy (by cell). Every routing is checked
 * afterwards; one that cannot be made is listed, never guessed.
 */
final class ModulatorImport {
    private ModulatorImport() { }

    /** One preset routing to remake: the source's index in its modulator, the preset module, parameter id, amount. */
    record Routing(int source, Object presetModule, String param, double amount, boolean flag, bitwig.obf.UgB mode, String text) { }

    /** One preset slot modulator to bring, with its routings to members. */
    record Slot(QFr slot, String name, List<Routing> routings) { }

    /** What A would bring from one preset device. */
    record Plan(List<Slot> slots) {
        int modulators() { return slots.size(); }
    }

    /** Reads the preset device (detached, kept until Insert or Cancel): its slot modulators routed to its modules. */
    static Plan plan(Object presetDevice, List<?> presetModules) {
        List<Slot> out = new ArrayList<>();
        try {
            if (!(presetDevice instanceof tIb device) || !(device.LdK() instanceof itZ grid)) return null;
            Set<Object> modules = Collections.newSetFromMap(new IdentityHashMap<>());
            modules.addAll(presetModules);
            for (Object s : grid.dvk()) {
                if (!(s instanceof QFr slot) || !(slot.MvA() instanceof QNo modulator)) continue;
                List<Object> atoms = modulator.beI(aoy.class).map(a -> (Object) a).toList();
                List<Routing> routings = new ArrayList<>();
                String name = CrossingModulation.modulatorName(modulator);
                for (int i = 0; i < atoms.size(); i++) {
                    if (!(atoms.get(i) instanceof aoy source) || source.jTT() == null) continue;
                    for (Object r : source.jTT()) {
                        if (!(r instanceof dr2 routing) || routing.cCV() == null || !(routing.cCV().neH() instanceof Ae2 p)) continue;
                        Object module = CrossingModulation.moduleOf(p, modules);
                        if (module == null || p.aH_() == null) continue;
                        // dev.140: the setup's flag argument is the field read by tWW() (dev.139 copied ymo(), another flag: the routing came in switched off)
                        routings.add(new Routing(i, module, p.aH_(), routing.byf(), routing.tWW(), routing.LRq(),
                                name + " → " + SubGridStore.typeOf(module) + " " + p.aH_()));
                    }
                }
                if (!routings.isEmpty()) out.add(new Slot(slot, name, routings));
            }
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            GridProbe.MOD.log("SubGrid import: could not read the preset's device modulators; none will be brought", failure);
            return null;
        }
        if (out.isEmpty()) return null;
        StringBuilder b = new StringBuilder("SubGrid import: the preset has " + out.size() + " device modulator(s) routed to its modules:");
        for (Slot s : out) for (Routing r : s.routings()) b.append("\n  ").append(r.text()).append(" amount ").append(String.format(java.util.Locale.ROOT, "%.3f", r.amount()));
        GridProbe.MOD.log(b.toString());
        return new Plan(out);
    }

    /**
     * Insert, option A: paste each slot into {@code device}'s modulator grid, one after the other, then remake its
     * routings onto the new modules ({@code copies}: preset module → its copy in the Grid). {@code done} runs at the end.
     */
    static void bring(Plan plan, Object device, Map<Object, Object> copies, bitwig.obf.ogi context, qVPHolder grid, Runnable done) {
        if (plan == null || plan.slots().isEmpty()) { done.run(); return; }
        if (!(device instanceof tIb target) || !(target.LdK() instanceof itZ modulators)) {
            GridProbe.MOD.log("SubGrid import: this device has no modulator section; the device modulators are not brought");
            done.run(); return;
        }
        next(plan.slots(), 0, modulators, copies, context, grid, new int[3], done);
    }

    /** The Grid, for its transaction (Gef(name) … mEL()). */
    record qVPHolder(bitwig.obf.qVP grid) { }

    private static void next(List<Slot> slots, int index, itZ modulators, Map<Object, Object> copies, bitwig.obf.ogi context, qVPHolder grid, int[] counts, Runnable done) {
        if (index >= slots.size()) {
            GridProbe.MOD.log("SubGrid import: device modulators brought: " + counts[0] + " of " + slots.size() + " modulator(s), "
                    + counts[1] + " routing(s) made, " + counts[2] + " not made");
            done.run(); return;
        }
        Slot slot = slots.get(index);
        Runnable after = () -> next(slots, index + 1, modulators, copies, context, grid, counts, done);
        try {
            Set<Object> before = Collections.newSetFromMap(new IdentityHashMap<>());
            before.addAll(modulators.dvk());
            int[] at = freeSlot(modulators);
            var point = modulators.Gef(at[0], at[1], context);
            bitwig.obf.lYN copy = bitwig.obf.lYN.beI.beI(bitwig.obf.rtB.Gef, true);
            bitwig.obf.ila op = new com.bitwig.flt.document.core.master.clipboard.modulator.YEs(slot.slot()).beI(point, copy);
            if (op == null) { GridProbe.MOD.log("SubGrid import: Bitwig refused to paste the device modulator " + slot.name()); counts[2] += slot.routings().size(); after.run(); return; }
            op.Gef(new com.bitwig.base.async.PPR() {
                @Override public void beI(Object result) {
                    bitwig.obf.drf.EO().asyncExec(() -> {
                        try {
                            // dev.190 (audit GVP-033): the slot this paste made is the new one at the reserved cell, of
                            // the pasted modulator's kind; any other new slot (added meanwhile) is not it, and an
                            // unclear result gets no routings
                            QFr added = null;
                            int candidates = 0;
                            Class<?> kind = kindOf(slot.slot());
                            for (Object s : modulators.dvk())
                                if (!before.contains(s) && s instanceof QFr q && q.MgQ() == at[0] && q.unz() == at[1]
                                        && (kind == null || (q.MvA() != null && q.MvA().getClass() == kind))) { added = q; candidates++; }
                            if (candidates > 1) {
                                GridProbe.MOD.log("SubGrid import: " + candidates + " new device modulators at slot " + at[0] + "," + at[1] + "; " + slot.name() + " is not routed");
                                counts[2] += slot.routings().size();
                            } else if (added == null || !(added.MvA() instanceof QNo modulator)) {
                                GridProbe.MOD.log("SubGrid import: the device modulator " + slot.name() + " was pasted but not found at slot " + at[0] + "," + at[1]);
                                counts[2] += slot.routings().size();
                            } else {
                                counts[0]++;
                                GridProbe.MOD.log("SubGrid import: device modulator " + slot.name() + " pasted at slot " + at[0] + "," + at[1]);
                                route(slot, modulator, copies, grid, counts);
                            }
                        } catch (RuntimeException | LinkageError | AssertionError failure) {
                            GridProbe.MOD.log("SubGrid import: could not route the device modulator " + slot.name(), failure);
                        }
                        after.run();
                    });
                }
                @Override public void beI(Exception failure) {
                    GridProbe.MOD.log("SubGrid import: the paste of the device modulator " + slot.name() + " failed", failure);
                    counts[2] += slot.routings().size();
                    bitwig.obf.drf.EO().asyncExec(after);
                }
            });
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            GridProbe.MOD.log("SubGrid import: could not paste the device modulator " + slot.name(), failure);
            counts[2] += slot.routings().size();
            after.run();
        }
    }

    /** The pasted modulator's routings, remade onto the new modules in one transaction, each checked. */
    private static void route(Slot slot, QNo modulator, Map<Object, Object> copies, qVPHolder grid, int[] counts) {
        List<Object> atoms = modulator.beI(aoy.class).map(a -> (Object) a).toList();
        grid.grid().Gef("Modulation of " + slot.name() + " (SubGrid import)");
        try {
            for (Routing r : slot.routings()) {
                String why = null;
                Object module = copies.get(r.presetModule());
                Ae2 param = module == null ? null : param(module, r.param());
                if (module == null) why = "its module was not copied";
                else if (!inGrid(grid.grid(), module)) why = "its module is no longer in the Grid"; // dev.190 (audit GVP-033)
                else if (param == null) why = "the new module has no parameter " + r.param();
                else if (r.source() >= atoms.size() || !(atoms.get(r.source()) instanceof aoy source)) why = "the pasted modulator has no source " + r.source();
                else {
                    SZB target = SZB.byf(param);
                    source.beI(target, r.amount(), r.flag(), r.mode(), null);
                    dr2 made = source.beI(target);
                    if (made == null) why = "Bitwig did not make it";
                    else if (made.tWW() != r.flag()) why = "it came in with a different on/off flag (" + made.tWW() + ", expected " + r.flag() + ")";
                    else GridProbe.MOD.log("SubGrid import: routed " + r.text() + " amount " + String.format(java.util.Locale.ROOT, "%.3f", made.byf())
                            + " (flags " + made.tWW() + "/" + made.ymo() + "/" + made.Gak() + "/" + made.aKN() + ", mode " + made.LRq() + ")");
                }
                if (why == null) counts[1]++;
                else { counts[2]++; GridProbe.MOD.log("SubGrid import: not routed: " + r.text() + " (" + why + ")"); }
            }
        } finally { grid.grid().mEL(); }
    }

    /** The parameter of {@code module} with id {@code id}, found under the module only. */
    private static Ae2 param(Object module, String id) {
        if (!(module instanceof com.bitwig.ramona.core.IqI root)) return null;
        Set<Object> only = Collections.newSetFromMap(new IdentityHashMap<>());
        only.add(module);
        for (Object o : com.bitwig.ramona.core.m1k.Gef(root, Ae2.class, (String) null))
            if (o instanceof Ae2 p && id.equals(p.aH_()) && CrossingModulation.moduleOf(p, only) == module) return p;
        return null;
    }

    /** A free cell in the modulator grid: right of the slots, on the top row of them (0,0 when empty). */
    /** dev.190: the modulator class of a preset slot (QFr.MvA()), or null when unknown. */
    private static Class<?> kindOf(Object presetSlot) {
        try { if (presetSlot instanceof QFr q && q.MvA() != null) return q.MvA().getClass(); }
        catch (RuntimeException | LinkageError ignored) { }
        return null;
    }

    /** dev.190: the copied module is still one of the destination Grid's modules. */
    private static boolean inGrid(bitwig.obf.qVP grid, Object module) {
        for (Object m : grid.dvk()) if (m == module) return true;
        return false;
    }

    private static int[] freeSlot(itZ modulators) {
        int right = Integer.MIN_VALUE, top = Integer.MAX_VALUE;
        for (Object s : modulators.dvk()) if (s instanceof QFr q) { right = Math.max(right, q.MgQ() + Math.max(1, q.IvP())); top = Math.min(top, q.unz()); }
        return right == Integer.MIN_VALUE ? new int[] { 0, 0 } : new int[] { right, top };
    }
}
