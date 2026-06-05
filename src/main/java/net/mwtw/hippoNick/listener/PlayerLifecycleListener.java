package net.mwtw.hippoNick.listener;

import net.mwtw.hippoNick.Core;
import net.mwtw.hippoNick.service.NickManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerLifecycleListener implements Listener {
    private final Core plugin;
    private final NickManager nickManager;

    public PlayerLifecycleListener(Core plugin, NickManager nickManager) {
        this.plugin = plugin;
        this.nickManager = nickManager;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joined = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (joined.isOnline()) {
                if (nickManager.isNicked(joined)) {
                    nickManager.applyDisplay(joined);
                }
                nickManager.refreshNickedSkinsForViewer(joined);
            }
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        nickManager.clearRuntimeState(event.getPlayer().getUniqueId());
    }
}
