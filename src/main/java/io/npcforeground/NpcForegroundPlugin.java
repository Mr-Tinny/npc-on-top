package io.npcforeground;

import com.google.inject.Provides;
import javax.inject.Inject;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@PluginDescriptor(
    name = "NPC On Top",
    description = "Draw NPCs in front of overlapping players",
    tags = {"npc", "visibility", "ardougne", "thieving"}
)
public final class NpcForegroundPlugin extends Plugin
{
    @Inject
    private OverlayManager overlayManager;

    @Inject
    private NpcForegroundOverlay overlay;

    @Provides
    NpcForegroundConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(NpcForegroundConfig.class);
    }

    @Override
    protected void startUp()
    {
        overlayManager.add(overlay);
    }

    @Override
    protected void shutDown()
    {
        overlayManager.remove(overlay);
    }
}
