package io.npcforeground;

import java.util.concurrent.TimeUnit;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(NpcForegroundConfig.GROUP)
public interface NpcForegroundConfig extends Config
{
    String GROUP = "npcforeground";
    String CUSTOM_NPC_NAMES = "customNpcNames";

    enum Scope
    {
        ALL_NPCS("All NPCs"),
        ARDOUGNE_KNIGHTS("Ardougne knights", "Knight of Ardougne"),
        MASTER_FARMERS("Master farmers", "Master Farmer"),
        WEALTHY_CITIZENS("Wealthy citizens", "Wealthy citizen"),
        MENAPHITE_THUGS("Menaphite thugs", "Menaphite Thug"),
        PALADINS("Paladins", "Paladin"),
        HEROES("Heroes", "Hero"),
        TZHAAR_HUR("TzHaar-Hur", "TzHaar-Hur"),
        CUSTOM_NPCS("Custom NPCs");

        private final String label;
        private final String npcName;

        Scope(String label)
        {
            this(label, null);
        }

        Scope(String label, String npcName)
        {
            this.label = label;
            this.npcName = npcName;
        }

        boolean matchesPreset(String name)
        {
            return npcName != null && npcName.equalsIgnoreCase(name);
        }

        @Override
        public String toString()
        {
            return label;
        }
    }

    enum DisplayMode
    {
        FULL_MODEL("Full model"),
        OUTLINE_ONLY("Outline only"),
        HIDE_PLAYERS("Hide players on NPC tiles");

        private final String label;

        DisplayMode(String label)
        {
            this.label = label;
        }

        @Override
        public String toString()
        {
            return label;
        }
    }

    enum FullModelRefreshCap
    {
        AUTO("Auto", 0),
        VERY_HIGH("Very high (40 Hz)", 40),
        HIGH("High (30 Hz)", 30),
        MEDIUM("Medium (20 Hz)", 20),
        BALANCED("Balanced (15 Hz)", 15),
        LOW("Low (10 Hz)", 10),
        VERY_LOW("Very low (5 Hz)", 5);

        private final String label;
        private final long intervalNanos;

        FullModelRefreshCap(String label, int hertz)
        {
            this.label = label;
            intervalNanos = hertz == 0 ? 0 : TimeUnit.SECONDS.toNanos(1) / hertz;
        }

        long intervalNanos()
        {
            return intervalNanos;
        }

        @Override
        public String toString()
        {
            return label;
        }
    }

    @ConfigItem(keyName = "scope", name = "NPC scope",
        description = "Choose which NPCs can appear in front of overlapping players.", position = 0)
    default Scope scope()
    {
        return Scope.ALL_NPCS;
    }

    @ConfigItem(keyName = CUSTOM_NPC_NAMES, name = "Custom NPC names",
        description = "For Custom NPCs, enter exact in-game names separated by commas. Capitalization does not matter.",
        position = 1)
    default String customNpcNames()
    {
        return "";
    }

    @ConfigItem(keyName = "displayMode", name = "Display mode",
        description = "Redraw or outline the NPC, or hide players sharing tiles with a selected NPC.", position = 2)
    default DisplayMode displayMode()
    {
        return DisplayMode.FULL_MODEL;
    }

    @ConfigItem(keyName = "fullModelRefreshCap", name = "Full model refresh cap",
        description = "Limit how often the full-model overlay redraws. Lower values can improve game FPS "
            + "but make the overlay less responsive during movement.",
        position = 3)
    default FullModelRefreshCap fullModelRefreshCap()
    {
        return FullModelRefreshCap.AUTO;
    }

    @ConfigItem(keyName = "excludeFriends", name = "Exclude friends",
        description = "Keep friends in front where they overlap an NPC.", position = 4)
    default boolean excludeFriends()
    {
        return true;
    }

    @ConfigItem(keyName = "excludeFriendsChat", name = "Exclude friends chat",
        description = "Keep friends chat members in front where they overlap an NPC.", position = 5)
    default boolean excludeFriendsChat()
    {
        return true;
    }

    @ConfigItem(keyName = "excludeClan", name = "Exclude clan members",
        description = "Keep clan members in front where they overlap an NPC.", position = 6)
    default boolean excludeClan()
    {
        return true;
    }

    @ConfigItem(keyName = "excludeSelf", name = "Exclude yourself",
        description = "Keep your own character in front where it overlaps an NPC.", position = 7)
    default boolean excludeSelf()
    {
        return true;
    }

    @ConfigItem(keyName = "addNpcFromMenu", name = "Edit custom list with Shift-right-click",
        description = "Show an option to add or remove an NPC when opening its menu with Shift held.",
        position = 8)
    default boolean editCustomListFromMenu()
    {
        return false;
    }
}
