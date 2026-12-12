# Vanta Client 0.1.0 (Fabric, Minecraft 1.21.11, Java 21)

## Status: read this first
- **Never compiled against Minecraft or launched.** It was written where Minecraft and Fabric could not
  be downloaded. Expect that the first build may report errors, mostly renamed methods.
- **Tested:** only the Minecraft-independent core (module lifecycle, the singleplayer lock, settings,
  profiles, import/export, waypoints, clustering, sorting): 28 checks, all passing.
- **Everything you see in game is untested**, including every module and the interface.

## Build
**On GitHub (nothing to install):** put these files in a repository. The workflow in
`.github/workflows/build.yml` builds on every push; download `vanta-client-jar` from the run under
the Actions tab. `.github` is a hidden folder, so check that it was uploaded.

**Locally:** install JDK 21 and Gradle 9.2.1, then run `gradle build`. The jar appears in `build/libs`
(use the one without `-sources`).

If the build fails, send back the error output.

## Install
Install Fabric Loader for 1.21.11, then put the Vanta jar and Fabric API in your `mods` folder.

## Controls
- **Right Shift:** open the menu (change it under Options > Controls).
- **Config** or right click on a card: module settings and keybind. In a keybind box, Esc clears it.
- Drag the header to move the window, and the bottom-right dots to resize it.
- HUD page > **Edit HUD layout:** drag to move, scroll to resize, right click to hide.

## Singleplayer lock
Combat, ESP, automation and movement-assist modules run only in a singleplayer world that is not open
to LAN. Elsewhere they show "Singleplayer only" and do nothing. There is no server allowlist.

## Files (`config/vanta/`)
`profiles/`, `exports/`, `imports/`, `waypoints.json`, `coordinates.csv`

## Implemented (untested in game)
- **Combat:** KillAura, TriggerBot, AimAssist, AutoClicker, AutoTotem, Target ESP, Hitbox Visualizer
- **Movement:** AutoSprint, Sneak, Safe Walk, Step, Parkour Assist, Zoom
- **Render:** Player/Mob/Animal/Item ESP (boxes, tracers, distance), Nametags (health, armor),
  Storage ESP, Block ESP, Hole ESP, Trajectories, FullBright, Block Outline, Chunk Borders, Breadcrumbs
- **World:** Waypoints and base markers, Stash Finder, Piston ESP, Coordinate Logger
- **Player:** AutoTool, AutoEat, AutoArmor, Inventory Sorter
- **Misc:** Death Waypoint, AutoRespawn
- **HUD:** FPS, coordinates, CPS, ping, direction, clock, speed, server, world info, totems,
  keystrokes, armor, potions, active modules, target info, draggable editor
- **Interface:** categories, search, favorites, recent, enabled filter, themes and presets, profiles,
  notifications, keybinds, animations

## Not done
- **Combat:** CrystalAura, AutoCrystal, Criticals, AutoShield, Anchor PvP, AutoPotion, W-Tap, S-Tap,
  Auto Mace, Pearl Catch, Shield Breaker, Weapon Switch, separate combat notifications
- **Render:** 2D boxes, graphical health bars, armor ESP, Freecam, Cave ESP, Entity Radar,
  New Chunk Visualizer, separate Chest/Shulker/Container/Entity highlight modules (Storage ESP and the
  entity ESPs cover part of this)
- **World:** Chunk Analyzer, Structure Markers, Region Information, World Map, searchable block picker
  (Block ESP takes typed block ids), automatic anomaly detection in Base Finder
- **Movement:** Smooth Camera, Elytra HUD, Movement Indicators, Camera Controls
- **Player:** Chest Organizer, Item Protection
- **Interface:** font selection, custom notification sounds and colors separate from the theme,
  per-element HUD font sizes beyond the size slider, saving more than one custom theme per profile
  (use separate profiles)
