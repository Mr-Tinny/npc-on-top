package io.npcforeground;

import io.npcforeground.NpcForegroundConfig.Scope;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.util.Text;

@Singleton
final class NpcForegroundRules
{
    private final Client client;
    private final NpcForegroundConfig config;
    private final Set<String> customNpcNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private String lastCustomNpcNames = "";

    @Inject
    NpcForegroundRules(Client client, NpcForegroundConfig config)
    {
        this.client = client;
        this.config = config;
    }

    boolean isWorldAllowed()
    {
        if (client.getGameState() != GameState.LOGGED_IN)
        {
            return false;
        }
        EnumSet<WorldType> worldTypes = client.getWorldType();
        return !WorldType.isPvpWorld(worldTypes)
            && !worldTypes.contains(WorldType.PVP_ARENA)
            && client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) == 0;
    }

    boolean prepareScope(Scope scope)
    {
        if (scope != Scope.CUSTOM_NPCS)
        {
            return true;
        }

        String configuredNames = config.customNpcNames();
        if (!lastCustomNpcNames.equals(configuredNames))
        {
            customNpcNames.clear();
            customNpcNames.addAll(Text.fromCSV(configuredNames));
            lastCustomNpcNames = configuredNames;
        }
        return !customNpcNames.isEmpty();
    }

    boolean matchesScope(Scope scope, NPC npc)
    {
        if (scope == Scope.ALL_NPCS)
        {
            return true;
        }
        String name = npc.getName();
        return scope == Scope.CUSTOM_NPCS
            ? name != null && customNpcNames.contains(name)
            : scope.matchesPreset(name);
    }

    boolean isExcluded(Player player, Player local)
    {
        if (player == local)
        {
            return config.excludeSelf();
        }
        return player.getName() == null
            || (config.excludeFriends() && player.isFriend())
            || (config.excludeFriendsChat() && player.isFriendsChatMember())
            || (config.excludeClan() && player.isClanMember());
    }

    static WorldArea renderedArea(WorldView view, LocalPoint location, int plane, WorldArea serverArea)
    {
        // Actor world locations can lead the displayed model by a tile while it walks.
        int width = serverArea.getWidth();
        int height = serverArea.getHeight();
        WorldPoint anchor = WorldPoint.fromLocal(view, location.getX() - (width - 1) * 64,
            location.getY() - (height - 1) * 64, plane);
        return new WorldArea(anchor, width, height);
    }
}
