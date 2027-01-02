# Novation Launchkey 49 Mk3 (Custom) — Quick Reference for Bitwig 6.2+

> **Note:** This guide covers every button, view, LED color code, and custom feature in **Launchkey 49 Mk3 (Custom)** (`Launchkey49Mk3Custom.bwextension`), a macOS fork of DrivenByMoss for Bitwig Studio 6.2+.

---

## 1. Custom Features in This Version

| Feature | Behavior |
| :--- | :--- |
| **Scene & clip blinking** | Playing clips (pulsing) and queued / stopped clips (blinking) use the **track's color** instead of always green. Empty *armed* tracks remain red. |
| **Bitwig color palettes** | Supports all 8 built-in Bitwig 6.2 palettes (**Classic, Overcast, Demeter, Ice Pops, Kelvin, Madeira, Phobos, U-Bahn**) with 27 distinct pad colors, plus custom user palettes. |
| **Plugin Preset Navigation** *(macOS)* | When a **third-party plugin window is open** on the selected track (u-he, Serum, Pigments, Vital, etc.), **`▲` / `▼`** (next to the pads) light up **sky blue** and send Up / Down Arrow keys directly to the plugin window, while **`Scene 1`** lights up **white** and sends **Enter (`Return`)**. **Long-pressing** `▲` / `▼` sends Up / Down Arrow + Return. When the window closes, the buttons return to their normal functions. Can be toggled under **Bitwig → Settings → Controllers → Launchkey 49 Mk3 (Custom) → Workflow → Plugin Window Preset Navigation** (`On` by default / `Off`). *(Requires macOS Accessibility permission for Bitwig Studio.)* |
| **Scene scrolling with open plugin window** | Hold **`Scene 2`** *(Stop/Solo/Mute)* + **`▲` / `▼`** to scroll scenes up and down in Bitwig while a plugin window is open (without launching Scene 2). |
| **Default Fader Mode** | Under **Workflow → Default Fader Mode**, choose the startup mode for the faders (**`Device`** by default, or `Volume`, `Send 1`, `Send 2`). The Launchkey hardware syncs automatically on connect. |
| **Master Fader Mode (`Master Fader Mode`)** | Under **Workflow → Master Fader Mode**, choose whether the 9th fader controls **`Master Volume`** *(default)* or **`Selected Track Volume`** (follows the selected track live without restarting Bitwig and displays track name + volume on the Launchkey LCD across all fader modes). |
| **Device Macro Fader Buttons (`Default Fader Button Mode`)** | When the faders are in `Device` mode and the **Bitwig Browser is open** (or when **`Device Macros`** is selected), the 8 buttons under the faders light up in **Bitwig's 8 Remote Control macro colors** (red, orange, yellow, green, cyan, blue, purple, pink — off if empty). Buttons for macros moved away from their baseline value light **dimmer**, returning to full brightness at baseline or after reset *(Bitwig's API has no `getDefaultValue()`, so baselines are captured automatically on preset/track/device/page changes and on reset)*.<br>• **Short press (buttons 1–8):** Shows macro name and current value on the Launchkey LCD without changing the sound (*Peek*).<br>• **Long press (buttons 1–8):** Resets the macro to its default value (`resetValue()`).<br>• **Default outside the Browser:** Choose under **Workflow → Default Fader Button Mode** (`Track Select`, `Record Arm`, `Device Macros`).<br>• **`Arm/Select` button:** In `Device` or `Volume` fader mode, short press cycles **`Track Select` (Volume faders) → `Record Arm` (Volume faders) → `Device Macros` (Device faders)** with automatic hardware sync (otherwise `Select ↔ RecArm`). **Long press** resets **all 8 macros** to their captured preset baselines (`Reset All`) in `Device` mode. **`Shift` + press** in `Device` mode toggles **Macro A/B** (`Original (A) ↔ Tweaked (B)`). |
| **Save Preset Variant (`Shift` + `Loop`)** *(macOS)* | Focuses the Device Panel on the track's active instrument (or pinned device), opens Bitwig's **Save Preset to Library** dialog (preserving Creator, Category, Tags, and Description), and fills in the next free **`<Name>_var1`** / **`_var2`** variant name (automatically locating your configured Bitwig User Library from Bitwig's `.prefs`). After you press **Enter** to save, the script briefly opens the Browser once to add the new preset to the **same Bitwig collection(s)** as the original without changing your sound. Also works while the Popup Browser is open (commits and closes it first, keeping the auditioned preset and macro tweaks), and strips `_mut<N>` from mutated presets so saved variants inherit clean naming and the original preset's collections. |
| **Deep Synth Mutate & Macro Mutate (`Long-press Capture MIDI`)** *(macOS)* | Under **Workflow → Synth Mutate Amount**, choose **`Subtle`**, **`Medium`** *(default)*, or **`Wild`**. Performs deep internal parameter mutation via bundled `scripts/mutate_synth.py` (with local dev override) for **u-he Zebra 3** (CLAP & CTRL-E), **u-he Zebralette 3** (CLAP), **u-he ZebraHZ** (CLAP), **u-he Diva** (CLAP), **u-he Hive** (CLAP), **u-he Repro-1 / Repro-5** (CLAP), **Expressive E Noisy 2** (VST3 & CTRL-E), and **Kilohearts Phase Plant v2** (VST3 & CTRL-E), writing temporary `.bwpreset` files to `<Synth>/_Mutated/` (auto-pruned to newest 8) and auto-loading via Bitwig Browser (works with open Popup Browser too). Automatically falls back to pure-Java **Macro Mutate** (8 Remote Control macros, skipping volume/gain/pan/pitch/tune) on all other synths, Phase Plant v1 binary presets, or unsaved presets. |
| **Retrospective Capture MIDI (configurable sources)** | **`Capture MIDI`** listens continuously in the background (last **5 min**, up to **128 bars**) from the **Launchkey 49 Mk3** keyboard and external MIDI inputs — passively via **macOS CoreMIDI (JNA)**, with no conflict with Bitwig's exclusive port locks — supporting sustain pedal (`CC64`) and MPE channels. Under **Bitwig → Settings → Controllers → Launchkey 49 Mk3 (Custom) → Capture MIDI**, set **`Capture Sources`** to **`All MIDI Inputs`** *(default)* or **`Selected Below`** with individual **On/Off** toggles for **`Launchkey Keyboard`** and each detected/remembered external MIDI source (e.g. MPE keyboards or e-drum kits; newly connected devices are detected every 2 s and remembered for future startups). While **transport is playing** (even if you hit *Stop* right before *Capture MIDI*), the full playback pass is captured from the first note with no 2.5 s silence split; while stopped, phrases are still split on silence > 2.5 s. Pressing the button creates a new native Bitwig clip at **1/64-note resolution** that loops reliably, automatically scrolling down (or creating a new scene) if visible slots are full. The clip only launches automatically if transport is already playing. An empty buffer falls back to creating an empty clip with overdub (`Shift + Capture MIDI` always creates an empty clip without overdub). Under **Capture MIDI → Stopped Tempo Match**, choose **`Off`**, **`Stretch Only`**, or **`Stretch + Original`** *(default)*: when transport is stopped and you play a steady rhythmic phrase (≥ 6 onsets over ≥ 1.5 s), the script estimates the played BPM and stretches it to the project tempo — creating **`Stretched <from>-><to>`** and (in *Stretch + Original* mode) **`Original`** right below it for instant 1-press A/B on the Session pads (rubato / short phrases fall back automatically to a single unstretched clip). *(Continuous CC/MPE expression curves are not stored due to current Bitwig Controller API limits — only notes, velocity, duration, and MIDI channel.)* |
| **Smart `Device Lock` (Browser & Plugin Window)** | **Long-pressing** `Device Lock` opens/closes the Bitwig Browser, and **`Shift` + `Device Lock`** opens/closes the plugin window — both automatically target the track's **first active instrument** (skipping Note FX like *Humanize* or *Note Transpose* and bypassed devices). When **Device Lock** is pinned, or on tracks without an active instrument, the selected device is used directly. |
| **Keep Plugin Window Closed After Browser** | Under **Workflow → Keep Plugin Window Closed After Browser** (`On` by default / `Off`), automatically closes a plugin window that Bitwig opens after closing the Browser (via **OK**, **`Scene 1`**, or **`Device Lock`**) if it was not already open before browsing. |
| **Follow Selected Clip (Grid Focus)** | Under **Workflow → Follow Selected Clip (Grid Focus)** (`On` by default / `Off`), clicking a Clip Launcher clip outside the Launchkey's 2×8 red frame automatically scrolls the track and scene frame onto that clip (without moving if it is already visible, and without overriding manual `▲` / `▼` or `Shift` + `◄ / ►` scrolling). |
| **Collections 2×8 Pad Mode** *(Bitwig 6.2+ only)* | Activates **automatically** when the Bitwig Browser is open (disabled on Bitwig older than 6.2). On open, leftover search text is cleared and **My Library** is selected as the default source without changing the track's current sound. The active preset name is shown directly on the **Launchkey LCD** (no Bitwig popup notification), and the collection(s) it belongs to light up immediately on the bottom row.<br>• **Top row (1–8):** Selects/filters collections in the Bitwig Browser via `smartCollectionColumn()` and moves focus to the results list (`focus_file_list`). Bright when active; press again for *My Library* (keeps current preset selected). When switching to one of the 8 collections, the current preset stays selected if it belongs to that collection — otherwise the first preset is selected automatically (toggleable under **Workflow → Auto-Select First Preset on Collection Change**, `On` by default).<br>• **Bottom row (1–8):** Focuses the results list (`focus_file_list`) and toggles collections **`1`–`8`** natively via Bitwig's `toggle_collection1–8` actions — no mouse clicks and no digits typed into the search field. The collection(s) containing the selected preset shine **brightly**, while others stay **dim** (updates live as you browse or toggle).<br>• **Order & colors:** Names, order, and pad colors are read dynamically from your own Bitwig `.collection` files. |
| **Playing Clip Pad Action (`Retrigger` / `Stop`)** | Under **Bitwig → Settings → Controllers → Launchkey 49 Mk3 (Custom) → Workflow → Playing Clip Pad Action**, choose the short-press action on playing clips:<br>• **`Retrigger`:** Short press = **Retrigger**, long press = **Stop**.<br>• **`Stop`:** Short press = **Stop**, long press = **Retrigger**.<br>• **`Scene 1` + Clip Pad:** Opposite action on press (quantized, without long-pressing) without launching Scene 1 (retriggers in *Stop* mode; stops track clip in *Retrigger* mode). |
| **Launch Quantization (`Hold Quantize`)** | Hold **`Quantize`** in Session view to select Bitwig's default Launch Quantization on the pads (blue pads, active value lights **red**): top row = **`None`, `1/16`, `1/8`, `1/4`, `1/2`, `1 Bar`, `2 Bars`, `4 Bars`**; bottom Pad 1 = **`8 Bars`**. Quick tap still quantizes the selected clip, and **`Shift` + `Quantize`** still cycles Record Quantization. |

---

## 2. Transport & Global Buttons (Right Side)

| Button | Normal Press | With **`Shift`** | As Hold Modifier |
| :--- | :--- | :--- | :--- |
| **Play** (`▶`) | Start / pause playback | Return to Arrangement | Hold **`Play`** + **Pad** = return track to Arrangement (Session) |
| **Stop** (`■`) | Stop playback | Stop all clips on all tracks | Hold **`Stop`** + **Pad** = stop clip on that track (Session) |
| **Record** (`●`) | Start / stop recording (per Bitwig setting) | Alternate record mode | — |
| **Loop** (`⟳`) | Toggle Loop on / off | Save preset variant (`<Name>_var1`, `_var2`, … + same collections) | Hold **`Loop`** + **Pad** = alternative clip launch (Session) |
| **Capture MIDI** | Captures the last phrase played on Launchkey or selected external MIDI sources into a new clip (empty clip + overdub if buffer is empty) | Create new empty clip **without** overdub | **Long press:** Deep Synth Mutate (Zebra 3, Zebralette 3, ZebraHZ, Diva, Hive, Repro-1/5, Noisy 2, Phase Plant v2 — native & CTRL-E) or Macro Mutate fallback on all other synths |
| **Quantize** | Quantize selected clip | Cycle *Record Quantization* setting | Hold **`Quantize`** (Session) = choose Launch Quantization on pads (top row: `None`–`4 Bars`, bottom Pad 1: `8 Bars`) |
| **Click** | Toggle Metronome on / off | Tap Tempo | Hold **`Click`** + **Pad** = Alt-launch clip (`launchAlt`)<br>Hold **`Click`** + **`Scene 1`** = Alt-launch scene (`launchAlt`) |
| **Undo** | Undo | Redo | Hold **`Undo`** + **Pad** = delete clip (Session)<br>Hold **`Undo`** + **Track button** (under fader) = delete track |

---

## 3. Track, Device & Navigation Buttons

| Button | Function |
| :--- | :--- |
| **`◄ Track` / `Track ►`** | **Normal press:** Select previous / next track in Bitwig.<br>**With `Shift`:** Jump 8 tracks up / down (*previous / next track bank page*). |
| **`Device Lock`** | **Short press:** Pin / unpin selected device (*Device Lock* — lights brightly when pinned).<br>**Long press:** Open / close the **Bitwig Browser** on the track's first active instrument (or selected device if pinned / no active instrument, or insert a device on an empty track).<br>**With `Shift`:** Open / close the **plugin window** for the track's first active instrument (or selected device if pinned / no active instrument). |
| **`Device Select`** | Hardware internal device-select mode (do not use as a hold modifier). |
| **`▲` / `▼`** *(left of pads)* | **Normal (plugin window closed):** Scroll scenes up / down (green LED).<br>**Bitwig Browser open:** Steps to previous / next preset and keeps focus on the results list (`focus_file_list`) (sky blue LED). **Long-press `▲` or `▼`** to toggle **Random Mode** (**magenta LED**): short press `▼` picks a new random preset in the current collection, short press `▲` steps back through history (up to 50 presets).<br>**Plugin window open:** Short press = Up / Down Arrow; **long press** = Up / Down Arrow + **Return** (sky blue LED).<br>**Drum mode:** Octave up / down.<br>**Device Select mode:** Previous / next device on track. |
| **`Scene 2` + `▲` / `▼`** | **Plugin window open:** Scroll scenes up / down in Bitwig without closing the plugin window. |
| **`Scene 1` (`►`)** *(top right of pads)* | **Normal (plugin window closed):** Launch top visible scene (Session), toggle *Play/Select* and *Steps* (Drum), toggle device on/off (Device Select), or confirm selection (Browser).<br>**Plugin window open:** Lights **white** and sends **Enter (`Return`)** (hold **`Scene 2` + `Scene 1`** for normal scene launch). |
| **`Scene 2` (`►`)** *(bottom right of pads)* | Opens **Pad Mode Select** (Session), **Drum Configuration** (Drum: step resolution on top row, step pages on bottom pads 1–2), or cancels (Browser). |

---

## 4. Session View (2 × 8 Pads)

### Normal Use (Both Rows Are Clips)
- **Press pad with clip:** Launches the clip if stopped. If already playing, short/long press follows *Playing Clip Pad Action* (`Retrigger`: short = retrigger, long = stop / `Stop`: short = stop, long = retrigger).
- **Press empty pad on *armed* track:** Starts recording a new clip (or creates an empty clip depending on setting).
- **Long-press pad:** Selects clip / triggers long-press action.

### Session Pad Button Combinations
- **`Stop` + Pad:** Stops the track in that column.
- **`Undo` + Pad:** Deletes the clip on that pad.
- **`Play` + Pad:** Returns the track to the Arrangement.
- **`Click` + Pad / `Scene 1`:** Alternative launch/stop (*ALT-launch*) of clip or scene in Bitwig.
- **`Loop` + Pad:** Alternative launch/stop of clip (*launchAlt*).
- **`Scene 1` + Pad:** Opposite of *Playing Clip Pad Action* on press (quantized, without long-pressing) (retriggers/launches in *Stop* mode; stops track clip in *Retrigger* mode) without launching Scene 1.

### Pad Mode Select (Hold Lower `Scene 2` Button)
Holding the lower **`Scene 2`** button lets you choose what the **bottom pad row** controls in Session View, set the default length for new clips, and trigger quick global clip/scene actions:
- **Top row (left to right):** New clip length: **`1 Beat`, `2 Beats`, `1 Bar`, `2 Bars`, `4 Bars`, `8 Bars`, `16 Bars`, `32 Bars`** (orange; active length lights red).
- **Bottom row (pads 1–8):**
  1. **Green:** Normal clips on both rows (*Clips*)
  2. **Red:** *Record Arm* per track
  3. **White:** *Track Select* per track
  4. **Orange:** *Mute* per track
  5. **Yellow:** *Solo* per track
  6. **Pink:** *Stop Clip* per track
  7. **Unlit (black):** *Capture & Insert Scene* (creates a new scene from all currently playing clips)
  8. **Unlit (black):** *Stop All Clips* (stops all playing clips without stopping transport)

---

## 5. Faders, Knobs & Track Buttons

| Control | Function |
| :--- | :--- |
| **8 Knobs (top)** | Controls Pan, Volume, Send 1/2, Device Parameters, or Custom 1–4 (switch with **`Shift` + top row pads**). |
| **8 Faders** | Controls Device Parameters (default on startup, configurable under **Workflow → Default Fader Mode**), Volume, Send 1/2, or Custom 1–4 (switch with **`Shift` + fader buttons**). |
| **Master Fader (9th fader)** | Controls Master volume *(default)* or the **selected track's volume** — switch live under **Workflow → Master Fader Mode** (`Master Volume` / `Selected Track Volume`). |
| **8 RGB buttons under faders** | **Track Select:** Selects tracks / expands groups (lit in track color; selected track is brighter).<br>**Record Arm:** Toggles *Record Arm* (red).<br>**Device Macros** *(auto-active in Browser + `Device` mode, or manual)*: Lit in Bitwig's 8 macro colors (off if empty; **dimmer** when modified from baseline). Short press = **Peek** (name + value on LCD); long press = **Reset** macro.<br>**`Undo` + Track button:** Deletes the track *(in Track Select / Record Arm mode)*. |
| **Button under Master Fader (`Arm/Select`)** | **Short press:** In `Device` or `Volume` fader mode, cycles **Track Select (Volume) → Record Arm (Volume) → Device Macros (Device)** with automatic hardware sync (otherwise **Track Select ↔ Record Arm**).<br>**Long press** *(in `Device` mode)*: Resets **all 8 macros** to their captured preset baselines (`Reset All`).<br>**`Shift` + press** *(in `Device` mode)*: Toggles **Macro A/B** between the preset's captured baseline (**`Original (A)`**) and your tweaked values (**`Tweaked (B)`**). |

---

## 6. `Shift` Menus (Hold `Shift`)

While holding **`Shift`** on the Launchkey 49 Mk3, select modes directly on the pads and fader buttons:

- **`Shift` + Pad (bottom row):** Select Pad mode (*Session*, *Drum*, *Scale Chords*, *User Chords*, *Custom 1–4*, *Device Select*, *Browser*).
  - *(In **Browser**: normal press replaces the selected device; **`Shift` + Pad (Browser)** inserts a new device **after** the selected one).*
- **`Shift` + Pad (top row):** Select Knob mode (*Device*, *Volume*, *Pan*, *Send 1*, *Send 2*, *Custom 1–4*).
- **`Shift` + Fader button (1–8):** Select Fader mode (*Device*, *Volume*, *Send 1*, *Send 2*, *Custom 1–4*).

> **Tip:** **Keyboard octave shifting:** The dedicated **`Octave - / +`** buttons (and `Shift + Octave` for Transpose) are handled directly by the Launchkey hardware and work normally.
