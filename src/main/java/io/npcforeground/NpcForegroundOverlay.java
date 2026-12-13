package io.npcforeground;

import java.awt.AlphaComposite;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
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
    private static final long MIN_REFRESH_NANOS = TimeUnit.MILLISECONDS.toNanos(50);

    private final Client client;
    private final NpcForegroundConfig config;
    private final ModelOverlay modelOverlay;
    private BufferedImage models;
    private BufferedImage foregroundImage;
    private Rectangle imageBounds;
    private ViewState renderedView;
    private long nextRefresh;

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
            clearCache();
            return null;
        }

        Player local = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        if (local == null || view == null || local.getWorldView() != view)
        {
            clearCache();
            return null;
        }

        Rectangle viewport = new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(),
            client.getViewportWidth(), client.getViewportHeight());
        if (viewport.isEmpty())
        {
            clearCache();
            return null;
        }

        ViewState currentView = new ViewState(client, view, viewport);
        long now = System.nanoTime();
        if (renderedView == null || !renderedView.sameScene(currentView) || now - nextRefresh >= 0)
        {
            imageBounds = refresh(view, local, viewport);
            renderedView = currentView;
            long end = System.nanoTime();
            nextRefresh = end + Math.max(MIN_REFRESH_NANOS, (end - now) * 3);
        }

        if (imageBounds != null && renderedView.sameCamera(currentView))
        {
            Rectangle b = imageBounds;
            graphics.drawImage(foregroundImage, b.x, b.y, b.x + b.width, b.y + b.height,
                b.x - viewport.x, b.y - viewport.y, b.x + b.width - viewport.x,
                b.y + b.height - viewport.y, null);
        }
        return null;
    }

    private Rectangle refresh(WorldView view, Player local, Rectangle viewport)
    {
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

        Area mask = playerMask(covers);
        Rectangle bounds = mask.getBounds().intersection(viewport);
        if (bounds.isEmpty())
        {
            return null;
        }

        if (models == null || models.getWidth() != viewport.width || models.getHeight() != viewport.height)
        {
            models = new BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_ARGB_PRE);
            foregroundImage = new BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_ARGB_PRE);
        }

        WorldArea localArea = local.getWorldArea();
        boolean drewModel = false;
        Graphics2D modelGraphics = models.createGraphics();
        try
        {
            modelGraphics.translate(-viewport.x, -viewport.y);
            clear(modelGraphics, bounds);
            modelGraphics.clip(bounds);
            for (NPC npc : view.npcs())
            {
                if (npc.isDead() || npc.getLocalLocation() == null
                    || npc.getWorldLocation().getPlane() != view.getPlane()
                    || !matchesScope(npc))
                {
                    continue;
                }

                Shape hull = npc.getConvexHull();
                if (hull == null || !mask.intersects(hull.getBounds2D())
                    || !localArea.hasLineOfSightTo(view, npc.getWorldArea()))
                {
                    continue;
                }

                modelOverlay.draw(modelGraphics, view, npc);
                drewModel = true;
            }
        }
        finally
        {
            modelGraphics.dispose();
        }
        if (!drewModel)
        {
            return null;
        }

        Graphics2D compositing = foregroundImage.createGraphics();
        try
        {
            compositing.translate(-viewport.x, -viewport.y);
            clear(compositing, bounds);
            compositing.clip(bounds);
            compositing.clip(mask);
            compositing.drawImage(models, viewport.x, viewport.y, null);
        }
        finally
        {
            compositing.dispose();
        }
        return bounds;
    }

    private static void clear(Graphics2D graphics, Rectangle bounds)
    {
        graphics.setComposite(AlphaComposite.Clear);
        graphics.fill(bounds);
        graphics.setComposite(AlphaComposite.SrcOver);
    }

    private void clearCache()
    {
        renderedView = null;
        imageBounds = null;
        models = null;
        foregroundImage = null;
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

    static Area playerMask(List<Cover> covers)
    {
        Area foreground = new Area();
        Area excluded = new Area();
        for (Cover cover : covers)
        {
            (cover.excluded ? excluded : foreground).add(new Area(cover.hull));
        }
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

    private static final class ViewState
    {
        private final WorldView view;
        private final Rectangle viewport;
        private final int world;
        private final int plane;
        private final int cameraX;
        private final int cameraY;
        private final int cameraZ;
        private final int yaw;
        private final int pitch;
        private final int scale;

        ViewState(Client client, WorldView view, Rectangle viewport)
        {
            this.view = view;
            this.viewport = viewport;
            world = client.getWorld();
            plane = view.getPlane();
            cameraX = client.getCameraX();
            cameraY = client.getCameraY();
            cameraZ = client.getCameraZ();
            yaw = client.getCameraYaw();
            pitch = client.getCameraPitch();
            scale = client.getScale();
        }

        boolean sameScene(ViewState other)
        {
            return view == other.view && world == other.world && plane == other.plane
                && viewport.equals(other.viewport);
        }

        boolean sameCamera(ViewState other)
        {
            return cameraX == other.cameraX && cameraY == other.cameraY && cameraZ == other.cameraZ
                && yaw == other.yaw && pitch == other.pitch && scale == other.scale;
        }
    }
}
