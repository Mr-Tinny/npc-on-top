package io.npcforeground;

import io.npcforeground.NpcForegroundConfig.DisplayMode;
import io.npcforeground.NpcForegroundConfig.Scope;
import java.util.BitSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.client.callback.RenderCallback;

final class NpcForegroundHider implements RenderCallback
{
    private final Client client;
    private final NpcForegroundConfig config;
    private final NpcForegroundRules rules;
    private final BitSet occupiedTiles = new BitSet();
    private volatile Set<Player> hiddenPlayers = Collections.emptySet();

    @Inject
    NpcForegroundHider(Client client, NpcForegroundConfig config, NpcForegroundRules rules)
    {
        this.client = client;
        this.config = config;
        this.rules = rules;
    }

    void update()
    {
        if (config.displayMode() != DisplayMode.HIDE_PLAYERS || !rules.isWorldAllowed())
        {
            clear();
            return;
        }

        Player local = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        Scope scope = config.scope();
        if (local == null || view == null || local.getWorldView() != view || !rules.prepareScope(scope))
        {
            clear();
            return;
        }

        int plane = view.getPlane();
        int sceneWidth = view.getSizeX();
        int sceneHeight = view.getSizeY();
        int baseX = view.getBaseX();
        int baseY = view.getBaseY();
        occupiedTiles.clear();
        for (NPC npc : view.npcs())
        {
            if (!rules.matchesScope(scope, npc) || npc.isDead())
            {
                continue;
            }
            LocalPoint point = npc.getLocalLocation();
            if (point == null)
            {
                continue;
            }
            WorldArea area = npc.getWorldArea();
            if (area.getPlane() != plane)
            {
                continue;
            }
            WorldArea renderedArea = NpcForegroundRules.renderedArea(view, point, plane, area);
            int x = renderedArea.getX() - baseX;
            int y = renderedArea.getY() - baseY;
            int firstX = Math.max(0, x);
            int lastX = Math.min(sceneWidth, x + area.getWidth());
            int lastY = Math.min(sceneHeight, y + area.getHeight());
            if (firstX < lastX)
            {
                for (int row = Math.max(0, y); row < lastY; row++)
                {
                    int rowStart = row * sceneWidth;
                    occupiedTiles.set(rowStart + firstX, rowStart + lastX);
                }
            }
        }
        if (occupiedTiles.isEmpty())
        {
            clear();
            return;
        }

        Set<Player> hidden = Collections.emptySet();
        for (Player player : view.players())
        {
            LocalPoint point = player.getLocalLocation();
            if (point == null)
            {
                continue;
            }
            int x = point.getSceneX();
            int y = point.getSceneY();
            if (x >= 0 && x < sceneWidth && y >= 0 && y < sceneHeight
                && occupiedTiles.get(y * sceneWidth + x) && player.getWorldLocation().getPlane() == plane
                && !rules.isExcluded(player, local))
            {
                if (hidden.isEmpty())
                {
                    hidden = Collections.newSetFromMap(new IdentityHashMap<>());
                }
                hidden.add(player);
            }
        }
        hiddenPlayers = hidden;
    }

    @Override
    public boolean addEntity(Renderable entity, boolean ui)
    {
        return ui || !hiddenPlayers.contains(entity);
    }

    void clear()
    {
        hiddenPlayers = Collections.emptySet();
    }
}
