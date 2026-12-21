# Devices: SubGrid

**0.3.0, beta.** What it does, how to use it and the known issues: [BETA.md](BETA.md). The rest of this file is the
development record (newest builds near the end).

Started as an experimental probe for the PGE alternate Grid view. It opens a **second, unmodified native Grid view** of the Grid you are looking at, docked in Bitwig's main window or in its own window. The probe's Grid has a **#152633** background with **#213F52** grid lines, so you can tell it apart from Bitwig's own Grid, which keeps its normal colors.

Built against Windows Bitwig Studio 6.1.7 only. Requires Framework: Actions and Menus 0.9.0-dev.4.

## Use

1. Show the Grid of a Poly Grid or FX Grid device in Bitwig.
2. Right-click a Grid module (or the device) and open the **Grid View Probe** submenu (also in the device header menu, the Commander under Panel Management, and the shortcut settings):
   - **Show Grid View Probe** docks the probe in the main window, in the same frame Bitwig uses for its own docked device windows.
   - **Show Grid View Probe (Floating)** opens it in its own window.
3. Bitwig's own buttons on the probe's title bar switch it: **Undock** (docked) floats it, **Dock** (floating) puts it back in the main window.
4. Each run opens another probe ("Grid View Probe 2", "3", …). Each probe scrolls and zooms on its own; it opens centered on the Grid's modules.
5. Knobs, cables and modules you change in a probe edit the original device.

## What it changes in Bitwig

All limited to the probe's own views:

- `probe-grid-background`, `probe-scroll-background`: background colors of the probe's Grid canvas and scroll areas, resolved per widget at paint time.
- `probe-own-scroll-x`, `probe-own-scroll-y`, `probe-own-zoom`: a probe Grid view reads its scroll position and zoom from its own standalone view-state object (`uWn.af()`), which belongs to no project: not saved, not in Undo. Bitwig's Grid views keep the Grid's shared state.
- `probe-dock-which`, `probe-dock-keep`: a main window panel shows one docked window at a time, and docking another closes Bitwig's device windows there. Docking a probe keeps them, so the stock Grid window comes back when the probe is closed or undocked.

## Diagnostics

The mod writes to the Patchbay mod log (prefix `[grid-view-probe]`, then `[probe N]`): where the probe opened (docked or floating), its first layout size, the Grid's editor slot owner, module widget counts, and the probe's own scroll and zoom.

## Build

`build.ps1` builds with Patchbay's mod kit, writes `dist/grid-view-probe-<version>.zip`, and runs Patchbay's offline preparation (`PREPARE_OK`) on an isolated copy of the loader.

## How the probe view is built

A bare native Grid view crashes Bitwig's renderer when shown in a second window. The probe uses Multi Bus EQ's method instead: it builds a fresh copy of the Grid device's own panel from the stock panel's model and shows the Grid view inside it.

## dev.14: SubGrid, stage S1 (presentation only)

- Select modules in a Grid, right-click one of them and choose **Create SubGrid**. Two windows open:
  - a docked probe in which the selected modules are hidden and a "SubGrid N" block covers their cells;
  - a floating "SubGrid N" window that shows only those modules.
- **Grid View Probe > Open Latest SubGrid** reopens the latest SubGrid's contents. **Remove SubGrids** forgets this Grid's SubGrids.
- Nothing in the Grid document changes: no module is added, removed or moved, and the sound is the same. The stock Grid view still shows every module.
- Every probe of the Grid hides the members of all its SubGrids.
- Limits of S1:
  - The block has no pins yet. It can't be selected, moved or wired; that comes in S2 (pins, wiring to the original Grid) and S3 (select, move, rename, save).
  - SubGrids last for the session only.
  - A probe that is already open keeps the view it was opened with: close and reopen it after a change.
- Hooks added:
  - `subgrid-editor-bind`: ENTRY on `MOm.Gef(qVP)`.
  - `subgrid-editor-filter`: REPLACE_CALL of its first `dvf.beI(cxg)`, which wraps the module list in a `vaY` filter, only for probe editors.
  - `subgrid-block-paint`: BEFORE_RETURN on `Lpf.a_(ijY)`.

## dev.15: SubGrid, stage S2 (pins and wires)

- In the docked probe, each SubGrid is now a block with pins: one pin per member port that is free or wired across the SubGrid's boundary, in the port's own color. Ports wired only between members get no pin, and those wires are not drawn.
- Wires that crossed the boundary now end at the pins.
- You can drag a wire from a pin to a module, or from a module onto a pin. It connects the member's real port in the Grid, and Bitwig's Undo removes it.
- The member modules are still in the probe's editor, hidden there only; the Grid document is not changed.
- The "SubGrid N" contents window still shows only the members.
- Adapted from the Virtual SubGrid experiment (sg-ui-001 dev.9), with no module moves ("parking").
  - The block is a `dwF` that implements `B3U`, added with `MOm.IvP`.
  - The member module widgets are hidden through `KrW` REPLACE_CALLs in paint, point, proximity and marquee.
  - Cable paint uses the pin as the anchor, and wires between members are skipped.
  - Drag starts at the pin, and press and drop picking return the member's original `fzc`.
- Do not enable sg-ui-001 together with this mod: both replace the same calls.
- Not yet (S3): selecting or moving the block, pin tooltips, saving SubGrids.

## dev.16: SubGrid S3, first part (built, not runtime-tested)

- Pressing the block body selects it (light edge) and clears the Grid's module selection. Pressing empty Grid space deselects it.
- Dragging the block body moves it cell by cell. Its position belongs to the probe's SubGrid; nothing moves in the Grid document.
- Double-clicking the block opens the SubGrid's contents. Its right-click menu has Open and Remove (Remove shows the modules again).
- Pins still start and end wires.
- Open issue (raised by the user): the hidden members still occupy their cells in the Grid document, so the space they leave in the probe can't take new modules. See the spike notes for the options.

## dev.17: the probe's own module layout (option 2; built, not runtime-tested)

- The projected probe owns module positions (ViewLayout). A module with no probe position shows at its Grid cell.
- Dragging modules in the probe moves them in the probe only; the Grid document is unchanged. A move onto another visible module is refused. Hidden SubGrid members don't count as occupied.
- A new module dropped in the probe (browser, copy, paste) goes to the same Grid cell when an 8x6 area there is free in the document. Otherwise it goes to a free Grid cell right of the patch, and the probe shows it where it was dropped.
- The stock view and SubGrid contents windows keep showing document positions.
- Positions are in memory only; saving them with the project comes later.
- Hooks: `dbW.unz(I)` / `dbW.Bqk(I)` REPLACE_CALL `Anf(I)` / `ymo(I)` (widget column/row writes); `MOm.beI(aaq,dKT)` WRAP_RETURN (drop target); `ModuleGridInsertionPoint.beI(bNN,lYN)` REPLACE_CALL `bNN.beI(MGIP,lYN)` (drop commit).

## dev.18: drag feedback fix (built, not runtime-tested)

- dev.17 runtime: Bitwig asks for a module drop's operation while hovering, and applies the move step by step. dev.17 applied the view move at that point and returned no operation, so Bitwig showed "not allowed". Refused overlap steps left the module behind.
- dev.18 returns `ViewMove` (extends `umc`, like Bitwig's no-op `xyy`; `beI()` is false). It applies the view-only move when Bitwig runs it. Hovering the start cell is allowed too.
- An overlap refusal now logs the blocking module and its cells, once per blocker.

## dev.19: insert and move fixes (built, not runtime-tested)

- dev.18 runtime: inserts were built per hover step and aimed at a Grid cell far to the right, so Bitwig's preview and the new module showed there, then jumped back on the next tick.
- Inserts now return `ViewInsert` (extends `umc`), aimed at the drop cell. When it runs it executes the real insert at a free Grid cell, then places the new modules at the drop cell straight away. Pending adoption on the tick remains as a fallback for async inserts.
- Move delta now uses Bitwig's own formula, `target − documentCell + grabOffset`. The drag source `VcC.beI(epK)` measures the grab offset from the document cell (`lIl.MgQ()/unz()`). Before, a module whose view and Grid cells differ was moved by that gap (log: "moved by (14,2)").

## dev.20: live snap while dragging (built, not runtime-tested)

- dev.19 runtime: moves landed correctly, but the modules didn't follow the cursor cell by cell. `ila.beI()` only picks the drag cursor kind (`dKk.beI(dKW)`); it doesn't make an operation run live.
- At the first hover step of a drag (a `VVQ`), the probe records each module's view cell. Every hover step then places the modules at start + Bitwig's delta. This is absolute, so repeated asks per step are harmless, and the modules snap as in the stock view. `ViewMove` confirms the placement on drop.
- An overlapping step returns null ("not allowed"); the modules stay at the last good cell.
- Known gap: cancelling a drag (Esc, or dropping outside) leaves the modules at the last previewed cell.

## dev.21: SubGrid selection, insert preview, nearest Grid spot (built, not runtime-tested)

- Create SubGrid no longer opens the contents window (Open is in the block's menu and on double-click).
- Clicking a block selects its hidden member modules in Bitwig's selection (`bju.Gef(Collection)`), so the Inspector shows them. The block shows as selected while all its members are selected (checked each tick).
- Bitwig previews a browser insert by really inserting it into the Grid while hovering (`MQE.Gef()` = can preview, `sCA()` = preview insert → `nWI.beI(ktE,x,y)` → `UTA` transaction).
  - `ViewInsert` forwards `Gef()` and `sCA()`, and the probe shows the preview module at the hovered cell.
  - A drop on a free Grid cell uses Bitwig's own operation.
- A redirected insert goes to the free Grid spot nearest the drop cell. The size comes from the preview modules, a copied drag's modules, or a 4x3 estimate. One drag keeps one "before" snapshot, so its own preview modules don't count as occupied.

## dev.22: Explode and the SubGrid wiring rules (built, not runtime-tested)

- **Explode** (block menu; replaces Remove): the block goes and the members show again, placed together with their top-left at the block's cell, or at the nearest free view spot. The Grid document never changed.
- **Pins:** only ports wired across the SubGrid boundary get a pin; unwired member ports have none. A SubGrid with no crossing wires still gets a block (no pins).
- **Locked pins:** a pin takes no new cable (the pin pick hook returns no port). Wiring across the boundary needs Explode first.
- **Contents view:** wiring and moving members there is plain Bitwig. A module inserted there (browser, copy, paste) is shown during the hover preview and joins the SubGrid once dropped. The projected block then rebuilds, so the new module is hidden there too.
- Members deleted from the Grid are dropped from their SubGrid each tick. A SubGrid left empty is removed; dev.21 logged "0 of 3 member widgets built" twice a second instead.
- Double-click on a block opens its contents view (since dev.16).

## dev.23: Explode via the selection menu, native-style block (built, not runtime-tested)

- dev.22 runtime: right-clicking the block opens Bitwig's selection menu, because clicking the block selects its members. The block's own `dwF.beI(dMt,…)` menu never runs. The "Explode" the user clicked belonged to the separate `[subgrid]` mod; it wrote `SubGridDump\generic-explode-*.txt` and nothing else.
- The selection menu now has "Open SubGrid" and "Explode SubGrid" (actions framework `.visibleWhen`) when the selection is exactly one SubGrid's members. "Create SubGrid" hides then.
- The block is drawn like a native Grid module, after the 8 December sketch:
  - Two cells wide (141 px), height in whole cells; ports on native rows (y = 35 + 36·i, 10 px inset).
  - Dark rounded body; a light outline when selected; centered title.
  - A 3×2 modules icon and an "N modules" count.
  - Ring ports in the signal color; outputs have a center dot.
- Paint calls (6.1.7 `com.bitwig.graphics.ijY`, from `fzc`/`dbW`):
  - Paths: `sCA(x,y,w,h,r)` rounded rect, `Gef(x,y,w,h)` ellipse.
  - Painting: `scr()` fill, `wLf()` stroke, `BBg(w)` line width, `sCA(SZB)` color.
  - Text: `beI(x,y,text,SZB)` draws, `beI(text).sCA()` gives the text width.

## dev.24: right-click on a block opens the module selection menu (built, not runtime-tested)

- dev.23 runtime: right-clicking the block showed a single hidden member's menu ("KEYS HELD / Active / Insert…"). Bitwig picks the menu widget with `epr.Gef(root,x,y,dxa,dxb)`, filtered by `odI()` and `ja_()` (`dwF.gNZ` → `jTs`). The block isn't accepted there, and hidden members are.
- Hook `subgrid-menu-target` (REPLACE_CALL of that search in `dwF.gNZ(DDLeqv;)Ldtj;`): over a block, it selects the members and returns a member module widget. Bitwig then builds the same menu as for a selected module, including Open/Explode SubGrid. Elsewhere, a hit on a hidden member goes to its editor.

## dev.25: wiring from pins again, round ports, rename (built, not runtime-tested)

- Pins were locked in dev.22 (`pick` returned null on a pin). They now answer as the member's own port widget again, as in S2, so cables drag out of and land on exposed ports. Only wired (crossing) ports are exposed. Hit radius is 7.5 px.
- Round ports: `ijY.Gef(x,y,w,h)` is a rectangle path. The circle is `ijY.Gef(cx,cy,r)` (an arc from 0 to 2π).
- Rename: `Group.customName`. A double-click on the title strip (top 22 px) or **Rename SubGrid** in the selection menu opens Bitwig's own inline text field: `dMz.beI(dMX)`, the overlay `duF` uses. Its rectangle is the title strip in widget units. The name isn't saved with the project yet.

## dev.26: block follows Grid zoom; menu point fix (built, not runtime-tested)

- Zoom: native module widgets draw at zoomed coordinates. `dwF.Lna()` is the widget's zoom scale; line widths are `n·Lna()`, and fonts come from `kJ_().beI(MXz().<style>(), widget)`, which resolves them at that zoom. Recorded graphics have no general scale (`ijY.MgQ(dx,dy)` is a translate), so:
  - The block scales its size (`ttX`) by `Lna()`, and also its drawing, pin anchors and hit tests.
  - The tick resizes it (`dwF.sCA(uXa)`) when the zoom changes.
  - Pin coordinates stay in 100 % units.
- Menu: in dev.24, `menuTarget` handed Bitwig a hidden member, but `gNZ` maps the click point into that member's space (`epr.beI(root,pt,hit)`, the first call). The member sits elsewhere, so its menu came out empty and wasn't shown. Hook `subgrid-menu-point` gives a point in the member's header instead (24,8 × zoom). Each block right-click logs `SubGrid menu: … via member …`.

## dev.27: the block owns its selection and menu (built, not runtime-tested)

- dev.26 runtime: right-clicking the block showed a member module's menu (a filter's "Replace with…"), because clicking the block had selected its members.
- Clicking the block now selects only the block, and the Grid selection is cleared. Hidden members are never selected; showing their modulation in the Inspector is deferred.
- Right-click: `menuTarget` returns the block itself, so Bitwig builds `Block.beI(dMt,…)`: Open, Rename, Explode.
- The selection-menu actions (Open/Rename/Explode SubGrid, visibleWhen exactly one group's members are selected) remain for a manual selection of all members.

## dev.28: rename commits, explode keeps the selection, blocks are off limits (built, not runtime-tested)

- Rename: Bitwig's inline field (`dMz`) commits only when it closes (`jO_` → `fpX` → `dNa` → `dMX.beI(String)`), and it cancels if a mouse gesture is active then (`dou.wGt() != null`). The click that opened a SubGrid rename counted as one, so the name was dropped. Hook `subgrid-rename-commit` (REPLACE_CALL `dou.wGt()` in `dMz.fpX`) reports no gesture while a SubGrid rename is open (`SubGridPins.RENAMING`).
- Explode leaves the returned modules selected in each probe editor, so they move as one.
- Off limits: each block's view area (`Group.cellsW` × `cellsH`, set by the block) counts as occupied:
  - module moves refuse a step onto it (`overlaps`);
  - inserts show "not allowed" over it;
  - Explode's free-spot search avoids other blocks;
  - the block itself won't step onto visible modules or other blocks (`ViewLayout.areaTaken`).

## 0.1.0-dev.29

- Create SubGrid reuses the open probe of that Grid instead of opening a new one. The new probe used to replace the old one: zoom and scroll were reset, and the other SubGrids briefly showed their modules while their blocks were rebuilt (dev.28 report). A probe still opens, docked, when none is open for that Grid.

## 0.1.0-dev.30

- Create SubGrid inside a probe works again: the SubGrid goes into that probe directly. dev.29 looked for a project window in the action context, found none from a probe, and created nothing.
- A probe opened by Create SubGrid (from the stock Grid view) centers on the new SubGrid's modules, at the stock view's zoom, instead of on the middle of the whole Grid.

## 0.1.0-dev.31

- A selected SubGrid block stays selected after the mouse is released. The cable canvas also receives the press over a block, and its "press outside the blocks deselects" hook cleared the selection; it now checks the press position. A deselect is logged, to find any other cause.

## 0.1.0-dev.32

- Block selection really stays: Bitwig hands the cable canvas a click about 0.4 s after a click on a block (after the double-click wait), and its press position is in canvas units that don't map onto the block (dev.31 check missed). A canvas press within 1 s of a press or release on a block no longer deselects.

### Open issues (deferred by the user, 2026-12-13)

- **Block highlight after a click:** after dev.32 the selected block still loses its highlight box after a click. It should stay until the user clicks somewhere else or selects another module. Known so far: Bitwig hands the cable canvas a second click ~0.4 s after a block click (dev.31 log); the dev.32 1-second guard did not fix it, so another path clears or doesn't repaint the selection.
- **Zoom after the first conversion:** when Create SubGrid opens the probe from the stock Grid view, the view lands somewhere unexpected (dev.30 centers on the new SubGrid's modules at the stock zoom; still wrong). Creating inside an open probe keeps zoom and scroll.

## 0.1.0-dev.33

- SubGrids are saved with the project, in a side file next to it: `<project>.subgrids.json` (the Grid document never changes; option A).
  - Save: hook on Bitwig's project save step (`gEH.Gef(aCG, File, boolean, boolean, Pv)`, reached by Save, Save As and save with collect). It writes the SubGrids of every Grid of that project seen this session; entries of other Grids are carried over from the existing file. With no SubGrids left, the file is removed.
  - Load: the first time a probe shows a Grid, its SubGrids are read back (name, number, block cell).
  - Members are found again by their native Grid cell (`vQq.MgQ()`/`unz()`), unique within a Grid. A member moved in the native Grid view since the save is left out, with a log line. A Grid is named by its document path (`ytz.iFq()`: track and device positions), so moving the device or reordering tracks loses its SubGrids.

### Side file: tested 2026-12-13 (dev.33)

- Test 1 passed: a member moved in the native Grid view is left out on reload.
- Test 2 confirmed the known weak spot: adding a device before the Grid changes its document path, and its SubGrids don't reload.
- Proposed fix, deferred by the user: when no entry matches the Grid's path, fall back to the saved entry whose member cells all hold modules of the same kind in this Grid (none on a tie); the entry moves to the new path at the next save.

## 0.1.0-dev.34 (deferred small items, together)

- **Ports:** SubGrid pin rings are the native port size (radius 3.5 at 100 %, as `fzc` paints `wGt(7) * 0.5`), thinner ring and output dot; the click area stays as large as before.
- **Module count:** bigger modules icon (10 px tiles) and the count in the next native font size.
- **Grid moved in its chain:** when nothing is saved under the Grid's current document path, the store restores the saved entry whose member cells all hold modules in this Grid, among entries no Grid has claimed this session (two or more matches: none, logged). The next save moves the entry to the new path.
- **Block highlight:** stays until a press outside the blocks or a module gets selected. A canvas press is now turned into a Grid cell the same way Create SubGrid converts module offsets, and checked against each block's cell rectangle (dev.31 compared it with screen pixels and always missed; dev.32 fell back on a 1 s timer). The probe also deselects the blocks when the module selection becomes non-empty. Each deselect logs the press cell.
- **Zoom on the first Create SubGrid:** centering used `center * zoom - half viewport`, but the scroll value is in editor units; it now uses `center - half viewport / zoom`. Below 100 % zoom the probe opened far from the modules.

## 0.1.0-dev.35

- **Block highlight:** a canvas press no longer deselects at once. The deselect is queued on the UI queue (`drf.EO().asyncExec`) and dropped when the same click reached a block (a block press up to 0.3 s before or any time after it). dev.34's cell test still missed: its presses landed in cells around the block, offset by the scroll, so coordinates are not used.
- **No jump after the first Create SubGrid:** a probe opened by Create SubGrid keeps the stock view's scroll and zoom; the re-centering on the new SubGrid (dev.34 log: 99218 -> 98909) was the jump.
- **No jump after Explode or Create inside a probe:** the probe holds its scroll for ~2 s and puts it back if Bitwig moves it (it scrolls to a new selection). Zooming during that time releases the hold. Each put-back is logged ("view held").

## 0.1.0-dev.36 (first import build)

- **Import Preset as SubGrid...** in the device menu's Grid View Probe submenu. Bitwig's own file dialog (`dwF.eRI()` → `Jpp`, opens in Documents/Bitwig Studio/Library/Presets), then:
  - the preset is read as a detached snapshot (`nNB.beI(File)` → `jTE` → device `sgH.Qnz()` → Grid), as polarity's agent-bridge reads presets;
  - its modules are copied into the live Grid by Bitwig's own cross-Grid copy-drop: `VVQ(sourceGrid, anchor, modules)` dropped on a `ModuleGridInsertionPoint` (INSERT) with the "copy" flag (`lYN.beI.beI(rtB.Gef, true)`). Bitwig copies the cables between them and records Undo. In the Grid document they go below the existing modules;
  - the new modules become a SubGrid named after the preset, its block at a free spot in the probe. A probe opens, docked, if none shows the Grid.
- Not imported: the preset device's own modulators and their routings (outside the Grid).
- Untested at runtime; every step logs `SubGrid import: ...`.

## 0.1.0-dev.37

- Import: a detached Poly Grid preset gave no Grid through `sgH.Qnz()` (dev.36 log: "Bedrock.bwpreset is not a Grid preset"; Bedrock is a factory Poly Grid preset). `Qnz()` (`utt`) looks the Grid up in the device's component list, which may not be built for a snapshot. Fallback: search the device's object fields for the Grid `nWI`. The log names the snapshot's device class when no Grid is found, and whether the file dialog got a .bwpreset filter.

## 0.1.0-dev.38

- Import: the snapshot from `nNB.beI(File)` had no device in `jTE.Bqk()` (dev.37 log: "device none"). Tries `jTE.MgQ()` (an `sgf`, which devices implement), then searches the whole snapshot for the Grid. On failure the log lists the snapshot's fields, to find where the device sits.

## 0.1.0-dev.39

- Import: dev.38 log showed the snapshot's device field empty and its content held as child objects (`inu.sCA`, a list). Uses Bitwig's own document search `m1k.Gef(IqI, Class, String path=null)`, as Bitwig's impulse-preset loader (`LZO.Gef`) does to find an object of a class anywhere in a loaded preset.

## 0.1.0-dev.40

- Import: `nNB.beI(File)` reads only the preset header (dev.39 log: no device, no children; same for a user-saved preset). Bitwig builds the device from that header and the file with `OYH.beI(jTE, new Awj(new Lpf(file), null, null))` (as `gEH` does for its own presets; it calls `utt.beI(JCt header, File)` for a Grid device). The import does the same, then takes the device's Grid (`Qnz()`). polarity's agent-bridge has no route for this: it only inserts presets into device chains (file drop payload `Rbf`), and a Grid insertion point accepts module payloads only.

## Credits and license

- MIT License: see `LICENSE` at the repository root.
- Thanks to polarity for [bitwig-mods](https://github.com/polarity/bitwig-mods) (MIT). Its agent-bridge and production-logger mods showed the way to Bitwig's preset reading, project saving and preset insertion. See `THIRD-PARTY-NOTICES.md`.

## Open: modulation in imported presets (2026-12-14)

- dev.40 import tested: the modules and the cables between them arrive. The preset device's own modulators (outside the Grid) and their routings to Grid parameters are not imported. Needs a further investigation: where the built device keeps its modulators, and whether Bitwig's own copy can carry them onto the target device.

## 0.1.0-dev.41 (first preset save build)

- **Save <SubGrid> as Preset...** on the SubGrid block's right-click menu. Bitwig's save dialog, then:
  - the Grid's device is captured like Bitwig's Save Preset (`sgH.beI(PPR)` → `jTE` holding a detached copy of the device);
  - in that copy, the modules that are not members (matched by native cell) are deleted with the Grid's own delete (`WG.beI(List)`, the editor's Delete Modules, which also removes their cables); one-by-one delete as a fallback;
  - the copy is written by Bitwig's preset writer `a3u` (as polarity's agent-bridge does), named after the file. An existing file is never overwritten.
  - The project is not changed. The device's modulators stay in the preset as they were.
- Import: the device built from the preset is released after the copy.
- Pin tooltips: still not done (the widget tooltip API was not found quickly).
- Untested at runtime; every step logs `SubGrid preset save: ...`.

## 0.1.0-dev.42 (hotfix)

- **Save as Preset disabled.** In dev.41 the capture (`sgH.beI(PPR)` → `jTE.Bqk()`) handed back the LIVE device, not a copy: the prune deleted the 28 non-member modules from the project (one Undo step, "Delete Modules"). The preset file had been written from the full device (35 modules). The menu entry is gone and `save` refuses until the prune runs on a detached copy.
- Planned fix: write the full capture to a temporary preset, load it back detached (`nNB` + `OYH`, as import does), prune that copy, verify the live Grid is untouched, then write the pruned copy.

## 0.1.0-dev.43 (Save as Preset, safe version)

- **Save <SubGrid> as Preset...** is back on the block menu. The capture is never changed:
  1. the capture (`sgH.beI(PPR)` → `jTE`) is written unchanged to a temporary preset (the whole Grid);
  2. that file is loaded back as a device (`nNB` + `OYH`, as Import does);
  3. STOP unless the copy is not the live device, its Grid is not the live Grid, its document root is not the project's, and none of its modules is a live module;
  4. the non-members are deleted from the copy one by one (`WG.beI(wh2)`, no undo transaction);
  5. STOP unless the live Grid still holds exactly the modules it had; then the copy is written (`sgH.qbl()` → `a3u`) to the chosen file. The temporary folder is removed.
- Log lines `SubGrid preset save: 1/5 ... 5/5`.
- dev.43 tested 2026-12-14: a 7-module SubGrid of a 35-module Grid saved as a 7-module preset (19,600 bytes), the project unchanged; imported back as a 7-module SubGrid. The "already exists" refusal was only visible in the log.

## 0.1.0-dev.44 (harnesses and cable styles, first build)

Design: `PGE-SPIKE-NATIVE-GRID-VIEW.md`, "Design (2026-12-14): harnesses and cable styles". View-only: cables stay native and are still made by dragging from ports; only probe views draw differently.

- **Harness** (`Harnesses.java`): side A = modules (a selection, or a SubGrid's members = a **harness port**), optional side B. Entries = native cables with one end in A and the other in B (or outside A), recomputed on the probe tick. Drawn as stubs (port → connector slot, port colour), two connectors (labelled "name (n)", one slot per entry, ordered like the ports), and one thick trunk (harness colour, tube with a dashed centre). Too short (< 90 px between port centres): plain cables.
- Actions:
  - module selection menu: **Create Harness** (on a SubGrid block: its harness port), **Add Selection to Harness**, **Remove Selection from Harness**, **Harness Other End = Selection**, **Remove Harness**;
  - SubGrid block menu: **Bundle Pins into Harness** / **Unbundle Pins**. Exploding a SubGrid keeps its harness, now on the modules;
  - device menu ▸ Grid View Probe: **Cable Style: Native / Thick / Thick + Patterns**, **Expand / Bundle Harnesses**, **Remove Harnesses**.
- **Cable styles**, per Grid: Thick = 1.7× native width with a dark edge; Thick + Patterns = a dash pattern per signal colour (hue band: solid, long dash, short dash, dot-dash; grey dotted), over a darker solid line.
- Hooks: new ENTRY `harness-frame` on `fha.Anf(g)` (trunks and connectors before the cables); the `subgrid-internal-cable` replacement now asks `Harnesses.cable` first. Checked offline against Bitwig: `ijY.Gef(x,y)` = MOVE_TO, `ijY.beI(6 doubles)` = CURVE_TO, `ijY.beI(double[],double)` = SET_DASH, `Tlo.beI` = BUTT caps; `fha.Anf` passes (output port, input port, false).
- Side file: Grid entries gain `harnesses` (number, name, `port` = SubGrid number or `a` cells, optional `b` cells) and `cableStyle`. A Grid with only harnesses or a style is saved too.
- Untested at runtime. Log lines start with `Harness:`, `Cable style:` and `SubGrid store:`.

### Test plan for dev.44
1. Open a probe on a Grid with a few modules wired to others. Select 2–3 modules that have cables to the rest, right-click → **Create Harness**. Expect: two connectors with "Harness 1 (n)", one thick trunk, short stubs from the ports. The log lists `Harness: entries in editor ...: Harness 1=n`.
2. Device menu → **Expand / Bundle Harnesses**: the plain cables come back; again: bundled.
3. Right-click a SubGrid block → **Bundle Pins into Harness**: the connector sits next to the block's pins.
4. Select modules on the far side → **Harness Other End = Selection**: only cables to them stay bundled.
5. **Cable Style: Thick**, then **Thick + Patterns**: all cables in the probe redraw; the stock editor stays native.
6. Make a new cable from a side-A module: it joins the harness within a second.
7. Save, close and reopen the project: harnesses and style come back (log `SubGrid store: restored Harness ...`).

## 0.1.0-dev.45 (harness blocks: origin, destination, harness cable)
Replaces dev.44's bundling of existing cables (the user's design, 2026-12-14). dev.44 bundles saved in a side file are not restored; the log says so.
- **Place Harness Origin / Place Harness Destination** (Grid View Probe submenu): a one-cell-wide block right of the view's modules. A destination goes beside the latest origin that has none.
- **Origin:** input pins on the left, one per channel, and a dashed dormant pin below them. Dropping a cable from a module output on the dormant pin adds a channel; dropping it on a channel's pin replaces that channel's source. A harness port (square) on the right.
- **Harness cable:** drag from one block's harness port to the other kind of block. The destination then shows one output per origin channel, mirrored. An origin has one destination.
- **Destination outputs:** an amber ring means pending. Drag from the output to a module input, or from a module input onto the output; Bitwig makes the real cable from the channel's source to that input, with undo.
- **Drawing:** source -> origin pin, the thick harness cable, destination pin -> input. Expand / Bundle Harness Cables draws the real cables on their own.
- **Right-click a block:** Remove Channel N (on an origin pin), Disconnect Harness Cable, Remove Origin / Remove Destination. Real cables always stay.
- **Kept in sync each tick:** a real cable removed in the Grid makes its output pending again; a deleted source module empties its channel.
- **Saved** in the side file (`harnessBlocks`): blocks, cells, link, channel sources and the real cables made through them (module cell + port id + port index).

### How it works (hooks)
- Pressing a wired destination pin hands Bitwig the source's real port (`fha` press pick), so Bitwig's own cable drag (`ZWz`) runs; the drag line starts at the pin (drag-anchor hook).
- A cable released over a harness pin (new ENTRY hook on `Ruz.beI(dLg)`): an origin pin takes the dragged output as a channel; a destination pin connects a dragged input inside a Grid transaction (`qVP.Gef(name)`, `zjl.beI(tRH)`, `qVP.mEL()`), as Bitwig's own drag does.

### Test plan for dev.45
1. Open a probe. Grid View Probe ▸ Place Harness Origin, then ▸ Place Harness Destination. Two narrow blocks appear right of the modules. Log: `Harness: placed origin H1`, `placed destination`.
2. Drag from the origin's square port to the destination block. A thick harness cable joins them. Log: `harness cable H1 -> destination #1`.
3. Drag a cable from an LFO output onto the origin's dashed pin. It becomes channel 1, a new dashed pin appears, and the destination shows output 1 with an amber ring. Log: `H1 channel 1 <- ...`.
4. Drag from destination output 1 to a module input. The drag line starts at the pin; on release the real cable is made and drawn through the harness; the amber ring goes. Ctrl+Z removes it (the output turns amber again within a second). Log: `H1 output 1 -> ...`.
5. Drag from another module's input onto destination output 1: a second real cable from the same source.
6. Delete the real cable in the stock Grid: the probe's output goes amber again.
7. Expand / Bundle Harness Cables: the real cables draw directly; again to bundle.
8. Move a block by dragging its body. Right-click: Remove Channel, Disconnect Harness Cable, Remove. Real cables stay.
9. Save, reopen the project, open a probe: blocks, channels and links come back (`SubGrid store: restored N harness blocks`).
If anything fails, the log lines start with `Harness:`; a failing hook reports once as `Harness: failed in <place>`.

### dev.45 runtime (2026-12-14)
Placing, wiring a channel, linking and moving all worked. Reported:
- the origin's harness port looked pre-wired;
- the harness cable showed kinks after a block was moved;
- the place actions were only in the module-selection menu.

## 0.1.0-dev.46
- **Grid right-click menu:** in a probe view, a right-click on empty space shows Bitwig's Insert menu, then a "Harness" section with Place Harness Origin and Place Harness Destination. Each places the block at the clicked cell (hook: REPLACE_CALL of `MOm.beI(dMt,int,int)` in `MOm.beI(dMt,double,double,eqv)`).
- **Kinks:** pin and port positions now come from the block's cell, not the widget's current bounds, which Bitwig updates in a later layout pass. The whole cable canvas repaints after each change, and once more after the layout pass.
- **Harness port look:**
  - A free harness port is an empty dashed grey square. It's filled in the harness colour only once a harness cable joins it.
  - The rubber band of a harness-cable drag is drawn only after the pointer moves, and it is cleared whenever the gesture ends.

## 0.1.0-dev.47 (Harness items in the stock Grid's menu too)
- dev.46 added the Harness section only inside a probe; right-clicking the stock Grid showed Bitwig's Insert menu alone.
- Now the stock Grid's empty-space menu also ends with **Harness ▸ Place Harness Origin (in probe) / Place Harness Destination (in probe)**. Harness blocks live in the probe's own layout, so the block goes to a free spot there (right of the modules) and the probe opens docked if none shows this Grid.
- Inside a probe the items are unchanged: the block appears at the clicked cell.

## 0.1.0-dev.48 (harness placement and dragging)
- **Placed where you click, in both Grids.** The stock Grid's Harness items now use the clicked cell too (the probe starts from the Grid's own cells). dev.47 put the block right of the modules, far from the click.
- **Moving a block follows the pointer at once.** A drag moved the block's cell straight away, but the widget only moved on the probe's next tick, so the block lagged and its harness cable jumped ahead. The widget now moves in the same step as the cable; the block still snaps cell by cell.

## 0.1.0-dev.49 (spike: Inspector panels for SubGrid and harness blocks)
Needs **Framework: Inspector** (`inspector-composition-framework` 0.3.0-dev.2) enabled in Patchbay, as well as the action-menu framework. Built for 6.1.4; Patchbay's 6.1.7 map translates it (offline prepare: PREPARE_OK with all three mods).
- **One probe selection** (`ProbeSelection`): one SubGrid or harness block. It is kept apart from the block widgets (the probe rebuilds those; a flag on the widget was lost with it, a suspect for the highlight that vanished after a click). Every deselect is logged with its reason: `Selection: ... deselected (reason)`. A click on a block close after a canvas press is logged as `kept`.
- **Harness blocks** are now selectable: click the body (outline), and right-click selects too.
- **Inspector:** while a probe block is selected, Bitwig's module selection is empty, so its Inspector shows the Grid device. The probe adds a **SubGrid** or **Harness** block at the top of it and hides Bitwig's device blocks, and makes the Inspector build its panel again when the probe's selection changes (Bitwig's `aZy.beI(yAn)`, called with its current selection; a hook remembers the Inspector).
  - SubGrid: name, members, pins; Open contents, Rename, Explode, Save as Grid preset.
  - Harness: origin/destination, what it's linked to, channels with their real cables or "pending"; Disconnect harness cable, Remove.
