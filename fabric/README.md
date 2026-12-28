# WebDisplays+ for Fabric 26.3

This alpha implements the Web Screen with the original block ID and texture. The Forge 1.20.1 sources and build remain in the parent project. Use a fresh test world. Legacy block entity data and other Forge blocks are unsupported.

## Build and install

For the ready-to-install jar and standalone build, see the [WebDisplays+ installation guide](../README.md#install). The following steps use an existing Prism instance.

Run from the repository root in Windows PowerShell with a Prism instance that has already launched Minecraft 26.3 with Fabric Loader 0.20.1, Fabric API 0.170.0+26.3 and the Java 25 epsilon runtime.

```powershell
.\fabric\build.ps1 -Install
```

Building requires the Windows .NET Framework 4 C# compiler. The script bundles the launcher compiled from `BraveHost.cs` inside the Fabric jar. Close Minecraft before installing. The `-Install` option copies the jar to the Fabulously Optimized(2) mods folder. Omit it to build only. Use `-Instance` and `-Prism` to override the instance folder name and launcher root.

### Brave on Windows

On Windows x64, the mod downloads the [official stable Brave ZIP](https://github.com/brave/brave-browser/releases/latest) when a display first opens or a tablet session resumes. You need internet access for this first download (about 252 MiB). No desktop Brave installation is required. The browser screen shows progress. If setup fails, check `logs/latest.log` and press **R** in the browser screen to retry.

WebDisplays checks the archive size and SHA-256 digest before extracting to `webdisplays-runtime/win64` inside the Minecraft instance. It checks for updates on first use in a new game process if at least 24 hours have passed since the last successful check. If GitHub's release API is unavailable, it uses the cached browser or a pinned download on first install. Failed updates leave the working runtime in place. To force a fresh download, close Minecraft and remove only `webdisplays-runtime/win64`.

WebDisplays runs Brave in headless mode. Each display tab has a separate page in the same dedicated browser process. Two anonymous pipes carry DevTools Protocol commands, input and JPEG frames between Java and Brave. The launcher passes the pipe handles to Brave and monitors the game process. No debugging port is opened. Minecraft uploads the newest frame to a texture for the browser interface, tablet, PiP or wall. Encoding and decoding frames can cost more CPU than the old MCEF path.

Brave stores cookies and site data under `config/webdisplays-brave/profile`. Keep this folder private. It is separate from your normal desktop Brave profile and the previous MCEF profile. Saved tab URLs still work, but you may need to log in again. The interface uses the mod's controls. Desktop Brave menus, the Shields panel and pop-up windows are unavailable. Sites that require pop-ups or DRM may fail.

The Fabric build does not require MCEF. If upgrading from an older build, back up your previous jars and browser profile before changing versions.

## Use a Web Screen

1. Find **Web Screen** in Redstone Blocks or use `/give @s webdisplays:screen 15`. To craft eight, arrange glass panes across the top, red, green and blue dye in the middle, and redstone lamps along the bottom.
2. Build a solid vertical rectangle up to 16 × 16. Leave a gap between adjoining screens.
3. Right-click the face with an empty main hand. Enter a web address in the toolbar. Press Enter or **Go** to open it locally. The first use may take time to start Brave.
4. **Share** publishes the address in the bar to the wall. Clearing the bar and clicking **Share** removes the shared address and stops the local display. Anyone with build access nearby can change it. Avoid sharing private links or credentials.

Each viewer opens the wall locally. Browsing and playback stay independent. Four walls can stay active. Moving 64 blocks away, unloading the wall or leaving closes its browsers. Right-click again to restore local tabs if the shared address still matches.

## Browser controls

Taking damage while browsing on a minePad or wall display closes the web view and returns control to the game, even while editing the address. Reopen the display to continue with the same tabs. Playback continues just as it does after pressing Esc.

Click **+** for a new tab, a tab name to switch, or **×** to close. Each display supports eight tabs. Hidden tabs pause. Only the selected page appears in the world or PiP. Scroll down to move down the page.

| Action | Shortcut |
| --- | --- |
| Edit address | Ctrl+L or sneak and right-click |
| Open or close tab | Ctrl+T or Ctrl+W |
| Next or previous tab | Ctrl+Tab or Ctrl+Shift+Tab |
| Back or forward | Alt+Left or Alt+Right |
| Reload | Ctrl+R |
| Leave the interface | Esc |
## Watch with a minePad

Find **minePad** under Redstone Blocks or run `/give @s webdisplays:minepad`. To craft one, put a Web Screen in the center, redstone dust below it and iron nuggets in the remaining seven slots.

1. Hold the tablet in either hand and right-click the air. Enter an HTTP or HTTPS address and start playback. Use **K** if your other item takes priority.
2. Press **Esc** to watch in first person. Keep your offhand empty for the two-handed map pose. Press **F** with the default controls to swap hands.
3. Switch away from the tablet or keep it in a regular inventory slot to watch in picture-in-picture (PiP). Equipping the tablet again brings the page back into your hands. Third person uses PiP too.
4. Press **K** to drag the preview anywhere and scroll to resize it. **Done** or **Esc** saves your layout to `config/webdisplays-pip.properties`. **Browse** opens the current page, **Address** changes the URL and **Stop** closes the browser and audio. You can rebind the shortcut under Controls → Key Binds → Miscellaneous.

Dropping your last minePad or moving it into storage hides PiP and pauses the tablet browser. Pick up a minePad again to continue the same page. The PiP controls are unavailable while the tablet is absent. Wall screens operate independently.

All minePads share one local session per player and world or server. Leaving closes all browsers and audio. Rejoining with a minePad restores the selected page. Other tabs load when selected. Stop or closing the last tab clears the tablet session. HTTP and HTTPS URLs (including queries) and the active tab are stored in plain text under `config/webdisplays-sessions`. Keep this folder private. History, form contents and exact video positions are not saved.

### Adjust the tablet grip

Hold a minePad and press **Y** in gameplay to edit the current grip. No web page needs to be open. Rebind **minePad – Adjust grip** in Controls → Key Binds → Miscellaneous. Hold the tablet in your main hand with an empty offhand for the two-handed grip. Equip another item in the other hand for a single-hand grip. Swap hands with **F** before opening the editor to adjust the opposite side.

- Drag sliders to move, rotate or resize the case. Position uses map pixels, rotations use degrees and size uses percent.
- Scroll over a row or use Up/Down to select a row and Left/Right to adjust. Hold Shift for tenths. Right-click a row to reset just that setting.
- Drag the header to move the panel. Drag outside the panel to look around. Hold **Space** to hide the panel for a clear view.
- **Save** or Enter writes the current settings to `config/webdisplays-grip.properties` for this client. **Reset** previews the default grip for the current pose. **Cancel** or Esc discards the preview. Taking damage also cancels editing.

The grip editor uses these defaults for new installations and resets. Saved values take precedence. The marker on each slider shows the default for that grip.

| Grip | Right | Up | Depth | Pitch | Yaw | Roll | Size |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Two hands | 5.9 | 4.1 | 4.1 | 0° | 2° | -1° | 100% |
| Right hand | 26.2 | 8.5 | 13.8 | 0° | -4° | -9.3° | 100% |
| Left hand | 0 | 13.5 | 0 | 0° | 0° | 0° | 100% |

### FirstPerson and NotEnoughAnimations

With FirstPerson 2.8.0 and NotEnoughAnimations 1.12.8 on Minecraft 26.3, leave **In-world map rendering** enabled in NotEnoughAnimations. The tablet uses the map's arm poses and follows your viewing angle. Look down to read it. Holding something in the other hand switches to the single-hand pose. The reverse side has a solid case. The browser stays local to the player holding the tablet.

The animation hooks only affect the minePad. No map data is created. Without NotEnoughAnimations, the tablet uses Minecraft's first-person map renderer. Restart after changing the in-world map rendering setting so the hand selection is refreshed.

## Scope

The screen supports one active face per anchor. The physical keyboard, peripherals, upgrades, ownership system, laser pointer, computer and redstone integrations and other legacy content are not yet ported. This build targets single-player. Dedicated server compatibility is untested.
