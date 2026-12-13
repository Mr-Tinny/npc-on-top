# NPC On Top

Draws an approximation of an NPC's animated model in front of overlapping player silhouettes. Only the overlapped portion is redrawn. **Display mode** defaults to **Full model**. Choose **Outline only** for a gold outline that skips the full-model redraw.

**Hide players on NPC tiles** keeps the original NPC model visible by hiding player models on tiles occupied by NPCs in the selected scope. This mode respects the player exclusions, keeps overhead UI visible, and also removes hidden players' clickboxes. It uses in-game tile positions, so a player standing on a different tile can still cover the NPC on screen.

By default this applies to all NPCs. **NPC scope** offers presets for Ardougne knights, master farmers, wealthy citizens, Menaphite thugs, paladins, heroes, and TzHaar-Hur. Choose **Custom NPCs** to use your own list. Enter exact in-game names in **Custom NPC names**, separated by commas, such as `Knight of Ardougne, Master Farmer`. Capitalization does not matter. An empty custom list shows no NPCs in the foreground.

Turn on **Edit custom list with Shift-right-click** to manage your list through an NPC's right-click menu. Hold Shift and right-click the NPC. Choose **Add to NPC On Top list** for a new name or **Remove from NPC On Top list** for a name already on the list. The shortcut is off by default and works with any active NPC scope.

Settings let you individually exclude your own character, friends, friends chat, and clan members. The overlay is inactive in the Wilderness and in PvP worlds.

The overlay skips player silhouette checks when none of the selected NPCs are present. For small NPC selections, it also checks whether the NPCs are on screen before processing nearby players. **Full model refresh cap** defaults to **Auto**, which updates up to 20 times per second when the scene is still and can redraw sooner when the camera or the NPC moves. Choose a fixed cap of 40, 30, 20, 15, 10, or 5 Hz to limit full-model redraws, including during movement. After expensive redraws, the overlay waits longer to protect game FPS. It suppresses cached images from an outdated camera angle, which can briefly hide the effect if drawing cannot keep up.

## Development

Targets RuneLite 1.13.10 and Java 11. With JDK 11 and Gradle 8 installed, run `gradle build` to build or `gradle run` to start a development client. Open **NPC On Top** in the plugin list to configure it.

The foreground copy uses flat face colors and projected silhouettes. Textures, lighting, model sorting, and occlusion can differ from the game's renderer. The overlap and exclusion logic has been checked headlessly. In-game rendering remains unverified.
