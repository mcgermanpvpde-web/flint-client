# Flint Client

A Minecraft: Java Edition launcher for Windows with separate profiles, preinstalled performance mods and an in-game menu.

Website and download: https://germanpvp.de/flint/ (in German)

## What it does

- Each profile has its own mods, worlds and settings. Supported loaders are Vanilla, Fabric, Legacy Fabric, Forge and NeoForge.
- Mods, modpacks, resource packs and shaders can be searched and installed from Modrinth and CurseForge, filtered by game version and loader.
- Right Shift opens the in-game menu with 33 modules such as FPS, coordinates and zoom.

Flint updates itself: on start it looks for a newer release in this repository, checks its SHA-256 and swaps the file when the window is closed.

Signing in and starting the game stay with the official Minecraft Launcher. Flint never asks for a password.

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
```

A local build has version 0.0.0 and never updates itself. Pushing a tag such as `v1.0.1` builds and publishes a release (`.github/workflows/release.yml`).

`agent` is the in-game menu (Java), `launcher` the Windows app (C#, WPF), `seite` the website and `dev` holds test scripts.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
