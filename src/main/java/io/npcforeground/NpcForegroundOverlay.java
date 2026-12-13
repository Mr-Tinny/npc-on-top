package io.npcforeground;

import io.npcforeground.NpcForegroundConfig.DisplayMode;
import io.npcforeground.NpcForegroundConfig.FullModelRefreshCap;
import io.npcforeground.NpcForegroundConfig.Scope;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldArea;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class NpcForegroundOverlay extends Overlay
{
    private static final long MIN_REFRESH_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    private static final long MIN_MOTION_REFRESH_NANOS = TimeUnit.MILLISECONDS.toNanos(16);
    private static final long MAX_REFRESH_SAMPLE_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    private static final int REFRESH_COOLDOWN_MULTIPLIER = 9;
    private static final int MAX_TARGETS_FOR_HULL_PRECHECK = 8;
    private static final BasicStroke OUTLINE_STROKE = new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final BasicStroke OUTLINE_BORDER = new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Color OUTLINE_COLOR = new Color(0xFFD060);

    private final Client client;
    private final NpcForegroundConfig config;
    private final NpcForegroundRules rules;
    private final ModelOverlay modelOverlay;
    private final List<NPC> targets = new ArrayList<>();
    private final Map<NPC, Shape> targetHulls = new IdentityHashMap<>();
    private final List<Cover> covers = new ArrayList<>();
    private final Map<NPC, LocalPoint> renderedNpcLocations = new IdentityHashMap<>();
    private BufferedImage models;
    private BufferedImage foregroundImage;
    private Rectangle modelDirtyBounds;
    private Rectangle imageBounds;
    private ViewState renderedView;
    private long nextRefresh;
    private long nextMotionRefresh;
    private long recentRefreshNanos;

    @Inject
    NpcForegroundOverlay(Client client, NpcForegroundConfig config, NpcForegroundRules rules)
    {
        this.client = client;
        this.config = config;
        this.rules = rules;
        modelOverlay = new ModelOverlay(client);
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_SCENE);
    }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        DisplayMode displayMode = config.displayMode();
        if (displayMode == DisplayMode.HIDE_PLAYERS || !rules.isWorldAllowed())
        {
            clearCache();
            return null;
        }

        Player local = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        if (local == null || view == null || local.getWorldView() != view || local.getLocalLocation() == null)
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
        boolean cameraChanged = renderedView != null && !renderedView.sameCamera(currentView);
        if (renderedView == null || !renderedView.sameScene(currentView)
            || now - nextRefresh >= 0
            || (imageBounds != null && now - nextMotionRefresh >= 0 && (cameraChanged || hasNpcMoved())))
        {
            imageBounds = refresh(view, local, viewport, displayMode);
            renderedView = currentView;
            cameraChanged = false;
            long end = System.nanoTime();
            FullModelRefreshCap cap = displayMode == DisplayMode.FULL_MODEL
                ? config.fullModelRefreshCap() : FullModelRefreshCap.AUTO;
            scheduleRefresh(now, end, cap);
        }

        if (imageBounds != null && !cameraChanged)
        {
            Rectangle b = imageBounds;
            graphics.drawImage(foregroundImage, b.x, b.y, b.x + b.width, b.y + b.height,
                b.x - viewport.x, b.y - viewport.y, b.x + b.width - viewport.x,
                b.y + b.height - viewport.y, null);
        }
        return null;
    }

    private void scheduleRefresh(long start, long end, FullModelRefreshCap cap)
    {
        long elapsed = end - start;
        // Back off immediately after a costly redraw and recover gradually. A long stall must not
        // keep the overlay out of date for several seconds.
        recentRefreshNanos = Math.max(Math.min(elapsed, MAX_REFRESH_SAMPLE_NANOS), recentRefreshNanos * 3 / 4);
        long cooldown = recentRefreshNanos * REFRESH_COOLDOWN_MULTIPLIER;
        if (cap == FullModelRefreshCap.AUTO)
        {
            nextRefresh = end + Math.max(MIN_REFRESH_NANOS, cooldown);
            nextMotionRefresh = end + Math.max(MIN_MOTION_REFRESH_NANOS, cooldown);
        }
        else
        {
            nextRefresh = start + Math.max(cap.intervalNanos(), elapsed + cooldown);
            nextMotionRefresh = nextRefresh;
        }
    }

    private Rectangle refresh(WorldView view, Player local, Rectangle viewport, DisplayMode displayMode)
    {
        renderedNpcLocations.clear();
        targets.clear();
        targetHulls.clear();
        covers.clear();
        Scope scope = config.scope();
        if (!rules.prepareScope(scope))
        {
            return null;
        }

        int plane = view.getPlane();
        for (NPC npc : view.npcs())
        {
            if (rules.matchesScope(scope, npc) && !npc.isDead() && npc.getLocalLocation() != null
                && npc.getWorldLocation().getPlane() == plane)
            {
                targets.add(npc);
            }
        }
        // A small selection is cheaper to check first than projecting every player in a crowd.
        boolean precheckHulls = targets.size() <= MAX_TARGETS_FOR_HULL_PRECHECK;
        if (precheckHulls)
        {
            targets.removeIf(npc -> {
                Shape hull = npc.getConvexHull();
                if (hull == null || !hull.getBounds().intersects(viewport))
                {
                    return true;
                }
                targetHulls.put(npc, hull);
                return false;
            });
        }
        if (targets.isEmpty())
        {
            return null;
        }

        Rectangle playerBounds = new Rectangle();
        for (Player player : view.players())
        {
            if (player.getLocalLocation() == null || player.getWorldLocation().getPlane() != plane)
            {
                continue;
            }

            Shape hull = player.getConvexHull();
            if (hull == null)
            {
                continue;
            }
            Rectangle bounds = hull.getBounds().intersection(viewport);
            if (bounds.isEmpty())
            {
                continue;
            }
            boolean excluded = rules.isExcluded(player, local);
            covers.add(new Cover(hull, bounds, excluded));
            if (!excluded)
            {
                if (playerBounds.isEmpty())
                {
                    playerBounds.setBounds(bounds);
                }
                else
                {
                    playerBounds.add(bounds);
                }
            }
        }
        if (playerBounds.isEmpty())
        {
            return null;
        }

        if (models == null || models.getWidth() != viewport.width || models.getHeight() != viewport.height)
        {
            models = new BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_ARGB_PRE);
            foregroundImage = new BufferedImage(viewport.width, viewport.height, BufferedImage.TYPE_INT_ARGB_PRE);
            modelDirtyBounds = null;
        }

        WorldArea localArea = NpcForegroundRules.renderedArea(view, local.getLocalLocation(),
            plane, local.getWorldArea());
        boolean outlineOnly = displayMode == DisplayMode.OUTLINE_ONLY;
        Rectangle drawBounds = new Rectangle();
        Graphics2D modelGraphics = models.createGraphics();
        try
        {
            if (modelDirtyBounds != null)
            {
                clear(modelGraphics, modelDirtyBounds);
            }
            // Keep a conservative area to clear if a render exits before finishing.
            modelDirtyBounds = new Rectangle(playerBounds);
            modelDirtyBounds.translate(-viewport.x, -viewport.y);
            modelGraphics.translate(-viewport.x, -viewport.y);
            modelGraphics.clip(playerBounds);
            for (NPC npc : targets)
            {
                LocalPoint point = npc.getLocalLocation();
                Shape hull = precheckHulls ? targetHulls.get(npc) : npc.getConvexHull();
                if (hull == null)
                {
                    continue;
                }
                Rectangle hullBounds = hull.getBounds();
                if (!hasPlayerOverlap(hullBounds, covers))
                {
                    continue;
                }
                WorldArea npcArea = NpcForegroundRules.renderedArea(view, point, plane, npc.getWorldArea());
                if (!localArea.intersectsWith(npcArea) && !localArea.hasLineOfSightTo(view, npcArea))
                {
                    continue;
                }

                Rectangle npcBounds;
                if (outlineOnly)
                {
                    drawOutline(modelGraphics, hull);
                    // Include the outline stroke and its edge pixels.
                    hullBounds.grow(3, 3);
                    npcBounds = hullBounds.intersection(playerBounds);
                }
                else
                {
                    npcBounds = modelOverlay.draw(modelGraphics, view, npc, point, playerBounds);
                }
                if (npcBounds == null || npcBounds.isEmpty())
                {
                    continue;
                }
                if (drawBounds.isEmpty())
                {
                    drawBounds.setBounds(npcBounds);
                }
                else
                {
                    drawBounds.add(npcBounds);
                }
                renderedNpcLocations.put(npc, point);
            }
        }
        finally
        {
            modelGraphics.dispose();
        }
        if (drawBounds.isEmpty())
        {
            modelDirtyBounds = null;
            return null;
        }

        modelDirtyBounds.setBounds(drawBounds);
        modelDirtyBounds.translate(-viewport.x, -viewport.y);
        Graphics2D compositing = foregroundImage.createGraphics();
        try
        {
            compositing.translate(-viewport.x, -viewport.y);
            compositing.clip(drawBounds);
            paintPlayerMask(compositing, drawBounds, covers);
            compositing.setComposite(AlphaComposite.SrcIn);
            compositing.drawImage(models, viewport.x, viewport.y, null);
        }
        finally
        {
            compositing.dispose();
        }
        return drawBounds;
    }

    static void drawOutline(Graphics2D graphics, Shape hull)
    {
        graphics.setColor(Color.BLACK);
        graphics.setStroke(OUTLINE_BORDER);
        graphics.draw(hull);
        graphics.setColor(OUTLINE_COLOR);
        graphics.setStroke(OUTLINE_STROKE);
        graphics.draw(hull);
    }

    private static void clear(Graphics2D graphics, Rectangle bounds)
    {
        graphics.setComposite(AlphaComposite.Clear);
        graphics.fill(bounds);
        graphics.setComposite(AlphaComposite.SrcOver);
    }

    private void clearCache()
    {
        if (!renderedNpcLocations.isEmpty())
        {
            renderedNpcLocations.clear();
        }
        renderedView = null;
        imageBounds = null;
        models = null;
        foregroundImage = null;
        modelDirtyBounds = null;
        recentRefreshNanos = 0;
        if (!targets.isEmpty())
        {
            targets.clear();
        }
        if (!targetHulls.isEmpty())
        {
            targetHulls.clear();
        }
        if (!covers.isEmpty())
        {
            covers.clear();
        }
    }

    private boolean hasNpcMoved()
    {
        for (Map.Entry<NPC, LocalPoint> entry : renderedNpcLocations.entrySet())
        {
            if (!entry.getValue().equals(entry.getKey().getLocalLocation()))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPlayerOverlap(Rectangle npcBounds, List<Cover> covers)
    {
        for (Cover cover : covers)
        {
            if (!cover.excluded && cover.bounds.intersects(npcBounds))
            {
                return true;
            }
        }
        return false;
    }

    static void paintPlayerMask(Graphics2D graphics, Rectangle bounds, List<Cover> covers)
    {
        clear(graphics, bounds);
        graphics.setColor(Color.WHITE);
        for (Cover cover : covers)
        {
            if (!cover.excluded && cover.bounds.intersects(bounds))
            {
                graphics.fill(cover.hull);
            }
        }

        // Clear excluded players after drawing the crowd so their silhouettes always take precedence.
        graphics.setComposite(AlphaComposite.Clear);
        for (Cover cover : covers)
        {
            if (cover.excluded && cover.bounds.intersects(bounds))
            {
                graphics.fill(cover.hull);
            }
        }
    }

    static final class Cover
    {
        private final Shape hull;
        private final Rectangle bounds;
        private final boolean excluded;

        Cover(Shape hull, Rectangle bounds, boolean excluded)
        {
            this.hull = hull;
            this.bounds = bounds;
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
