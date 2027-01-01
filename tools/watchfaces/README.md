# Walkly watch faces

Sources of the files in `app/src/main/assets/watchfaces`, for the Redmi Watch 6. `faces.py` holds the faces, `kit.py` draws them and packs the `.face` file, `engine.lua` runs on the watch, `icons.js` draws the icons, `render/ghiera.py` renders the metal case of Rugged with Blender (`ghiera.png`, lit with a studio light that comes with Blender), `icons_mask.py` finds which parts are icons, so that they keep their colors (the `.txt`, `.bg.png` and `.view.png` files next to each face), `sempre.py` draws the always-on screen (format: `formato-always-on.md`, in Italian), `sempre_app.py` prepares for the app its preview and icons (`.always.webp`, `.always.png`; run it for every new face), `controlla.py` checks that no preview is empty (it also runs before every build), `sim.js` runs a face in the simulator of [hassan-xsf/watchfaces](https://github.com/hassan-xsf/watchfaces).

Build with `python3 faces.py <output folder> [face]` (needs Pillow and the fonts below).

- Walkly's own parts: AGPL-3.0-or-later, like the rest of the project.
- [Inter](https://github.com/rsms/inter), [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) and [Liberation Serif](https://github.com/liberationfonts/liberation-fonts): SIL Open Font License 1.1. The files hold drawn digits and words, not the fonts.
- Some icon outlines (heart, flame, drop, walk, Bluetooth, bolt, cloud) come from [Material Icons](https://github.com/google/material-design-icons), Apache License 2.0; colors and sizes are changed.
- The way `engine.lua` reads data follows the watch faces by Hassan Shakil:

```
MIT License

Copyright (c) 2026 Hassan Shakil

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
