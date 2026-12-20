package bnogart.gridprobe;

import bitwig.obf.dMX; // inline text edit request
import bitwig.obf.dMt; // context menu
import bitwig.obf.dwF; // native widget
import com.bitwig.base.geom.Yk; // rectangle (widget units)
import com.bitwig.flt.widget.core.device.fha; // Grid cable canvas
import java.util.List;

/**
 * Port tag blocks (dev.70; harness cables dev.72): their context menu and the inline name field. The
 * tags themselves are harness blocks of a tag kind (Harnesses.Node.tag). The dev.69 tags on module
 * ports and harness ports were removed in dev.70 and dev.72.
 */
final class PortTags {
    private PortTags() { }

    static String clean(String name) {
        if (name == null) return null;
        String s = name.strip();
        return s.isEmpty() ? null : s.length() > 32 ? s.substring(0, 32) : s;
    }

    /** dev.70: a tag block's menu: rename, join a name in use, remove (its real cables stay). */
    static void tagMenu(Harnesses.View view, dMt menu) {
        Harnesses.Node n = view.node;
        menu.beI("Rename Port Tag...", () -> askName(view, view.canvas, n.tagName, name -> Harnesses.renameTag(n, name)));
        List<String> names = Harnesses.tagNames(n);
        boolean header = false;
        for (String name : names) {
            if (name.equalsIgnoreCase(n.tagName)) continue;
            if (!Harnesses.joinable(n, name)) continue; // one sender per name; a receiver joins its own kind (dev.72)
            if (!header) { menu.Gef("Join"); header = true; }
            menu.beI("\"" + name + "\"", () -> Harnesses.renameTag(n, name));
        }
        if (header) menu.Gef("Port Tag");
        try { Harnesses.connectMenu(view, menu); } catch (RuntimeException | LinkageError failure) { GridProbe.MOD.log("Port tag: Connect to menu failed", failure); } // dev.116 (item 23)
        if (n.harnessTag && (n.origin ? n.link != null : n.out != null)) menu.beI("Disconnect Harness Cable", () -> Harnesses.unlink(n)); // dev.72
        menu.beI("Remove Port Tag", () -> Harnesses.remove(n));
    }

    /** Bitwig's inline text field over the port (Enter commits, Escape cancels). */
    static void askName(dwF anchor, fha canvas, String initial, java.util.function.Consumer<String> done) {
        SubGridPins.renaming(true);
        try { bitwig.obf.dMz.beI(new dMX() {
            @Override public dwF beI() { return anchor; }
            @Override public java.util.concurrent.CompletionStage Gef() {
                return java.util.concurrent.CompletableFuture.completedStage(initial == null ? "" : initial);
            }
            @Override public void beI(String text) {
                SubGridPins.renaming(false);
                String name = clean(text);
                if (name != null) done.accept(name);
                if (canvas != null) canvas.OCx();
            }
            @Override public Yk sCA() {
                double z = anchor.Lna() > 0 ? anchor.Lna() : 1;
                long w = Math.max(anchor.rtK(), Math.round(110 * z)), h = Math.max(anchor.cBV(), Math.round(18 * z));
                return new Yk(0, 0, w, h);
            }
        }); } catch (RuntimeException | LinkageError failure) { SubGridPins.renaming(false); throw failure; }
    }
}
