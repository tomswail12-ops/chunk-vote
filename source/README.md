# Chunk Vote

TikTok LIVE gifts and chat change your Minecraft world. Minecraft Java 1.21.11, Fabric, singleplayer.

## Play

1. You need Minecraft: Java Edition. Open the official Minecraft Launcher once, sign in, then close it.
2. Run `Chunk-Vote.exe`. There is nothing to install; the first start downloads about 150 MB. Windows may warn about an unknown publisher because the file is not code-signed: choose More info, then Run anyway.
3. Press **Play now**. The Minecraft Launcher opens with "Chunk Vote" selected. Press its green PLAY button and open a singleplayer world.
4. Go live, type your username in the launcher and press **Connect**.

Keep the launcher open while you stream. The test buttons fire every action without a gift.
The game has its own folder, so your normal worlds and mods are not touched. Use a new world: nukes are permanent.

## Good to know

- The gift list comes from liveflyer.app (US prices). "Update list" loads it again.
- Punchy is downloaded from its official Modrinth page on the first Play, because its licence does not allow re-hosting.
- "Make Minecraft faster" in Settings downloads Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, BadOptimizations and ScalableLux from Modrinth.
- The TikTok connection uses the unofficial `tiktok-live-connector` library. TikTok can change things and break it for a while.
- End portals, their frames and the fountain in the End always survive. You can always jump out of a nuke crater. Only the air chunk removes bedrock, so you can fall into the void.
- Nukes and black holes kill you even with a totem. Each one has a switch for that, and nukes have a size slider. With "Camera follows it" on, a camera films the nuke until it lands on your head and explodes. With it off you keep your own view, which tilts up at the end.
- Sounds play from this app, so your stream has to capture your PC's sound. Your own files are kept in `%APPDATA%\TikTok Chaos\sounds`. A voice says the block when your chunk changes: "Brian" with your own StreamElements key (Sounds page), otherwise a Windows voice.
- Two game modes on the Play page: viewers type blocks, or likes spawn zombies (exactly one for every 10 likes, you can change the number).
- "food", "pearl" and "eye" in chat give you the item every time, also inside a longer message. Change the words on the Chat page.
- Gifts sent while you are dead wait until you respawn.

## Build

    cd mod && gradle build          # Gradle 8.14, Java 21; copy build/libs/*.jar to launcher/assets/mods
    cd launcher && npm install && npm test
    tools/release.sh "What is new" "Another note"   # makes Chunk-Vote.exe and release/

Raise the version in `mod/build.gradle` and `launcher/package.json` first. Everything in `release/` goes to the GitHub repository `chunk-vote`; the app finds the update through `latest.json`.

The included sounds and the rocket are original, made by `tools/make_sounds.py` and `tools/make_nuke.py`.

## Licence

Copyright (C) 2026 tomswail12-ops. Chunk Vote is free software under the GNU Affero General Public License, version 3 only (`LICENSE`), without any warranty. `THIRD-PARTY.md` lists the work of others in it.
