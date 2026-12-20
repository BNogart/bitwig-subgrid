package bnogart.gridprobe;

import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;

/**
 * Registered with Framework: Actions and Menus. A "Grid View Probe" submenu in a Grid module's
 * right-click menu, the device right-click menu and the device header menu; each action is also in
 * the Commander (Panel Management) and the shortcut settings.
 *
 * Each run opens another probe. "Show" docks it in the main window, like Bitwig's own device
 * windows; "Show Floating" opens it in its own window. Bitwig's Undock / Dock buttons on the
 * probe's title bar switch between the two afterwards.
 */
public final class GridProbeActions implements ActionProvider {
    @Override public void declare(Actions actions) {
        var menu = actions.submenu("grid_view_probe", "Grid View Probe")
                .in(Menu.selection("module"), Menu.DEVICE, Menu.selectionToolbar("device"));
        add(menu.action("grid_view_probe_show", "Show Grid View Probe"), ProbeWindow.Placement.DOCKED);
        add(menu.action("grid_view_probe_show_floating", "Show Grid View Probe (Floating)"), ProbeWindow.Placement.FLOATING);
        // SubGrid: directly in a module selection's right-click menu. Clicking a block selects its
        // members, so Open/Explode show for exactly a SubGrid's modules, and Create for anything else.
        actions.action("grid_view_probe_create_subgrid", "Create SubGrid")
                .in(Menu.selection("module")).category("panel_management")
                .visibleWhen(context -> GridProbe.selectedGroup(context) == null).onRun(GridProbe::createSubGrid);
        actions.action("grid_view_probe_open_selected_subgrid", "Open SubGrid")
                .in(Menu.selection("module")).category("panel_management")
                .visibleWhen(context -> { SubGrids.Group g = GridProbe.selectedGroup(context); return g != null && !GridProbe.contentsOpen(g); }).onRun(GridProbe::openSelectedSubGrid); // dev.127: not when its view is open
        actions.action("grid_view_probe_explode_subgrid", "Explode SubGrid")
                .in(Menu.selection("module")).category("panel_management")
                .visibleWhen(context -> GridProbe.selectedGroup(context) != null).onRun(GridProbe::explodeSelectedSubGrid);
        actions.action("grid_view_probe_rename_subgrid", "Rename SubGrid")
                .in(Menu.selection("module")).category("panel_management")
                .visibleWhen(context -> GridProbe.selectedGroup(context) != null).onRun(GridProbe::renameSelectedSubGrid);
        // Placing harnesses and importing presets: the Grid's empty-space menu (where they go). Cable
        // options: the harness Inspector. Here: the probe windows and Grid-wide clean-ups (dev.60).
        menu.action("grid_view_probe_remove_harnesses", "Remove Harness Blocks")
                .category("panel_management").onRun(GridProbe::removeHarnesses);
        menu.action("grid_view_probe_clear_subgrids", "Remove SubGrids")
                .category("panel_management").onRun(GridProbe::clearSubGrids);
    }

    private static void add(bml.actions.Action action, ProbeWindow.Placement placement) {
        action.category("panel_management").onRun(context -> GridProbe.show(context, placement));
    }
}
