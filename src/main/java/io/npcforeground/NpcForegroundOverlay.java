package io.npcforeground;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class NpcForegroundOverlay extends Overlay
{
    private final Client client;
    private final NpcForegroundConfig config;
    private final ModelOverlay modelOverlay;

    @Inject
    NpcForegroundOverlay(Client client, NpcForegroundConfig config)
    {
        this.client = client;
        this.config = config;
        modelOverlay = new ModelOverlay(client);
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_SCENE);
    }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        if (client.getGameState() != GameState.LOGGED_IN
            || WorldType.isPvpWorld(client.getWorldType())
            || client.getWorldType().contains(WorldType.PVP_ARENA)
            || client.getVarbitValue(VarbitID.INSIDE_WILDERNESS) != 0)
        {
            return null;
        }

        Player local = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        if (local == null || view == null || local.getWorldView() != view)
        {
            return null;
        }

        Rectangle viewport = new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(),
            client.getViewportWidth(), client.getViewportHeight());

        List<Cover> covers = new ArrayList<>();
        boolean hasForegroundPlayer = false;
        for (Player player : view.players())
        {
            if (player.getLocalLocation() == null || player.getWorldLocation().getPlane() != view.getPlane())
            {
                continue;
            }

            Shape hull = player.getConvexHull();
            if (hull != null && hull.getBounds().intersects(viewport))
            {
                boolean excluded = isExcluded(player, local);
                covers.add(new Cover(hull, excluded));
                hasForegroundPlayer |= !excluded;
            }
        }
        if (!hasForegroundPlayer)
        {
            return null;
        }

        WorldArea localArea = local.getWorldArea();
        for (NPC npc : view.npcs())
        {
            if (npc.isDead() || npc.getLocalLocation() == null
                || npc.getWorldLocation().getPlane() != view.getPlane()
                || !matchesScope(npc))
            {
                continue;
            }

            Shape hull = npc.getConvexHull();
            if (hull == null || !hull.getBounds().intersects(viewport))
            {
                continue;
            }

            Area clip = overlap(hull, covers);
            if (clip.isEmpty() || !localArea.hasLineOfSightTo(view, npc.getWorldArea()))
            {
                continue;
            }

            Graphics2D layer = (Graphics2D) graphics.create();
            try
            {
                layer.clip(viewport);
                layer.clip(clip);
                modelOverlay.draw(layer, view, npc);
            }
            finally
            {
                layer.dispose();
            }
        }
        return null;
    }

    private boolean isExcluded(Player player, Player local)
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

    private boolean matchesScope(NPC npc)
    {
        return config.scope() == NpcForegroundConfig.Scope.ALL_NPCS
            || "Knight of Ardougne".equals(npc.getName());
    }

    static Area overlap(Shape npc, List<Cover> covers)
    {
        Rectangle bounds = npc.getBounds();
        Area foreground = new Area();
        Area excluded = new Area();
        for (Cover cover : covers)
        {
            if (cover.hull.getBounds().intersects(bounds))
            {
                (cover.excluded ? excluded : foreground).add(new Area(cover.hull));
            }
        }
        foreground.intersect(new Area(npc));
        foreground.subtract(excluded);
        return foreground;
    }

    static final class Cover
    {
        private final Shape hull;
        private final boolean excluded;

        Cover(Shape hull, boolean excluded)
        {
            this.hull = hull;
            this.excluded = excluded;
        }
    }
}
