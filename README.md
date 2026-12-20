# SubGrid for Bitwig Studio

A [Patchbay](https://github.com/shaboogen-dev/Patchbay) mod for Bitwig Studio's Grid (Poly Grid and FX Grid).
It helps you organise large patches:

- **SubGrids:** collapse modules into one block with pins, and open it in its own view.
- **Harnesses:** carry several signals as one cable between two blocks.
- **Port tags:** connect ports by name, without a cable.

All of this lives in an alternate native view of the Grid. **The Grid itself and its sound never change**: Bitwig's
own Grid view still shows every module and cable.

**Status:** beta, version 0.2.0. Tested only on Windows with Bitwig 6.1.7.

| Mod | Download |
|---|---|
| Devices: SubGrid | [Releases](https://github.com/BNogart/bitwig-subgrid/releases) (`grid-view-probe-<version>.zip`) |

## Install

- **Patchbay Launcher:** Sources → Mods → **+ Add**, type `BNogart/bitwig-subgrid`, click **Check**. The launcher
  also installs the two frameworks it needs.
- **By hand:** download the zip from [Releases](https://github.com/BNogart/bitwig-subgrid/releases) and add it in
  Patchbay with **Mods → Add Mod…**. It needs **Framework: Actions and Menus** 0.9.0-dev.4 or later and
  **Framework: Inspector** 0.3.0-dev.2 or later.

## Use

The user guide, with the known issues: [grid-view-probe/BETA.md](grid-view-probe/BETA.md).

## Source

The mod's source is in [grid-view-probe/](grid-view-probe) (the folder is named after the mod's id,
`grid-view-probe`). `build.ps1` builds it with Patchbay's mod kit on Windows. The mod calls Bitwig's internal
classes by name; it contains no Bitwig code. [grid-view-probe/README.md](grid-view-probe/README.md) is the
development log.

## Licence

MIT, see [LICENSE](LICENSE). Credits: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
