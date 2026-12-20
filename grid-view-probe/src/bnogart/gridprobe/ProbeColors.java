package bnogart.gridprobe;

import bitwig.obf.RCp; // Bitwig's module display colours (RED ... PURPLE), as the module Inspector offers them
import bitwig.obf.SZB; // native color

/** Block colours chosen in the Inspector: Bitwig's ten module colours, stored by name. */
final class ProbeColors {
    private ProbeColors() { }

    /** The ten choices of a module's colour row (aLi: RCp.beI ... RCp.ymo), in Bitwig's order. */
    static final Object[] CHOICES = { RCp.beI, RCp.Gef, RCp.sCA, RCp.MgQ, RCp.BBg, RCp.unz, RCp.Anf, RCp.byf, RCp.Bqk, RCp.ymo };

    static String name(Object choice) { return choice instanceof Enum<?> e ? e.name() : null; }

    static Object choice(String name) {
        if (name == null) return null;
        for (Object c : CHOICES) if (name.equals(name(c))) return c;
        return null;
    }

    /** The paint colour for a stored name, or null (the block's own colour). */
    static SZB paint(String name) {
        if (name == null) return null;
        return switch (name) {
            case "RED" -> new SZB(.86, .30, .30);
            case "ORANGE" -> new SZB(.95, .55, .22);
            case "YELLOW" -> new SZB(.90, .82, .30);
            case "LIME" -> new SZB(.66, .82, .28);
            case "GREEN" -> new SZB(.36, .76, .36);
            case "MINT" -> new SZB(.30, .80, .62);
            case "TURQUOISE" -> new SZB(.28, .74, .82);
            case "BLUE" -> new SZB(.36, .58, .92);
            case "PURPLE" -> new SZB(.66, .46, .90);
            default -> new SZB(.80, .80, .80);
        };
    }
}
