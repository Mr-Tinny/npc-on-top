package io.npcforeground;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.KeyCode;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.PostClientTick;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Text;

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

    @Inject
    private NpcForegroundHider hider;

    @Inject
    private RenderCallbackManager renderCallbacks;

    @Inject
    private Client client;

    @Inject
    private NpcForegroundConfig config;

    @Inject
    private ConfigManager configManager;

    @Provides
    NpcForegroundConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(NpcForegroundConfig.class);
    }

    @Override
    protected void startUp()
    {
        overlayManager.add(overlay);
        renderCallbacks.register(hider);
    }

    @Override
    protected void shutDown()
    {
        renderCallbacks.unregister(hider);
        hider.clear();
        overlayManager.remove(overlay);
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event)
    {
        hider.clear();
    }

    @Subscribe
    public void onPostClientTick(PostClientTick event)
    {
        hider.update();
    }

    @Subscribe
    public void onMenuOpened(MenuOpened event)
    {
        if (!config.editCustomListFromMenu() || !client.isKeyPressed(KeyCode.KC_SHIFT))
        {
            return;
        }

        MenuEntry[] entries = event.getMenuEntries();
        for (int i = entries.length - 1; i >= 0; i--)
        {
            NPC npc = entries[i].getNpc();
            if (npc == null)
            {
                continue;
            }

            String name = npc.getName();
            if (name != null && !name.isBlank() && name.indexOf(',') < 0)
            {
                boolean listed = Text.fromCSV(config.customNpcNames()).stream().anyMatch(name::equalsIgnoreCase);
                client.getMenu().createMenuEntry(i)
                    .setOption(listed ? "Remove from NPC On Top list" : "Add to NPC On Top list")
                    .setTarget(Text.escapeJagex(name))
                    .setType(MenuAction.RUNELITE)
                    .onClick(entry -> updateCustomNpcList(name, !listed));
            }
            return;
        }
    }

    private void updateCustomNpcList(String name, boolean add)
    {
        if (!config.editCustomListFromMenu())
        {
            return;
        }

        String current = config.customNpcNames();
        String updated = editCustomNpcNames(current, name, add);
        if (!current.equals(updated))
        {
            configManager.setConfiguration(NpcForegroundConfig.GROUP, NpcForegroundConfig.CUSTOM_NPC_NAMES,
                updated);
        }
    }

    static String editCustomNpcNames(String current, String name, boolean add)
    {
        List<String> names = new ArrayList<>(Text.fromCSV(current));
        if (add)
        {
            if (names.stream().anyMatch(name::equalsIgnoreCase))
            {
                return current;
            }
            names.add(name);
        }
        else if (!names.removeIf(name::equalsIgnoreCase))
        {
            return current;
        }
        return Text.toCSV(names);
    }
}
