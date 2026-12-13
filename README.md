# NPC On Top

Draws an approximation of an NPC's animated model in front of overlapping player silhouettes. Only the overlapped portion is redrawn. The plugin uses an overlay and leaves game clicks, menus, and player models alone.

By default this applies to all NPCs. Settings let you limit it to Knights of Ardougne and individually exclude your own character, friends, friends chat, and clan members. The overlay is inactive in the Wilderness and in PvP worlds.

The overlay reuses a rendered image between updates so it does less work on the game thread. It updates up to 20 times per second and slows the update rate when rendering is expensive. It skips stale images when the camera moves, so the effect can briefly disappear while panning.

## Development

Targets RuneLite 1.13.10 and Java 11. With JDK 11 and Gradle 8 installed, run `gradle build` to build or `gradle run` to start a development client. Open **NPC On Top** in the plugin list to configure it.

The foreground copy uses flat face colors and projected silhouettes. Textures, lighting, model sorting, and occlusion can differ from the game's renderer. The overlap and exclusion logic has been checked headlessly. In-game rendering remains unverified.
