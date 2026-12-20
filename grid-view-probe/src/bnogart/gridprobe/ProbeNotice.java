package bnogart.gridprobe;

/**
 * dev.162 (user: tell the user in Bitwig's notifications panel when a SubGrid can't be created): a notification
 * of the probe's own, posted to Bitwig's notification list (drf.EO().w_(), as Bitwig's own notifications, e.g.
 * "controller added"). Its text comes from its own lookup (Qij), not Bitwig's translations.
 */
final class ProbeNotice extends bitwig.obf.Ois {
    private final String text;
    private final boolean warning;

    private ProbeNotice(String text, boolean warning) { this.text = text; this.warning = warning; }

    /** Posts a notification (information, or warning); logged if it can't be posted. */
    static void post(String text, boolean warning) {
        try {
            bitwig.obf.drf.EO().asyncExec(() -> {
                try { bitwig.obf.drf.EO().w_().beI(new ProbeNotice(text, warning)); }
                catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Notification: could not post \"" + text + "\"", failure); }
            });
        } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Notification: could not queue \"" + text + "\"", failure); }
    }

    @Override public bitwig.obf.dH Gef() { return warning ? bitwig.obf.dH.beI : bitwig.obf.dH.sCA; }
    @Override public boolean BBg() { return true; }
    @Override public int scr() { return 8; }
    @Override public void beI(bitwig.obf.tZh visitor) { visitor.visitLocalizationKey(new Text(text), "grid-view-probe"); }

    /** The notification's text, whatever key is asked for. */
    private record Text(String text) implements bitwig.obf.Qij {
        @Override public String beI(String key, boolean flag, Object... args) { return text; }
    }
}
