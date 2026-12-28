# WebDisplays+

[![Fabric build](https://github.com/pocketpoke/webdisplays-plus/actions/workflows/fabric.yml/badge.svg?branch=main)](https://github.com/pocketpoke/webdisplays-plus/actions/workflows/fabric.yml) · [Download a release](https://github.com/pocketpoke/webdisplays-plus/releases) · [Detailed controls and troubleshooting](fabric/README.md)

Browse the web on a wall in Minecraft or take a video with you on a **minePad**. Put the tablet in your inventory to keep watching in picture-in-picture while you build, explore or mine.

**Fabric alpha · Minecraft 26.3 · Windows x64 · Single-player**

## Install

1. Create a **Minecraft 26.3** instance with [Fabric Loader](https://fabricmc.net/use/installer/) **0.20.1 or newer** and **Java 25**. In Prism Launcher, choose **Add Instance**, select 26.3 and pick Fabric.
2. Install [Fabric API](https://modrinth.com/mod/fabric-api/versions?g=26.3) for 26.3. The tested version is `0.170.0+26.3`.
3. Open [Releases](https://github.com/pocketpoke/webdisplays-plus/releases) and expand **Assets** on the newest compatible release, including pre-releases. Download **`webdisplays-plus-fabric-…jar`**. The `.sha256` file is an optional checksum.
4. Close Minecraft. Put the jar in the instance’s `mods` folder and remove any older WebDisplays jar. In Prism, use **Edit → Mods → Add File**.
5. Launch the game and try a new world. The first display downloads Brave in the background (about 252 MiB). Keep an internet connection available and watch the progress in the browser. If setup fails, check `logs/latest.log` and press **R** to retry.

The mod includes its Windows launcher and manages Brave inside the instance. You can skip MCEF and desktop Brave. WebDisplays+ checks the download’s SHA-256 digest, checks for updates daily on first use and keeps the cached browser available if an update fails.

## Take a video with you

Find **minePad** under Redstone Blocks or run `/give @s webdisplays:minepad`. To craft one, place a Web Screen in the center, redstone dust below it and iron nuggets in the seven remaining slots.

- **Open the browser.** Hold the tablet in either hand, right-click the air, enter a URL and press **Enter**. Press **Esc** to watch in your hands. Leave the offhand empty for the two-handed map pose.
- **Keep playing.** Switch hotbar slots or enter third person to see picture-in-picture (PiP). Press **K** to drag the preview, scroll to resize it, return to the browser or stop playback. Your layout is saved.
- **Put it away.** Dropping or storing your last tablet hides PiP and pauses the page. Pick it up to continue. All your tablets share one session per world or server.
- **Adjust the grip.** Hold the tablet and press **Y** to preview position, rotation and size in real time. Save separate settings for two hands, right hand and left hand. The case has depth and a solid back in third person.
- **Optional animations.** With FirstPerson and NotEnoughAnimations, enable **In-world map rendering** in NotEnoughAnimations and restart. Look down to see the tablet follow the map pose.

## Build a Web Screen

Craft eight screens with a row of glass panes, a row of red, green and blue dyes, then a row of redstone lamps. You can also run `/give @s webdisplays:screen 15`.

Build a solid vertical rectangle up to **16 × 16**, leaving a gap between separate screens. Right-click its face with an empty main hand. **Go** opens the address locally. **Share** puts the URL on the wall for others to open. Each viewer controls their own playback. Keep private links off shared walls.

Up to four walls can stay active. Moving 64 blocks away or unloading the wall closes its browser. Reopen it to restore your tabs if the shared URL is unchanged.

## Browser controls

The built-in address bar supports HTTP and HTTPS. Use the toolbar for back, forward and reload. Scroll down to move down the page. Each display supports **eight tabs** and pauses hidden pages. Brave supports H.264 video and AAC audio. Sites that require DRM or pop-ups may fail.

| Action | Default control |
| --- | --- |
| Edit the address | Ctrl+L or sneak and right-click |
| Open or close a tab | Ctrl+T / Ctrl+W |
| Switch tabs | Ctrl+Tab / Ctrl+Shift+Tab |
| Back or forward | Alt+Left / Alt+Right |
| Reload | Ctrl+R |
| Return to Minecraft | Esc |
| Move or resize PiP | K |
| Edit the current grip | Y |

Taking damage closes the browser interface immediately so you can react. Playback continues. Leaving a world closes browsers and stops audio. Rejoining with a tablet restores the active page and loads other tabs when selected. **Stop** or closing the last tablet tab clears the session. Exact video positions, form contents and history are not restored.

**Privacy.** Tab URLs including query strings are stored in plain text under `config/webdisplays-sessions`. Cookies and site data live in `config/webdisplays-brave/profile`. Keep both folders private when sharing an instance.

## Builds and releases

[GitHub Actions](https://github.com/pocketpoke/webdisplays-plus/actions/workflows/fabric.yml) builds pull requests targeting `main` and pushes to `main`. For a development build, download the **webdisplays-plus-fabric** artifact from a successful run and extract the jar. For normal installs use [Releases](https://github.com/pocketpoke/webdisplays-plus/releases).

To build locally on Windows x64, install JDK 25, set `JAVA_HOME` and run `.\fabric\build.ps1 -Standalone` in PowerShell. This uses the Windows .NET Framework C# compiler and downloads the dependencies pinned in [dependencies.lock](fabric/dependencies.lock). The jar is written to `fabric/build/webdisplays-fabric-26.3.jar`. See the [Fabric guide](fabric/README.md) for the Prism build.

To publish a version, update [fabric.mod.json](fabric/resources/fabric.mod.json), push the commit to `main` and push a tag matching the version prefixed with `v`, for example `v3.0.0-alpha.18+26.3`. The workflow attaches the jar and checksum to a GitHub Release. Alpha, beta and other pre-release versions are marked as pre-releases.

## Project history

WebDisplays+ is a Fabric fork of [WebDisplays](https://github.com/CinemaMod/webdisplays), originally written by montoyo and maintained by CinemaMod Group. The original [Forge 1.20 branch](https://github.com/pocketpoke/webdisplays-plus/tree/1.20) is preserved. The root Gradle project builds that legacy code.

This alpha targets single-player. Dedicated servers are untested. Legacy block data, peripherals, physical keyboards, upgrades, ownership, laser pointers and redstone integrations have yet to be ported. Back up worlds before trying the alpha.

[MIT license](LICENSE)
