package net.mwtw.hippoNick.service;

import net.mwtw.hippoNick.domain.DisplayState;
import org.bukkit.entity.Player;

public final class SimpleNametagService implements NametagService {
    public SimpleNametagService(RankService rankService) {
    }

    @Override
    public void apply(Player player, DisplayState state) {
        // Intentionally no-op: nametag rendering is delegated to external plugins.
    }

    @Override
    public void clear(Player player) {
        // Intentionally no-op: nametag rendering is delegated to external plugins.
    }
}
