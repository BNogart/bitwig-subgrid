# Devices: SubGrid 0.3.0 (beta)

A Patchbay mod for Bitwig Studio's Grid (Poly Grid and FX Grid). It lets you organise a large patch:
collapse modules into **SubGrids**, bundle cables into **harnesses**, and connect ports by name with
**port tags**. All of this lives in an alternate view of the Grid. **The Grid itself and its sound never change**:
Bitwig's own Grid view still shows every module and cable as usual.

## Requirements

- Bitwig Studio **6.1.7** on **Windows x64**. Only that combination has been tested.
- Patchbay (BML 0.36), with **Framework: Actions and Menus** 0.9.0-dev.4 or later and **Framework: Inspector**
  0.3.0-dev.2 or later.
- Install the zip through Patchbay.

> **Tested only on Windows with Bitwig 6.1.7.** The mod hooks into Bitwig's internals. Patchbay translates them to
> other Bitwig versions and to macOS and Linux, but nothing else has been tested. If you update Bitwig and something
> misbehaves, please report it. Your projects are safe either way: they open in plain Bitwig, and the SubGrid side
> file is simply unused.

## Getting started

1. Show a Poly Grid or FX Grid device.
2. Right-click a module or the device and open the **Grid View Probe** submenu:
   - **Show Grid View Probe** docks the view in the main window.
   - **Show Grid View Probe (Floating)** opens it in its own window.
   The title bar's **Undock** / **Dock** buttons switch between the two.
3. Everything you do to knobs, cables and modules in this view edits the real device, with Undo as usual.
4. Opening the view selects its Grid device in the track, as clicking the device does, so Bitwig's **Inspector**
   shows the SubGrid and Harness panels from the first click. Selecting another device (an Arpeggiator, say)
   deselects the view's SubGrid or harness and Bitwig's Inspector shows that device; clicking a SubGrid or
   harness again selects the Grid device again.

## SubGrids

A SubGrid is a group of modules shown as one block. Only the view changes; the modules stay in the Grid.

- **Create:** select modules, right-click one, **Create SubGrid**.
- **The block:** shows the module count and one pin per port wired across its edge. Cables between members are
  hidden. Exposed inputs that drive a knob show that knob on the block.
- **Open:** double-click the block, or **Open contents**, to see and edit its modules in their own view. The
  **Inputs** and **Outputs** panels list the ports the block shows; drag a port onto them to expose it, drag rows
  to reorder them, rename them.
- **Inspector:** name, colour, **Active** (switches all members on or off; the block and its knobs turn grey),
  exposed parameters, **Open contents**, **Explode**, **Save as Grid preset**.
- **Explode:** removes the block and shows its modules again (nothing is deleted).
- **Delete:** deletes the SubGrid with its modules. **Undo** brings everything back, block included.
- **Presets:** **Save as Grid preset** saves the members as a Grid preset; **Import Preset as SubGrid...** (device
  menu) brings a Grid preset in as a new SubGrid. The preset holds the Grid only: the device's FX chains (Pre, Post
  and Wet FX) are left out. Samples and wavetables the members use are embedded as Bitwig's own Save Preset does by
  default. If a file is missing, the save stops and a notification names it.

## Harnesses

A harness carries several signals as one thick cable between an **origin** block and a **destination** block.

- Add them from the **Routing** category of the Grid's module menu, or the right-click menu on empty space.
- Wire outputs into the origin's inputs, join origin and destination with the harness cable, then wire the
  destination's outputs to their targets. Each channel is a real Bitwig cable from source to target, drawn through
  the harness.

## Port tags

A port tag is a named, wireless connection. Tags with the same name in one view are one connection.

- **Add:** right-click empty space, **Port Tag → Add Port Tag...**.
- Wire an output into a tag: it becomes the **sender**. Wire a same-named tag to inputs: it becomes a **receiver**.
  Each receiver's connection is a real Bitwig cable from the sender's source.
- One sender per name. Hover or select a tag to see its partners; **Go to** in the Inspector jumps to them.
- Harnesses and port tags belong to one view: a tag inside a SubGrid only connects inside that SubGrid.

## Selecting and moving

- **Click** selects a block. **Ctrl-click** adds or removes a block or module, as in Bitwig. **Shift-click** is
  Bitwig's range select for modules.
- **Box selection** takes modules and blocks; hold Ctrl to add to the selection.
- **Drag** any selected item to move the whole selection (one Undo step).
- **Delete** deletes everything selected: modules, SubGrids (with their modules), harness and tag blocks.

## Saving

SubGrids, harnesses and port tags are saved in a side file next to the project, `<project>.subgrids.json`. It is
written only after Bitwig saves the project. **Keep it next to the project** when you copy or move the project;
without it the project opens normally, just without SubGrids, harnesses and tags.

## Known issues and limits

- **Several docked views of the same Grid** can conflict (they share one editor slot). Use one view per Grid.
- **Modulation across a SubGrid's edge** (a device modulator routed to a member, for example) is not kept when the
  SubGrid is saved as a preset; on import, the preview says how many were not kept.
- Not yet confirmed in testing: removing a wire by **double-clicking a harness or SubGrid pin**; dragging a cable
  **backwards** (from an input to an output) on those pins; **Undo of a group move**.
- The menus and window still say **Grid View Probe**.
- **Expected log lines:** the first time the Device and the module Inspector are built, the Inspector framework logs
  `block grid-view-probe/subgrid|harness|probe-selection|subgrid-module|harness-module: content failed; block not
  shown` with `content returned null`, once each. That is how a SubGrid, Harness or Selection panel is left out while
  nothing of the probe is selected, not an error. Report a selected item with no panel, or a blank Inspector.
- Tested only on Windows with Bitwig 6.1.7 (see Requirements).

## Reporting problems

Please include the version (0.3.0), what you did, a screenshot, and Bitwig's log
(`%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log`, lines starting with `[grid-view-probe]`).
