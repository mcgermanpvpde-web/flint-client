# Flint Client

A Minecraft: Java Edition launcher for Windows with separate profiles, preinstalled performance mods and an in-game menu.

Website and download: https://germanpvp.de/flint/ (German and English)

## What it does

- Each profile has its own mods, worlds and settings. Supported loaders are Vanilla, Fabric, Legacy Fabric, Forge and NeoForge.
- Mods, modpacks, resource packs and shaders can be searched and installed from Modrinth and CurseForge, filtered by game version and loader. Pack files (.mrpack, .noriskpack, CurseForge .zip) can be imported as a new profile. Flint adds its performance mods there too, unless the pack already brings the same mod: then yours is used and Flint's stays off.
- B opens the emote wheel: wave, dance, backflip and nine more, plus six for two players (high five, hug, dance and so on, scroll to switch): both pick the same one next to each other and it starts. They are animated in Flint itself (`agent/src/main/java/flint/game/Emotes.java`). Other Flint users on the same server see them too, and in the wardrobe you choose who sees your cape, wings, hat, back item and pet (everyone with Flint by default). An otter marks Flint users in the tab list, only Flint users see it. A small relay passes this on, see `vermittler`. Up to 1.21.11 they need a mod loader.
- The wardrobe changes your Minecraft skin and cape without starting the game, and has capes, wings, hats, back items and pets of its own. You can wear a cape made from your own picture (only you see it) and name your pet. A running game picks up the change at once. Flint's own items are drawn by `dev/kosmetik.py` and need a mod loader up to 1.21.11.
- "Friends online" (off by default, in the wardrobe under "Friends") shows on the start page which friends are playing with Flint right now, with a button to join them. Both have to add each other and both have to turn it on.
- H points something out: friends on the same server see the spot you are looking at for a few seconds.
- Three capes have to be unlocked. Who has them is in `vermittler/src/freigaben.json` as `"cape": { "name": "Minecraft UUID" }`, the relay hides them on everyone else.
- "Share profile" copies a code. A friend enters it under "Create" and gets the same version, loader and mods from Modrinth and CurseForge.
- Before a profile changes its Minecraft version, Flint backs up its worlds and keeps the last three backups of each. They are listed under "Worlds", one click brings one back next to the current world.
- Right Shift opens the in-game menu with 42 modules such as FPS, coordinates and zoom. Right-click a module to change its settings. N sets a waypoint where you stand. On servers Flint keeps the waypoints of lobby and game worlds apart where Minecraft can tell them apart (1.15 to 1.21.11 at least), and death points can be turned off there.
- You can open your own world to friends over the internet: Right Shift, "For friends". Flint shows an address, friends join with it in Minecraft itself and need neither Flint nor a mod. The connection is made by the mod [e4mc](https://github.com/vgskye/e4mc-minecraft-architectury) by skyevg (MIT), which Flint installs for Minecraft 1.18 to 26.3, and runs through the e4mc.link servers. "Open to LAN" stays local. Flint leaves out Krypton where e4mc is installed, because no world loads with both.
- The start page shows your favourite server with its player count. One click starts the selected profile and joins it. Flint asks the server the same way Minecraft's server list does, without your name or account. The address is in `server.txt` in the Flint folder.
- The wardrobe remembers whole outfits, marks favourites (right-click) and can roll a random outfit, in the launcher and in the game. Waypoints can be shared as text: copy, send, paste.
- Flint adds germanpvp.de to a profile's server list once, on its first start. A switch in the options turns that off.
- Launcher and in-game menu are in German and English. Flint follows the Windows language until you choose one in the options. The code holds the German texts, `agent/src/main/resources/flint/en.txt` the English ones for both, and `python3 dev/sprache.py` lists what is missing.

`FlintSetup.exe` in a release is the same file as `FlintClient.exe`. Under that name it installs Flint for the current Windows user, without admin rights, with shortcuts and an entry under "Apps & features" (`launcher/Einrichtung.cs`). Removing it there keeps worlds and profiles. `FlintClient.exe` still runs without installing.

Flint updates itself: on start it looks for a newer release in this repository, checks its SHA-256 and swaps the file when the window is closed.

## Signing in

Flint signs in with Microsoft (`launcher/Konto.cs`) and starts the game itself (`launcher/Spiel.cs`). The official Minecraft Launcher is not needed.

- Sign-in happens on Microsoft's page in the user's own browser (OAuth 2.0 authorization code flow with PKCE, no client secret). Flint never sees the password.
- Before anything is saved or started, Flint checks that the account owns Minecraft: Java Edition and has a profile. There is no offline or guest mode without a verified account.
- Several accounts can be signed in at once, one click in the options switches between them.
- Tokens are encrypted with the Windows account and stay on that PC. They only go to Microsoft, Xbox and Mojang services, and the Minecraft token to the game itself when it starts. Versions up to 1.8.9 write that token to their log file, so Flint overwrites it there.

## CurseForge

- Flint only uses the official API at `api.curseforge.com`.
- If an author has turned off third-party distribution, Flint does not download the file and links to the CurseForge page instead.
- This repository and the released exe contain no API key. A key entered in the options is encrypted with the Windows account and stays on that PC.

## Building

Requires Windows, JDK 25 and the .NET 8 SDK.

```
cd agent
gradlew assemble
cd ../launcher
dotnet publish -c Release -o ../dist
../dist/FlintClient.exe --selbsttest
../dist/FlintClient.exe --einrichtung-testen
```

A local build has version 0.0.0 and never updates itself. Pushing a tag such as `v1.0.1` builds and publishes a release (`.github/workflows/release.yml`). Every push and pull request is built and tested first (`.github/workflows/tests.yml`).

The otter on the home page and the otter pet in the wardrobe (`launcher/otter.json`) are a [model by Nocsy](https://mcmodels.net/products/11051/sleepy-the-otter) and Joshua, used with permission from Nocsy. It is not part of Flint, so please ask before reusing it.

The hats, the back items and the twelve feathered wings in the wardrobe are converted from the Sumi Client (MIT, license text in `agent/src/main/resources/flint/LICENSE_sumi`). `dev/sumi.txt` holds the converted shapes.

`agent` is the in-game menu (Java), `launcher` the Windows app (C#, WPF), `seite` the website and `dev` holds test scripts.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