- The framework logs once per block `content failed ... content returned null` the first time a panel is built with no probe block selected: that is how a block is left out, not an error.

### Test plan for dev.49
1. Enable Framework: Inspector in Patchbay with this build; restart. Log: `Inspector: SubGrid and Harness panels declared`.
2. Click a track or device once (the probe finds the Inspector: `Inspector: found aZy@...`).
3. In a probe, click a SubGrid block. The Inspector shows a SUBGRID block with its name, members and pins, and Bitwig's device blocks are hidden. Log: `Selection: SubGrid ... selected`, `Inspector: panel built again for SubGrid ...`.
4. Wait a few seconds: the block's outline and the panel stay. If either goes, the log line `Selection: ... deselected (...)` says why.
5. Try the buttons: Open contents, Rename (inline field on the block), Explode (panel goes), Save as Grid preset.
6. Click a harness block: a HARNESS block with its channels. Disconnect / Remove work.
7. Click empty canvas, or a module: the panel goes back to Bitwig's (device, or the module's).

## 0.1.0-dev.50 (Inspector panel stays; name and colour)
- **The panel came and went with the mouse (dev.49).** Bitwig asks a widget for its press gesture on every mouse move too (`dwF.beI(dLp)`, a hover query, with `clicks` 0). The probe treated those as clicks: hovering a block selected it, hovering empty canvas deselected it 300 ms later (48,000 "kept" log lines in one session). Blocks and the canvas-press hook now ignore `clicks` 0. This is very likely also the old bug where a block's highlight vanished ~0.4 s after a click.
- **User-defined name and colour** rows at the top of the SubGrid and Harness panels: Bitwig's own text field (`eey.sCA(JW)`, styled as the module Inspector) and colour row (`aRX.beI(uB1, colours, style)` with the ten module colours), bound to probe values (`ProbeValue`).
  - SubGrid: the name is the block's title (as Rename); the colour tints the title.
  - Harness: name and colour belong to the harness (kept on the origin, shown on both blocks and the harness cable). A destination needs its origin connected first.
  - Saved in the side file (`color` for SubGrids; `name`, `color` on harness origins).
- If a native row can't be built, the log says `Inspector: the name/colour row could not be built; left out` once and the rest of the panel shows.

## 0.1.0-dev.51 (blocks move again; selection kept during drags)
- **Blocks could not be moved (dev.49/50).** Selecting a block rebuilt the Inspector at once, in the middle of the press; the drag then never ran. The rebuild now waits until the block gesture (move, harness cable drag) ends (`ProbeSelection.gestureStarted/Ended`, `ProbeInspector.flush`).
- **The panel still went away (dev.50 log: ~5,900 "kept" lines).** While the mouse is held on a block, Bitwig calls press methods about 14 times a frame with a click count above 0; the probe took those as clicks on empty canvas. Canvas presses are now ignored during a block gesture and for 400 ms after it, and are no longer logged one by one.
- Why the blocks aren't selected like native modules: Bitwig's selection holds document objects (modules in the Grid document). SubGrid and harness blocks are the probe's own and are never in the document (layout option 2, view-only), so Bitwig's selection can't hold them; the probe keeps its own selection beside Bitwig's.

## 0.1.0-dev.52 (move; select on a real press only; empty-space deselect)
- **Moving broke in dev.50/51.** Bitwig picks the gesture for the next press during its hover query (press method with clicks 0). dev.50 returned nothing to hover queries, so a press had no drag. The press methods return the Move (or harness cable drag) again; selection happens in the gesture's real press event (`dtt.beI(dLf)`), never in the press method.
- **Hover selected a SubGrid**: the context-menu target hook (`dwF.gNZ`) is also asked on hover, and it selected the block. It no longer selects; the block's own right-click menu does.
- **Empty-space clicks**: deselect now comes from the Grid's marquee press (`dWh.beI(dLf)`, a real press), not the canvas press method (`subgrid-canvas-press` removed).
- **Colour row errors** (`ClassCastException ... MNh`): value listeners now get Bitwig's change event `MNh(value, old, new)`.

## 0.1.0-dev.53 (destination cable drag; SubGrid colour)
- **A cable dragged from a destination output briefly started at the origin side.** The canvas press method (`pressPick`) is also called on hover and many times a frame during a drag, and each call cleared the pin the drag came from; the cable then fell back to the real source port. While a cable drag is under way (a `dropPick` in the last 250 ms) the pin is kept.
- SubGrid panel: the Rename button is gone (the User-defined name field replaces it; double-click on the title and the block menu still rename).
- The picked colour now tints the SubGrid's modules icon and module count too, not only its title.

## 0.1.0-dev.54 (snapped drag cable from the destination pin; name field)
- **Straight cable while dragging from a destination output (dev.53 report).** Once a drag snaps onto a target port, the drag gesture (`H1Q.Gef(ijY)`) paints the cable port to port itself, through `fha.beI(ijY,fzc,fzc,Z)`, whose ends come from the cable anchors: the real source port. While the gesture paints (`harness-drag-cable`), the anchor of the dragged source is the destination pin.
- **Snap onto harness pins**: the gesture's free end (`fha.beI(ijY,fzc,DDZZ)`, `harness-drag-to-pin`) jumps to a harness pin under the pointer.
- **Name field re-typed itself** (log: renamed to "T", "E", "TS", "ET"...): the value told the field about the field's own edit, and the field re-applied it. The name value no longer notifies (the colour row still does).

## 0.1.0-dev.55 (arrow onto harness pins; drag from origin inputs)
- Bitwig's cable drag (`H1Q`) needs real ports: it draws the snapped cable, with its arrow, only between two ports, and it starts a reverse drag only from an input. The probe now lends it a **stand-in input**: an unconnected input port of the canvas (`proxyInput`, any input if none is free), drawn at the harness pin (cable anchors while the gesture paints; `harness-reverse-drag-anchor` for the pointer-to-input cable) and never connected.
- **Arrow**: a cable dragged over an origin input pin is drawn snapped to it, as Bitwig draws a snap onto a port.
- **Reverse drag**: press an origin input pin and drag to a module output; the release wires that output to the pin, as a forward drag does. Bitwig's own connect call for the stand-in is skipped (`harness-commit-1/2` on `H1Q.Gef(eqv)`; the skip is cleared right after, so it can't swallow a later connection).
- Not covered: dragging back from a destination output pin (it already drags from the real source).

## 0.1.0-dev.56 (double-click on harness pins; new SubGrid selected; contents moves)
- **Double-click a harness pin** (as a port in the Grid): on a destination output, that channel's real cables are removed; on an origin input, its wire in goes too: the channel's real cables and the channel. One undo step ("Remove cables through H1"). The click count comes from an ENTRY hook on the canvas press (`harness-canvas-clicks`); a double-click on a pin never reaches Bitwig's own double-click on the stand-in or the source port.
- **A new SubGrid is selected** as soon as its block appears (as Bitwig selects a new group), so its panel shows without a click. The Inspector is also built once more 250 ms after each selection change, in case Bitwig updates it itself just after.
- **Moving a module in the contents window** made Bitwig rebuild that module's port widgets everywhere; the SubGrid block saw "a member port changed" and showed its modules until the probe was reopened. The block is now rebuilt on the next tick from the new widgets.

## 0.1.0-dev.57 (crash on Grid deletion; contents drags; Inspector diagnostics)
- **Crash when the Grid device was deleted with a probe open.** Its editor slot (`Tqp.LYs`) throws once the device is gone; the tick only logged it, but closing the probe window asked again inside Bitwig's close handling, where an exception is fatal. Slot calls are guarded; the probe stops when its Grid is deleted ("its Grid was deleted; the probe stops") and closing it never throws.
- **Choppy drags in the contents window**: each move made Bitwig rebuild the module's port widgets, and the probe rebuilt the SubGrid block in the other view each time (14 rebuilds in 8 s). The block now stays and is rebuilt once, 400 ms after the first change (at most one queued per SubGrid).
- **Inspector diagnostics**: while a probe block is selected, every Inspector panel build is logged with what it shows and who asked (`(probe)` or `(Bitwig)`), and each SubGrid block build is logged (repeats within a second are dropped).

## 0.1.0-dev.58 (Inspector after creation; probe closes with its Grid; contents drags)
- **No panel after Create SubGrid** (dev.57 log): the panel only shows while Bitwig's Inspector shows the Grid device (`lCP`, a `DHx`). Selecting a block cleared Bitwig's module selection by setting an empty list, which left the Inspector on the old module selection (`fOH`) or on nothing; a press on empty space clears it with `dWk.qaW()` and the Inspector shows the device. The probe now clears it the same way. Fallback: if the Inspector still shows a module selection of the same device, the probe builds the panel for the last device selection Bitwig made for it.
- **The probe closes when its Grid is deleted** (as its close button: `dvv.sCA()`), after the guarded tick of dev.57.
- **Contents-window drags**: the SubGrid rebuild waits until no mouse gesture is active in any window (`drf.JVj()`, `dou.wGt()`), so it no longer runs in the middle of the first drag.

## 0.1.0-dev.59 (deep dive: Inspector target; module drags)
**Inspector.** What it shows is a document object bound to Bitwig's selection: the Grid device (`lCP`, a `DHx`, device Inspector) or the Grid's module selection (`fOH`, a `ViU`, module Inspector). Selecting a block clears Bitwig's module selection (keys and menus must never act on hidden members); after Create SubGrid that left the Inspector on nothing (dev.57/58 logs; "No item selected"). A press on empty space works only because Bitwig then shows the device. dev.58's fallback could not work: `aZy.beI(yAn)` (used to rebuild) only builds from the Inspector's field. Now:
- before clearing, the probe records what each Inspector shows (`beforeClear`);
- if it then shows nothing usable, the probe sets it again with `aZz.sCA(yAn)` (the setter Bitwig's own binding uses): this Grid's device object if Bitwig has shown it (matched by its path, `.../device_contents/child_components#N`), else what it showed before (at creation: the module selection);
- the SubGrid and Harness panels are also declared in the module Inspector (`Context.MODULE`); Bitwig's own blocks are hidden there too while a probe block is selected.

**Module drags.** A module drag is drag-and-drop, not a mouse gesture, so dev.58's wait never saw it and the SubGrid block was still rebuilt mid-drag. Every hover step of a module drag passes `ViewLayout.commit`; the rebuild waits until 300 ms after the last one. Diagnostics: after each move in a contents window, the log lists what Bitwig displaced besides the dragged modules, `member` or `HIDDEN` (the view hides the other modules, but they stay in the Grid, where Bitwig's move makes room).

## 0.1.0-dev.60 (menus where they act; view-only contents moves)
**Menus.**
- Grid empty-space menu (probe): Harness (Place Origin / Destination) and SubGrid (Import Preset as SubGrid...), both at the clicked cell. In the stock Grid the same entries say "(in probe)" and open a docked probe if none shows the Grid.
- Module selection menu: Create / Open / Explode / Rename SubGrid (unchanged). SubGrid block menu: Open / Rename / Explode / Save as Preset (unchanged). Harness block menu: Remove Channel / Disconnect / Remove (unchanged).
- Grid View Probe submenu (device and module menus): Show, Show Floating, Remove Harness Blocks, Remove SubGrids. Removed from it: Place Harness Origin / Destination, the three Cable Style entries, Expand / Bundle Harness Cables, Import Preset as SubGrid..., Open Latest SubGrid.
- Harness Inspector: "Cable style" (Native, Thick, Thick + Patterns; per Grid) and "Harness cables" (Bundled, Expanded; every probe).

**SubGrid contents window.** Moving members there is now view-only, like in the probe: they collide only with each other (the other modules of the Grid are not in that view), and the Grid document is not rearranged, so Bitwig no longer makes room among hidden modules (the dev.59 "pushed neighbour"). Explode keeps the arrangement made there. The view layout still lives in memory only, as in the probe. New modules dropped into a contents window still go through Bitwig (and join the SubGrid).

## 0.1.0-dev.61 (palette drops; harness Inspector; harness pins on SubGrids)
- **Palette drop jump.** A new module dropped on a cell that is free in the view but taken in the Grid is inserted by Bitwig at the nearest free Grid cell and shown at the hovered cell. That offset was applied only at the next probe tick, so each hover preview first appeared at its Grid cell and jumped. The offset now applies from the preview's first frame (`ViewLayout.viewCell`, pending insert). The log notes each insert hover decision once ("insert: view cell ... free / taken in the Grid").
- **Harness Inspector.** A new harness is selected as soon as its block appears, like a new SubGrid. The Grid's device object is linked to its Grid (by its fields, else by the Grid just pressed or the probe just opened), so the Inspector can show the panel even with nothing selected before. Log: "Inspector: device object linked to its Grid (by ...)".
- **SubGrid pins for harness channels.** A member output feeding a harness channel, or a member input fed by a destination, now gets a pin even before a real cable exists. SubGrid blocks rebuild their pins when harnesses change (`Harnesses.version`).

## 0.1.0-dev.62 (free harness spot; Delete key; patterned harness cable by default)
- **New harness on top of another.** Placing at the clicked cell now takes the nearest free spot (one cell wide, two high) with no module, SubGrid block or harness block there; the log says when it moved.
- **Delete key.** Bitwig's Delete command (`dvz.PJ3`) acts on the editor's module selection, which a selected probe block leaves empty. Hook `dog.run` (entry, `probe-delete-command`): when Delete runs for the selection of the probe that shows the selected block,
  - SubGrid: its members become Bitwig's selection first, so Bitwig deletes them itself (one Undo step); the block is removed once they are gone. Undo brings the modules back, not the block (Create SubGrid again).
  - Harness block: removed (real cables stay, as with its Remove menu entry).
  - If Delete runs for another selection while a block is selected, the log says so once.
- **Cable style.** Harness cables default to Thick + Patterns. A project saves the style only when it differs from that.

## 0.1.0-dev.63 (Undo brings a deleted SubGrid back)
When every module of a SubGrid leaves the Grid (Delete on its block, Redo of that delete, or deleting the modules any other way), its block is parked with its number, name, colour and place. When the modules come back (Undo), the block is restored. Modules are matched by identity, else by document cell and module kind, because Undo may bring back new objects. Checked each probe tick (`SubGrids.tickParked`), so a probe must be open on that Grid. Up to 50 parked blocks are kept for the session. Log: "SubGrid: ... parked" / "... restored".

## 0.1.0-dev.64 (Delete explodes a SubGrid; stock wires again)
- **Delete never ran** (dev.63 log): Bitwig's Delete command is available only while its module selection is not empty, and a selected probe block leaves it empty. Selecting a block now makes the editor's Delete command available (`dog.beI(true)`, found among the commands of the editor and its ancestors, owned by `editor.ckt()`); deselecting gives it back to Bitwig. The log says once whether the command was found.
- **Delete on a SubGrid explodes it** (its modules are shown again; no document change). Delete on a harness block removes it, as before. The dev.63 park/restore stays for modules deleted any other way.
- **Wires.** The default is stock wires again; only the harness cable (origin to destination) is drawn thick and patterned, as it always is. The Inspector row is now "Other wires" (Native, Thick, Thick + Patterns), for the wires into and out of harness blocks.

## 0.1.0-dev.65 (Delete hook moved; patterned harness cable)
- **Delete.** dev.64 made the command available (logged) but the `dog.run` hook never saw it: commands run through `dog.mEL()`. The hook is now on `mEL` (entry). While a probe block is selected, every command run is logged once ("Selection: command ... ran for ..."), so a Delete going elsewhere shows.
- **Harness cable.** Drawn with the Thick + Patterns look of the channel wires (dark edge, coloured dashes), always dashed whatever its colour; orange fell in the solid band of the per-colour patterns.

