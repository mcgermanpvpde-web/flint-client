# Flint Client

A Minecraft: Java Edition launcher for Windows with separate profiles, preinstalled performance mods and an in-game menu.

Website and download: https://germanpvp.de/flint/ (German and English)

## What it does

- Each profile has its own mods, worlds and settings. Supported loaders are Vanilla, Fabric, Legacy Fabric, Forge and NeoForge.
- Mods, modpacks, resource packs and shaders can be searched and installed from Modrinth and CurseForge, filtered by game version and loader.
- NRC Mini by [NoRisk](https://norisk.gg) is downloaded unmodified from their server for profiles it supports. It is their work, not part of Flint, and can be removed per profile. Its menu is on Right Ctrl or in the pause menu.
- Right Shift opens the in-game menu with 33 modules such as FPS, coordinates and zoom.

Flint updates itself: on start it looks for a newer release in this repository, checks its SHA-256 and swaps the file when the window is closed.

## Signing in

For now, signing in and starting the game stay with the official Minecraft Launcher.

Flint's own sign-in (`launcher/Konto.cs`) and game start (`launcher/Spiel.cs`) are finished but switched off until Mojang has approved the application ID:

- Sign-in happens on Microsoft's page in the user's own browser (OAuth 2.0 authorization code flow with PKCE, no client secret). Flint never sees the password.
- Before anything is saved or started, Flint checks that the account owns Minecraft: Java Edition and has a profile. There is no offline or guest mode without a verified account.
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
```

A local build has version 0.0.0 and never updates itself. Pushing a tag such as `v1.0.1` builds and publishes a release (`.github/workflows/release.yml`).

`agent` is the in-game menu (Java), `launcher` the Windows app (C#, WPF), `seite` the website and `dev` holds test scripts.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
