package bnogart.gridprobe;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import bitwig.obf.NVD;

/** dev.151: an on/off value for Bitwig's toggle buttons (lIU), read and set by the probe (as ProbeValue for text). */
final class ProbeBool implements bitwig.obf.lIU {
    private final BooleanSupplier get;
    private final Consumer<Boolean> set;
    private final List<NVD> listeners = new CopyOnWriteArrayList<>();

    ProbeBool(BooleanSupplier get, Consumer<Boolean> set) { this.get = get; this.set = set; }

    @Override public boolean getBoolValue() { try { return get.getAsBoolean(); } catch (RuntimeException | LinkageError e) { return false; } }
    @Override public void setBoolValue(boolean value) {
        boolean old = getBoolValue();
        try { set.accept(value); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: could not set a toggle", failure); }
        for (NVD l : listeners) {
            try { l.eventOccurred(new bitwig.obf.MNh(this, old, value)); }
            catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Inspector: a toggle listener failed", failure); }
        }
    }
    @Override public Object getValue() { return getBoolValue(); }
    @Override public void setValue(Object value) { setBoolValue(Boolean.TRUE.equals(value)); }
    @Override public boolean isSettable() { return true; }
    @Override public boolean isObservable() { return true; }
    @Override public void addListener(NVD listener) { listeners.add(listener); }
    @Override public void removeListener(NVD listener) { listeners.remove(listener); }
}
