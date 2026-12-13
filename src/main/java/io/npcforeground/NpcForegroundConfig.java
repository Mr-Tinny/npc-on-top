package io.npcforeground;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("npcforeground")
public interface NpcForegroundConfig extends Config
{
    enum Scope
    {
        ARDOUGNE_KNIGHTS("Ardougne knights"),
        ALL_NPCS("All NPCs");

        private final String label;

        Scope(String label)
        {
            this.label = label;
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

    @ConfigItem(keyName = "excludeFriends", name = "Exclude friends",
        description = "Keep friends in front where they overlap an NPC.", position = 1)
    default boolean excludeFriends()
    {
        return true;
    }

    @ConfigItem(keyName = "excludeFriendsChat", name = "Exclude friends chat",
        description = "Keep friends chat members in front where they overlap an NPC.", position = 2)
    default boolean excludeFriendsChat()
    {
        return true;
    }

    @ConfigItem(keyName = "excludeClan", name = "Exclude clan members",
        description = "Keep clan members in front where they overlap an NPC.", position = 3)
    default boolean excludeClan()
    {
        return true;
    }

    @ConfigItem(keyName = "excludeSelf", name = "Exclude yourself",
        description = "Keep your own character in front where it overlaps an NPC.", position = 4)
    default boolean excludeSelf()
    {
        return true;
    }
}
