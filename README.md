# DrivenByMoss — Novation Launchkey 49 Mk3 (Custom, macOS)

A custom **macOS** fork of [DrivenByMoss](https://github.com/git-moss/DrivenByMoss) by **Jürgen Moßgraber**, tailored for the **Novation Launchkey 49 Mk3** and **Bitwig Studio 6.2+**.

> **Upstream & License:** Built on **DrivenByMoss 26.8.1** (Bitwig Extension API 21) and licensed under **LGPLv3** — see `LICENSE` for details. All credit for the DrivenByMoss framework goes to Jürgen Moßgraber ([mossgrabers.de](http://www.mossgrabers.de/Software/Bitwig/Bitwig.html)).

> **Full button & workflow map:** See the [Quick Reference Guide (LAUNCHKEY_49_MK3_CUSTOM_GUIDE.md)](LAUNCHKEY_49_MK3_CUSTOM_GUIDE.md).

---

## Requirements

- **macOS** (Apple Silicon & Intel) — uses JNA for native CoreMIDI passive listening and CoreGraphics keyboard events
- **Bitwig Studio 6.2+** *(the Collections 2×8 pad mode is automatically gated to Bitwig 6.2+; other features work on earlier 6.x versions)*
- **Novation Launchkey 49 Mk3** *(other Mk3 sizes should work as well, using the `Launchkey 49 Mk3 (Custom)` controller entry)*

---

## Custom Features

### 1. Retrospective Capture MIDI (Launchkey + External CoreMIDI Sources)
Press **`Capture MIDI`** to capture what you played over the past **5 minutes** (up to **128 bars**) — even when recording was not armed.

- **Multi-source passive CoreMIDI capture (macOS):** Listens passively via JNA CoreMIDI to external MIDI inputs (such as MPE controllers or e-drum kits) **without** claiming Bitwig's exclusive MIDI port locks.
- **Configurable source selection:** Under **Settings → Controllers → Launchkey 49 Mk3 (Custom) → Capture MIDI**, choose **`Capture Sources`**:
  - **`All MIDI Inputs`** *(default)* — captures the Launchkey keyboard plus all detected eligible external CoreMIDI sources (Launchkey and DAW-control ports are excluded automatically).
  - **`Selected Below`** — enable/disable `Launchkey Keyboard` and individual external MIDI sources live without restarting Bitwig.
- **Hot-plug & memory:** Newly connected MIDI devices are detected automatically every 2 seconds while Bitwig runs, and previously seen sources are remembered so they remain selectable in settings even when powered off at startup.
- **Musical clip creation:** While **transport is playing** (even if you hit *Stop* right before pressing Capture), keeps the entire playback pass from the first note with no 2.5 s gap split. While stopped, splits phrases on silence gaps (> 2.5 s). Supports sustain pedal (`CC64`) and MPE channels, creates a native Bitwig clip at 1/64-note resolution (loops reliably), automatically scrolls down (or creates a new scene) if visible slots are full, and only launches the clip when transport is already playing.
- **Stopped Tempo Match (`Capture MIDI → Stopped Tempo Match`):** When playing freely while transport is stopped, estimates steady played tempo (6+ rhythmic onsets over ≥ 1.5 s, with rubato/short-phrase fallback) and stretches note positions and durations to the project BPM. Choose **`Off`**, **`Stretch Only`**, or **`Stretch + Original`** *(default — creates both `Stretched <from>-><to>` and `Original` stacked on the same track for instant 1-press A/B comparison on the Session pads)*.
- **Fallbacks:** Empty buffer creates an empty clip with overdub; **`Shift` + `Capture MIDI`** creates an empty clip without overdub. *(Note: continuous CC/MPE expression curves are not stored due to current Bitwig Controller API limits — only notes, velocity, duration, and MIDI channel.)*

### 2. Bitwig 6.2+ Collections 2×8 Pad Mode (Browser View)
Automatically activates when the Bitwig Browser opens:

- **Clean browser start:** Clears leftover search text and selects *My Library* without changing the track's currently loaded sound. Displays the track's active preset name on the Launchkey LCD.
- **Top row (1–8):** Selects/filters Bitwig collections 1–8 via `smartCollectionColumn()` and moves focus to the results list. Pressing the currently active collection returns to *My Library* while keeping the active preset selected. When switching to a collection, the current preset stays selected if it belongs to that collection; otherwise the first preset is selected automatically (toggleable under **Workflow → Auto-Select First Preset on Collection Change**).
- **Bottom row (1–8):** Assigns/removes collections 1–8 directly via Bitwig's native `focus_file_list` + `toggle_collection1..8` actions (no mouse clicks or digit keystrokes). Pad colors and live membership brightness (bright = assigned, dim = unassigned) are read dynamically from your own Bitwig `.collection` files.

### 3. Random Preset Navigation in Browser
While the Bitwig Browser is open:

- **Long-press `▲` or `▼`** to toggle **Random Mode** (LEDs turn **magenta**).
- **`▼`:** Jumps to a random preset in the current collection (scrolled and highlighted in the browser list).
- **`▲`:** Steps back through the random history (up to 50 presets).

### 4. Third-Party Plugin Window Preset Navigation (macOS)
When a third-party plugin window is open on the selected track:

- **`▲` / `▼`** (lit sky blue) send **Up / Down Arrow** keys directly to the plugin window (**long-press** also sends **Return**).
- **`Scene 1`** (lit white) sends **Return**.
- Hold **`Scene 2` + `▲` / `▼`** to scroll Bitwig scenes without closing the plugin window.
- Toggleable under **Workflow → Plugin Window Preset Navigation** (`On` by default).

> **Note:** macOS requires **Accessibility permission** for Bitwig Studio (**System Settings → Privacy & Security → Accessibility**) for virtual keyboard events to reach plugin windows.

### 5. Smart `Device Lock`
- **Short press:** Pins/unpins the selected device (*Device Lock*).
- **Long press:** Opens/closes the **Bitwig Browser** on the track's **first active instrument** (automatically skipping Note FX like *Humanize* or *Note Transpose* and bypassed devices).
- **`Shift` + press:** Opens/closes the **plugin window** for the track's first active instrument.
- When **Device Lock** is pinned (or on tracks with no active instrument), it acts directly on the selected device.

### 6. Device Macro Fader Buttons (Peek, Reset, A/B & Modified LEDs)
When the faders are in **`Device`** mode and the **Bitwig Browser is open** (or when **`Device Macros`** is active manually):

- **Macro-colored LEDs:** The 8 RGB buttons below the faders light up in Bitwig's 8 Remote Control macro colors (off if a slot is empty).
- **Modified indicator:** Buttons dim automatically when a macro is moved away from its baseline value and return to full brightness at baseline or after reset *(Bitwig's API has no `getDefaultValue()`, so baselines are captured automatically on preset/track/device/page changes and on reset)*.
- **Short press:** **Peeks** the macro name and current value on the Launchkey LCD without changing the sound.
- **Long press:** **Resets** the macro to its default value (`resetValue()`).
- **3-way `Arm/Select` button:** In `Device` or `Volume` fader mode, short press cycles **`Track Select` (Volume faders) → `Record Arm` (Volume faders) → `Device Macros` (Device faders)** with automatic hardware sync (otherwise `Select ↔ RecArm` without changing Send/Custom fader mode). **Long press** in `Device` mode resets **all 8 macros** to their captured preset baselines (`Reset All`). **`Shift` + press** in `Device` mode toggles **Macro A/B** comparison between the preset's captured baseline (**`Original (A)`**) and your tweaked values (**`Tweaked (B)`**) without losing your edits.
- **Configurable default:** Choose **`Default Fader Button Mode`** under **Workflow** (`Track Select`, `Record Arm`, or `Device Macros`) for when the Browser is closed.

### 7. Workflow & Visual Polish
- **Save Preset Variant (`Shift` + `Loop`, macOS):** Focuses the Device Panel on the track's active instrument, opens Bitwig's **Save Preset to Library** dialog (preserving original Creator, Category, Tags, and Description), auto-fills the next free `<Name>_var1` / `_var2` variant name (resolving your configured Bitwig User Library path from Bitwig's `.prefs` so variants sort neatly below the original), and after saving automatically adds the new preset to the same Bitwig collection(s) as the original in a single Browser pass. Also works while the Popup Browser is open (automatically commits and closes it first, keeping the auditioned preset and macro tweaks), and strips `_mut<N>` from mutated presets so saved variants inherit clean naming and the original preset's collections.
- **Deep Synth Mutate & Macro Mutate (`Long-press Capture MIDI`, macOS):** Configurable under **Workflow → Synth Mutate Amount** (`Subtle`, `Medium` default, `Wild`). Performs deep internal synth parameter mutation via bundled `scripts/mutate_synth.py` (with local dev override) for **u-he Zebra 3** (CLAP & CTRL-E), **u-he Zebralette 3** (CLAP), **u-he ZebraHZ** (CLAP), **u-he Diva** (CLAP), **u-he Hive** (CLAP), **u-he Repro-1 / Repro-5** (CLAP), **Expressive E Noisy 2** (VST3 & CTRL-E), and **Kilohearts Phase Plant v2** (VST3 & CTRL-E), preserving tuning/volume/routing safety, writing temporary `.bwpreset` files to `<Synth>/_Mutated/` (auto-pruned to newest 8), and auto-loading via Bitwig Browser (also works while the Popup Browser is open). Automatically falls back to pure-Java **Macro Mutate** (mutating the 8 Remote Control macros, skipping volume/gain/pan/pitch/tune) on all other synths, Phase Plant v1 binary presets, or unsaved presets — working seamlessly with **Macro A/B** (`Shift + Arm/Select`), **Reset All**, and **`Shift + Loop`**.
- **`Default Fader Mode`** setting under **Workflow** (`Device` default, `Volume`, `Send 1`, `Send 2`), automatically synced to the Launchkey hardware on connect.
- **`Master Fader Mode`** setting under **Workflow** (`Master Volume` default, or `Selected Track Volume` so the 9th fader follows the selected track live and displays its name + volume on the Launchkey LCD across all fader modes).
- **`Keep Plugin Window Closed After Browser`** setting under **Workflow** (`On` default / `Off`). Automatically closes a plugin window that Bitwig pops open after closing the Browser if it was not already open before browsing.
- **`Follow Selected Clip (Grid Focus)`** setting under **Workflow** (`On` default / `Off`). Automatically scrolls the Launchkey 2×8 track/scene pad frame onto any Clip Launcher clip you click with the mouse if it is outside the currently visible frame, without interfering with manual `▲` / `▼` or `Shift` + `◄ / ►` scrolling.
- **`Playing Clip Pad Action`** setting under **Workflow** (`Retrigger` or `Stop` as short-press action on playing clips; long-press does the opposite). Hold **`Scene 1` + Clip Pad** in Session view to trigger the **opposite action on press** (quantized, without long-pressing) (retrigger/launch in *Stop* mode; stop track clip in *Retrigger* mode) without launching Scene 1.
- **Launch Quantization pad selector (`Hold Quantize` in Session view):** Top row selects `None`, `1/16`, `1/8`, `1/4`, `1/2`, `1 Bar`, `2 Bars`, `4 Bars`; bottom Pad 1 selects `8 Bars` (blue pads, active value in red; quick tap still quantizes the selected clip, and `Shift` + `Quantize` still cycles Record Quantization).
- **Quick Session actions in `Hold Scene 2` (*Pad Mode Select*):** Top row sets **New Clip Length** (`1 Beat`, `2 Beats`, `1 Bar`, `2 Bars`, `4 Bars`, `8 Bars`, `16 Bars`, `32 Bars`; orange, active length in red); bottom Pads 1–6 select pad mode; unlit **Pad 7** runs **Capture & Insert Scene** (`createSceneFromPlayingLauncherClips()`); unlit **Pad 8** runs **Stop All Clips** without stopping transport.
- **Track-colored clip feedback:** Playing/pulsing and queued/stopped clips pulse or blink using the track's color instead of always green.
- **Full Bitwig 6.2 color palette support:** 27 distinct pad colors across all 8 built-in palettes (*Classic, Overcast, Demeter, Ice Pops, Kelvin, Madeira, Phobos, U-Bahn*) plus custom user palettes.

---

## Installation (Pre-built Release)

1. Download **`Launchkey49Mk3Custom.bwextension`** from the **Releases** page.
2. Copy it to:
   ```text
   ~/Documents/Bitwig Studio/Extensions/
   ```
3. Restart Bitwig Studio and select **Novation → Launchkey 49 Mk3 (Custom)** under **Settings → Controllers**.
4. *(Optional, for Plugin Window Preset Navigation)* Grant Bitwig Studio access under **System Settings → Privacy & Security → Accessibility**.

---

## Building from Source

1. Install **JDK 21+** and **Maven**.
2. Run in this repository's root:
   ```bash
   mvn install -DskipTests
   ```
3. Copy the built `.bwextension` / shaded JAR to `~/Documents/Bitwig Studio/Extensions/Launchkey49Mk3Custom.bwextension` and restart Bitwig Studio.
4. For upstream build details and scripts, see the original [DrivenByMoss](https://github.com/git-moss/DrivenByMoss) repository.