## 0.1.0-dev.66 (open the probe from the Grid's menu)
- The stock Grid's empty-space right-click menu has a "Grid View Probe" section: Show Grid View Probe and Show Grid View Probe (Floating), for the Grid that was clicked. The device menu entries stay.
- Deferred: Delete on a probe block is not an Undo step yet (explode and harness removal happen outside Bitwig's undo history).
- Proposed, awaiting approval: a small view-switch icon (probe / stock view).

## 0.1.0-dev.67 (view switch)
A two-button toggle in the top-right corner of every Grid view (stock and probe; not in SubGrid contents windows), as sketched: left the stock view (2 x 2 modules glyph), right the probe view (block glyph); the lit side is the view you are in. In the stock view the probe side opens a docked probe of that Grid (not if a probe of it is already open); in a probe the stock side closes that probe.
- Painted on the cable canvas after the cables (`fha.Anf` before return; the graphics object is kept from the paint's entry, because the method reuses that slot: the deep verifier refused reading it at return).
- Presses: the canvas press method's returned gesture is replaced inside the toggle (`fha.beI(eqw,DD,eqv,I)` wrap; the press point is kept at its entry, since return wraps pass objects only). The switch acts only on the real press.
- The log says once the canvas size it painted on ("View switch: painted on a W x H px cable canvas"), to confirm the canvas covers the visible view and does not scroll.

## 0.1.0-dev.68 (view switch visible)
The dev.67 log showed the cable canvas is the whole Grid (200000 x 200000 px, scrolled), so the toggle was painted at its far corner, off screen. It is now placed at the top-right of the visible scroll area (the canvas's `dVg` ancestor), converted to canvas coordinates at each paint and press, so it stays in the corner while the Grid scrolls. The log says once where it went ("View switch: visible area ...; toggle at canvas (x,y)").

## Deferred (reported 2026-12-14, after dev.68)
The view switch shows in both views (dev.68 confirmed). To do later:
1. ~~**Switching views is not smooth:**~~ Done in dev.75 (the probe opens at the stock view's scroll and zoom; re-test). the probe opens at a different scroll and zoom than the stock view (modules shifted and larger). It should open at the stock view's scroll and zoom. Also (dev.72): on switching from the Grid to the probe, the view scrolls by itself, with no user input. The same happens when switching between the probe and a SubGrid contents view.
2. ~~**Thick grey frame**~~ Done in dev.91 (confirmed). around the Grid in the probe window (not in the stock device window).
3. ~~**Snap to port**~~ Done for harness pins in dev.54; SubGrid pins hand Bitwig the member's real port (re-test).
4. **Double-click on a harness or SubGrid port** does not delete its wire. Fixed again by audit GVP-019 (dev.88); dev.95: a SubGrid output pin removes only the wires that leave the SubGrid. dev.117: a click counter of our own for all probe pins (Bitwig's count missed them) and port tags; re-test.
5. **Backwards drag** (from an input port to an output port) does not work on SubGrid or harness ports. Built for origin input pins in dev.54; code checked again in dev.95 (no change found needed); re-test.
6. ~~**Footer info:** harness and SubGrid ports~~ Done: SubGrid pins in dev.80, harness pins, blocks and panels in dev.89.
7. ~~**Footer info:** the view switch~~ Done in dev.89.
8. ~~**Undo:**~~ Done in dev.95 (re-test). Delete on a probe block (explode or harness removal) is not an Undo step (from dev.66).
9. ~~Step-by-step test instructions for the dev.71 audit fixes~~ Done in dev.73: see [TESTING.md](TESTING.md).
10. ~~Tag Inspector layout: Connect to just above Wires~~ Done in dev.73.
11. ~~**Module drop preview jumps:**~~ Done by park and drag (dev.84–89). dragging a module into the probe view, the preview jumps to a coordinate away from the pointer; on release the module lands beside the pointer (reported in dev.72).
12. **Done, confirmed in dev.111 ("Routing" category).** **Harness/Ports category in the top module menu:** add harness origin, harness destination and port tag to the Grid's module menu at the top, as their own category (today they come only from the right-click menu).
13. ~~**Replacing a module loses its port tag connection:**~~ Done in dev.89 (the channel follows the new module at the same cell). when a module wired to a port tag is replaced (e.g. ADSR changed to AD from its right-click menu), the tag loses the connection and the wire goes back to the original module (reported in dev.72).
14. ~~**SubGrid contents view has no Inspector**~~ Dropped 2026-12-17: not needed, the view is docked. (the probe's Inspector panels do not show there). Not yet decided whether it should have one.
15. ~~**"Expose on SubGrid" in a member port's right-click menu:**~~ Done in dev.89. a second way to expose a port (the first: drag the port onto the Inputs or Outputs add slot). Deferred from the boundary interface spec.
16. **Done in dev.127 (renaming rows; test).** **SubGrid boundary interface, later:** pin names on the SubGrid block (on hover: done in dev.80), renaming exposed rows, reordering rows by drag. The right-click menu on rows (Locate, Unexpose, Remove) is done in dev.89.
17. ~~**Removing a wire unexposes an output (reported after dev.90):**~~ Fixed in dev.95 (re-test). on a newly created SubGrid, removing the wire on an output port also removes that port's exposed row. Once the port is exposed again, removing its wire no longer removes the row. Probably the first row is the automatic one (wired across the boundary), which goes with its cable, rather than an exposure.
19. **Built in dev.128 (test): a module list and matching, not a true identity.** **Stable identity for saved data (audit, still open):** SubGrids, exposures and harness links are found again after a reopen by Grid key, module cell and module type (dev.71/88), with no stronger module identity. Bitwig's module id (`JDx.iFu()`) is the same for two modules of one type (dev.73 log), so it cannot tell them apart. Needs a real per-module identity, or a Grid fingerprint in the side file to notice a Grid changed outside the probe. Related to item 18.
20. **Lifecycle, still open (audit):** the editor slot docked probes share; a device snapshot owned by one window while another uses it.
21. **Done, confirmed in dev.101 (switch in place).** **Double-click on a SubGrid opens its view (reported 2026-12-17):** double-clicking a SubGrid block should open the SubGrid view. Today a double-click on the block body already opens its contents, but in a second, floating probe window (a double-click on the title strip renames). To decide: open it in the same window (switch views, as the view switch does), and what the title strip does then.
22. **Done, confirmed in dev.101.** **Reorder Inputs/Outputs rows by drag and drop (reported 2026-12-17):** drag an exposed row up or down in its panel to change its position; the block's pins follow the same order, and it is saved. (Part of item 16.)
23. **Done, confirmed after dev.124.** **Port tag "Connect to" menu (reported 2026-12-17):** right-click a port tag, **Connect to →** a list of the available ports (e.g. module inputs for a sender, the module output to feed a receiver), as a menu alternative to dragging a wire. The Inspector already has a Connect to section.
18. **Built in dev.128 (test).** **Preset changed outside the probe (reported 2026-12-17):** a preset saved from a SubGrid can later be edited and saved again with stock Bitwig. Its side file (`<preset>.pge.json`, the interface rows) then no longer describes it: modules moved, replaced or removed, ports gone. Loading it again needs a fallback. Today a row that is not found by cell, module type and port id shows as "(not found)". To do: notice the change (e.g. keep the preset's module list or a checksum in the side file), say so on import, and offer a way out: keep the rows that still match, rebuild the interface from the wires that cross, or import without an interface.
24. **Done, confirmed after dev.124.** **Harness cable does not snap to a harness port (reported 2026-12-17):** dragging a harness cable onto a harness block's port does not snap to it, unlike Bitwig's cables on module ports.
25. **Done, confirmed after dev.124.** **Harness block grows too early (reported 2026-12-17):** a harness block grows from one cell to two as soon as the first wire is connected. It should stay one cell with one wire and grow only once a second wire is routed through it.
26. **Unify view-dependent code (after release; user, 2026-12-18):** the probe view and SubGrid views share most behaviour, but the code still branches per view in about 40 places (drag and drop in `ViewLayout.commit` has one branch per view that repeats the same move / copy / guard checks, so the dev.142 guard had to go in twice). Make one path with the view as a parameter where the behaviour is the same; keep the real differences (members only, the interface panel).
27. **Done in dev.226 (test).** **Delete on a SubGrid block deletes it (user, 2026-12-20, after dev.224):** today Delete on a SubGrid block explodes it (since dev.64), alone or in a multi-selection; Explode has its own command for that. Delete should delete the SubGrid: its member modules removed from the Grid by Bitwig (one Undo step, as Delete on modules) and the block with them. To decide when built: what happens to its harness blocks and tags inside, and its exposed rows' outside cables.
28. **Save as Preset opens Bitwig's own Save Preset dialog (user, 2026-12-21, after 0.2.1-dev.11):** hand the SubGrid copy to Bitwig's dialog (bhV.beI(preset, file, …)): native name, creator, category, tags, description, Library location, overwrite prompt and embed options. Needs a way to know when the write ends or is cancelled (to release the copy and write the .pge.json rows). For now the probe passes the dialog's default embed options.
29. **Done differently in 0.3.0:** Bitwig's own Inspector shows the probe's panels from the first click (the Grid device is selected when the probe opens); the own column below was tried and dropped (user: one Inspector only). Original entry: **Own Inspector in the probe and SubGrid views (user, 2026-12-21; spike as 0.3.0-dev.1, after the 0.2.1 release):** a left column in the probe window with an Inspector model of its own (`aZy`), docked at the left like Bitwig's and built from Bitwig's own panels. The probe sets its target from its own selection: a native module → that module (Bitwig's module panel); a SubGrid, harness, tag or several blocks → the Grid device (the existing SubGrid, Harness and Selection blocks); nothing → the device panel. Bitwig's own Inspector is left alone (no more hiding of its native blocks). Spike questions: can a second Inspector model live in the probe window (host from a fresh native panel, as the Grid view); does setting its target build the native panels with the framework's blocks; a fixed-width left column in the layout.
- **Input knobs on the SubGrid block (parked dev.167; done in dev.185–189 as hosted native knobs, confirmed working).** Known: the attenuator link (port item `gAn`: `uTm.beI()` port, `NVp.PJ3()` parameter `xdh`, a `G33`/`gSD`); the member's knob widget `apC` (bound with `apC.sCA(gSD)`; its own paint draws nothing inside the block; its gesture does nothing there). Bitwig's knob drags through its controller `dPw` (`apR.beI(dPl)` → `scr().beI(dPl)`) on an adjustable value built in `apR.rcd()` from `G33.odI()` (`qAF`), `z3j()` (`bMt`) and `sBA()`. Next try: drive that controller (or the value from `rcd()`) so Bitwig handles the long-running change, fine adjust, reset and value text itself. **Update from the parked SubGrid UI branch (`subgrid-2.0-ui-face`, dev.168–184):** a better route was found there: host a fresh knob as a real child of the block and route presses to it with a 1 × 1 rectangle, so Bitwig's own gesture (and Undo) runs, with no probe drag. Lay it out with `qFL()` after Bitwig's layout pass, never `eAJ()` mid-pass (that left new windows grey). See [SUBGRID-UI-FINDINGS.md](SUBGRID-UI-FINDINGS.md) section 6; its code references are on that branch.

## dev.69: port tags (after Altium's ports)
A **port tag** is a name on a port. Same-named tags in one Grid are one connection, drawn without a wire (probe only; the stock view draws the real cables).
- **Wire tags** (module ports): right-click a port, **Port Tag → Add Port Tag...** (Bitwig's inline name field) or **Join "name"**.
  - The output's tag is the **sender**, inputs' tags are **receivers**.
  - Each receiver is a real Bitwig cable from the sender, made in one Undo step.
  - Tagging a port that already has cables names those cables too.
- **Harness tags** (harness ports): the same entries at the end of the harness port's menu. The origin is the sender. A destination with the same name is linked to it, and the harness cable is not drawn.
- **Shape:** a sender's tag points away from its port, a receiver's into it. Colour is the sender's port colour. Dashed outline: no sender yet. Red dashed: a second sender of that name (not connected) or the wrong kind.
- **Click** selects a tag; hovering or selecting shows faint dotted lines to its partners. **Double-click** selects and flashes the next partner. **Delete** removes the selected tag.
- **Inspector:** name (a sender renames its whole connection; a receiver moves to the new name's sender, or is disconnected when the name has none), port, state, sender and receivers with **Go to** buttons, Remove.
- **Removing a tag** leaves the cable or harness link; it is drawn again. A receiver whose cable is changed elsewhere (Undo, a native drag) loses its tag, so tags and cables never disagree.
- Saved with the project (side file, `portTags`).
- Not yet: Go to does not scroll the view to an off-screen partner (done since: Go to reveals, dev.219); ~~tags across SubGrid boundaries (pins named by tags) come later~~ dropped: tags and harnesses belong to one view and never cross a SubGrid's boundary (decided 2026-12-17, dev.120-124).

## dev.70: port tags are blocks
Replaces dev.69's tags on module ports (those menu entries are gone; dev.69 wire tags in side files are skipped).
- **Add:** right-click empty space, **Port Tag → Add Port Tag...** (in the stock Grid: **(in probe)**). The block appears at the clicked cell and its name field opens.
- **One pin, on the flat end.** Wire a module output into it: it becomes the **sender**, arrow to the right. Drag from it to module inputs: it becomes a **receiver**, arrow to the left. Same-named tags are one connection.
- **Receivers:** each cable is a real Bitwig cable from the sender's source (one Undo step), drawn from the receiver's pin. An unwired tag whose name has a sender shows its pin on the right, ready to drag out.
- **One sender per name:** wiring a second one is refused; a second one made by renaming is drawn dashed red and not passed on. Unwired tags are dashed grey.
- **As harness blocks:** move by dragging, select, Delete, double-click a pin to remove its wire, snapping while dragging, colour (of the connection, in the Inspector), wire style.
- **Menu:** Rename Port Tag..., Join "name", Remove Port Tag (real cables stay).
- **Inspector:** name (a sender renames its whole connection; a receiver moves to the new name's sender, its cables follow), colour, state, source, Go to sender, Go to receiver N, wire style, Remove.
- When a sender's source changes, receivers' cables move to it. When a name has no sender, receivers' cables stay as ordinary cables. A tag with no wires left is unwired again.
- Saved with the project (harness blocks, kind `tag`).
- Harness-port tags from dev.69 are unchanged.

## 0.1.0-dev.71: audit fixes (saved data first)

Fixes from the independent audit (GRID-VIEW-PROBE-INDEPENDENT-SW-AUDIT-001, which reviewed dev.43):

- **Side file only after a real save (GVP-002).** The side file is prepared when Bitwig starts a save and
  written only when Bitwig reports the save done (new hook `project-saved` on the save task's completion).
  A refused or failed save leaves the old side file alone; a refused Save As writes nothing.
- **Saved groups are never dropped (GVP-004).** Creating a SubGrid, harness block or port tag, or importing
  a preset, first reads the Grid's saved entry. A Grid whose entry could not be read or restored keeps that
  entry unchanged on the next save; an unreadable side file, or one from a newer version, is left as it is.
  Every saved SubGrid is checked before any is installed.
- **Right modules on restore (GVP-001).** Each member now also saves its module type; a saved cell that
  holds a different module is left out (logged). Matching a moved Grid only considers Grids of the same
  project and checks module types.
- **Remove SubGrids refreshes open probes (GVP-005).** It goes through the same path as Remove, so blocks
  disappear and modules show again at once.
- **One SubGrid per module (GVP-006).** Create leaves out selected modules that already belong to a
  SubGrid; restore does the same.
- **Rename flag scoped (GVP-016).** The flag that keeps a SubGrid or tag rename from being cancelled now
  serves one closing field only, expires after 2 minutes, and is cleared if the field fails to open.
- **Leftovers removed (GVP-017).** Hook `subgrid-menu-point` and its state, unused clear/describe helpers,
  and the dev.69 wire-tag code.

Still to test in Bitwig: Save, Save As and a refused save (while recording) with SubGrids; reopen; Remove
SubGrids with a probe open; Create over a module already in a SubGrid; rename then Escape, then a stock
inline edit.

## 0.1.0-dev.72: port tags carry harness cables; Connect to
A port tag joins two points without a wire between them. A tag carries **either one wire or one harness**:
whichever connects first decides; with no connection left it is free again.

**Harness through tags:** `OSC out -> harness origin -> sender tag "Bus" ... receiver tag "Bus" -> harness destination -> ADSR`.
- Drag the harness cable from an origin's harness port onto a tag: it becomes a **harness sender** (square
  pin, arrow to the right).
- Drag the harness cable from a destination's harness port onto a tag of that name (or from the receiver
  tag's pin to a destination): it becomes a **harness receiver** (arrow to the left) feeding that one
  destination. A name can have any number of receivers, each feeding one destination.
- The destination shows the origin's channels only while the whole chain is complete (origin, sender,
  receiver); its pins then make real cables from the origin's sources. Until then nothing is real. Harness
  cables are drawn origin -> sender tag and receiver tag -> destination; nothing between the tags.
- Each real cable remembers the destination it was made through (saved too), so with several receivers
  every destination draws only its own cables.
- Wires and harnesses do not mix: a wire tag ignores harness cables, a harness tag's pin takes no wire, and a
  receiver of the other kind than its name's sender is drawn red. **Join** lists only names of the tag's kind.
- Tag menu: **Disconnect Harness Cable** on a harness tag. Inspector: a **Harness** row (origin, channels,
  destination).

**Inspector, Connect to:** on an unwired or receiver tag, a dropdown of this Grid's sender tags of a kind it
can join (`Bus (harness)`, `Osc (wire)`), plus **(none)**, which gives the tag a free name ("Tag N"). Not
shown on a sender. The list is built when the panel opens.

**Removed:** the dev.69 tags on harness ports (and the rest of the dev.69 tag code). Projects saved with
dev.69 tags log them as not restored; the next save drops them.

Also fixed: a saved harness link could match a receiver tag with the same number on restore.

Still to test in Bitwig: the chain above with two receivers and two destinations; disconnect and reconnect
each link; rename the sender; Connect to; save and reopen.

## 0.1.0-dev.73: SubGrid boundary interface
A SubGrid's contents view gets an **Inputs** panel on the left edge and an **Outputs** panel on the right edge of the visible area. They stay at the edges while the patch pans and zooms.
- **Rows are the member ports themselves.** Exposing creates nothing: the SubGrid block's pin hands Bitwig the member's own port, so Bitwig makes, checks and undoes every cable. A dashed line joins each row to its port ("same port").
- **Expose:** drag a cable from a member output onto the Outputs add slot ("Expose output…"), or from a member input onto the Inputs add slot. No cable is made. The port becomes a pin on the SubGrid block, grey and hollow until something outside is wired to it.
- **Unexpose:** double-click the dashed line. The cables stay as they are. An exposure also ends when its module leaves the SubGrid.
- **Automatic rows:** ports already wired across the boundary (including harness channels) are listed after the exposed ones, marked "(auto)", in the block's pin order.
- **Rows:** coloured when connected outside the SubGrid, grey when not. A click selects the row's module and scrolls to it when it is off screen.
- **Panel controls:** a collapse button in each header, and page arrows when the rows don't fit.
- **Saving:** exposures are saved with the SubGrid (module cell, type and port id). One that is not found on reopen stays as a greyed "(not found)" row. Drag a member port onto it to bind it again, or double-click it to remove it.
- **Background:** the contents view gets its own background (#22213A), to tell it apart from the probe.
- **Block follows the wiring (audit GVP-007):** each tick, the block's boundary crossings are checked against Bitwig's real connections, so a cable made or removed in the stock view, or by Undo, updates the pins.
- **Logging:** exposing logs the module id (`JDx.iFu`). If two modules of the same type log the same id, it is a type id, not an instance id.

Easy deferred items: Connect to moved just above Wires (item 10). Test steps written (item 9, [TESTING.md](TESTING.md)). Inspector **Go to** now scrolls to a block that is off screen.

Not tested in Bitwig yet.


### dev.73 fixes after the first test
1. **Panel text kept its size at every zoom:** the panels take the font of the unzoomed scroll view, not the zoomed Grid canvas.
2. **Dashed line for inputs:** an input port is now found among the member ports the view shows. Bitwig's canvas registry only lists outputs, so inputs got no line.
3. **New rows go below:** rows and block pins keep the order in which they first appeared. A new exposure or a new automatic crossing is added at the bottom.
4. **Pin names on hover:** the probe block shows the name of the pin under the pointer, inside the block. It fades 1.5 s after the pointer stops over the pin, because there is no pointer-leave event.
5. **No explode flash when wiring an exposed pin:** when a new cable only changes whether existing pins are wired, the block repaints instead of being rebuilt.
6. **No explode flash on a view switch or rebuild:** while a SubGrid's block is not attached yet, its modules stay hidden for up to 2.5 s. If the block still hasn't come by then, the modules show.
7. **Import Preset as SubGrid lands at the click:** the block goes to the clicked cell. Before, it used the position of the copied modules, which are added below everything in the Grid.
8. **A preset keeps its Inputs/Outputs rows:** Save as Preset also writes `<name>.bwpreset.pge.json` next to the preset. It holds the interface rows, exposed and wired-across, in their order, each port found by its module's cell relative to the top-left module, plus the module type and port id. Import as SubGrid reads it, and the rows come back as exposures: grey until wired. The .bwpreset itself is unchanged. A preset moved without its side file imports with an empty interface.
9. **Import Preset as SubGrid opens a preview first:** the copied modules land in the Grid as before, but the SubGrid gets no block yet and its modules stay hidden in the probe. Its contents window opens with a bar at the top: *Preview: "name" (n modules)*, **Insert** and **Cancel**.
   - **Insert:** the block appears in the probe at the clicked cell.
   - **Cancel, or closing the window:** the copied modules are deleted in one Grid transaction (one Undo step), and the SubGrid goes.
   - **Saving:** a SubGrid still in preview is not saved with the project.
   - **Stock view:** during the preview, the copied modules are also visible in Bitwig's own Grid view, below everything else.

## 0.1.0-dev.74: fixes after the dev.73 tests
- **Panel font (second try):** the panels take their font from the widget just outside the Grid's zoom area. The scroll view used before is inside it. The log line `panel font from …` names the widget.
- **Double-click on the panels:** the click count now comes from the press itself. Bitwig picks the gesture on pointer moves, where the count is 0. Double-click on a dashed line or an exposed row unexposes it; on an automatic row it does nothing and logs why.
- **Scroll and zoom right after a window opens:** opening centring stops as soon as the user scrolls or zooms. Before, it pulled the view back for up to 3 s. The create/explode view hold also lets go during a drag or scroll.
- **Save as Preset suggests the SubGrid's name.** A cancelled dialog is ignored (Jpp.iMb()), because Bitwig still reports the suggested file on Cancel.
- **Lost Mixer channels:** Bitwig drops an unplugged channel (confirmed in the stock Grid). If a member fed only from outside loses ports when the preset copy is pruned, the save logs a warning, and the row is saved with `"reset": true`. On import it shows as "(new channel)" until wired. Wiring it brings the channel back with default settings.
- **Diagnostic for bottom-bar info (deferred item 6):** `footer probe:` log lines list the texts each new gesture offers Bitwig's bottom bar.

## 0.1.0-dev.75: fixes after the dev.74 tests
- **Panel font (third try):** the font is taken through the canvas's own display. The widget outside the window may have none, so the call failed quietly and Bitwig's last, zoomed font stayed active. The size is then set explicitly with Cairo's `setFontSize`. The log line `panel font: size …, graphics scale …, text 'Inputs' … px wide` is written whenever any of those values changes.
- **Lost Mixer channel, detected on import:** the dev.74 save logged "no member lost ports", so Bitwig drops the unplugged channel when the copy is inserted, not when the preset is saved. The preset side file now records the module's input count for each input fed from outside. On import, fewer inputs means the channel was dropped: the log explains it, and the row shows "(new channel)".
- **Double-clicks:** a second press on the same row or line within 450 ms counts as a double-click. Bitwig's own count missed some double-clicks (two presses 130 ms apart, both counted as single).
- **View switch keeps the view:** switching to the probe opens at the stock view's exact scroll and zoom, with no centring on the modules (that was the jump; log: 98694,99790 vs the stock 99218,100107), and holds the view while Bitwig settles. Switching back passes the probe's scroll and zoom to the stock view.
- **Bottom bar:** over a SubGrid block pin, the cable gesture's description gets the pin's name, for example "Create cable · Channel 2 In (aby2)". New hook `probe-pin-footer` on `Ruz.sCA(DDLeqv;)`. Bitwig's own port gestures carry no port name at hover time (footer probe log).

## 0.1.0-dev.76: panel font fixed at its root
- **Cause:** the dev.75 log shows that during the canvas paint, every widget's scale, the canvas's and those outside the window alike, is the Grid zoom times the UI scale: 0.50 to 2.50 for zoom 0.4 to 2.0 at 125 %. So no widget could give an unzoomed font, and every earlier attempt picked up the zoom.
- **Fix:** the panel font size is the theme size × canvas scale ÷ the probe view's own Grid zoom (UI scale only), set with Cairo's `setFontSize`. The same log shows that the explicit size works: the measured text width follows it exactly.

## 0.1.0-dev.77: panel font, the real cause
- **What the dev.76 log proved:** the size I set stayed at 11.3, yet the measured width of "Inputs" still followed the zoom exactly (18.7 px at zoom 0.6, 60.4 px at 2.0). Cairo's `setFontSize` is ignored: Bitwig's font object (`render_commands.Jpp`) carries its own size, fixed when Bitwig makes it from the zoomed widget scale.
- **Fix:** the panels take the face and options from Bitwig's font and ask Bitwig's own font factory (`VcC.beI(face, size, options)`) for the same face at the fixed size (theme size × UI scale, Grid zoom divided out). Fonts are cached per size. If Bitwig's font isn't laid out as expected, the log says so once and the zoomed font is used.
- **Log:** `panel font made at 11.25 …` when the fixed font is made; the `panel font:` lines should now show the same text width at every zoom.

## 0.1.0-dev.78: collapsed panels keep their ports; smoother rebuilds
- **Collapsed Inputs/Outputs panels** stay a narrow strip that still shows each port marker, the "expose" slot and the dashed lines to the member ports. Names show again when expanded. Page arrows sit side by side.
- **Make before break:** a SubGrid block that has to be rebuilt (a module added such as a port tag, a harness change, an exposure, a member deleted) used to be removed first and attached again on a later tick. In between, the block vanished and the members' cables showed. The new block is now built in the same UI step, and the old one goes only once it is in place. If Bitwig hasn't finished building the widgets, the old block stays (put back if Bitwig dropped it) and the rebuild is tried again every 50 ms, for up to 2.5 s.
- **Rebuilt widgets are still recognised:** when Bitwig rebuilds module and port widgets, members are now recognised by their Grid items, not by the old widgets. They stay hidden, their inner cables stay hidden, and cables from outside still end at the block's pins.
- **A block dropped by Bitwig** no longer shows its modules: they stay hidden while it's put back or rebuilt.
- **View switch and first open:** while a SubGrid's block isn't attached yet, the cables of its (hidden) members are hidden too, so no wires to nowhere flash up.

## 0.1.0-dev.79: fixes after the dev.78 tests
- **Module drags in the probe jumped:** Bitwig takes the grab offset at the press from the module widget's column and row. The probe sets those to view cells, but the drag then subtracted the module's Grid cell. A module already moved in the view (for example the Audio Out) jumped by the difference between the two. The offset is now paired with the grabbed module's view cell at the drag start, in both the probe and the contents view.
- **Diagnostics:** at the start of each drag, the log records the grabbed module's view cell, Grid cell, grab offset and first target, plus which drags take the insert path. A preview that snaps to one spot comes from the insert path's "nearest free Grid cell".
- **Deferred:** the bottom bar title over SubGrid and harness pins (port name as its own title, as on native ports, plus DOUBLE-DRAG Move cable).
- **Opening a SubGrid view (or any probe) without jumps:** the log showed the window painting the modules at their Grid cells at the stock scroll, then centring, then moving the members to their view cells, then centring again, over about 1.5 s. Now the editor's modules, cables and panels aren't painted until the view has settled. Meanwhile the window ticks every 40 ms rather than every 500 ms, and centring runs after the own layout, not before it. The view appears once, in place, within a few frames (at most 1.5 s). Log: `shown after N ms`.

## 0.1.0-dev.80: fixes after the dev.79 tests
- **Insert preview vanished when the mouse rested:** Bitwig sends no hover steps while the pointer is still. The probe's insert follow-up (probe view) and the "joining" window that keeps the preview module visible in a SubGrid's contents view both ran out 3 s after the last hover step. Both now stay open while the drag's mouse button is held; the 3 s only start after the drop. A preview that ends without a drop is logged.
- **Diagnostic:** each drag logs once which view it is over and which path it takes (`ViewLayout: drag … over the … view`).
- **Module drags jumped (real cause found):** in the dev.79 log, one drag's steps went alternately through the probe's move path and its insert path. Bitwig's `a_` test (the target's document differs from the payload's) flipped within a single drag, so the preview jumped between the two placements. A drag of the Grid's own modules is now always a view move, in the probe and in the contents view.
- **dev.79's grab-offset change reverted:** the dev.79 log shows that Bitwig measures the offset from the Grid cell (view cell (-3,-3), Grid cell (0,2), offset (2,4)). The dev.79 change made moved modules jump, so it's undone.
- **Bottom bar title:** over a SubGrid block pin, the bar now shows the port's own title first, as on a native port ("AUDIO IN  DRAG Create cable  DOUBLE-DRAG Move cable"). The bar takes its title from the hovered widget (`dwF.iF_`, which a port widget answers with its port name). The cable canvas and the block now answer with the hovered pin's port. The dev.75 "· name" addition to "Create cable" is gone. Harness pins: not yet.

## 0.1.0-dev.81: module drops into the probe, done again
The dev.80 log shows three symptoms with one cause: the probe tracked an insert's preview through a separate "pending" record that a 500 ms tick applied.
- **Rough preview, and a snap when the pointer rests:** the preview's view cell was stored by the tick, and that stored cell beat the live one. The preview lagged, and showed an old cell whenever Bitwig re-previewed at rest. Now each preview step puts the preview modules at the hovered cell in the same UI step as Bitwig's own preview insert, free cell or not. There's no tick and no stored offset.
- **The dropped module could not be moved afterwards:** the tick kept putting inserted modules back at their drop cell. dev.80 made that last as long as any drag was active, which made it worse. Your later moves started again at (6,0) and (7,1). Now a drop places its modules once, with a check at 150 ms and 500 ms for any module Bitwig creates late. A module that already has a cell is never touched again.
- The time-based "pending insert" (since dev.61) and its tick are removed.

## 0.1.0-dev.82: park and drag (the user's design); module moves without the first-step jump
- **Inserts into the probe (browser, preset, paste):** when the drag enters the probe, the probe picks one parking spot in the Grid, one cell right of every module (SubGrid members included) at the top row. Bitwig is given that same spot on every step, so it makes its preview insert once and keeps it; before, a new spot nearly every step made Bitwig rebuild its preview. On every mouse step the probe moves the preview, in its view only, to the hovered cell. Over a cell where a module or SubGrid block shows in the probe, the preview stays at the last free cell. On drop, the modules stay parked in the Grid (the stock view shows them at the right-hand edge) and show at the drop cell in the probe, placed once. Log: `insert drag begins …; parked at Grid cell (x,y)` and `dropped; inserted at Grid cell …`.
- **Module moves in the probe:** the move is now the drag target minus the grabbed module's cell in the view at the drag start. Three logged drags agree that Bitwig's target is already the module's new top-left (first target = start view cell each time). Both earlier formulas added the grab offset again, so a module grabbed away from its top-left jumped a cell or more on the first step.

## 0.1.0-dev.83: fixes after the dev.82 tests
- **One browser drag is one insert:** Bitwig starts a browser drag with two payload objects (20 ms apart in the dev.82 log). The second took the first one's preview module for an existing module, so it stayed at its Grid cell (the parking spot) in the view and blocked the hovered cells. A drag still under way on the Grid is now reused for a new payload object.
- **Parking spot:** the dev.82 log shows the second insert parked on the first one's cell (6,-1), so Bitwig moved modules in its Grid to make room. The spot is now taken from the Grid's modules and the view layout's records, keeps two columns of gap, is checked against every module's Grid area, and is logged (`parking spot (x,y): right of N module(s) …`).

## 0.1.0-dev.84: park and drag, done at the drop target
Bitwig asks the editor for the drop target on every pointer move and redoes its preview insert whenever that target changes. Up to dev.83 the probe passed the hovered cell through and moved the module only at the commit, so every cell change undid and redid Bitwig's preview in the Grid (the module vanished for a moment, and Bitwig made room in its own Grid). Now, in a probe view, the drop target of an insert is always the parking spot: Bitwig makes its preview once, keeps it while the pointer moves (its operations compare equal: same payload, same target, same context), and inserts there on release. The hovered cell only moves the probe's preview, against the modules and blocks the probe shows. Until the pointer has been over a free cell there is no preview and no drop, as over an occupied cell in the stock Grid.

## 0.1.0-dev.85: preview widget moved directly
Seen live in dev.84 (a Gate In dragged from the probe's module bar): the log said the preview moved to each hovered cell, but on screen it stayed at the first free cell and jumped to the drop cell on release. The view-only move reached the layout records but not the preview's widget, which is not among the editor children that the layout pass walks. Every module widget is now recorded when Bitwig lays it out, and the preview's widgets are moved (and repainted) directly on each cell change. The first placement logs `preview: N module(s), N widget(s) known, N moved to the hovered cell`.

## 0.1.0-dev.86: preview found by its widget; diagnostics
dev.85 logs: the probe never found the preview module in the Grid's module list during a browser drag (no `preview:` line), although a fourth module widget appeared. The drag's new modules are now also taken from the module widgets Bitwig lays out in that Grid. Diagnostic lines: `first free cell …` and `preview N by <class>: Grid modules a -> b, …, preview modules found n`.

## 0.1.0-dev.87: preview anchored at the hovered cell
The dev.86 log settles it: Bitwig's insert preview is a module of its own, outside the Grid's module list (the Grid keeps 3 modules during the drag), sitting at Grid cell (0,0), not at the parking spot. So the Grid is not touched while dragging, and the preview's widget is what has to move. dev.86 moved it by (hovered cell − parking spot) from its own cell, which showed it 7 cells left of the pointer. The drag's modules now go with their top-left at the hovered cell, keeping their layout among themselves.

## Parking spot's cell no longer skipped (not built yet)
dev.87 log: the preview went (7,0) -> (7,-2) -> (7,0) and never showed at (7,-1). That cell is the parking spot, and a hovered cell equal to it was taken for the parked target and left the preview where it was. Every hovered cell now moves the preview.

## Side file beside a new project (not built yet)
Live test (dev.87): on the first Save and on Save As, Bitwig writes `<name>/<name>.bwproject`, a project folder it makes from the chosen path, but the side file went to `<name>.subgrids.json` beside the chosen path, one folder up, so harness blocks and SubGrids were missing on reopen. The save task's `Heb` field is the file Bitwig really wrote (set in its run step from the project folder `wGt`); the side file now goes beside that file, and the log says so when the two differ.

## Audit fixes after dev.87 (not built yet)
From the dev.87 audit and live test (GRID-VIEW-PROBE-INDEPENDENT-SW-AUDIT-001-DEV87):
- **GVP-003.1, import Cancel deletes only the import:** before the copy, the probe lists the cell and type of every module the copy will make; only new modules matching that list become the import (others new in the Grid at that moment are left alone, logged). Cancel deletes only those modules, if still in the Grid; modules added to the preview later stay, shown again. If a delete fails, the SubGrid is kept (with its block) instead of vanishing with leftovers.
- **GVP-022, save during an import preview:** the copied modules are already in the Grid, so Bitwig saves them; the import is now saved as a SubGrid with them (logged), so a reopened project matches the saved one. Cancel afterwards is an ordinary unsaved change in the open project. *Policy choice; the alternative (preview in a detached Grid until Insert) is larger and deferred.*
- **GVP-030, Remove SubGrids with an import pending:** a pending import is left out of the bulk removal and keeps its Insert/Cancel bar (logged).
- **GVP-019, harness destination disconnect:** double-click on a destination output removes only the cables made through that destination (the rule the drawing already used); double-click on the origin still removes the whole channel.
- **GVP-027, copy gestures:** a same-Grid module drag with Bitwig's copy flag (read from the drop context, as Bitwig's own drop does) is no longer turned into a view-only move. In the probe it goes the insert way (parked, new modules shown at the drop cell); in a SubGrid contents view it goes to the contents drop.
- **GVP-028, insert ownership:** collision checks and the drawn preview now share one footprint (the drag's modules relative to their top-left, at the hovered cell), so what is checked is what is shown. After the drop, only new modules inside that footprint at the parking spot are placed; another module new in the Grid within the 500 ms is left where it is (logged). A second payload object joins a drag under way only if it is the same kind.
- **GVP-002.1, save binding:** what a save prepares is bound to the save task Bitwig starts (its start hook); a save Bitwig refused never gets a side file, and cannot pass its data to a later save. If the start is not seen, the old by-path match is used (logged).
- **GVP-023, panel geometry:** interface panels take port widgets only from their own window's editor; a closed window's widgets are forgotten.
- **GVP-024, pins:** a pin starts or takes a cable only while its block is current (not being replaced) and its port widget still is that member's endpoint.
- **GVP-025, saved records:** a bound interface row keeps its saved cell, type and port id current (a native move is saved where the module is now); a row whose endpoint left its module is looked for again. A restore reads every exposure before installing anything, and records a moved Grid key only after the whole entry is installed.
- **GVP-026, preset interface:** the interface rows written beside a preset are read when the device is captured, so both describe the same moment.
- **GVP-029, hidden panels:** panels that are not drawn (or no longer visible) take no clicks and no cable drops; over a drawn panel, cables never land on the patch underneath.
- **GVP-031, add slot:** clicking the dashed slot shows "Drag a member input/output here" in the panel for 3 s. Exposed ports have their signal colour, fainter when unwired; dashed grey is for the empty slot and not-found rows.
- **GVP-032, tick cost:** the whole-window widget counts (a diagnostic) run once a second, not every tick.

### Parking spot's cell, second fix (not built yet)

The dev.88 log still skipped one view cell per drag, always the one with the parking spot's number: parked at (7,-1), the preview went (6,-1) → (8,-1). Bitwig asks the module widget under the pointer before the editor. At that cell the widget answered with a target relative to its own module, so the editor, and park and drag with it, was never asked. Over another module's left or right edge, a widget answers "insert beside it", which would rearrange the Grid. Now, in a probe view, a module widget passes every insert drag to the editor, which answers by the cell as it does everywhere else. Moves, stock views and contents views are unchanged.

### dev.89: backlog items (not built yet)
- **Bottom bar (items 6, 7).** Bitwig's bottom bar reads a hovered gesture's title, description, click and drag texts (`dtt.e_`, `i_`, `beI`, `sCA`; the hover query made after one click gives the double-click text). The view switch, the Inputs/Outputs panels (rows, add slot, collapse, pages, Insert/Cancel), dashed same-port lines, SubGrid blocks and harness blocks now provide them. Over a harness pin or port tag, the title names it (e.g. "H1 destination output 2").
- **Expose on SubGrid (item 15).** In a SubGrid contents view, a member port's right-click menu ends with "Expose on <SubGrid>" (or "Unexpose from <SubGrid>"). Hook `port-expose-menu` wraps the widget menu build (`dwF.jTs` → `beI(dMt,DDeqv)`).
- **Row menu (item 16).** Right-click on an Inputs/Outputs row: Locate, Unexpose (cables stay) or Remove Not-Found Row.
- **Replaced modules (item 13).** Replacing a module (ADSR to AD) makes a new module at the same cell, and Bitwig moves its cables. A harness channel or port tag whose source left the Grid now follows the one output that still feeds all its targets, at the old cell. A target that left the Grid follows the new module's input at the same cell, fed by the channel's source (same port id, else the same index).
- **Not done:** item 2 (grey frame: needs a side-by-side screenshot), item 8 (Undo for probe-only changes: Bitwig's Undo holds document changes only), item 12 (a category in Bitwig's module browser), item 14 (undecided), renaming and reordering rows (item 16).
- **Grey frame (item 2).** From the user's side-by-side screenshots: the probe's margin between the window edge and the Grid is about three times the stock window's. Bitwig's own device window (`aRg`) sets no dialog style and makes its device panel fill the window (`aRC.a_/Gef(zfc)`). The probe set the Multi Bus EQ dialog style (`mum().qzt()`), which pads the content; it now does as `aRg`.
- **Grey frame, dev.89 result:** still there. The log shows the probe's device panel is exactly the size of its Grid view (1405x503), so the margin lies between the panel and the window. dev.90 logs once per probe, at first layout, each layer from the Grid view up to the window (class, offset in its parent, size) for the probe and for the stock Grid's window: `frame, probe:` and `frame, stock:`.
- **Grey frame, found (dev.91).** The dev.90 log: the probe's device panel sat at (15,15) in the dialog's content box (`doV`, 1435x533 for a 1405x503 panel), and its title bar was 39 px; in Bitwig's device window (`aRg`) the panel sits at (0,0) and the title bar is 32 px. A dialog takes its style from `Xit()`, and applying it sets the content box's padding (`egP.XnJ()`) and the title bar's (`egP.qJX()`). `aRg.Xit()` answers with the window style its device panel provides (`aCt.sCA()`, searched in the panel), else the theme's device-window style (`jm_()` → `ClS.Ml2().BCC()`); the probe answered with the plain dialog style. `ProbeWindow.Xit()` now answers as `aRg` does. The `frame,` log lines stay, to confirm: the probe's `aRC` should sit at `@0,0` and `ProbeWindow` at `@0,32`.
- **Grey frame: fixed in dev.91** (confirmed by the user).
- **Shorter hold on a view switch (dev.92).** The dev.91 log: every switch showed the probe after ~550 ms, of which ~503 ms passed before the first tick (the window timer's first run is 500 ms after opening); settling then took ~46 ms. The window now starts its 40 ms settling ticks right when it opens, so it should show within ~100 ms. Log: `shown after N ms`.
- **SubGrid pin names in the bottom bar (dev.93).** Still missing in the probe view (user report). Bitwig asks the cable canvas for the port under the pointer on every move (`SubGridPins.pick`), before the block, so the block's own hover never ran over a pin and the canvas title hook had no pin. `pick` now records the hovered pin, which feeds both the bottom bar and the name inside the block. The fade-out check is scheduled once per new pin (or every 0.5 s), since `pick` is asked many times a frame.
- **SubGrid pin colours (dev.93).** The block's pins now use their port's signal colour, as the contents view's panels do; an exposed port with nothing connected outside is drawn fainter (it was a grey ring).
- **Bottom bar over pins, second fix (dev.94).** dev.93 showed the name inside the block but not in the bar. On hover, the bar is built by `dqz.sCA(dwe,DD)`: the widget Bitwig picks under the pointer gives the title (`dsh.iF_/iG_`), and the hover gestures give the hints (`dsD`). Over a pin that widget is neither the canvas nor the block, so the title hook never applied. New hook `pin-bottom-bar` (WRAP_RETURN) puts the hovered SubGrid pin's port title and description, or a harness pin's name, in front of Bitwig's hints. The hovered port is cleared once the pointer is over the canvas but off the pins.
- **Rows of a new SubGrid stay (dev.95, deferred item 17).** The rows a new SubGrid starts with were automatic: a port wired across the boundary has a row only while that wire exists, so removing the wire removed the row. A port exposed by hand is an exposure and keeps its row, which is why it did not happen again after re-exposing. Now, when a new SubGrid's block is first built, the ports wired across its boundary become exposures, in the pins' order (top to bottom, then left to right). Their wires can be removed and the rows stay; Unexpose removes a row. A port wired across later is still an automatic row until exposed. SubGrids made before dev.95 keep their automatic rows. Log: `SubGrid interface: <name> created: N port(s) wired across its boundary are now exposed`.

## 0.1.0-dev.95: items 4, 5, 8 and audit fixes
- **Double-click on a SubGrid output pin (item 4).** The pin hands Bitwig the member's real port, and Bitwig's own double-click on a port removes every cable from it: also the hidden ones inside the SubGrid. A double-click on an output pin now removes only the cables that leave the SubGrid (one undo step, "Remove cables from <SubGrid>"); the inside ones stay. Input pins are unchanged: their one cable comes from outside. Log: `SubGrid pin: double-click on ...`.
- **Backwards drag (item 5).** Checked again in the code, nothing changed: a SubGrid input pin hands Bitwig the member's input port, so Bitwig starts the drag from that input; an origin input pin drags from a stand-in, wired on release; a module input dropped on a destination output connects the channel's source. Needs the live re-test.
- **Undo of probe-only deletes (item 8).** Exploding a SubGrid, or removing a harness or tag block (Delete, menu or Inspector), changes no Bitwig document, so Bitwig's Undo never held it. Bitwig's undo manager (`dgR`) undoes with `mEL()` and redoes with `LYs()`; its history (`diF`) names the step Undo would undo next (`wGt()`). A probe delete now remembers that step. While Bitwig's history still stands there, nothing else was done since, so Bitwig's Undo (Ctrl+Z, menu) brings the SubGrid or the harness blocks back instead of undoing a document step, and Redo deletes again. After a document change the probe step waits its turn: undoing that change brings it back into turn. Hooks (each replaces the history call inside `dgR.dvk()`, `mEL()`, `BCC()` or `LYs()`): `probe-undo-available`, `probe-undo-check`, `probe-undo`, and the same for Redo. Log: `Undo: explode SubGrid 1 (probe only; ...)`. Bitwig's Undo menu still names its own last step.
- **A cancelled move leaves modules shifted (audit).** While modules are dragged in the probe, their view cells follow the pointer. Bitwig's drag gesture clears its hover state (`dKk.sCA`) when the drag leaves the window, is cancelled or dropped where nothing takes it, and just before a drop is applied. Hook `drag-cleared` now puts the modules back at the cells they had when the drag began; a drop that is taken places them again at once, and a drag coming back in moves them from the start again. Log: `drag of N module(s) left or ended: back at their cells ...`.
- **State kept after a project closes (audit).** SubGrids, harness blocks, view cells, drag records and probe undo steps lived in static lists for the rest of the session. Bitwig disposes a project's undo manager when it closes (`dgR.byf`, hook `project-undo-disposed`); 2 s later the probe forgets the Grids that belonged to it and no longer have one (a Grid that finds a new manager is kept). Saved side files are untouched. Insert drag records are also dropped 2 s after a drag ends (they held their payload and the Grid's modules). Log: `Project closed: forgot ...`.
- **Preset save releases once (audit).** Bitwig's preset writer (`a3u`) releases the preset it writes, on success and on failure; the probe released it a second time. Now only the header and the detached copy are released (and the preset itself only if the writer never starts).

## 0.1.0-dev.96: a port wired across the boundary stays exposed (not built yet)
- **User report (dev.95):** double-clicking a dashed "same port" line in a contents view removed it, then it came back. The log: the double-click unexposed `Out`, and since `Out` still had a cable leaving the SubGrid, its row came straight back as an automatic row with the same dashed line; further double-clicks only logged "Out is automatic". No cable was removed at any point.
- A port wired across the boundary needs its row: the block's pin and the outside cable hang on it. Unexpose is now refused for such a port, from every path (double-click on the row or the dashed line, the row menu, the member port's menu). The bottom bar says "Wired across the boundary: remove the cable outside first", and so do the menu entries. An exposed port with no cable leaving the SubGrid unexposes as before.

## 0.1.0-dev.97: amber dots and scope frame (includes dev.96)

The probe's own look. Bitwig's Grid views, and the modules, cables and module browser in every view, are unchanged.

- **Probe view.** Background #121212. The Grid lines give way to a dot grid: #E0B252 at 26 %, radius 1.1 px, every 18 px at 100 % zoom (the dots follow the zoom and scroll; far out, every other dot is skipped). A "PROBE" tag (1 px amber outline, bold caps) sits at the left of the title bar.
- **SubGrid view.** A scope frame: 1 px #7FD3C4, 6 px corners, inset 36 px left and right, 52 px top and 26 px bottom in the visible area. Inside it are the dots on #121212; outside is flat #0C0C0C. On the frame's top line, 14 px from the left: a SubGrid icon, the name and "subgrid" in grey. The window title is a breadcrumb: the stock Grid window's title › the SubGrid's name ("Grid" when the stock Grid is docked).
- **Inputs/Outputs panels.** Same behaviour (collapse, pages, add slot, menus). They now sit on the frame's side lines: the port markers are on the line, the names inside the frame, on a #121212 backing; teal in place of orange, no outline.
- Not taken from the spec: value tags on probed cables and rings on probed modules. PGE has no signal probing (backlog, if wanted).
- If Bitwig's Grid lines are turned off (line opacity 0), the probe shows no dots either.

## 0.1.0-dev.98: dots on the Grid's corners; panels as before; SubGrid view in place

From the dev.97 test:
- **Dots.** One dot on each corner of the Grid's own lines (where Bitwig strokes them), one cell apart, in place of the 18 px pitch. Far out, every other corner. A dot cut by the edge of a repainted area is now completed (dev.97 showed half dots).
- **Inputs/Outputs panels.** Back to their dev.96 look (charcoal, orange outline, markers facing the patch), placed inside the scope frame.
- **Scope frame.** Margins 8 px left, right and bottom, 18 px top (was 36/52/26). The frame line takes the SubGrid block's colour (its default light blue when it has none). The label on the top line has a black backing, so the line does not run through it.
- **SubGrid view in place (item 21).** Double-clicking a SubGrid block, its "Open" menu item or the Inspector's "Open contents" now switches the probe to the SubGrid's view in the same place (docked stays docked, floating stays floating). The probe closes, and the SubGrid view opens where it was; a "‹ Back" button at the left of the title bar returns to the probe at the scroll and zoom it had. A floating window may be placed by Bitwig rather than exactly where the probe was. A contents window opened from the stock Grid (import preview) is still a separate floating window, without Back.
- **Members inside the frame.** When a SubGrid view opens, it centres on the box of its modules inside the scope frame and zooms out (to 25 % at most, never in) so that every module sits clear of the Inputs/Outputs panels.

## 0.1.0-dev.99: reorder rows by dragging; panels closer to the frame

- **Reorder (item 22).** Drag an Inputs or Outputs row up or down: the row is outlined and an orange line shows where it goes; release to drop it there. The SubGrid block's pins in the probe follow the new order, and it is saved with the project and in presets (the exposures are stored in that order). A click without moving still locates the port (now on release); a double-click still unexposes. Rows are reordered within the page shown; not-found rows and an import preview's rows do not move.
- **Gap.** The panels sit 3 px inside the frame line (was 10).

## 0.1.0-dev.100: row drag, second try

dev.99's row drag did nothing: Bitwig never sent drag events to the panel's gesture (log: each drag ended as a click, "located ..."). The held row now follows the pointer positions Bitwig keeps asking the cable canvas about while the button is down; drag events still work if they come. The log says which one moved it: `dragging <row> (pointer from pointer queries | drag events)`.
- **Closing a SubGrid view returns to the probe.** A SubGrid view opened in place, closed with its window's close button, opens the probe again in the same place (docked or floating) at the scroll and zoom it had, instead of leaving Bitwig's own Grid. Not while the project is closing, and not when a probe of that Grid is already open.

## 0.1.0-dev.101: row drop; probe returns as it was

- **Row drop.** dev.100 log: the drag arrived (`dragging ... (pointer from drag events)`) but the release still located the row. The drag state belonged to one gesture object and the release went to another (or the gesture ended first and cleared it). It is now shared: the first release or end after a drag drops the row; a click locates only when nothing was dragged. Log: `dragging ... (y ..., row at ...)`, `row dropped (release|end)`, then `moved to place ...` or `dropped where it was`.
- **Closing a SubGrid view.** The probe came back floating although it was docked (dev.100 log: "back to projected (FLOATING)"): while closing, the window has already left the dock. The placement is now the one the window last had (docked or floating), as seen while it was open.

### Known log noise: "content failed; block not shown"

At start-up the Inspector framework logs `block grid-view-probe/harness|subgrid|harness-module|subgrid-module: content failed; block not shown` with an `IllegalStateException: content returned null`, once per block. It is expected: a probe block's content is null while no SubGrid or harness is selected, and null is the framework's only way to leave a block out (its `Block` API has no condition). The blocks build as soon as one is selected (log: `Inspector: SubGrid block built for ...`). An empty widget instead would show an empty block with its header in every Device Inspector.

**Current (2026-12-21, 0.2.1, Inspector Composition Framework 0.3.0-dev.2), after a Linux report.** There are five
such blocks now, not four: `probe-selection` (dev.224, the multi-selection summary) follows the same pattern.

| Block ID | Context | Content shown only while |
|---|---|---|
| `subgrid` | DEVICE | the current probe selection is a SubGrid (`ProbeInspector.subGrid`) |
| `harness` | DEVICE | the current probe selection is a harness origin, destination or port tag (`harness`, `tagBlock` for a tag) |
| `probe-selection` | DEVICE | there is no single current selection and the multi-selection is not empty (`multiPanel`) |
| `subgrid-module` | MODULE | as `subgrid` |
| `harness-module` | MODULE | as `harness` |

- **Expected signature, exactly:** `block grid-view-probe/<one of the five IDs>: content failed; block not shown`,
  followed by `java.lang.IllegalStateException: content returned null, not a Bitwig widget` thrown at
  `bml.inspector.internal.Panels` (createBlock's fill). It comes in two batches: the three DEVICE blocks the first
  time a Device Inspector is built, the two MODULE blocks the first time a module Inspector is built. Seen the same on
  Windows (2026-12-21 log and the previous run: exactly these five, then `Inspector: SubGrid block built for
  SubGrid 1`) and on Linux x64 (Xvfb); not platform-specific.
- **Why it can't be silenced here:** framework 0.3.0-dev.2's `Block` has only `in`, `top`, `bottom` and `content`;
  there is no whole-block condition. `Rows.when` hides rows inside a block, not its header. Returning null takes the
  framework's failure path, which builds no block (the intended omission). No empty widget (it would leave a header),
  no log filter, no exception suppression, no edits to the framework.
- **What the log can't tell:** the framework reports each key (`content-<mod>/<block>/<context>`) once per process,
  so after the first expected null, a later real failure of the same block in the same context is not logged. Check
  the UI instead (TESTING.md test 150). Any other exception, or this message for another block ID, is not expected.
- **Not expected, report it:** a selected SubGrid, harness block, tag or multi-selection with no usable panel; a
  blank Inspector after deselection (`ProbeInspector.built` hides Bitwig's DEVICE and MODULE widgets only while a
  probe item is the current selection); an exception other than the null-widget one.
- Upstream: an opt-in whole-block condition in the framework would remove the messages; see the proposal kept apart
  from this repo. If a newer framework adds one, the five conditions above move there, keeping single before multi.

## 0.1.0-dev.102: Routing in the module menu (backlog item 12)

- The Grid's module menu has a new category, **Routing**, after Logic. Its row shows three tiles in the style of Bitwig's own (name on top, a picture of the module below): **Harness origin**, **Harness destination** and **Port tag**. The pictures are drawn by the probe's own block paint, as a block looks when just placed.
- Drag a tile onto the Grid: a dashed outline shows the cell, and on release the block is placed there. In a probe at once; over Bitwig's own Grid view, in the probe at that cell (the probe opens docked if none shows the Grid), as the right-click menu's "(in probe)" items. Released anywhere else: nothing happens. Not in a SubGrid's contents view.
- How it hooks in: `Tln.Gef` (the category names) gets the new name once (ENTRY of `Tln.IKw`, which makes the tabs); after `Tln.fBD` fills the row from Bitwig's catalog (empty for this category), the probe puts its tiles there (BEFORE_RETURN).
- Note: Bitwig keeps the chosen category in the Grid's view state, so a project saved with Routing open reopens on it; without the probe, that category's row is simply empty.

## 0.1.0-dev.103: Routing row filled

dev.102: the tab showed but its row stayed empty, and the log had nothing from the row fill: Bitwig did not refill the row (`Tln.fBD`) for a category with no catalog modules. The tiles are now added when the tab is chosen (`Tln.beI(String)`, before return), and again after Bitwig's own refill at the end of that event. Log: `Module menu: category "..." chosen`, `row refilled for "..."`, `Routing tiles added (...)`.

## 0.1.0-dev.104: Routing tiles get a size

dev.103 log: the Routing row was filled (`Routing tiles added (row refill)`), and nothing showed. The row lays its children out by their size hints (`nk_` preferred, `mM_` minimum); a plain widget's preferred size is its current size, 0 x 0 for a new one. The tiles now report their size there and are sized when made. (Also seen: Bitwig's `Tln.beI(String)` gets the category being left, not the one chosen; the row refill reads the right one.)

## 0.1.0-dev.105: Routing tiles drawn; drops in the probe

dev.104: dragging the tiles worked but they were invisible, with no paint error in the log. The preview no longer moves the paint origin (`ijY.MgQ(x,y)` was assumed to be a translate, unverified); offsets are passed to `Harnesses.paintPreview` instead. The tile text uses the fixed-size panel font, as the Back button. The first paint is logged (`Module menu: tile painted (name, w x h px)`), to tell a paint that never runs from one that draws nothing visible.
Also from the dev.104 log: drops in the probe were taken as drops on Bitwig's own Grid view (found first, behind the probe), at cells such as (-2,-3). The drop lookup now tries the probe's editor first.

## 0.1.0-dev.106: Routing tiles set up

dev.105 log: no `tile painted` line, so Bitwig never asked the tiles to draw. Widgets have a set-up step (`I_()`, on the base object class `ytz`; `ao_()` checks it), which Bitwig runs on each of its own tiles right after making them (`Vv.beI(uU)`). The probe's title-bar widgets get it from the window being built; tiles added to a live row did not, so they were laid out and draggable but never painted. The tiles now run it, as Bitwig's do (and `fBD(true)`, as Bitwig's).
Drops in the probe (dev.105 log) now land "in the probe".

## 0.1.0-dev.107: Routing tiles painted; drop outline

dev.106: still invisible, still no `tile painted`. A widget's paint (`dwF.sCA(ijY)`) draws the background (`a_`), then the content (`beI(ijY)`, when `iP_()`), and calls `Gef(ijY)` only when `iD_()` is true, which it is not by default: the tiles drew in `Gef`. They now draw in `beI(ijY)`.
The dashed drop outline did not show while dragging: the repaint looked for the cable canvas among the editor's children, but the canvas holds the editor. It now repaints the editor's enclosing canvas (`Harnesses.repaint`).

## 0.1.0-dev.108: Routing tiles as Bitwig's

dev.107 showed the tiles and the drop outline. Per the user: the pictures were too big, the names belong below the picture (as Bitwig's tiles), and the drop outline covered three cells. Pictures now at about 58 px wide (as Bitwig's one-cell modules), names below, and a one-cell outline.

## 0.1.0-dev.109: Routing tiles placed as Bitwig's

From the dev.108 screenshots, beside Bitwig's Pitch row: pictures still too big, and pictures and names sat higher than Bitwig's. Pictures now about 46 px wide; every tile one height (about 120 px), pictures from 32 px below the row top and the names on one baseline near the bottom, as Bitwig's; Bitwig's 16 px gap before the first tile.
Harness origin missing when the row first showed: the first-paint log line formatted the tile's size (a long) with `%.0f` and threw, so the first tile's first paint was lost (`IllegalFormatConversionException` in the log). Fixed.

## 0.1.0-dev.110: Routing tiles fine-tuned

Side by side with Bitwig's Pitch tiles (dev.109): names 3 px lower and a little greyer, pictures about 46 px wide, and tiles 114 px high: at 120 they were taller than the menu row, so the menu, and the canvas below it, grew a few pixels while Routing was chosen.

## 0.1.0-dev.111: square harness pictures

Per the user (dev.110): the harness pictures were small and not square. Origin and destination are now drawn square (a one-cell block, as Bitwig's one-cell pictures), at about 47 px, the size of Bitwig's Pitch picture. The port tag keeps its tag shape.

## 0.1.0-dev.112: harness icon; no outline

Per the user (dev.111): origin and destination blocks get an icon in the middle, three pins whose lines join into one thick harness line, pointing to the harness port on an origin and mirrored on a destination, in the harness colour (grey while a destination is unlinked). The coloured outline of both is gone; the selection outline stays. The Routing menu pictures match.

## 0.1.0-dev.113: harness icon spacing

Per the user: the icon's three circles further apart (8.5 units between centres, was 6.5).

## 0.1.0-dev.114: harness icon spacing 10.5

Per the user: the icon's circles 10.5 units apart (dev.113: 8.5).

## 0.1.0-dev.115: destination pins in their port colour

Per the user: the ring around a destination's (and a receiver tag's) output pin was always amber until a real cable left it. It now follows the port colour scheme: the ring in the channel's colour, and the centre dot filled once a cable leaves the pin (as Bitwig marks connected ports).

## 0.1.0-dev.116: Connect to menu; harness cable snaps; blocks grow later (deferred items 23–25)

- **Item 23, Connect to:** a port tag's right-click menu has a **Connect to** submenu. A sender (or an unwired tag) lists the module outputs that can feed it; a receiver (or an unwired tag whose name already has a sender) lists the module inputs it can feed. The same connections as dragging a wire (an unwired tag becomes a sender or a receiver). Ports already connected through the tag are left out. Not on tags that carry a harness.
- **Item 24, harness cable snaps:** while dragging a harness cable over a block that takes it, the cable's end snaps to that block's harness port. The snap uses the same test as the drop, so where it snaps, releasing connects.
- **Item 25, blocks grow later:** an origin shows its pins plus one empty row for the next wire, and the block height left 19 units below the last row, so one wire already made two cells. Now 13: one wire stays one cell, the second wire makes it two.

## 0.1.0-dev.117: double-click on every probe pin

dev.116 report: a double-click on a port tag's pin did not delete its wire. The log showed each click of the double-click starting the "drag from an origin input" gesture: the double-click test used Bitwig's click count, which misses double-clicks (as found for the panel rows in dev.75), here because the first click starts a drag. Per the user, the wire gestures were checked on every kind of probe pin:

- **One click counter for all pins:** harness origin and destination pins, port tags and SubGrid pins now count a second press on the same pin within 450 ms as a double-click, as the panel rows do.
- **Sender tag:** a double-click on its pin removes its wire in and the real cables its receivers make from that source (an origin removes the cables made through it, the same rule). A receiver removes its own cables, as before.
- **Harness ports:** a double-click on a harness port, or on a harness tag's pin, removes its harness cable (real cables stay as ordinary cables, as Disconnect Harness Cable). Before, it did nothing.
- **Harness cable drop:** the release reads the gesture that was dragged (the dev.101 lesson: the release can come to another gesture object).

| Gesture | Harness pins | Wire tags | Harness ports, harness tags | SubGrid pins |
|---|---|---|---|---|
| Snap while dragging a wire | yes | yes | (harness cable, dev.116) | yes |
| Drag backwards | yes | yes | n/a | yes |
| Double-click deletes | dev.117 | dev.117 | dev.117 | dev.117 |

## 0.1.0-dev.118: double-clicks counted on real presses

dev.117 broke connecting: every new wire into an origin, and every harness cable, was removed again 5–60 ms later as a "double-click" (log: `H1 channel 1 <- ZFS.Signal Out` then `double-click on H1 input 1`; `harness cable H1 -> destination #1` then `double-click on the harness port of H1`). Its counter took the press queries Bitwig sends on hover and after a drag (with a click count of 1) for presses.
Now only real presses count: every real press reaches its gesture's press event (a hook on `dtt.beI(dLf)`; Bitwig's cable gestures keep that one), and the pin is the one picked for that press. The harness port counts in its own drag's press event; a double-click there cancels the drag. Bitwig's own count still blocks Bitwig's own double-click on the stand-in or source port, as before dev.117. What a double-click removes is unchanged from dev.117.

## 0.1.0-dev.119: drag loop in SubGrid view

dev.118 log: dragging a Gain dB module in a SubGrid contents view logged "drag ... left or ended: back at their cells" 30,667 times: the put-back did not take in that view, so it ran again on every call, making the drag glitchy. When it does not take, it now stops for that drag (logged once). Open: a harness cannot be added in a SubGrid contents view (the Routing drop and the right-click menu skip that view; to decide how harness blocks belong to a SubGrid).

## 0.1.0-dev.120: harness blocks in a SubGrid view

Per the user: a harness inside a SubGrid works exactly as in the probe view; real cables go into the Grid only once a point-to-point connection is made (as everywhere: a channel's real cables are made when its destination output is wired).
- Each harness block and port tag belongs to one view: the probe view, or the contents view of one SubGrid (saved in the side file as `"subgrid": <number>`; older files load into the probe view). Each view shows only its own blocks; a block of a SubGrid that is exploded or removed shows in the probe view.
- In a SubGrid's contents view, the right-click menu offers Place Harness Origin/Destination and Add Port Tag, and the Routing tiles drop there; the probe's tick attaches and tends the blocks there as in the probe view.
- Per the user, everything connects only within its own view: wires and harness cables already could only reach blocks and ports in the view they start in, and port tag names now link only tags of the same view (sender, receivers, Join, Connect to and the Inspector's lists). The same name can be used separately in the probe view and in each SubGrid's view. A port in a SubGrid cannot be connected to one in the probe view, and the other way round.

## 0.1.0-dev.121: blocks inside a SubGrid do not expose its ports

dev.120 report: wiring a member's output into a port tag placed in the SubGrid's own view exposed that output on the SubGrid (log: "Envelope Out is automatic (wired across the boundary)"). Since dev.61 every harness channel counted as crossing the boundary, because harness blocks were always outside every SubGrid. A block placed in a SubGrid's own view (dev.120) is inside it: its channels no longer count as crossing, for the automatic rows and for the block's pins. Blocks in the probe view still do.

## 0.1.0-dev.122: exposed through a tag: the line starts at the tag

dev.121 report: dragging from a receiver port tag onto the Outputs panel exposed the port it passes on (right), but the dashed line went from the module's port, not from the tag. The exposure now remembers the receiver tag (or destination output) the drag came from (`via`, saved with the project as `"via": "tag"|"destination", "viaNumber": n`), and the dashed line starts at that block's pin while it is in the view and still passes on that port; otherwise at the module's port, as before. Rows exposed before dev.122 keep their line from the module's port (expose again through the tag to change it).

## 0.1.0-dev.123: exposed through a tag, second try

dev.122 report: the line still went from the module's port; the log had no "exposed through", so the drag's tag was lost before the drop. Likely cause: while a cable is dragged, the probe skips its pin pick only if the pointer moved in the last 250 ms; a pause over the panel ran the pick again, which found no pin and forgot the tag. A drag now counts as under way from its first move until its release (or the next press). Also, the tag in the report had no wire of its own (an unwired tag sharing the sender's name): exposing through it now makes it that name's receiver, so it passes the port on. When an exposure comes without a tag, the log says what was picked last.

## 0.1.0-dev.124: a receiver feeding an Outputs row stays a receiver (confirmed)

dev.123 log: exposing through the tag worked ("exposed through tag Tag 1 (receiver)"), then 0.4 s later the tag was "not wired" again and the line went back to the module's port. The tick unwires a receiver tag with no real cable leaving it; one that passes its port on to an Outputs row has none. A receiver tag now also counts as wired while a SubGrid row is exposed through it; unexposing the row lets it go back to unwired (if no cable leaves it).

## 0.1.0-dev.125: port tags: no rename on placing; centred in the cell

- A new port tag no longer opens its name field when placed (it is selected only); rename it from its right-click menu (Rename Port Tag…).
- A port tag sits in the middle of its Grid cell (as the centre of a one-cell module), not at the top. Its pin, hits and cables follow; harness origin and destination blocks still start at the top of their cell. Saved positions are cells, so existing tags move down by themselves.

## 0.1.0-dev.126: a new port tag is centred at once (confirmed)

dev.125 report: a placed tag showed at the top of its cell until it was dragged. Bitwig's Grid editor lays its children out at the top-left of their cell (`Lpf.iL_`, through the final `dwF.sCA(long, long)`) after the probe placed the tag. A new hook (`tag-centre-after-layout`, Lpf `iL_()V` BEFORE_RETURN) moves port tags back to the middle of their cell after every such layout. Hooks: 61.

## 0.1.0-dev.127: Open SubGrid hidden when open; renaming rows

- Backlog: item 14 dropped (the view is docked); items 23–25 confirmed.
- **Open SubGrid** (selection menu), **Open** on the SubGrid block's menu and the Inspector's **Open contents** are not offered while a probe window shows that SubGrid's view.
- **Item 16, renaming rows:** right-click an exposed row in the Inputs or Outputs panel, **Rename Row...** (Bitwig's inline name field over the row). The name shows on the row and on the SubGrid block's pin label; an empty name, or **Reset Name**, goes back to the port's name. Saved with the project and in a SubGrid preset's side file (`"name"`). Automatic rows (wired across the boundary, not exposed) have no own name: expose them first. The bottom bar still shows the member port's own title.

## 0.1.0-dev.128: saved data after changes outside the probe (items 18 and 19)

Bitwig gives a Grid module no identity the probe can read (its module id is its type's: two ADSRs share it), and the probe never writes into the Grid document, so saved data still finds a module by cell and type. What is new:
- **A module list in the side files.** The project side file (each Grid entry, `"modules"`) and a SubGrid preset's `.pge.json` (`"modules"`, cells from the same anchor as the rows) keep the modules they were saved with (cell, type).
- **Matching when the Grid changed** (`GridMatch`): saved cells are mapped to where the modules are now, in order: same cell and type (unchanged); the only lost module of a type and the only new one of that type (moved); the rest by the offset most moved modules share (moved together). The rest are not found, as before. This applies to SubGrid members, exposed rows and harness/tag endpoints in the project, and to a preset's rows on import. The log says what changed: `changed since saved (N modules then): M moved and found again, K not found`.
- **Preset changed outside the probe:** its rows that are still not found read `(not found: preset changed)`. A not-found row's right-click menu now offers **Keep Matching Rows (remove all not found)**, **Rebuild Interface From Crossing Wires** and **Clear Interface** (besides Remove Not-Found Row).
- Side files saved before dev.128 have no module list: they work as before (a log line says a change cannot be noticed for a preset).
- Differs from the sketch: step 3 matches by the shared offset of the other moved modules, not by wiring (wiring would need each module's cables in the side file; the offset covers a group of modules moved together).

## 0.1.0-dev.129: double-click a SubGrid block opens its view again

Item 21 (confirmed in dev.101) had stopped working: the dev.128 log shows the clicks selecting the block, never opening it. Bitwig asks the block for its gesture while the pointer hovers (clicks 0) and keeps that answer for the press, so the press method rarely sees clicks >= 2 (the cause of the harness pin bug fixed in dev.118). The block's Move gesture now counts real presses: a double-click on the body opens the SubGrid's view in place (not when it is already open), on the title strip it renames. Log: `SubGrid block: double-click on …`.

## 0.1.0-dev.130: modulator diagnostic for SubGrid presets (logging only)

Follows the jar study in PGE-SPIKE ("device modulators and SubGrid presets"). Nothing changes in behaviour: the probe only reads and logs. Each log entry starts `Modulators (…)` and lists the device's modulators, their sources and each routing (target module type and cell, parameter id, amount, `[member]` when the target is a SubGrid member), then counts.
- **Save as Preset:** three entries: `save: live device` (the project's device), `save: preset copy before pruning` and `save: preset copy after pruning (what the preset holds)`.
- **Import:** `import: preset device` (the device built from the preset, before its modules are copied).
Questions it answers: does a saved preset keep modulators that only drove non-members, routed to nothing (or removed)? Which routings reach SubGrid members, and how are their targets named?

## 0.1.0-dev.131: modulator diagnostic reads each modulator (logging only)

dev.130 result (test 126, an LFO preset): the live device lists its modulation sources at device level (8; the LFO routes to ADSR Attack, a member, amount 0.56, and to Gain - dB outside the SubGrid); a modulator slot (`QFr`) is a grid element, not a device. The preset copy kept both modulators before and after pruning, but listed 0 sources: the device-level list is empty in a detached copy. dev.131 also reads each slot's modulator (`QFr.MvA()`, an `Mmq`) and its own source atoms (`QNo.beI(aoy.class)`), in the live device and in the copy, and logs an unresolved routing's target reference. Still logging only.

## 0.1.0-dev.132: no flicker when dragging modules in the probe view; module sources in the modulator diagnostic

dev.131 report: dragging modules in the probe view was glitchy; the log had 4,300 lines "drag of 1 module(s) left or ended: back at their cells" (3,800 in one second). Bitwig clears a drag's hover state (`dKk.sCA`, the dev.95 hook) many times a second during some drags. Each call put the dragged modules back at their start (the put-back took, so dev.119's stop did not apply), and the next hover step moved them to the pointer again: they flickered between the two. Now a clear only schedules one check, which puts the modules back once the drag has had no hover step for 250 ms (a drag that was cancelled or left the window). A drag still under way is left alone; a drop places the modules as before. The clean-up task the hook scheduled on every call is scheduled once per check. A drag held still for more than 250 ms while Bitwig keeps clearing may show its modules at the start until the pointer moves again.

**Modulator diagnostic (dev.132, logging only):** the dev.131 run "LFO only" (a SubGrid holding just a Grid LFO module, routed to ADSR Attack and Gain - dB outside it) showed the LFO's routings in the live device-level list only; in the detached preset copy that list is empty and modules were not searched. Each module of the device's Grid is now searched for modulation sources with Bitwig's own object search (`m1k.Gef(module, aoy.class, null)`, as the import finds the Grid), in the live device and in the copy: entries `module <type> at x,y [member] / source …`.

## 0.1.0-dev.133: dragging in the probe view, second try

dev.132 report: still glitches when dragging. The flood was gone (6 lines instead of 4,300), but each "left or ended" line came about 260 ms after the last pointer step: a pause mid-drag passed dev.132's 250 ms quiet rule, and the modules went back to their start. The jar shows the clear (`dKk.sCA`) is called by two drag events only: **drag left / cancelled** (`dKk.beI(dKV)`, which during this drag fired constantly although the drag went on) and **drop** (`dKk.beI(dKY)`, clear then apply). Now:
- a **drop** puts a view move back at once, before a taken drop places it (as before dev.132), through a new hook on `dKk.beI(dKY)`;
- **drag over** (`dKk.beI(dKW)`, every pointer step) counts as activity, through a new hook, so a drag that keeps sending events is alive;
- a drag that ended out of the window goes back after 1.5 s without events (was 250 ms);
- diagnostic: one log line per session if drag-over events keep coming while the pointer is still (`drag-over events continue while the view move has no new step`). Hooks: 63.

**Accepted limitation (2026-12-18):** a device modulator (or a Grid module's modulation output) cannot be routed to a parameter of a module shown inside a SubGrid view; the user is fine with that. Routing to a member still works in Bitwig's own (stock) Grid view, where members are ordinary modules.

## 0.1.0-dev.134: inserts from the module bar, and drags stop at the bar

dev.133 report: Gate In would not drop from the top menu (4 tries), and dragged modules were drawn over the module bar.
- **Inserts:** until Bitwig's preview module exists, the probe guessed a 4x3 footprint; a 1x1 Gate In over a free cell was refused because the guessed block reached the ADSR or Audio Out next to it ("view cell (0,-4) shows ADSR; no preview yet"). The guess is now the pointer's cell only (1x1); once the preview exists its real footprint is used, as before.
- **Park and drag, all the way:** the Grid spot is fixed when the drag begins, so a drag that starts over modules in the view no longer waits for a free cell: its preview shows at the nearest free view cell (within 12 cells) and it can be dropped there. Log: "preview at the nearest free cell (x,y)".
- **Top edge:** module moves and insert previews in the probe view keep the modules' top at or below the first row under the module bar (`Tln`, found in the Grid view) or the scroll view's top, whichever is lower. Pointing above it keeps them on that row. Logged once per view: "dragged modules stay at view row N or below (...)". The left, right and bottom edges are unchanged.

## 0.1.0-dev.135: an insert's preview stays when the pointer rests in a SubGrid view; SubGrid colour in its view

dev.134 report: in a SubGrid view, stopping during a drag made the preview disappear. In a SubGrid view an insert's preview module is shown only while its "join window" is open. That window closes 3 s after the last sign that the drag is still held, and the only sign was Bitwig's drop-target query, which comes only when the pointer moves (the dev.80 fallback, a display with an active gesture, did not hold for these drags). The drag-over events hooked in dev.133 keep coming while the pointer rests, so they now count as "the drag is held" too. The "insert preview ended without a drop" line now says how long ago the last drag-over event was.

**SubGrid colour in its view (user request):** the Inputs and Outputs panels (outline, header, "Inputs"/"Outputs", chevrons, pager arrows, the row-drag marks) and the imported-preset bar (outline, Insert button) were always orange; they now use the SubGrid's colour, as its frame line already did: the colour picked in the Inspector, or the frame's default light blue (#8FC2DE) when none is picked. The SubGrid's name on the frame's top line is in that colour too (was light grey); "subgrid" next to it stays muted grey.

## 0.1.0-dev.136: an insert's preview stays when the pointer rests in a SubGrid view, second try

dev.135 report: test 131 (SubGrid colour) works; test 130 still failed, the preview disappeared during a pause. The new log line says why: "insert preview ended without a drop (last drag-over event 3397 ms ago)". Bitwig sends no drag events at all while the pointer rests (the dev.133 note that they "continue" came from small moves within one cell), so no event can tell that the drag is still held. Bitwig's own preview module can: it stays in the Grid while the drag is held and is taken out when the drag is cancelled. The join window now stays open while that preview module is in the Grid and not yet dropped, for at most 60 s. A cancelled drag still closes it 3 s after Bitwig takes the preview out.

## 0.1.0-dev.137: park and drag in SubGrid views

dev.136 report: the preview still vanished when the pointer rested in a SubGrid view, only for modules dragged in from the module bar; in the probe view it works. The difference: the probe view parks the insert (dev.84: Bitwig's preview stays at one Grid cell for the whole drag and the probe moves only its picture), while a SubGrid view gave Bitwig the hovered cell at every step, so Bitwig's own preview followed the pointer. The user chose park and drag for SubGrid views too (a logging-only diagnostic was offered first and set aside):
- an insert in a SubGrid view (module bar, browser, preset, copy) parks right of every module in the Grid, as in the probe view; its preview is shown at the hovered cell in the SubGrid view only;
- collisions in a SubGrid view count only that SubGrid's members (the other modules are not in the view), and no SubGrid blocks;
- the preview is shown in the SubGrid view while the drag is under way (it is not a member yet);
- on the drop, the module goes into the Grid at the parking spot, shows in the view where it was dropped, and joins the SubGrid (the existing join step, each tick until it is there);
- a module widget under the pointer passes the drop to the editor, as in the probe view (it would answer "insert beside me" and rearrange the Grid);
- the dev.134 rules apply: preview at once, at the nearest free cell over members; stops at the top line.
Moves of members in a SubGrid view are unchanged. If park and drag fails there, the old path is used and logged ("park and drag failed in the contents view").

The dev.137 diagnostic code (preview-state lines and drag-clear lines) is kept; with park and drag the preview lines only show for the old path.

### Kept from the dev.137 draft: diagnostic for the vanishing preview

dev.136 report: the preview still vanishes when the pointer rests, only for modules dragged in from the module bar (moving a placed module is fine). The dev.136 log has no "insert preview ended without a drop" line: the join window stayed open, so the probe did not stop showing the preview that way. A placed module is a SubGrid member and always shown; an insert is Bitwig's temporary preview module, shown in the contents view only through the join window, so the cause is on that path but not yet known. Logging only:
- each tick while an insert is under way in a SubGrid view, one line whenever its state changes: "SubGrid view insert: preview [module: Grid (x,y), view (x,y), widget at (x,y), shown true/false]", or "none (Bitwig has no preview module in the Grid)";
- Bitwig's drag-clear events (drag left / drop), at most one line per 500 ms.

## 0.3.0: SubGrid and Harness panels in Bitwig's Inspector from the first click

- The problem (since 0.2.0): the SubGrid and Harness panels appeared in Bitwig's Inspector only after Bitwig had
  shown the Grid device once (a click on the device or on empty Grid space).
- Why: those panels are blocks on Bitwig's Device panel (Inspector framework), and Bitwig builds a Device panel only
  for the device's Inspector object (lCP). That object is the target of the track's device selection
  (".../owned_main_tracks#N/display_settings(display …)/device_selection"), made by Bitwig when a device is selected
  there; it is shared and follows the selected device.
- Fixed (dev.15–17): opening the probe selects its Grid device in its track, as a click on the device does
  (Eoh.beI(List.of(device)); Bitwig makes the object). Selecting another device in Bitwig deselects the probe's
  block at once (checked in Bitwig's Inspector rebuild, and on the probe's tick) and Bitwig's Inspector shows that
  device; selecting a probe block selects the Grid device again. User-confirmed, with the Arpeggiator.
- Not adopted (dev.1–14, all removed): an own Inspector column in the probe window (two Inspectors; user: one
  only), switching Bitwig's Inspector off, an own panel without a target (Bitwig refuses it), a block built on a
  borrowed panel with a text fallback, and selecting into the Grid editor's module selection (the wrong selection).
  A dev.13 test build put the outer device into its remote controls editor selection; dev.15 found it already empty.
- Regression found in the first 0.3.0 build (user: in a SubGrid view the Inspector did not follow native module
  selections; skips while dragging): a dev.5 check (a SubGrid's own members selected in Bitwig were the probe's own
  doing, from dev.4's members-as-selection, removed in dev.8) was left in. In a SubGrid view every module is a
  member, so a module selection never ended the view's SubGrid context: the Inspector kept building the SubGrid
  block on the module panel, about 40 times in 0.2 s during a drag (log). Removed; as 0.2.1 again.
- Also in 0.3.0: a harness re-routed through port tags keeps its cables (0.2.2-dev.1).
- Requires Framework: Inspector 0.3.0-dev.2 or later (unchanged).

## 0.3.0-dev.17: no delay before another device's Inspector

- dev.16 confirmed (user: "it works"; log: "deselected (another device selected in Bitwig)"), but with a delay: the
  check ran on the probe's 500 ms tick.
- dev.17: also checked in the Inspector rebuild Bitwig makes at once when another device is selected; the probe builds
  Bitwig's panel as it is and drops its block selection right after (the tick check stays as a backup).

## 0.3.0-dev.16: another device selected in Bitwig ends the probe's block selection

- dev.15 confirmed (user: "it worked"; log: "Grid device "Poly Grid" selected in its track (as a click); Bitwig made
  its Inspector object …" with another device selected before; with the Grid device already selected, its existing
  object was found and used). The Inspector object is the TRACK's (device_selection/selection_properties): shared,
  it follows whichever device is selected.
- User: selecting the Arpeggiator with the probe open does not show its Inspector until the probe closes. Log: a
  harness stayed selected in the probe, so the probe kept setting the Inspector back to the Grid while Bitwig moved
  it to the Arpeggiator.
- dev.16, as the OG Grid: when the track's device selection holds devices but not this Grid's (read from its items,
  Muq.CMT), the probe drops its block selection (and a multi-selection in its editors), logged "deselected (another
  device selected in Bitwig)", and leaves the Inspector to Bitwig. Selecting a probe block then selects the Grid's
  device in its track again (as a click on a module in the OG Grid). "Already selected" now reads the selection's
  items, not the shared object.
- The framework's "content returned null" at a panel build stays: it is how a block is left out (see above).

## 0.3.0-dev.15: the Grid device selected in its track when the probe opens

- dev.14 (user: "nothing … would it be simpler to select the actual grid device once we … open the grid?"); log:
  the exact selection's owner is the Grid patch (nWI), not a device, and after the user's click the Inspector object
  Bitwig shows (lCP) is under the TRACK's device selection (".../owned_main_tracks#0/display_settings(display …)/
  device_selection/selection_properties"). dev.11–14 aimed at the Grid editor's module selection: wrong one; removed.
- dev.15: when the probe opens (its first tick), and again on a probe block click if still needed, the Grid's device
  is put in its track's device selection (Eoh.beI(List.of(device)), as a click on the device), unless Bitwig already
  shows that device's Inspector object; Bitwig makes lCP. Visible: the device becomes its track's selected device.
  Logged "Grid device … selected in its track (as a click); Bitwig made its Inspector object …".
- dev.13 leftover: the outer device's remote_controls_editor_selection is emptied once if it holds exactly one item
  (dev.14 could not read it: its list is null when empty).

## 0.3.0-dev.14: the exact Grid selection; dev.13's change undone

- dev.13 log: the device found by walking up from the Grid is the outer instrument device (devices#0, "Poly Grid");
  "two levels below" matched its remote_controls_editor_selection, and the probe put the device into it (a view
  setting, empty before; not what was meant). Bitwig made nothing. lCP lives deeper: ".../devices#0/device_contents/
  child_components#7/display_settings(display …)/selection".
- dev.14: only a selection with exactly that full name ("…/child_components#N/display_settings(…)/selection"),
  only if there is exactly one; the item put in it is its own owner (child_components#N), if that is a device (sgH,
  what Bitwig's Grid kind accepts). Otherwise nothing is changed and the matches are logged.
- dev.13's change undone once: the outer device's remote_controls_editor_selection is emptied again if it holds
  exactly that device. Logged "dev.13's change undone".

## 0.3.0-dev.13: the Grid device's selection found by structure

- dev.12 log: "no selection in this Grid device's display settings (Poly Grid/display_settings(…)": the device prints
  as its name, not its path, so the path match never matched. Bitwig was not asked.
- dev.13: the selection whose parent's parent is the Grid device; if none, the selections seen are logged.

## 0.3.0-dev.12: dev.11's selection lookup fixed

- dev.11 (user: didn't work); log: two probe bugs, Bitwig was never asked. The first selection found under the Grid
  device was an auxiliary device's (".../auxiliary_devices#33/.../panel_editor_display_settings(…)/panel_item_selection"),
  and its size read failed (-1: edx() is declared in Muq, looked up on Eoh).
- dev.12: only "<Grid device>/display_settings(display …)/selection", one level below the device; size read from Muq;
  an unreadable size is logged and left alone.

## 0.3.0-dev.11: Bitwig makes the Grid's Inspector object, as a device click

- dev.10 (user: "it was only text"); log: before the first click on the Grid device the pane shows nothing, so there
  is no Device panel to build the blocks on. Afterwards everything works: the Inspector is set to the Grid device's
  Inspector object (lCP, one per Grid device) and the framework adds the probe's blocks to that Device panel.
- Found in Bitwig's code how lCP is made: it is the target of the selection object in the Grid device's display
  settings (Eoh, ".../child_components#N/display_settings(display …)/selection"). When that selection changes it
  recomputes its target (Eoh.cHh): with items, their kind makes one; for a Grid device (sgH) the kind TDZ makes lCP
  (TDZ.sCA → lCP.beI(selection, …)); with no items, none (why an empty selection made nothing in dev.3). A click on
  the Grid device puts the device in that selection.
- dev.11 (user: "we just need to tell bitwig there is a grid lcp"): the first time a probe block is selected and lCP
  does not exist, the probe puts the Grid device in that selection (Eoh.beI(List.of(device)), as the click does),
  only if it is empty, once per selection; Bitwig makes lCP itself; the Inspector is set to it. Logged "Bitwig made
  the Grid's Inspector object (as a device click)". The off-screen panel idea (written, not built) was dropped.
- To check: whether that selection (and lCP) is saved with the project (as after a device click today).

## 0.3.0-dev.10: the real blocks in Bitwig's Inspector pane

- dev.9 (user, screenshots): the custom text shows in Bitwig's own Inspector pane on the first click, for a harness
  and a SubGrid, without the device object; the Inspector button still shows and hides the pane. The pane shrank to
  the text's width.
- dev.10: the real Harness, SubGrid or Selection block, built on the panel Bitwig built in the pane (a fully set-up
  Inspector panel, e.g. the channel-selection panel R3m), as the framework builds its blocks; put in the pane's body
  slot. The group is marked as Bitwig marks a built panel (fBD(true)) and set to fill the width. Fallback: dev.9's
  text lines. Logged "Inspector: <title> shown in Bitwig's Inspector pane (…)".

## 0.3.0-dev.9: test, custom info in Bitwig's Inspector pane

- dev.8 (user: didn't work); log: Bitwig's pane showed a channel-selection target (R3m) for the harness; putting the
  ProbePanel in the pane threw IllegalStateException in aNg.kwH (a panel's setup data, which only exists once a panel
  has a target). An Inspector panel object without a target is not possible; ProbePanel removed.
- dev.9 (user: "can we display a custom info in the No selected item inspector panel?"): when a probe block is
  selected and the pane shows nothing usable, a vertical group with two plain native widgets from Bitwig's static
  Inspector helpers ("Grid View Probe", a "Selected" row with the block's name) goes into the pane's body slot
  (aZy.ymo). Logged "Inspector: test: custom info shown …".

## 0.3.0-dev.8: test build, the probe's block in Bitwig's own Inspector pane

- User (stopped dev.7 before testing): the requirement is the real Inspector pane, the one the Inspector button in
  the menu shows and hides, showing the probe's content in probe and SubGrid views; not a column in the Grid view.
  Possible as: the probe fills Bitwig's own Inspector pane (its model aZy's body, aZy.ymo) with its own panel. Not
  found possible: a new pane of its own with its own button (side panels are fixed entries in the project's view
  settings).
- Removed: the probe window's Inspector column (dev.1–7), the switching of Bitwig's Inspector (dev.7 InspectorSwap),
  and the SubGrid-members selection (dev.4); every block clears Bitwig's module selection with qaW() again (0.2.x).
- Kept and now aimed at Bitwig's Inspector: when it shows nothing usable for a probe block, the probe builds the block
  itself in that Inspector (ProbePanel, an empty Bitwig Inspector panel; Bitwig's block builder; the framework's Rows;
  dev.7's access fix and the fallback to Bitwig's "nothing" panel on failure). Logged "Inspector: own panel: …".
- The test: in the probe view, select a harness first (fresh Bitwig); the Harness block should appear in Bitwig's
  Inspector pane, and its rows should work. Then a SubGrid first, after a restart.

## 0.3.0-dev.7: the own panel's builders are called from the panel

- dev.6 (user: the probe's column collapses on a harness); log: Bitwig's block builder ran on the ProbePanel, then
  "own panel failed: IllegalAccessError … protected method aMZ.beI(dXL, dwF)" from ProbeInspector; the empty panel
  stayed in the column, which collapsed.
- dev.7: ProbePanel calls its protected builders itself (block(title, fill), add(group, widgets)); on any failure the
  column gets Bitwig's own "nothing" panel back.
- One Inspector (user: "I do not want to have 2 inspector panels"; then "Replace with ours"): while a docked probe
  view is shown, Bitwig's Inspector in that window is switched off and the probe's column replaces it (InspectorSwap);
  when no docked probe view is shown any more (back to the Grid view, undocked, closed), it is switched back on.
  The probe uses the value behind Bitwig's Toggle Inspector command (aCZ.beI(ald.class) → alO.beI(aCZ.yX3()), an
  lIU). It switches it off only if it was on, once, so the user can turn it back on by hand; it switches it on again
  only if it switched it off. Floating probe windows keep their own column (no Bitwig Inspector there). Caveat: the
  value is in the project's view settings, so a project saved while a probe view is shown keeps the Inspector off
  (it comes back the next time a probe view is shown and left), and after a crash it stays off until toggled.

## 0.3.0-dev.6: the column's own panel is a panel of the probe's own

- dev.5 (user: harness selected, still "No item selected"); log: "own panel: no Bitwig panel in the column to build
  with". For no target Bitwig shows a plain "No item selected" text, not an Inspector panel, so there was nothing to
  lend the rows.
- dev.6: ProbePanel, an empty subclass of Bitwig's Inspector panel (aMZ; its one abstract method jTT() is the
  covariant "this panel" getter, so it returns itself). It never gets a target (aMZ.beI(yAn, …) is not called: that
  needs one). It goes into the column first (so the theme is found through the widget tree), then Bitwig's block
  builder makes the block on it, which goes into the panel. New risk: a mod class extending a Bitwig class (the
  remap must carry the override of jTT to other Bitwig versions).
- Regression fixed (user: a harness selected after a native module went to "No item selected", not before): since
  dev.3 a non-SubGrid block cleared Bitwig's selection with the empty-space call (bju.Gef(empty)), which disposes the
  module target the probe used to show again. Back to qaW() (0.2.x) for harness, tag and other blocks.

## 0.3.0-dev.5: spike, the column's own panel for a harness

- dev.4 (user): SubGrid works on the first click in the probe's column (Module panel, "shows fOH@…", SubGrid block
  built); Bitwig's own Inspector stays "No item selected" (it follows the main window, left alone). A harness went
  back to "No item selected": it has no modules, Bitwig's selection empties, Bitwig drops the module target
  ("shows null"), and there is no device object.
- Fixed: right after a SubGrid was selected, the tick read its members in Bitwig's selection as a Ctrl-click on a
  module and made a two-item selection ("Ctrl-click on a module keeps SubGrid 6 selected with it"). The members
  check now comes first.
- Spike (user: "Write dev.5 spike"): the framework's blocks can't run without a Bitwig panel being built, but its Rows
  only need a Bitwig Inspector panel object (two static helpers, a width and the panel's theme). Bitwig still builds a
  panel for "nothing" in the column. When the column shows nothing for a probe block, the probe builds the block
  there itself, as the framework does (Bitwig's block builder aMZ.beI(ATz title, fill, null), a dXL.unz(2) body),
  with the existing harness, SubGrid or Selection content and the framework's Rows (new BlockContext(DEVICE, that
  panel)), and puts it in the column's body (aZy.ymo), as aZy puts a built panel. Logged "Inspector: own panel: …".
- To check: the Harness block appears in the column on the first harness click; it looks like a native block (header,
  spacing); its rows work (rename, colour, Go to); switching between blocks and modules.

## 0.3.0-dev.4: a selected SubGrid's members are Bitwig's selection (option 3)

- dev.3 log: the empty selection ran on "SubGrid 6 selected", but Bitwig still made no device object ("panel build
  for nothing" in both Inspectors). A press on empty space does more than that call; not pursued.
- Why the column can't simply draw: an Inspector builds a panel only for a target object, the target's type picks the
  panel, and the framework adds the probe's blocks only while Bitwig builds a Device or Module panel. The Device
  target (lCP) is made lazily by Bitwig. Options discussed with the user: make lCP ourselves (document object; not
  chosen), our own panel outside the framework (rows need a Bitwig panel object; big), or a target Bitwig makes at
  once: the module selection.
- dev.4 (user: "Write option 3"): selecting a SubGrid makes its members Bitwig's module selection (as Delete does,
  dev.226). Bitwig makes the module-selection target at once, and both Inspectors build the Module panel with the
  SubGrid block (Module context, "subgrid-module"). The probe's tick ignores its own members in Bitwig's selection;
  deselecting the SubGrid empties Bitwig's selection when it still holds only members. Harness and tag blocks are
  unchanged (empty selection).
- To check: the SubGrid block on the very first click; what Bitwig's own Module rows show for the members (one or
  "MODULES (n)"); members shown as selected in the stock Grid view while the SubGrid is selected; keyboard commands
  that act on Bitwig's selection (arrow keys, Ctrl+C/D) would act on the hidden members.

## 0.3.0-dev.3: a first block selection shows the device

- dev.2 log: on open the column found the editor's scope ("selection scope bjM@…") but showed nothing. At the first
  block selection (SubGrid 7) the probe noticed it ("it shows nothing and Bitwig has not shown this Grid's device
  yet"); Bitwig made the device's target (lCP) only when the user pressed empty Grid space.
- Cause: selecting a block clears the Grid's module selection with editor.ckt().qaW(), while a real press on empty
  space calls bju.Gef(Collection) with an empty set (dWh → bju.Gef → Eoh.beI), and only that makes Bitwig create the
  target. dev.3 makes the block selection use the press's call. Nothing happens on open (a version that set the
  selection on open was written and dropped: the user asked to use the first block selection instead).

## 0.3.0-dev.2: the probe's Inspector follows its own Grid editor

- User (dev.1): the column appears, docked, next to Bitwig's Inspector, showing the same SubGrid block (both follow
  the device object the probe gives Bitwig's Inspector). Decision: keep the column always (option 2), Bitwig's
  Inspector left alone. Remaining problem, as before: the probe's blocks show only after Bitwig has shown the device.
- dev.1 log: no "selection scope" line; the lookup from the Grid view found none, so the column showed the device
  object only once Bitwig made it ("[probe 1] Inspector: shows lCP@…" after Bitwig's own panel).
- Found: the Grid editor (MOm) is the duY that carries the scope (scr() returns its bjM, a bju), and it sits inside the
  Grid view; bju.beI(widget, root) walks up from the widget. dev.2 starts from the probe's editor, so the column follows
  the editor's selection and Bitwig makes the target for it the usual way (lCP for the device: TDZ.sCA → lCP.beI);
  the probe creates nothing.

## 0.3.0-dev.1: spike, the probe's own Inspector (Deferred #29)

- Found in Bitwig: its floating window frame (aEq) already builds an Inspector of its own, at the left of the
  content, for content that asks for one (aEp.byf; Bitwig's floating device window uses it for its Inspector
  toggle). Recipe: aZy.beI(project, false) in a dUf scroll view (wGt(false), PJ3(true)), then a dYI row (spacing 2)
  with the content; the model follows the selection scope around the focused widget, aZy.Gef(bju.beI(focused,
  window)). The docked frame (baa) builds none.
- The spike does the same inside the probe's content (so docked and floating alike): the window content is a row,
  the Inspector column, then the fresh device panel. Each tick points the model at the selection scope around the
  probe's Grid view (bju.beI(view, window)) and logs the scope and what the model shows ("Inspector: shows …").
  Bitwig's own Inspector and the probe's framework blocks are unchanged.
- Framework: Inspector upstream (Patchbay main) is 0.3.0-dev.3 with the same API as the installed 0.3.0-dev.2 (still
  no whole-block condition); the installed dev.2 even has the Track block minimum height that main lacks.
- Spike questions: does the column appear and look native, docked and floating; does selecting a native module in
  the probe show its module panel; what it shows with a block or nothing selected; width and scrolling.

## 0.2.2-dev.1: a harness re-routed through port tags keeps its cables

- User (0.2.1 log): H1 (origin, 5 channels) fed destination #1. Wiring H1's harness port to "Tag 1" unlinked H1 from
  #1 ("harness cable of H1 disconnected (real cables stay as ordinary cables)"), which cleared each channel's
  targets. A receiver "Tag 1" then fed #1 again, but nothing took the 5 real cables back: they showed as ordinary
  cables. Bitwig's cables were never touched (265 before and after).
- A harness cable taken apart (unlink, a sender or receiver tag letting go) now parks each channel's targets with
  the destination they went through (Saved, savedVia, as Undo keeps them) instead of dropping them. tend() takes a
  parked cable back only when that destination is fed by this origin again (directly or through tags) and the real
  cable from the channel's source still exists; logged "Harness: H1 takes back its cable to …". Until then it stays
  an ordinary cable, as before. A cable deleted meanwhile is forgotten.
- Not recovered: H1's targets cleared under 0.2.1 are gone; Undo back to before the tag, or wire them again.
- User (2026-12-21): works. Log: H1 takes its cables back through destination #1 when re-routed through Tag 1, lets
  them go when the tags are disconnected, and takes them back when linked again.

## 0.2.1: Save as Grid preset fixed

- 0.2.0's Save as Grid preset could fail silently ("Bitwig could not write"; log: "Cannot embed file … because the
  file is missing"). The copy the probe writes is loaded back from a temporary file, so its file references only
  had names that resolved nowhere; any SubGrid of a device that uses a sample or wavetable failed.
- Fixed (dev.1–12): each file is resolved from the live device (Mmq.ZRB(String), the path Bitwig's writer reads;
  matched by name, path text or file name, never by an ambiguous key). The device's FX chains are left out of the
  preset (k3K.beI(sgH, false)). The writer gets the Save Preset dialog's default embed options (true, false). A file
  that still does not resolve stops the save with a notification naming it; any write failure notifies too.
- User-confirmed: project wavetable (gener4/6), Library wavetable embedded (gener7), FX chains and their WAV left
  out. Not tested: an external sample (e.g. from Downloads) in a Sampler.
- Cleanup: dev.3's project-folder fallback, dev.6's reflective removal of a missing file and the dev.1–12
  diagnostics removed. Note: presets saved with dev.6 (e.g. genr.bwpreset) may hold a Convolution with no impulse
  response; save them again.

## 0.2.1-dev.12: match a renamed file by its own name

- dev.11 test (SubGrid 2, a Library wavetable "ESW Basics - Sub Sine 03.wt"): with the dialog's defaults, step 1's
  temporary preset now embeds the Library file and renames it "wavetables/ESW Basics - Sub Sine 03.wt"; the live
  device keeps it nameless at its Library path, so the name lookup found nothing and the save stopped.
- Each live file is also keyed by its own file name; a copy entry not found by its name is looked up by the last
  part of it. Ambiguous keys (two different files) are still not used.

## 0.2.1-dev.11: library files keyed safely

- dev.10 works (user, SubGrid 5): chains 3 → 0, 1 → 0, 1 → 0, no devices left; gener4.bwpreset 46192 bytes, no
  Convolution, Utility or WAV, embeds only wavetables/Standard Four.wt.
- dev.10 test with a library wavetable (SubGrid 8, ESW Basics - Square Collection from the user's Library): saved
  (gener5, 30507 bytes, 49 modules). The preset refers to the library file by its path and embeds nothing, as Bitwig's
  writer does for a file that is not the project's (empty name). But its name is empty, so the live-file lookup keyed
  it "": two different library files would have shared that key and one could get the other's path.
- The key is now the name, else the path text (XUO()); an empty key is not used, and a key two different files share
  is dropped as ambiguous (that file then stops the save with the notification instead of getting a wrong path).
- User: match how Bitwig saves presets. Bitwig's Save Preset dialog (bhV) hands the preset to the same writer
  (LrQ → a3u, the "collecting" progress popup) with two dialog options, default true and false. The writer always
  embeds the project's own files; a file in a known location (path text set, e.g. the Library) only with the second;
  any other file (e.g. a sample on another drive) only with the first. The probe passed false, false; it now passes
  the dialog's defaults (true, false), so external files are embedded as Bitwig's own Save Preset does by default.
- Deferred #28: open Bitwig's own Save Preset dialog for the SubGrid copy.

## 0.2.1-dev.10: remove the FX devices with the right call

- dev.9 log: every "removal" left the device listed (3 → 3, 1 → 1, 1 → 1; 5 devices still in the copy); gener3.bwpreset
  still has the Convolution, the Utility and the WAV. k3K.MgQ(sgH) removes from another list (vP2.nhI); the chain's
  devices are vP2.y3f (IvP()), removed by the public vP2/k3K.beI(sgH, boolean). Now beI(device, false).
- Expected: chains 3 → 0, 1 → 0, 1 → 0; 0 devices still in the copy; the WAV no longer in the preset's file table.

## 0.2.1-dev.9: why the FX chains stay in the preset

- dev.8 works: SubGrid 5 (62 modules) saved, both files resolved from the live device (the project was saved by then), 88322 bytes. But Gener2.bwpreset still has the Post FX Convolution and the Wet FX Utility, and
  embeds the WAV. So dev.5's "5 device(s) removed" did not take them out of what is written, and dev.6's "left over"
  reasoning was wrong: the Convolution was still there.
- Diagnostic: each chain's place, its device count before and after, each removal's effect (still listed, the
  device's parent), and the devices still in the copy after step 4b.

## 0.2.1-dev.8: set the path the writer reads

- dev.7 test (SubGrid 5): the live device's files do resolve, in Bitwig's temp-projects folder (the open project is
  unsaved), but pointing the copy at them with Qgw.Gef(File) did not change Qgw.BBg(), the path Bitwig's writer reads
  ("still not resolved"). That path is the field Mmq.ymo, set by the public Mmq.ZRB(String). dev.3's project-folder
  fallback had the same flaw. Both now use ZRB(absolute path).

## 0.2.1-dev.7: the copy's files resolve from the live device

- dev.6 test (SubGrid 5, with the Wavetable): the Grid's own file, the built-in "wavetables/Standard Four.wt", was
  reported missing too. So no file was really missing: the copy's file table has project-relative names only, which
  resolve nowhere from the temporary copy (and the open project reports no folder). dev.6's dropping of unused files
  hid this for SubGrid 1.
- Each copy entry that does not resolve is pointed at the live device's file of the same name (live GDs → ZRB() →
  Qgw.BBg(), which Bitwig resolved when it embedded it in step 1), via Qgw.Gef(File), then checked again. The live
  files are logged. dev.6's leaving out of unused missing files stays (the FX chains' files).

## 0.2.1-dev.6: a missing file no Grid module uses is left out

- dev.5 log: 4 chains emptied, 5 devices removed, but the Convolution's impulse response stayed in the preset's file
  table (the pruned Wavetable's file did go), so the save still stopped.
- The files the copy's Grid refers to are listed (its file references, GDs, m1k). A file that is missing AND that no
  Grid module refers to is taken out of the preset's file table with Bitwig's own removal (inu.beI(Qgw, int,
  boolean), by reflection, false = a plain removal); logged. A file that exists is embedded as before; a missing file
  the Grid refers to still stops the save with the notification.
- User (2026-12-20): works. Log: FX chains left out (4 chains, 5 devices), the WAV left out, "5/5 saved" (35033 bytes,
  44 modules), project unchanged. Untested: a SubGrid with a module that uses a file (the Grid search found 0 files
  here, as expected with the Wavetable outside SubGrid 1).

## 0.2.1-dev.5: SubGrid presets leave out the device's FX chains

- A full preset of the user's device shows the owner: the WAV is the impulse response of
  a Convolution device in the Grid device's Post FX chain (an impulse response from another drive), not a
  Grid module. The other file, wavetables/Standard Four.wt, is the Wavetable oscillator's (module 200). dev.4 log: the
  open project reports no folder, so dev.3's fallback had nowhere to look.
- User decision: leave out FX chains. After the prune, every device chain in the detached copy (found with Bitwig's
  document search, m1k, k3K) is emptied with Bitwig's remove-from-chain (k3K.MgQ(sgH)); logged as step 4b. A SubGrid
  preset now holds the Grid only. The project check (step 5) still runs before writing.
- The dev.4 file-owner log and the (never built) dev.5 field search are removed; the missing-file notification stays.

## 0.2.1-dev.4: which module owns the WAV

- dev.3 did not go through: no "found in the project folder" line, so the project folder was not found or the name
  did not resolve there. The project folder is now logged.
- User: find which module the WAV belongs to, to judge whether the dependency can be dropped when no SubGrid module
  uses it. Every file reference of the device (GDs; GDs.ZRB() is its entry in the file table) is logged, in the live
  device and in the pruned copy, with its file and its owner up the parent links (the Grid module, its cell, in or
  outside the SubGrid). Read-only.
- Seen on disk: the project's samples/Polarity-MEQ-EQ-1796575135.wav was written at 12:11 local, the minute of the
  first failed save; the project file (saved Dec 19) has no reference to it.

## 0.2.1-dev.3: the preset finds the project's samples

- dev.2 log: the reference is "samples/Polarity-MEQ-EQ-1796575135.wav", owned by the preset's file table (jTE), and
  the file IS in the project's samples folder. So it was never missing: the copy is loaded back from a temporary
  folder, where a project-relative name resolves to nothing (Bitwig's own step 1 embedded it fine). A probe bug,
  hitting any SubGrid preset from a device that uses audio files. dev.1-2's "no SubGrid module uses it" was not
  reliable: modules point into the file table, they do not hold the reference.
- A reference that does not resolve is pointed at the project folder's file of that name (Qgw.Gef(File)), checked
  again, and only reported missing if it still does not resolve.
- Open: the preset may embed files only the pruned modules used (the table is the whole device's).

## 0.2.1-dev.2: what owns the missing file

- dev.1 log: 1 file to embed, missing, and no SubGrid module uses it; but the reference had no resolved path
  ("(no path)"). Now its name and path text (Mmq.Bqk(), XUO()) name it, and its owner is logged up the parent links,
  marked inside or outside the SubGrid, to decide whether the copy can drop it.

## 0.2.1-dev.1: a preset save that Bitwig refuses says why

- User: Save as Preset did nothing on 0.2.0. Log: steps 1-4 ran, then Bitwig's writer refused: "Cannot embed file
  Polarity-MEQ-EQ-1796575135.wav because the file is missing". Bitwig embeds every file a preset refers to
  (LrQ: the document's file list inu.BZt(), each Qgw.BBg()), and stops on a missing one. Not caused by the 0.2.0
  cleanup (it removed log lines only).
- Before writing, the files the preset would embed are checked. A missing one stops the save with a notification
  naming it, and saying whether one of the SubGrid's modules uses it or only modules outside it (the copy may still
  list the files of the modules it pruned). The log has the full path. Any other write failure also shows a
  notification instead of failing silently.
- Next, depending on what this shows: if the missing file belongs only to modules outside the SubGrid, drop it
  from the copy so the save goes through.

## 0.2.0: beta

- Version 0.2.0. The mod is shown as **Devices: SubGrid** (was Grid: View Probe; "Grid" is not one of Patchbay Launcher's categories, Devices is the closest), with a description of what it does; the
  mod id stays `grid-view-probe`, so installs and saved side files carry over. User guide and known issues: BETA.md.
- User: dev.237 confirmed (Delete SG2 + Undo keeps the destination harness).
- Cleanup before the beta:
  - Harness endpoints kept for Undo (dev.236-237) and saved channel ends now carry the module's type: an endpoint is
    found again only on a module of that type, so another module later placed on that cell is never taken. Side files
    from before 0.2.0 (no type) match as before.
  - dev.235's object-identity parking (superseded by dev.236) removed.
  - Answered diagnostics removed: the frame chain (dev.90), the module panel study (dev.167, ModulePanelStudy), the
    modulator listings on preset save and import (dev.130, ModulatorLog), the Active toggle line (dev.233) and the
    press list (dev.234). The same-press rule of dev.234 stays.
  - BETA.md: tested only on Windows with Bitwig 6.1.7.
- User (2026-12-20): harness Delete + Undo confirmed on the released 0.2.0 build (with the module-type check).

## 0.1.0-dev.237: destination side of a harness after Delete + Undo

- User: dev.236 brings the origin side back (Delete SG1 + Undo: confirmed), but Delete SG2 + Undo drew one
  connection past the destination harness. Log: deleting SG2's modules, Bitwig reconnected the cable to Audio Out,
  and the dev.206 rule moved the harness target onto it, dropping the old one; Undo took that cable away, leaving the
  output pending. The replaced target is now kept by cell and port, and found again when Undo brings it back.

## 0.1.0-dev.236: harness channels come back with Undo (second try)

- User: dev.235 still drew the cables past the harness after Undo. dev.235 log: the channels were parked, never
  taken back: Undo restores the modules as new objects, and dev.235 looked for the old ones. The deleted source and
  cables are now also kept as the side file keeps them (native cell, port id and index); the code that finds a
  saved channel again after a reload takes them back when the modules return.
- User: Ctrl-click on a native module after Ctrl-clicking blocks works with dev.235 (dev.234's fix confirmed).

## 0.1.0-dev.235: harness channels come back with Undo

- User: Delete on a SubGrid block, then Undo, brought the cables back but past the harness (drawn direct). dev.233
  log: deleting SG1's modules emptied two channels of harness H1; Undo restored the modules and real cables, not the
  channels. A channel whose source module is deleted is now parked (source, colour, its cables and the destination
  each went through) and taken back when Undo brings the module; a cable whose target module is deleted likewise.
  Wiring the channel again by hand forgets the parked one.
- User: Save and reopen with SubGrids, harnesses and port tags tested many times (confirmed).

## 0.1.0-dev.234: Ctrl-click on a module after blocks (second try)

- User: dev.233 greys the knobs at once (fixed). Ctrl-click on a native module after Ctrl-clicking blocks still
  cleared the blocks (the other order works). One press reaches several probe hooks; a plain record of it could
  come after its Ctrl record. A plain record within 100 ms of a Ctrl one is now taken as the same press; when blocks
  are cleared by a module selection change, the last presses seen (hook, Ctrl or plain) are logged.

## 0.1.0-dev.233: knobs grey inside the Active click

- User (dev.232): the block greys at once but the knobs, and the Inspector's Active button, change only when the mouse
  leaves the Inspector. The block's repaint runs inside the click; the knobs' grey ran in the probe's timer tick, and a
  repaint asked there is drawn only on the next mouse event (dev.161 found the same for the colour). The knobs are now
  greyed in the block repaint the click already does. Diagnostic: the Active toggle logs once how many listeners it
  tells and the value it reads back.

## 0.1.0-dev.232: Ctrl-click on a native module keeps the blocks; knobs grey at once (third try)

- User: Ctrl-click on blocks worked, but a Ctrl-click on a native module afterwards cleared them. A press on a
  module is not a canvas press, so the probe never saw its Ctrl; Ctrl is now read on every real press (dtt's press).
- User: dev.231's knobs still greyed late. The log shows the arc changed 6-10 ms after Active; Bitwig's colour
  setter repaints the knob itself, so a widget above it kept the old picture. Greying now repaints every widget up to
  the window (as a click does), and logs how many once.

## 0.1.0-dev.231: Ctrl-click adds or removes a block, as Bitwig does for modules

- User test in the stock Grid: Shift-click selects a range (every module between the last clicked one and the
  Shift-clicked one); Ctrl-click adds or removes one module. dev.224-230 used Shift for blocks, so blocks now use Ctrl:
  Ctrl-click a SubGrid, harness or tag block to add or remove it; Ctrl-click a module keeps the blocks selected; a box
  started with Ctrl adds to the selection. Shift-click stays Bitwig's range select for modules.
- The "Shift-click selects all the modules after an Explode" report was that range select (not the probe); the
  dev.229 diagnostic is removed.

## 0.1.0-dev.230: the knobs' grey is laid out at once

- User: dev.229's knobs still greyed only after a click in the view. dev.229 log: the probe saw the change 12 ms
  after Active was switched (and greyed the arc then), so it is Bitwig's drawing that waited: the colour is read
  when the knob is laid out again. The knob and the block are now laid out again (eAJ) as well as repainted.

## 0.1.0-dev.229: the knobs grey at once

- User: dev.228 greys the knobs, but only after a click anywhere in the view. The check ran only when the block
  repainted; it now runs on every probe tick, and a change repaints the block at once.
- User: after an Explode, Shift-click selected all the modules. dev.228 log: the Shift-click reached the remaining
  "modulators test" block (the Grid has two SubGrids of that name, from two imports) and Bitwig had no module
  selected at that moment; dev.224 (10:15) showed 18 modules selected with a Shift-click. Diagnostic: SubGrids are
  named with their number in the log, and Bitwig's selection is logged 400 ms after each Shift-click.

## 0.1.0-dev.228: the knobs' arc turns grey on a deactivated SubGrid

- User: dev.227's knobs were still not greyed. The log showed the change applied on each toggle, so the setter
  used (dwF.Bqk(float)) is not the widget's opacity (it sets a layout value). The knob's coloured arc now turns
  grey while the SubGrid is deactivated and gets its own colour back when active, as the block's title and pins do.

## 0.1.0-dev.227: a deactivated SubGrid's knobs are greyed out

- User: when a SubGrid with input knobs is deactivated, the knobs should be greyed out too (the block's title,
  icon, count and pins already were, dev.153). The hosted knobs are faded with the block (the widget's own
  opacity, 35 %), and shown normally again when a member is active.

## 0.1.0-dev.226: Delete deletes a SubGrid (Explode explodes)

- User: Delete only exploded the SubGrids (since dev.64); it should delete them, Explode is for exploding
  (Deferred #27). Delete on a SubGrid block, alone or in a multi-selection, now makes its modules Bitwig's
  selection just before Bitwig's Delete runs, so Bitwig deletes them with any selected modules: one Undo step,
  their cables included. The block is parked once its modules are gone (dev.63) with its number, name, colour,
  rows, and the harness blocks and tags of its view (they keep its number); Undo brings the modules back and the
  SubGrid with them. Harness blocks and tags in the selection are removed as before.
- The log checks that the modules are gone after Delete ("still in the Grid" if Bitwig kept any).

## 0.1.0-dev.225: Shift-click on the only selected block deselects it

- dev.224 log (user test): the box took SubGrid, harness and tag blocks (up to 4), the selection moved together
  by (-1,0) and (1,0), Shift-click added and took out blocks, and Delete on two SubGrids (the imported
  "modulators test" twice) exploded both. Shift-click on the one selected block kept it selected; it is now taken
  out, as in Bitwig. The log says how many modules are selected with the blocks (it said "with the modules"
  always).

## 0.1.0-dev.224: selecting several blocks (box, Shift-click), moving and deleting them together

User: the box (marquee) selection does not take more than one element in the probe view when probe blocks are in
it. Bitwig's box knows only native modules, and the probe's own selection held one block. Approved design (Move
and Delete; Bitwig's Inspector for the modules):
- **Box:** takes the SubGrid blocks, harness blocks and port tags inside it as well as the modules (Shift-box adds
  to the blocks already selected). Selected blocks show their selection outline.
- **Shift-click** on a block adds it to the selection or takes it out; Shift-click on a module keeps a selected
  block selected with it.
- **Move:** dragging any selected block moves every selected block and module by the same cells; dragging a
  selected module (Bitwig's drag) takes the selected blocks along at the drop. A step that would put a module or
  SubGrid block over one that stays is refused (logged). View only, the Grid is unchanged; one Undo step.
- A plain click on a block of the selection (no drag) selects just that block; a plain click on a module or on
  empty space ends the block selection, as in Bitwig.
- **Delete:** Bitwig deletes the selected modules (its own Undo step); each block gets what Delete does to it
  alone: a SubGrid is exploded (its modules come back), a harness block or tag is removed.
- **Inspector:** with modules in the selection, Bitwig's own; with blocks only, a short "N blocks selected" panel
  listing them.
- Not yet: blocks follow a module drag only at the drop (modules show live), and nothing is copied (no Copy or
  Duplicate for blocks).

## 0.1.0-dev.223: a port drop's moves are reported once

- dev.222 log (user test of drops on ports in SG1's view): both drops worked: Attenuate joined SG1 each time, the
  exposed AD Envelope Out row followed onto Attenuate Out, a harness channel followed onto Attenuate. After the
  second drop, Bitwig's room-making move (Mixer, High-pass, AD by one cell) was reported on three catch-ups: for
  members shown at their Grid cells the old cell was not updated. The view was right; the move is now counted once.

## 0.1.0-dev.222: centring happens once per view change and never follows a drag

- User: centring should happen only once after changing views. The dev.217 re-check (1 s after centring) is
  removed: since dev.218 the box comes from the members' view cells, so the first centring is right. A view is
  centred when it opens (probe view, SubGrid view, Back) and then left alone.

- User: something weird happened while dragging Audio Out. dev.221 log: the drag began 1 s after the probe opened;
  the dev.217 re-check of the centring ran during it, counted the dragged module in the box of what the view
  shows, and scrolled after it four times as it moved (100255 -> 100327 -> 100363 -> 100399 -> 100291). Any drag
  or mouse gesture now ends centring for that view.
- Audit GVP-003.2, answered: the dev.220 diagnostic shows each Grid-changed event (aQc) carries one field, its
  source, the Grid itself; nothing names the module a drop made. The drop's join keeps its evidence (a new module
  cabled to the port by a new cable, after Bitwig reports the change), which is as exact as Bitwig allows. The
  diagnostic is removed.

## 0.1.0-dev.221: dropping a harness or port tag no longer scrolls the view

- User: dropping a harness or a port tag still makes the view jump. A new block is selected as soon as its widget
  is attached (dev.219 log: "placed origin H1 at view cell (1,-5)", then "attached", then "selected" in the same
  moment), and selecting a block scrolled it into view when it looked off screen. Not yet laid out, its position
  read as off screen, so the view jumped. Only the Inspector's Go to sender / receiver scrolls to a block now; a
  drop or a click never does. Each such scroll is logged ("reveal: ...").

## 0.1.0-dev.220: the probe view centres and fits like a SubGrid view

- User: the dev.217-219 centring works great for SubGrid views; the probe view should have it too. dev.219 log: the
  probe view centred on the median of its modules and blocks (4 blocks: 101115, while their box is
  100575..101223), so it sat to one side. It now centres on the box of everything it shows, and when it opens it
  zooms out once if that box does not fit (never zoomed in). Back keeps the zoom the user had and only centres.
  A new SubGrid's focus (centring on its modules) is unchanged apart from using their box.
- Diagnostic (audit GVP-003.2: does Bitwig name the module a port drop made?): the first 40 Grid-changed events
  of a session are logged with their class and fields, each value marked when it is a module of the Grid or a
  port. Read only. If an event names the new module, the drop's join can take it from Bitwig instead of inferring
  it from new cables near the port.

## 0.1.0-dev.219: centring at zooms other than 100 %

- User (screenshots, SubGrid 1 and 2 at 50 %): still not centred, consistently at the bottom right. dev.218 log:
  the box from the members' view cells and from the widgets agree (x 99496..100144 for 18 cells: 36 units a cell),
  so editor positions and the scroll are zoomed pixels; the modules' left edge was on screen at box left - scroll.
  Centring divided half the viewport by the zoom (from a dev.32 reading), scrolling twice too far at 50 % (no error
  at 100 %). Centring, the contents view's zoom to fit (the box at 100 % is box / zoom; it measures again after
  zooming), and reveal (a module scrolled into view) now use the viewport as it is.

## 0.1.0-dev.218: a SubGrid view centres on its members' view cells

- dev.217 log: 2 cable reads in 25 s while looking (was ~15 a second): the performance fix holds.
- User (screenshot): SubGrid 2's view still not centred, its modules at the bottom right. dev.217 log: centred on
  31 module widgets though SubGrid 2 has 38 members, and the check 1 s later found the same box, so the widgets'
  positions were not where the modules are drawn. The box is now taken from the members' cells in this view, turned
  into editor units as the probe places its own blocks; both boxes are logged once for comparison.

## 0.1.0-dev.217: no cable reads while drawing; SubGrid views centred again once settled

- User: bigger SubGrids (44, 38, 31 and 9 modules; 265 in the Grid), check the performance. dev.216 log: a cable
  read of 265 modules took 10-31 ms, about 15 reads a second while only looking (100 reads in 6.7 s, ~18 % of the
  UI thread). Cause: the Outputs rows' wired/unwired check, drawn every frame, read the Grid whenever the 50 ms
  cache had expired. Drawing now uses the last read (never a new one), and a read is kept until Bitwig's "Grid
  changed" event (or Delete, Undo, Redo) forgets it, at most 1 s.
- User: SubGrid views still not centred. dev.216 log: the view was centred on the members' box 100 ms after the
  first layout and reported centred; the members may still have been moving to their view cells. About 1 s after
  centring, it is checked again and redone if the members moved, unless the user scrolled or zoomed meanwhile.

## 0.1.0-dev.216: a SubGrid made in the stock Grid goes where its modules show in the probe

- User: dev.215 worked (save/reopen, preset Cancel and Insert, a new number after a delete), but a new SubGrid
  appeared far from where it was made. Log: made from the stock Grid's selection; its block took the modules' Grid
  cells (-2,7), while the probe view shows modules at its own cells. Made outside the probe, the block now goes to
  the top-left of its members' cells in the probe view.
- dev.215 timing: a Grid change's catch-up took 0-12 ms with 22 modules and 1-2 windows (1 cable read).

## 0.1.0-dev.215: the rest of the Grid-is-truth audit findings

- GVP-002.3 (save fallback): when Bitwig's save-task start was not seen, the side file staged for that file is
  used only if there was a single save attempt for it; with more, it is left as it was and the user is told to
  save again (a later, refused attempt's metadata is never published).
- GVP-034 (recycled SubGrid numbers): a new SubGrid gets a number never used in its Grid: above every live,
  parked and earlier-issued number and every number a harness block is scoped to, so a deleted SubGrid's harness
  blocks never move into a new one.
- GVP-001.2 (restore by type and cell): side files and presets now keep, for each module, what it is cabled to
  among the saved modules ("links"). A lone module is taken as moved only when its links match (a same-type
  replacement elsewhere is not a move); for older files without links, only when another module moved by the same
  offset. Checked in isolation: replacement not moved, real move moved, old-file lone guess unresolved, two moved
  together moved.
- GVP-036 (preset copy ownership): a module at an expected cell of the import is taken as the copy only when it
  is cabled to the other copies as the preset module was; one that is not stays out of the import, so Cancel never
  deletes it. Bitwig's copy callback carries no result (Pv.taskCompleted), so the created modules cannot be read
  from it.
- GVP-046 (cost): after a port drop is attributed, the later catch-ups reuse the cable read; each Grid change's
  catch-up logs its UI time, cable reads, windows and module count (first 3, then slow ones over 30 ms).

## 0.1.0-dev.214: a row waits for the dropped module to join

- User: with dev.213 the cable did not draw after inserting Attenuate on the exposed AD Envelope Out. Log: the
  Grid-changed tick ran 25 ms before the drop's catch-up made Attenuate a member (dev.213 joins only once the module
  is found cabled to the port). That tick saw Attenuate's input as a new outside end of the row and replaced the
  row's record of the cable that moved; after the join the row had nothing left to follow.
- An outside input that moved just now to a module in no SubGrid yet is kept among the row's outside ends until that
  module joins (or 5 s pass); inputs of modules that joined no longer count as outside or as votes to stay. An
  input row fed just now by such a module keeps its old outside end the same way.

## 0.1.0-dev.213: fixes from the "Grid is the truth" audit (dev.212)

Audit: `GRID-VIEW-PROBE-GRID-IS-TRUTH-AUDIT-DEV212.md` (branch sw-audit-001). Its point: the Grid says what is
connected, but which new cable *replaced* which old one needs evidence from the edit. That evidence is now the age
of each cable: `GridCables` remembers when each input got its current cable, and a follower takes a cable as the
successor of one it tracked only when it is new (made in the last 5 s, after the probe's earlier reads).

- GVP-039 (High): a harness target whose module was deleted gives its place only to a cable Bitwig just made, never
  to a branch from the same source that was already there (disconnecting the harness could have cut it).
- GVP-003.3 (High): a port drop in a SubGrid view no longer opens a join window on the drop. The catch-up takes only
  the modules this drop made: new, near the drop and cabled to the module or port dropped on (with no such cable,
  the single new module within 3 cells). Nothing joins when the drop was refused. Only that SubGrid's members follow
  Bitwig's moves in the view.
- GVP-040: an input row moves onto another member input only when that input's cable is new; removing the cable of
  an exposed input no longer moves its row onto a sibling fed by the same output.
- GVP-041: an output row follows the member output that now feeds most of its outside inputs (the approved sketch);
  the inputs it still feeds vote for staying, and a tie stays (logged).
- GVP-042: a failed cable read is never cached or used: followers change nothing until a read succeeds.
- GVP-043: a window busy with a tick when the Grid changes ticks (and redraws) once more right after it.
- GVP-044: only the "Grid changed" list is listened to; a failed add is retried, a Grid is forgotten only once its
  listener was removed (never two on one Grid), and no callback or scheduling failure can reach Bitwig.
- GVP-045: Undo and Redo are counted per project history; an Undo in another project no longer lets a same-kind
  module at a departed member's cell take its place.
- GVP-047 (user decision): a port tag is a wireless cable, so a receiver still follows its sender's source when it
  changes (one Bitwig Undo step "Port tag ..."). The sender's source now changes only on the evidence above.
- Not yet: GVP-002.3 (save fallback by path), GVP-046 (measure cost in a large Grid), GVP-001.2, 034, 036.

## 0.1.0-dev.212: the views are drawn again right after a Grid change

- User: with dev.211 the cables still took some time to refresh. dev.211 log: Bitwig applied the insert at the
  release (the drop lines before it were the hover), and the module joined and the row followed 39 ms later; after
  the delete, 43 ms. Nothing asked for a redraw, so the change showed only with the next mouse move or redraw.
  After each Grid-changed catch-up, every probe view of that Grid, its SubGrid blocks and their views are drawn
  again, and once more 120 ms later for rows and blocks rebuilt in the next UI turn.

## 0.1.0-dev.211: Bitwig's "Grid changed" event drives the probe

- dev.210 log: of the six listener lists of the Grid document, only Bitwig's own "Grid changed" list (qoB.beI(NVD),
  event aQc carrying the Grid) fired: 5 events for a port insert of Attenuate, 1 for its delete. With dev.209's
  quick ticks, the row was back on AD Envelope Out 50 ms after the delete.
- Each burst of those events now gives every probe showing that Grid one tick 30 ms after the first (cable read
  taken afresh): new modules join, deleted ones are seen, rows and harnesses follow, wherever the change was made.
  The 500 ms tick stays as a fallback; all six lists are still logged (moves, cables, Undo/Redo not yet seen).

## 0.1.0-dev.210: the Grid events diagnostic no longer crashes on closing a probe

- User: dev.209 crashed Bitwig. Log: NullPointerException in GridEvents.detachExcept, from the probe's close (2 s
  after it began listening; no event had fired yet). The entries of the IdentityHashMap of listened Grids were read
  after the map had been changed (its entry objects are reused). The pairs are now copied before anything is
  removed, and attaching and detaching catch every failure so none reaches Bitwig's event thread.

## 0.1.0-dev.209: a delete, Undo or Redo is seen at once

- User: after deleting the Attenuate the cable took about 3 s to come back. dev.208 log: 3.5 s from the delete to
  "a module of SG1 left the Grid" (the probe ticks every 500 ms; the change was only seen several ticks later).
  The Delete command, Undo and Redo now ask every open probe for a tick 60 and 250 ms later.
- Next (user: "the probe should receive a notification every time there is a change in the Grid"): Bitwig's Grid
  document (Tqp) has listener lists (`uLF.addListener(NVD)`, NVD = `eventOccurred(Object)`); which one fires for
  modules and for cables is not known yet. Diagnostic (`GridEvents`): while a probe shows the Grid, the probe
  listens to all six lists (add/remove pairs Anf/byf, Bqk/ymo, scr/wGt, Heb/iMb, PJ3/gNZ, beI/Gef) and logs each
  event ("Grid events: list X #n"); it stops when no probe shows the Grid. Listening only.

## 0.1.0-dev.208: the view catches up at once after a port drop

- User: the cable refresh after inserting the Attenuate was too slow. dev.207 log: the module joined SG1 0.9 s and
  the row moved 1.1 s after the drop, waiting for the periodic ticks. Right after Bitwig applies the drop (40 ms,
  then 150 and 600 ms), the new module now joins and the SubGrid's rows follow their cables there and then.

## 0.1.0-dev.207: a harness channel's side is the inserted module's SubGrid

- User: dev.206 did not respect the harness. Log: Attenuate dropped on AD's Envelope Out in SG1 (sending side) was
  taken as inserted on the receiving side ("its input is the target now"): an insert on the sending side also
  leaves the source feeding the new module's input, so the wiring alone cannot tell the sides apart. The side is
  now the inserted module's SubGrid: the source's SubGrid makes its output the source; the target's SubGrid makes
  its input the target; a module not joined yet is waited for (its target kept up to 2 s).

## 0.1.0-dev.206: the Grid is the truth (rows and harness channels)

- User approved GRID-IS-TRUTH-SKETCH.md: "the OG grid is the truth, we just need to keep track of the changes we
  made in the probe". A row of a SubGrid's interface or a harness channel is a cable held by both ends; each tick
  the end that stayed finds the other through the Grid, so when Bitwig moves one end (an insert on the cable, a
  delete that reconnects, Undo, Redo, an edit in the stock Grid) the probe follows without a special case.
- `GridCables`: one read-only read of the Grid's cables (which output feeds each input, the module of each end),
  shared by every row and harness of a tick (kept 50 ms; its cost is logged).
- Rows: an output row wired across the boundary keeps the outside inputs it feeds, an input row the outside output
  feeding it. When its port no longer holds that cable, the member port that does takes the row (the one feeding
  most of them); with no outside end left it stays on its port as a row exposed by hand. A row's line is solid
  when its output feeds a module outside the SubGrid (read from the Grid, so at once). A member leaving the Grid
  first lets its rows follow their cables (dev.205's case).
- Harness channels: a target now fed by another output follows it: onto the inserted module's input when the
  source now feeds that module (inserted on the receiving side), else that output becomes the source (inserted on
  the sending side, or the source's module gone and the cable reconnected); a target whose module was deleted gives
  its place to the input the source was reconnected to.
- Removed: dev.199 `followExposures`, dev.203 `followHarnesses`, dev.204/205 prior-port restores, the dev.196/198
  port drop diagnostics. Kept: dev.202 (port drops in a SubGrid view are Bitwig's own; the view catches up), dev.201.
- The saved file is unchanged: the outside ends are read from the project's own cables when it opens.

## 0.1.0-dev.205: the row comes back when the inserted module is deleted

- User (dev.204): deleting the inserted module in the SubGrid view still did not give the exposed row back (the
  harness did come back). The deleted member is kept aside with its rows for Undo (dev.140), and the row the
  module had taken over left with it before dev.204's restore could see it. When a member leaves the Grid, a row
  it took over in a port drop now goes back to its earlier port first (crossing again when Bitwig reconnected it).

## 0.1.0-dev.204: a solid line at once; deleting the inserted module gives the row and the harness back

- User (dev.203): after the port drop, the moved row's line was dashed until the view was reopened. The SubGrid's
  set of boundary crossings is refreshed only by its block in the outer view; the row move now updates it (the new
  port crosses, the old one no longer), so the line is solid at once.
- User: deleting the inserted module, Bitwig reconnected AD -> Mod Delay, but the row stayed off and harness H1 said
  "the source module of a channel was deleted; the channel is empty". The deleted module is kept aside as a member
  (for Undo), so dev.199's restore (on leaving the SubGrid) never ran. A row moved onto an inserted module now goes
  back to its earlier port when that module is no longer in the Grid (crossing again if Bitwig reconnected it);
  a harness channel moved onto it goes back to its earlier source the same way.

## 0.1.0-dev.203: a harness channel follows its cable onto an inserted module

- User (dev.202 works much better): the drop on AD's Envelope Out replaced the connection through harness H1 with a
  direct cable to SG2. Bitwig moved the harness's real cable onto the inserted Attenuate, so the channel's source
  (AD) no longer fed its target and the harness let it go ("1 cable(s) of H1 removed in the Grid"). After a port
  drop, each harness channel whose cable now runs through the inserted module follows it: the new module's output
  becomes the source when it joined the source's SubGrid, its input becomes the target when it joined the target's
  (same destination block). Log: "a channel of H1 follows its cable onto the inserted ...".

## 0.1.0-dev.202: port drops in a SubGrid view are Bitwig's own

- User: "we are overengineering this; the insertion over port works fine in the OG grid; detect the placement is in
  the SubGrid view and update the view to match". The "never rearrange the Grid" rule is relaxed for this (user: it
  was there for moving modules in the other views; fine as long as dragging and dropping in the views still work).
- In a SubGrid view, a drop on a port or beside a module (INSERT_FOR_PORT, INSERT_BEFORE, INSERT_AFTER) now goes to
  Bitwig unchanged, matched or not: Bitwig places the module, wires it and makes room (moving modules if it must),
  exactly as in the stock Grid. The view then catches up: the new modules join the SubGrid (new since the drop,
  within 16 cells of it), show beside the module they were dropped on as that module shows in this view, modules
  Bitwig moved move by as much in the view, and an exposed row follows its boundary cable (dev.199). dev.194's
  routing of port drops to the parking spot is gone for SubGrid views. Drops on empty cells, moves (dev.201) and
  replaces are unchanged. Log: "Bitwig's own, as in the stock Grid; the view follows it", "after Bitwig's port drop".

## 0.1.0-dev.201: moving an inserted module is a move, never a port insert

- User (dev.200): the port drop worked (AD -> Attenuate -> Mod Delay; the Envelope Out row moved onto the
  Attenuate), but then the module jumped around and its cable to the destination was cut (the row's line dashed).
  Log: moving the Attenuate in SG1's view was not recognised as a move (the Grid its module reports was not the
  target's Grid object), so it went down the insert path; released over its own output, dev.194's unmatched-drop
  routing turned it into Bitwig's port insert of the module onto itself: Bitwig moved it to Grid (4,4) and removed
  Attenuate -> Mod Delay. A drag whose modules are all in this Grid's list is now a move; a move released with a
  port target the probe did not give is refused (the view move stands).

## 0.1.0-dev.200: a drop after the pointer rested still goes to the probe

- User: dev.199 did not work (Attenuate dropped on AD's Envelope Out showed beside AD, on a parallel branch). Log: the
  pointer rested over the port for more than 1 s before the release, so the unmatched drop was not taken as the
  drag's (a 1 s hover window) and went to Bitwig's own target: a native insert at a Grid cell next to AD (3,4), not
  through the probe, never joining SG1, and dev.199's row move never ran. The window is now 10 s (the drag's record
  lasts until it ends); a drop left to Bitwig is logged.
- dev.199 log: Amplify dropped on Triangle's input went through the probe, but Bitwig placed it left of the parking
  spot (17,-1 for 18,-1) so its output faces the port; outside the drop's area, it did not join SG1 and showed in
  the view as a module not in it (user: Delete then did not delete it, it only left the view). A port drop's area
  now reaches back as far as the insert's footprint is wide (still only modules new since the drag began).

## 0.1.0-dev.199: an exposed port follows its boundary cable onto an inserted module

- User: Attenuate dropped on AD's Envelope Out (exposed, wired to Mod Delay outside SG1) in SG1's view showed as a
  parallel branch: AD -> Attenuate, and AD still on the Outputs row. Bitwig had wired it natively (AD -> Attenuate ->
  Mod Delay, the direct cable removed; dev.197 log), but the row stayed on AD's port, now wired only inside, so the
  Attenuate's cable to the outside had no row. After a port drop, an exposed port whose cable to a module outside
  its SubGrid now runs through the inserted module moves onto that module's port (same row, place and name; an
  output onto its output, an input onto its input), once the module has joined. Undo of the insert puts the row
  back on the port it had. Log: "the row of ... follows its boundary cable onto the inserted ...".

## 0.1.0-dev.198: port drop paint diagnostic

- dev.197 log: Bitwig wires port drops in a SubGrid view natively (insert after Triangle: Triangle -> Attenuate -> AD,
  the direct cable removed; insert before: AD -> Attenuate -> Mod Delay). User: the SubGrid view shows only one of
  the two cables; the full Grid view shows both. Diagnostic only: for 20 s after a port drop, every cable painted
  at the new module is logged once with its view and outcome (drawn, or hidden and why: both ends members of a
  block, a member waiting for its block, the window opening); and the new module's port widgets in the view, with
  whether each input's source has a widget there.

## 0.1.0-dev.197: port drop diagnostic, corrected

- dev.196's cable list paired every input with every module (the document query it used is not limited to the module
  it starts from). Each input is now read once, with its own module (walking up from the input) and an id, so the
  list shows the real cables.

## 0.1.0-dev.196: port drop diagnostic; Inspector hint

- User: a module dropped on a member's port in a SubGrid view is inserted and joins, but is not connected (dev.195
  log: INSERT_FOR_PORT on Triangle's "audio source", inserted at the parking spot). Diagnostic only: for a port drop
  (INSERT_FOR_PORT, INSERT_BEFORE/AFTER) the log lists the port's cables before, and 0.8 s after the drop the cables
  Bitwig added and removed, the new module(s) and the port's cables then. It tells whether Bitwig connects only at
  its own cell next to the port, or whether the cable across the SubGrid boundary is what stops it.
- User: the Grid's device object is made by Bitwig only when it shows the device (right after opening, the native
  Inspector shows nothing either); the probe does not make one. The log hint now says to select a native module or
  the Grid device once. Possible later: select the Grid device when the probe view is first clicked.

## 0.1.0-dev.195: drop over a port in a SubGrid view; the Grid's device, held by an ancestor

- User: dropping a module over a port (Bitwig inserts it and connects it) no longer worked in a SubGrid view. dev.194
  turned every drop with a target the probe did not give into a plain insert at the parking spot, which lost the port.
  Such a drop now keeps its mode, module and port (INSERT_FOR_PORT, before/after a module) and only takes the parking
  spot as its place, so Bitwig still connects it and it joins the SubGrid. A REPLACE of a module shown in the view is
  Bitwig's own; of a module hidden there (another SubGrid's) it is refused and inserted instead.

- User: the Inspector was still empty right after opening (dev.194 log: "no device object above this Grid"). The
  device object is not an ancestor of the Grid; the probe now also looks in each ancestor's fields (and list fields)
  for a live device object whose fields lead back to this Grid. Diagnostics: the full path and parents of the first
  device object Bitwig shows, and the Grid's parents when none is found.

## 0.1.0-dev.194: unmatched drops go to the parked insert; the Grid's device found in the document

- User (dev.193 log): an ADSR released over a module in SG1's view came with a drop target the probe's editor never
  gave ("a Grid editor not matched to the last target"); Bitwig applied it at that target's Grid cell (5,7), where
  hidden modules of other SubGrids are, and a module of "modulators test" left the Grid. Such a drop, while a probe
  view runs that payload's insert drag, now goes to the drag's own parked insert (INSERT mode at its parking spot,
  shown where the probe showed the preview, joining the SubGrid as a normal drop); refused if the preview never had a
  free cell. Log: "a drop with a target the probe did not give ... goes to this drag's parked insert".
- User: the Inspector was still empty right after opening a project ("nothing of this Grid was seen yet"). When no
  device of the Grid was seen, the probe walks up the document from the Grid (`ytz.L_()`) to the device object the
  Inspector shows (a `DHx`), never making one. Log: "this Grid's device found in the document".

## 0.1.0-dev.193: Inspector after opening a project; drop over a module in a SubGrid view

- User: after opening a project, selecting a SubGrid or harness block showed no Inspector until a native module had
  been selected once (log: "Inspector: none seen yet"). The probe learned of the Inspector only when Bitwig built a
  panel in it. When none is known, the probe now finds the Inspector widgets (`aZy`) in the main window itself.
- User (dev.192 log): a module dropped in SG1's view landed next to where it was released and did not join SG1.
  Released over a member module, the drop was applied by Bitwig without the probe's drop step (no "dropped" line), at
  the cell where the preview showed. When a contents-view insert drag ends without that step, its own new modules (new
  since the drag began, in no SubGrid, at the cell the preview showed or at the parking spot, within the drag's
  footprint) now join the SubGrid. Log: "... dropped without the probe's drop step joined SG1".

## 0.1.0-dev.192: Inspector after a preset import

- User: selecting a SubGrid block or a harness block no longer brought up the Inspector panel. Log: every probe panel
  build was for `device_properties(DISPOSED!!)`. During a preset import with device modulators, Bitwig showed the
  import's preset device; the probe kept it as the Grid's device object, and the import then disposed it. A disposed
  document object (`ytz.M_()`, Bitwig's own check) is now never remembered or shown, and one already kept is dropped.
  Not caused by dev.190/191; the import test brought it out.

## 0.1.0-dev.191: contents drop crash fixed

- User: dev.190 crashed Bitwig on a drop into a SubGrid view (log: `SubGrids$1 cannot be cast to
  com.bitwig.base.async.Pv`). dev.190 wrapped Bitwig's drop callback to notice a failed drop; Bitwig casts that
  callback to its own type. It is passed through unchanged again. The GVP-003.2 area filter stays (only new modules in
  the drop's own cells join); a failed drop is no longer detected (its join window closes after 3 s, as before).

## 0.1.0-dev.190: audit fixes (dev.189 audit, first batch)

From `GRID-VIEW-PROBE-INDEPENDENT-SW-AUDIT-001-DEV189.md`; each finding checked against the code first.
- **GVP-003.2 (High), contents drop:** after a drop into a SubGrid's contents view, only new modules inside the
  drop's own cells join the SubGrid (the insert's footprint at the parking spot; from the target cell for a native
  contents drop). A module added elsewhere meanwhile (another editor) stays out (logged). (dev.190 also tried to
  notice a failed drop; that crashed Bitwig and was removed in dev.191.)
- **GVP-033 (High), modulator import:** routings go only to the new modulator at the slot the paste was aimed at,
  of the pasted modulator's kind; more than one such slot, or none, gets no routings (logged). Each routing checks that
  its copied module is still in the Grid.
- **GVP-002.2, save:** an earlier save attempt's prepared side file for the same project file is discarded when a new
  save starts, so a save that prepares nothing cannot write the earlier attempt's metadata.
- **GVP-035, probe Undo/Redo:** a probe step whose Undo or Redo fails is no longer counted as done (no Redo offered
  for it); it leaves the probe's history and a notification says so. Bitwig does not undo an unrelated step instead.
- **GVP-020.1, harness links:** links are resolved right after a project's side file is restored, so a Save before
  the first probe tick keeps them.
- **GVP-037, input knobs:** no knob is built for a block whose knobs were disposed (removed, window closed) or that is
  being replaced or detached; one queued build per block. The hidden stock knob is no longer re-bound on paint.
- Left for later (design-level): GVP-001.2, 034, 036, 026.1; GVP-038 (measure first).

## 0.1.0-dev.189: block text and icon as stock modules

- User: the SubGrid block's title and "N modules" text in the stock modules' text size (the module font, `XnJ`, as
  the pin labels), and the modules icon smaller (tiles 7 px, was 10) so it stays clear of the input knobs.

## 0.1.0-dev.188: knob colour as the original

- User (dev.187): the colour ring should match the original. Each hosted knob takes the arc colour of the member's
  own knob (`dOS.hdB()`: its own colour, else its style's), set as aXF sets a knob colour (`dOS.Gef(egG)`).
  Log: "Input knobs: arc colour ... from the member's knob".

## 0.1.0-dev.187: mini knobs not clipped

- User (dev.186 screenshot): only part of each knob showed. Bitwig's knob paints a circle of its style's diameter
  (`dOS.wtb()`), centred across its box and top-aligned, whatever the box; the 16 px box was smaller and clipped it.
  The box is now the knob's own diameter (the "small" style at the Grid zoom). Log: "Input knobs: knob diameter N px".

## 0.1.0-dev.186: mini input knobs

- User (dev.185 screenshot): the knobs showed at the member's full knob size (29 px), not as mini knobs. They now use
  Bitwig's "small" knob style and a 16 px box (at 100 % zoom; follows the zoom), still centred on the input's row.

## 0.1.0-dev.185: input knobs back, as hosted native knobs

Numbered after the parked SubGrid UI branch (dev.168–184), so Patchbay sees it as newer. Uses
[SUBGRID-UI-FINDINGS.md](SUBGRID-UI-FINDINGS.md) section 6.
- **A fresh native knob per input**, not the hidden member tile's knob: built as Bitwig's knob item builder does
  (`aWc`: `apC.mEL()`, the member's own knob item style via `aWc.beI(VIQ, dOS)`, fill `NKg`, bound with
  `apC.sCA(gSD)` to the input's attenuator), added as a real child of the block, right of its input pin, at the member's
  own knob size (follows the Grid zoom). Bitwig paints it: value, modulation, the module's knob colour.
- **The block's body is painted in the background** (`beI(ijY)`), so the knobs paint over it; the rest stays on top.
- **Presses go to the knob** through Bitwig's routing with a 1 × 1 rectangle: Bitwig's own drag, fine adjust,
  double-click reset, Undo and bottom-bar text. The probe's own drag (dev.166, which crashed Bitwig) is removed.
- **Right-click on a knob** gives the knob's own Bitwig menu (built as `dwF.jTs` does), not the block's.
- **Layout:** placed from the block's `setBounds`; the knob's own pass (`qFL()`) runs after Bitwig's, never `eAJ()`
  mid-pass. Knobs are hosted outside paint and layout (`asyncExec`) when the set of inputs changes.
- **Disposed** when the block goes and when the probe window closes.
- Log: "Input knobs: SubGrid 1 hosts Drive, ..." and, if a member has no knob item, "Bitwig's default knob style".

## 0.1.0-dev.167: input knobs parked

- **Module panel study (diagnostic, read only; user: how Polymer shows module controls).** Polymer is a Grid device (`EXx`) whose front is `fixed_module_grid_device_panel` (`axk`) made of `swappable_module_panel_item` slots (`Vh3`, types none/oscillator/filter/amp_envelope/shaper). A slot (`avT.IKw`) takes a module from the Grid (`qVP.beI(i)`), its panel list (`dy3.byf()`), its larger panel (`tzZ.mEL()`) or one by index, and builds it with `aRC.Anf(panel)`. `ModulePanelStudy` logs, once per Grid per run when the probe is shown, each module's panels (count, class, size, items) and whether it has that larger panel. It creates no widget.
- **User: dev.166 did not work and Bitwig crashed; park the knobs for now.** The crash: dev.166's drag opened an undo step (`qVP.Gef`) on the first move and closed it on release; Bitwig stops the app when a change begun in one event isn't completed in it unless it is a long-running change ("beginChanges was called indicating an instantaneous change …: Undo Change Drive"). Its value was also wrong (read 1.000 with Drive at 50 %). The block knobs are off (`InputKnobs.ENABLED = false`): no drawing, no gesture. The lookup code stays for later.

## 0.1.0-dev.166: input knobs read and turn the parameter

- **User: drag does not work, and Drive is at 50 % (the block's knob showed 0).** `awo.JrT()` is a modulation amount, not the value; and the hidden knob widget's own gesture does nothing. The knob now uses the parameter's own value field, the one Bitwig's knob drags (`G33.odI()`, a `qAF`), with its range and default from its descriptor (`dgn.sCA()`/`MgQ()`, `dgl.Anf()`).
- **Turn (probe gesture):** drag up or right to raise (200 px for the full range); one drag is one Bitwig undo step ("Change Drive", `qVP.Gef(name)` … `mEL()`, as the Active toggle); double-click resets to the default ("Reset Drive"). Bottom bar: the name and the value in %. Log: "Input knobs: Drive changed from 50 % to 72 %".
- Not yet: Shift for fine adjust; Bitwig's value text (e.g. dB) in the bottom bar.

## 0.1.0-dev.165: input knobs drawn by the probe; block stays selected

- **User: still no knobs (dev.164), and a click where the knob should be deselects the block.** The log showed the knob bound ("value Drive") and shown, yet its own paint drew nothing inside the block. The knob is now drawn by the probe from the knob's value (`awo.JrT()`, the arc position its own paint uses): dark body, grey track, light value arc from 7 to 5 o'clock (arc: `ijY.beI(cx, cy, r, from, to)`), faded with an inactive SubGrid. The gesture is still the native knob's (drag, fine adjust, reset, Undo).
- **Deselect:** touching a native knob makes Bitwig select its module (the hidden member), and the probe's tick then dropped the block's selection. While a block knob is in use (pressed within 1.5 s, or its drag still going), a module selection made of that SubGrid's members is cleared instead and the block stays selected.
- **Same route as the block's ports (user):** the ports are probe-drawn in the native look, with the native ring size and the colour the member's real port widget reports (`fzc.Gak()`). The knob follows it: probe-drawn, with its value and its value-arc colour from the member's real knob widget (`JrT()`; style colour `mum().DIi().beI(widget)`, as the knob's own paint).
- Known limit: a bipolar parameter's arc also starts at 7 o'clock (not at the top).

## 0.1.0-dev.164: input knobs bound again

- **User: still no knobs (dev.163).** The log found both knobs (Signal In → Drive, Delay Mod In → Delay Modulation Amount; `apC` 21×21) but nothing showed. The knob's paint (`awo.Gef`) returns at once when it has no value (`mYH()` null), and Bitwig unbinds the widgets of a tile it doesn't show (the members are hidden in the projected view). The knob is now bound again to its parameter as Bitwig's knob builders do (`apC.sCA(gSD)`; the attenuator `xdh` is a `gSD`), checked on every refresh. Log: "Input knobs: knob bound to …" and, once, "SubGrid: input knob painted at …, value …, shown …".

## 0.1.0-dev.163: input knobs on the SubGrid block; centring on every view change

- **User (approved sketch): an exposed input's small knob on the SubGrid block** (not in the SubGrid view). The link (dev.161/162 study, confirmed by the user: SVF's Signal In has Drive): in the member module's panel model, a port item (`gAn`) gives its port (`uTm.beI()`, as Bitwig's port widget builder `aWD` does) and its related attenuator (`NVp.PJ3()`, a parameter `xdh`, e.g. Drive, Cutoff Modulation Amount). `InputKnobs` finds it per input pin, and the member's own knob widget bound to it in the member's tile (built, hidden, in the probe's editor).
- **On the block:** that knob widget paints itself right of its input pin (`ZRB`/`MgQ`/`jTs`: save, translate, restore), and a press there goes to its own gesture: Bitwig's drag, fine adjust, double-click reset, Undo, modulation display and bottom-bar text. The block repaints every 40 ms while a knob turns (the probe tick is 500 ms). Inputs without a knob show none. The SubGrid log line "input knobs …" lists what was found per block.
- **User: when changing views, the modules should be centred.** Back no longer restores the scroll (dev.98), and switching from the Grid view no longer keeps the stock view's scroll (dev.75): both keep their zoom and centre on the view's modules. In the projected view the centre counts SubGrid blocks and not their hidden members.
- The input knob study (dev.161/162 diagnostic) is removed.

## 0.1.0-dev.162: notifications; input knob study, step 2

- **User: when a SubGrid can't be created because its modules already belong to one, say so in Bitwig's notifications panel.** `ProbeNotice` posts a notification of the probe's own to Bitwig's notification list (`drf.EO().w_()`, as Bitwig's "controller added"), with its own text lookup (`Qij`). Create SubGrid now posts a warning when every selected module already belongs to a SubGrid ("…already belong to SubGrid SG2. Open the projected view to see it.") and an information when some were left out.
- **Input knob study, step 2.** dev.161 found no panel item on the port widget ("item none": the widget doesn't hold it). The study now also logs each exposed input's owner component (`rMD.iFu()`) and every panel item in the member module's own panel models (`dy3.byf()`), with what each points to (`NVp.PJ3()`), marking the ones that point to the input or its owner.

## 0.1.0-dev.161: colour change shown at once in the SubGrid view

- **Input knob study (diagnostic, read only; user: bring an input's small knob to the SubGrid block).** Bitwig links a module input to its knob in the tile's panel: the port panel item (`kaI`, model `gAn`/`NVp`) has one attribute, `related_attenuator` (`NVp.PJ3()`, an `AZT` component), and the knob item points to the same component. `InputKnobStudy` logs, once per SubGrid and run (when its panel is built), for each exposed input: the port widget, its item, the related attenuator, the tile's other widgets pointing to it (the knob) and the parameters reachable from both. Lines start "Input knob study:".
- **User: a colour picked in the SubGrid panel showed in the SubGrid view only once the mouse entered it.** The repaint after a colour or name change (`SubGridPins.repaint`) covered the SubGrid's blocks only; it now also repaints the open SubGrid views of that SubGrid (their Grid editors and cable canvases, where the frame and port panels use its colour).

## 0.1.0-dev.160: the SubGrid view drives the Inspector (sketch A)

- **User: with the SubGrid view open and nothing selected, the Inspector showed the whole Grid device.** Now it shows that SubGrid's panel, as one level up Bitwig shows the Grid device when nothing is selected in it.
- **How:** the probe selection has a second kind, a SubGrid view's context (`ProbeSelection.Sel.view`). It is set when the SubGrid view opens with nothing selected and on a press on empty space in the view (after Bitwig clears its own selection). It ends when a module is selected (in the view or the device's Grid view), on a press in another view, when the view closes, or on Explode. With several SubGrid views, the last one pressed wins.
- **Unlike a block selection:** no block is highlighted, Delete is not made available and does nothing for it (so Delete in an empty SubGrid view can't remove the SubGrid), and the canvas-press deselect leaves it.
- **Panel:** no map while the SubGrid's view is open (user: the members are in view); no "Open contents" either (dev.127). From the view, Explode also closes the view (back to the probe), and Save as Grid preset anchors its dialog on the view.

## 0.1.0-dev.159: no visible-area frame on the module map

- **User: the height is right, but the blue square (the visible area) is still drawn.** The navigator took the device's Grid editor from the real Grid's editor slot (`qVP.LYs()`) when it was built (not through `frp()`), attached to it, drew its visible area and joined that editor's navigator list.
- Ours is now built from the stand-in Grid, whose editor slot reports no editor (`scr()` null) and takes no editor-change listeners; everything else is the real slot's. The map never attaches: no frame, and the editor's own navigators are as before.

## 0.1.0-dev.158: the module map's height

- **User: the map worked (a click opens the SubGrid view) but was tiny for one SubGrid and huge for another.** The navigator's own sizes are 4 px minimum, 68 px preferred and unbounded maximum, so in the Inspector column it took the height left over: almost none under a long modulation list, all of it under an empty one.
- Ours now has a fixed height (hooks `subgrid-navigator-min`, `-preferred`, `-max`, ours only) from the members' shape: rows / columns, at the navigator's own 16 x 12 cell minimum, for a ~150 px column, kept to 56–120 px and scaled with the UI zoom. The width is Bitwig's (fills the column); the navigator fits the tiles inside.

## 0.1.0-dev.157: the SubGrid's module map (Bitwig's Grid navigator)

- **User: the dev.156 member panel was not useful; show the Grid device's module map instead.** That map is Bitwig's Grid navigator (`guI.beI(qVP)`, one tile per module in its category colour). The SubGrid panel now shows it after the header, **with the members only** (`SubGridNavigator`).
- **How:** the navigator reads its modules (`qVP.dvk()`) and frames them with the Grid's extents (`af`/`SQL` x end/start, `fmw`/`nhI` y end/start) always through `Nsd.frp()`. A hook on `frp()` (`subgrid-navigator-grid`) gives the probe's own navigators a stand-in Grid (a Java proxy) that answers those five calls from the members and passes every other call to the real Grid; Bitwig's navigators get the real Grid. The members are shown in their real cells (nothing is moved).
- **No editor:** the navigator has none, so it draws no visible-area frame; its painting and menu check for the editor and skip those parts. Its own press, drag and drop gestures steer an editor, so for ours they are replaced (`subgrid-navigator-press`, `-drag`, `-drop`): a click opens the SubGrid's contents view, as "Open contents".
- dev.156's top output panel is removed.

## 0.1.0-dev.156: the top output's device panel

- **Study (user: what can be drawn in the Inspector's graph section?):** it is the module's own device panel (`aRC.Anf(t1D)`, the same widget family as the probe window), shown from a panel document (`bNB`) whose items are Bitwig's panel items: containers (box, stack, grid, viewport…), displays (oscilloscope, lightweight oscilloscope, scope observer, spectrum, sonogram, meter, function/line/point/axes…), curve items, labels and controls. A scope draws one of the module's engine monitoring signals (`signal_index`), so a live trace needs the module's own engine.
- **Approved (option 1, "top output only"):** the SubGrid panel shows, after the header section, the device panel of the member behind the **first row of the Outputs panel** (the order the user gives by dragging rows): Bitwig's own live panel (`aRC.Anf(dy3.byf().CKj())`, as a module panel), under a small label "LFO → Signal Out". Nothing is drawn or created by the probe. One panel whatever the SubGrid's size. Left out when there is no exposed or automatic output, or the member has no panel. Read when the SubGrid is selected; reordering the rows shows the new top output after selecting it again.

## 0.1.0-dev.155: sections and dividers, as a module panel

- **User: dividers missing.** A module panel is a stack of separately framed sections (header; settings; port preview; modulation), and the dividers are those frames. The SubGrid panel is now built the same way (`ProbeInspector.sections`): the panel's own column (`aMZ.sBA()`, as `aLi`) holding a header section (title, description, colours, user-defined name, Active), the Member modulation section (already framed as Bitwig's "Inspector Section"), and a section with the buttons, each header/buttons section made by the panel's section builder (`aMZ.beI(dXL, dwF...)`). If that fails, the panel falls back to one column and logs it.
- The framework's extra frame (see dev.154 and `inspector-framework-double-frame.md`) still surrounds the whole stack.
- **Tested (user): still no dividers.** The log shows the sections were built (no fallback). A module panel's "dividers" are the 3 px gaps between its framed sections, where the darker panel background shows; inside the framework's frames the gaps show a section's background, so they don't show. Fixing it needs the framework to let a block put its own sections straight into the block (second part of the framework note). The probe's sections are kept, ready for that.

## 0.1.0-dev.154: no Modulation crossing lines; why the header widgets differ

- **Modulation crossing lines** are left out of the SubGrid panel too (user). The analysis stays for the import side (preview bar, side file).
- **Colour row wraps, Active button shows a box (user report, dev.153):** both are Bitwig's own widgets (`aRX`, `dAW`), built as Bitwig builds them. The difference is the frame: the Inspector framework (`Panels.createBlock`) adds a body column to the block with Bitwig's section builder (`aMZ.beI(dXL, dwF...)`, a framed section) and then adds the probe's content to that body with the same builder again, so the content sits in a second section frame. That frame's padding makes the row narrower than a module's (the 10 colours plus the larger selected dot no longer fit on one line), and its background makes the Active button's own background visible. Not changed here: the framework is not the probe's to edit.

## 0.1.0-dev.153: inactive SubGrid greyed out, no Members/Pins lines

- **Greyed out (user):** while every member is deactivated (the panel's Active button, or each member switched off in Bitwig), the SubGrid block is drawn faded, as Bitwig fades an inactive module: title, icon, module count and pins at 35 % and without the picked colour (`SubGridPins.inactive`). With some members still active it is drawn as usual.
- **Members and Pins lines** are left out of the SubGrid panel (user: not useful for now). The Modulation crossing lines stay.

## 0.1.0-dev.152: the user's panel order, Active label

- **Order (user):** title and description, colours, user-defined name, Active, the Member modulation tabs, the buttons (Open contents, Explode, Save as Grid preset), then the info (Members, Pins, Modulation crossing).
- **Active shows its word:** a module's button takes the label "Active" from its document value's name (`dAW.Gef(lIU)`); the probe's value has none, so dev.151 showed the icon alone. It is now built with `dAW.beI("Active", value)`, in the same "Device active button" style.

## 0.1.0-dev.151: SubGrid panel arranged as a module panel, Active button

- **User: arrange the SubGrid Inspector panel like a stock module panel** (compared with an LFO's). The order now follows Bitwig's module header (`aLi.iMb`): a bold title "SubGrid 1 (SubGrid)" (`dwy`, style `dvU.MgQ`, as "LFO (LFO)"), the italic description (`edR` in the panel's description styles), the buttons (Open contents, Explode, Save as Grid preset) where Show Help is, the colours, the user-defined name, **Active**, then the settings (Members, Pins, Modulation crossing), and the Member modulation section last.
- **Active** (user: could we add it?): Bitwig's own "Device active button" (`dAW`). It is on when every member is active. A click sets every member to the new state with `vQq.beI(boolean)`, which is what Bitwig does for a selection of several modules (`OwN`), in one Grid transaction, so Bitwig's Undo takes it back. This changes the members' own active state in the document, as selecting them and clicking Active would.

## 0.1.0-dev.150: Ctrl+click in the bottom bar

- User: Ctrl+click works (dev.149); the bottom bar now tells about it. On an exposed row the click text reads "Locate the port (Ctrl+click: rename)"; while Ctrl is held (Bitwig asks the gesture with the keys held: `dtt.beI(DDLeqv)`), "Rename the exposed port". Automatic and not-found rows don't mention it.

## 0.1.0-dev.149: Ctrl+click renames an exposed row

- User: renaming exposed ports did not work (no rename reached the log: neither "renamed to" nor a failure), and asked for Ctrl+click. **Ctrl+click** (Cmd on a Mac; Bitwig's shortcut key, `eqv.scr()`, read from the press itself, `dLc.ymo()`) on an exposed row in the Inputs or Outputs panel opens Bitwig's inline name field over the row, as **Rename Row...** in its right-click menu does. It does not start a reorder drag or Locate. An automatic row or a not-found row logs why it can't be renamed.
- The log now says when the name field opens and when it closes without a name.
- **Rename from where the port is right-clicked** (user: the option did not appear; the log showed right-clicks on the SubGrid block, whose menu had no rename for ports). "Rename Exposed Port..." (and "Reset Exposed Port Name" when renamed) is now also in the right-click menu of an exposed pin on the SubGrid block (projected and stock views; the pin under the pointer, `pinAt`), and of the member's exposed port in the SubGrid view. The name field opens over the pin or the port. Before, only the panel row's menu (**Rename Row...**) had it.

## 0.1.0-dev.148: solid lines for fully connected ports

- User: in a SubGrid view, the line from an interface row to its member's port is now **solid** when the port is fully connected (a cable crosses the SubGrid's boundary: `SubGridInterface.wired`), in the signal colour. An exposed port that is not connected through keeps the **dashed** grey line. Double-click on the line still unexposes, solid or dashed.

## 0.1.0-dev.147: member names aligned left

- User: the member names (LFO, ADSR) in the Member modulation section were centred; they are now aligned left, as Bitwig's labels (`JDx.beI` = LEFT; dev.145 used `JDx.Bqk` = CENTER). dev.146 tested: no crash ("much better").

## 0.1.0-dev.146: Member modulation tab crash

- **dev.145 crashed Bitwig** on a click on one of the section's tabs: `NullPointerException: Cannot invoke "dZA.beI(int)" because "this.sCA" is null` in `dZv.beI(dZG)`. The divider (`dZv`) had lost its link (`sCA`) to the tab widget (`dZA`), although it is set up exactly as Bitwig's `aLi`/`aLe` do; no code in Bitwig clears it directly, so it is likely cleared when the widget's lifetime ends.
- A hook at the start of `dZv.beI(dZG)` (`member-modulation-tab`) puts the link back for the probe's own dividers (kept weakly with their tab widget) and logs it. The build also logs if the link is missing right after building, or lost within 2 s.

## 0.1.0-dev.145: Member modulation, native tabs

- **User: as native as possible, no button or dropdown; use the Inspector's own By source / By destination tabs.** The tab choice and the fold rows of dev.144 are gone. The SubGrid panel now builds the same widget Bitwig's module Inspector builds (`aLi.beI(dy3)`): a divider (`dZv`), the tab widget (`dZA`) with the icons `modulations_by_source.svg` and `modulations_by_destination.svg`, in an "Inspector Section" frame (`dYI` in `doV`), styled from the panel as Bitwig does.
- **By source:** Bitwig's row (`pls`) for each modulation output of the members whose outputs modulate something. **By destination:** Bitwig's modulation list (`uUL`) for each modulated parameter of the members. With more than one member, each member's group sits under its name (Bitwig's label, `dvR`).
- The section is left out when no member has modulation, as in Bitwig. It opens on the tab that has something; with both, on the tab last chosen.

## 0.1.0-dev.144: Member modulation in the SubGrid Inspector

Approved sketch (2026-12-18). Bitwig's module Inspector (`aLi`) shows a module's modulation in two tabs, built from two public widgets: by destination, Bitwig's modulation list of each parameter (`uUL.beI(Wrh)`; a Grid parameter `Ae2` is a `Wrh`); by source, a row per modulation output of the module (`pls.beI(ssE)`, from `dy3.byf().ogS()`).
- The SubGrid panel has a **Member modulation** section below Modulation crossing: a tab choice (By destination / By source, one for every SubGrid), then one fold row per member that has modulation ("▸ ADSR   2 modulated knobs, modulates 1 knob"), and a line counting the members without any.
- Click a row to unfold it: By destination shows Bitwig's own modulation list for each modulated knob of that member; By source shows Bitwig's own row for each of its modulation outputs. Amounts, removal and Undo are Bitwig's own. Rows start folded; the native widgets are built only for unfolded members (unfolding rebuilds the panel).
- Counts come from the live device (`CrossingModulation.members`): device modulators, other members and modules outside all count. They are read when the panel is built; a routing added or removed while the SubGrid is selected shows after selecting it again (the open native lists update themselves).
- Unfolded members are kept per SubGrid for the session.

## 0.1.0-dev.143: drag start

- **User: the drag starts with a "reserved" mark (dev.142 log).** Two causes. (1) The guard of dev.142 did not fire: the first drag-over event came a few ms after the move's first step, so the move looked older than the drag, and the insert still began 130 ms in (a preview parked in the Grid). A move step now also marks the start of a drag, so the guard holds from the first step. (2) The first target Bitwig gives is up to a cell from the grabbed module's view cell (view (1,-1) → first target (2,-1); (2,3) → (2,2)), so the first step jumped a cell and was refused next to a neighbour. A view move is now measured from the drag's first target (`FIRST_TARGET`): the first step is always (0,0), and the module follows the pointer from there.

## 0.1.0-dev.142: no insert during a view move

- **User: dragging interferes with the other views (probe and SubGrid views; dev.141 log).** During a view move refused over an occupied cell, Bitwig asked again while the pointer rested with a module drag (VVQ) that did not count as this Grid's own modules, and the probe began an insert for it: a preview parked in the Grid at the parking spot, which every open view reacts to. The earlier logs show it too (68 times). While a view move of the current drag is under way (a move step since the drag-over stream began, and the stream still going), such a drag is now "not allowed" there, never an insert, in the probe view and in SubGrid views. A copy (modifier held) and drags from another Grid are unchanged. The log describes that drag object once ("a module drag during a view move is not a move of this Grid's modules …"), to find out what it is.

## 0.1.0-dev.141: SubGrid-view drags, Undo names

- **Dragging members in a SubGrid view (user: glitches; dev.140 log).** Bitwig asks for the drop target with more than one drag object for one drag. In a SubGrid view a drag counted as a move only when every dragged module was a member; one object failed that check, so the same drag also went down the insert path (park and drag, dev.137): the member was parked at the Grid's parking spot, and Bitwig logged an internal error on the drop. A drag of the Grid's own modules is now always a move in a SubGrid view, as in the probe view (a copy, with the modifier, still inserts). If a drag carries modules that are not members, the log names them once ("a move in … carries …").
- **Undo / Redo names (user: it said "Change").** Bitwig names the next Undo and Redo from its own history (`diF.PJ3()`, `gNZ()`), so a probe step showed Bitwig's last step's name. Two hooks (`probe-undo-name`, `probe-redo-name`) give the probe step's name while it is next ("Move 1 module(s) in the view", "Create SubGrid 2", …).
- **Modulator name:** dev.140 named the pasted LFO "ADSR": the name search inside the modulator reached the Grid module it modulates. Grid modules are now skipped, and the candidates are logged once ("device modulator name candidates …").

## 0.1.0-dev.140: option A fix, undo safety

- dev.139 pasted the slot LFO and logged the routing as made, but it did not show (test 134). The setup's flag argument (`dr2.Gef(…, boolean, …)`) is stored in the field read by `tWW()` (default on); dev.139 copied `ymo()`, a different flag (default off). The routing now copies `tWW()` and is checked against it; the log shows all four flags and the mode.
- Device modulators are named by the device inside the modulator (dev.139 read "CONTENTS", the container's name).
- **Undo safety, part 1: nothing is lost to Bitwig's own Undo.** Before, when some members of a SubGrid left the Grid (Delete, or Undo of the step that added them), they were dropped from it for good, with their rows and row names; when they came back (Undo, Redo) they were loose modules. Now each is kept aside with its rows and their places (`Group.departed`, checked each tick in `SubGrids.tickParked`), and rejoins, rows and names included, when it comes back: by identity, else by cell and kind, but only after an Undo or Redo has run since it left (`SubGrids.undoCount`, bumped by the undo hooks), so a module placed later at that cell is not taken. A whole SubGrid set aside (dev.63) now keeps its rows too. Kept for the session (not saved with the project).
- **Undo safety, part 2: probe changes are Undo steps.** With the dev.95 mechanism (`ProbeUndo`; a probe step answers Ctrl+Z while it is the latest action, then Bitwig's own steps), these are now undoable and redoable: create SubGrid; rename and colour (SubGrid, harness, tag colour); expose, unexpose, row rename, row reorder, removing not-found rows; moving modules, SubGrid blocks and harness/tag blocks in the probe view; placing a harness or tag block; renaming a tag. A receiver tag rename that moved real cables stays Bitwig's own step (its cables), so the tag keeps following them. Probe steps do not show in Bitwig's Undo History list, and go when the project closes.

## 0.1.0-dev.139: option A, device modulators come with the import

- **Inspector (user: the label column cut the text off):** the Modulation section uses full-width lines: "Modulation crossing: N", then two lines per routing: "Device LFO → ADSR Attack" and "↳ needs the import option" (or "not saved: source outside", "dropped: target outside"). Device modulators show their own name (`Mmq.az_()`), not the class name.
- **Import list:** the amber note on the preview bar ("N modulations won't be kept ▾") opens a list under the bar: each routing and what to do about it ("route it again after Insert"). Click the note again, Insert or Cancel to close it.
- **Option A (`ModulatorImport`; user's refinement: add the routing ourselves):** a checkbox on the preview bar, "☑ Bring N device modulators", on by default, shown when the preset's device has slot modulators routed to its modules. The preset device is kept until Insert or Cancel. On Insert, each such modulator is pasted into the device's modulator section with Bitwig's own modulator paste (a copy that keeps its settings, placed right of the existing slots), then each of its routings is made again from the pasted modulator's matching source to the same parameter (by id) of the new module (the import's own copy of that preset module), with the same amount and mode, through the source's own set-modulation method, in one transaction. No lookup by name or position: the pasted modulator is the one new slot. Each routing is checked; one that is not made is logged with the reason. Turning the box off counts those routings in the amber note.
- **Undo:** the module import, each modulator paste and the routings are separate undo steps (Bitwig's paste makes its own); undo them in turn.
- **Not handled yet:** a slot modulator modulating another device modulator, and modulators that are already in the device (always a new one is added).

## 0.1.0-dev.138: modulation crossing a SubGrid, first part

Design "A and B" (approved 2026-12-18, sketched in the session). This build has the analysis, B1 and B3; A is next:
- **Analysis** (`CrossingModulation`, reads only): when a SubGrid is saved as a preset, the live device's routings crossing its boundary are listed in three kinds: a device modulator routed to a member (comes with the import only with option A), a Grid module outside routed to a member (not in the preset), a member routed to a parameter outside (dropped on import). Logged at save ("SubGrid preset save: <name>: N modulation(s) won't fully come along: ...").
- **B3:** the list is saved in the preset's side file (`"modulation"`); on import, the preview bar says "N modulations weren't kept" in amber, and the log lists them.
- **B1, as an Inspector section (the user's choice):** the save goes through Bitwig's own file dialog, which the probe cannot add a list to. Instead the SubGrid's Inspector panel has a Modulation section: "none crosses the boundary", or "N routings won't fully come along in a preset" and one row per routing, labelled Import option (device modulator → member), Not saved (source outside) or Dropped (target outside). Read when the panel is built: select the SubGrid again after changing modulation.
- **A:** jar study so far: Bitwig can copy one modulator slot (`clipboard.modulator.YEs(QFr)`) and paste it into a device's modulator grid (`itZ.Gef(x, y, context)` → insertion point → `ila`, the same operation path the module import uses); a parameter's routings can be copied with only chosen routings (`ac.beI(Ae2, List<dr2>)`) and pasted onto another parameter (`Ae2.Gef(ac)`). The copied routing finds its source through a locator (`av`) that looks a modulator up by its id first, then by slot position and type: a pasted modulator gets a new id, so the routing would resolve by position and type, and could pick an existing modulator of the same type at that position. Needs a live run to settle.
