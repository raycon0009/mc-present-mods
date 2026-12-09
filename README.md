# Custom Discs & Custom Paintings

Two Fabric mods for **Minecraft Java 1.21.11**:

- **Custom Discs**: every `.mp3` or `.ogg` file in `custom_music/` becomes a music disc you can play in a jukebox.
- **Custom Paintings**: every image in `custom_paintings/` becomes a painting you can hang.

Both work in single-player and on servers. On a server, the songs and images live only on the server and are sent to each player automatically when they join.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.17 or newer for 1.21.11.
2. Put these in `.minecraft/mods/`:
   - `customdiscs-1.0.0.jar` and/or `custompaintings-1.0.0.jar` (from `customdiscs/build/libs/` and `custompaintings/build/libs/`)
   - [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11
3. Start the game with the Fabric 1.21.11 profile once. This creates the folders `.minecraft/custom_music/` and `.minecraft/custom_paintings/`.

On a server, put the same jars plus Fabric API in the server's `mods/` folder. **Every player also needs both mods**, but not the files.

## Adding music

Drop `.mp3` or `.ogg` files into `custom_music/` (subfolders are fine), then load or restart the world.

- The file name becomes the song title, e.g. `Artist - Song Name.mp3` shows as *Artist - Song Name*.
- Get the discs from the **Custom Discs** tab in the creative inventory. Each song has its own label colour.
- Songs are mixed down to mono so that, like vanilla discs, they get quieter as you walk away from the jukebox.

## Adding photos

Drop `.png`, `.jpg`, `.jpeg`, `.bmp` or `.gif` files into `custom_paintings/`, then load or restart the world.

- The size in blocks is picked from the image's shape (1×1 up to 4×4). For example, a 16:9 photo becomes 4×2, a 1:2 portrait 2×4, a 3:2 photo 3×2 and a square 2×2.
- To choose the size yourself, end the file name with it, e.g. `beach_3x2.png` or `poster 1x3.jpg` (up to 16×16). The size suffix is not part of the title.
- The image is centre-cropped to that shape and scaled to at most 128 pixels per block.
- Get the paintings from the **Custom Paintings** tab in the creative inventory. They do not appear when placing a random painting.

## Good to know

- New or changed files are picked up when a world is loaded (single-player) or when the server starts. `/reload` is not enough.
- Downloaded server files are cached by content in `.minecraft/.mod_cache/`, so rejoining doesn't download them again. You can delete that folder any time.
- When joining a server for the first time, you'll see a short "loading resources" screen while the files are added.
- If you remove a song or image, discs and paintings that used it stop working in that world.

## Forced Skin (server-only)

A third, server-only mod. Players choose a skin from a server-side library with `/skin set <name>`, and it is applied the next time they join. Add skins to `config/forcedskin.json` on the server, using the `value` and `signature` that [mineskin.org](https://mineskin.org) gives for the skin PNG. Players don't need this mod installed.

## Building

Requires JDK 21.

```powershell
.\gradlew.bat :customdiscs:build :custompaintings:build
```

The automated in-game test (opens a game window, tests single-player and a local dedicated server):

```powershell
.\gradlew.bat :customdiscs:runClientGameTest
```

The MP3 decoder is [JLayer](https://github.com/umjammer/jlayer) 1.0.1 (LGPL-2.1), bundled inside the Custom Discs jar.
