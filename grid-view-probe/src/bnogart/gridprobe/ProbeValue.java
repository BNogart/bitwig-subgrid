package bnogart.gridprobe;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

import bitwig.obf.JW;  // a string value Bitwig's widgets bind to (extends uB1: get, set, observe)
import bitwig.obf.NVD; // a value listener

/**
 * A value of the probe's own (a block's name or colour) that Bitwig's Inspector widgets can show
 * and change: the text field (eey.sCA(JW)) and the colour row (aRX.beI(uB1, ...)). Bitwig's own
 * values are document properties; these live in the probe's model (and its side file).
 */
final class ProbeValue implements JW {
    private final Supplier<Object> get;
    private final Consumer<Object> set;
    private final List<NVD> listeners = new CopyOnWriteArrayList<>();

    private final boolean notify;

    ProbeValue(Supplier<Object> get, Consumer<Object> set) { this(get, set, true); }

    /** notify false: the widget that sets the value is not told again (a text field then re-typed it, dev.53). */
    ProbeValue(Supplier<Object> get, Consumer<Object> set, boolean notify) { this.get = get; this.set = set; this.notify = notify; }

    @Override public Object getValue() { return get.get(); }
    @Override public boolean isSettable() { return true; }
    @Override public boolean isObservable() { return true; }
    @Override public void addListener(NVD listener) { listeners.add(listener); }
    @Override public void removeListener(NVD listener) { listeners.remove(listener); }

    @Override public void setValue(Object value) {
        Object old = null;
        try { old = get.get(); } catch (RuntimeException | LinkageError ignored) { }
        try { set.accept(value); }
        catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: could not set a value", failure); }
        if (notify) for (NVD l : listeners) {
            try { l.eventOccurred(new bitwig.obf.MNh(this, old, value)); } // the event Bitwig's widgets expect (dev.51: ClassCastException)
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: a value listener failed", failure); }
        }
    }
}
