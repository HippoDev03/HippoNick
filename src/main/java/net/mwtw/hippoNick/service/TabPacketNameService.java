package net.mwtw.hippoNick.service;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTabComplete;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateScore;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerResetScore;
import net.mwtw.hippoNick.domain.DisplayState;
import net.mwtw.hippoNick.Core;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.UUID;
import java.util.logging.Level;
import java.util.List;

public final class TabPacketNameService {
    private final Core plugin;
    private final NickManager nickManager;
    private final RankService rankService;
    private PacketListenerAbstract listener;

    public TabPacketNameService(Core plugin, NickManager nickManager, RankService rankService) {
        this.plugin = plugin;
        this.nickManager = nickManager;
        this.rankService = rankService;
    }

    public void startIfAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            plugin.getLogger().warning("PacketEvents not found. Tab packet rewrite disabled.");
            return;
        }
        if (PacketEvents.getAPI() == null || PacketEvents.getAPI().getEventManager() == null) {
            plugin.getLogger().warning("PacketEvents API unavailable. Tab packet rewrite disabled.");
            return;
        }
        this.listener = new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
            @Override
            public void onPacketSend(PacketSendEvent event) {
                handle(event);
            }
        };
        PacketEvents.getAPI().getEventManager().registerListener(listener);
        plugin.getLogger().info("PacketEvents tab packet rewrite enabled.");
    }

    public void stop() {
        if (listener != null && PacketEvents.getAPI() != null && PacketEvents.getAPI().getEventManager() != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        }
        listener = null;
    }

    private void handle(PacketSendEvent event) {
        try {
            if (event.getPacketType() == PacketType.Play.Server.PLAYER_INFO_UPDATE) {
                rewriteInfoUpdate(event);
                return;
            }
            if (event.getPacketType() == PacketType.Play.Server.PLAYER_INFO) {
                rewriteLegacyInfo(event);
                return;
            }
            if (event.getPacketType() == PacketType.Play.Server.TAB_COMPLETE) {
                rewriteTabComplete(event);
                return;
            }
            if (event.getPacketType() == PacketType.Play.Server.TEAMS) {
                rewriteTeamsMembership(event);
                return;
            }
            if (event.getPacketType() == PacketType.Play.Server.UPDATE_SCORE) {
                rewriteUpdateScore(event);
                return;
            }
            if (event.getPacketType() == PacketType.Play.Server.RESET_SCORE) {
                rewriteResetScore(event);
            }
        } catch (Exception exception) {
            plugin.getLogger().log(Level.WARNING, "Failed to rewrite tab packet", exception);
        }
    }

    private void rewriteInfoUpdate(PacketSendEvent event) {
        WrapperPlayServerPlayerInfoUpdate wrapper = new WrapperPlayServerPlayerInfoUpdate(event);
        boolean changed = false;
        for (WrapperPlayServerPlayerInfoUpdate.PlayerInfo info : wrapper.getEntries()) {
            Player target = Bukkit.getPlayer(info.getProfileId());
            if (target == null) {
                continue;
            }
            if (!nickManager.isNicked(target)) {
                continue;
            }
            UserProfile rewritten = rewriteProfileName(target, info.getGameProfile(), nickManager.resolvePacketProfileName(target));
            if (rewritten != null) {
                info.setGameProfile(rewritten);
                changed = true;
            }
        }
        if (changed) {
            event.markForReEncode(true);
        }
    }

    private void rewriteLegacyInfo(PacketSendEvent event) {
        WrapperPlayServerPlayerInfo wrapper = new WrapperPlayServerPlayerInfo(event);
        boolean changed = false;
        for (WrapperPlayServerPlayerInfo.PlayerData data : wrapper.getPlayerDataList()) {
            UUID uuid = data.getUserProfile().getUUID();
            Player target = Bukkit.getPlayer(uuid);
            if (target == null) {
                continue;
            }
            if (!nickManager.isNicked(target)) {
                continue;
            }
            UserProfile rewritten = rewriteProfileName(target, data.getUserProfile(), nickManager.resolvePacketProfileName(target));
            if (rewritten != null) {
                data.setUserProfile(rewritten);
                changed = true;
            }
        }
        if (changed) {
            event.markForReEncode(true);
        }
    }

    private void rewriteTabComplete(PacketSendEvent event) {
        WrapperPlayServerTabComplete wrapper = new WrapperPlayServerTabComplete(event);
        List<WrapperPlayServerTabComplete.CommandMatch> matches = wrapper.getCommandMatches();
        if (matches == null || matches.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (WrapperPlayServerTabComplete.CommandMatch match : matches) {
            if (match == null) {
                continue;
            }
            String mapped = mapTabSuggestionName(match.getText());
            if (mapped.equals(match.getText())) {
                continue;
            }
            match.setText(mapped);
            changed = true;
        }
        if (changed) {
            event.markForReEncode(true);
        }
    }

    private UserProfile rewriteProfileName(Player target, UserProfile source, String packetName) {
        if (source == null || source.getUUID() == null) {
            return source;
        }
        String safeName = packetName;
        if (safeName == null || safeName.isBlank()) {
            safeName = source.getName();
        }
        if (safeName == null || safeName.isBlank()) {
            return source;
        }
        List<TextureProperty> liveTextures = extractLiveTextureProperties(target);
        if (liveTextures.isEmpty()) {
            UserProfile copy = new UserProfile(source.getUUID(), source.getName(), source.getTextureProperties());
            copy.setName(safeName);
            return copy;
        }
        return new UserProfile(source.getUUID(), safeName, liveTextures);
    }

    private List<TextureProperty> extractLiveTextureProperties(Player target) {
        List<TextureProperty> out = new ArrayList<>();
        for (com.destroystokyo.paper.profile.ProfileProperty property : target.getPlayerProfile().getProperties()) {
            if (property.getName() == null || property.getValue() == null) {
                continue;
            }
            out.add(new TextureProperty(property.getName(), property.getValue(), property.getSignature()));
        }
        return out;
    }

    private void rewriteTeamsMembership(PacketSendEvent event) {
        WrapperPlayServerTeams wrapper = new WrapperPlayServerTeams(event);
        Collection<String> members = wrapper.getPlayers();
        if (members == null || members.isEmpty()) {
            return;
        }

        ArrayList<String> remapped = new ArrayList<>(members.size());
        boolean changed = false;
        for (String member : members) {
            String replacement = member;
            Player online = Bukkit.getPlayerExact(member);
            if (online != null && nickManager.isNicked(online)) {
                replacement = nickManager.resolvePacketProfileName(online);
            }
            if (!replacement.equals(member)) {
                changed = true;
            }
            remapped.add(replacement);
        }
        if (!changed) {
            return;
        }

        wrapper.setPlayers(remapped);
        event.markForReEncode(true);
    }

    private void rewriteUpdateScore(PacketSendEvent event) {
        WrapperPlayServerUpdateScore wrapper = new WrapperPlayServerUpdateScore(event);
        String mapped = mapScoreTargetName(wrapper.getEntityName());
        if (mapped.equals(wrapper.getEntityName())) {
            return;
        }
        wrapper.setEntityName(mapped);
        event.markForReEncode(true);
    }

    private void rewriteResetScore(PacketSendEvent event) {
        WrapperPlayServerResetScore wrapper = new WrapperPlayServerResetScore(event);
        String mapped = mapScoreTargetName(wrapper.getTargetName());
        if (mapped.equals(wrapper.getTargetName())) {
            return;
        }
        wrapper.setTargetName(mapped);
        event.markForReEncode(true);
    }

    private String mapScoreTargetName(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        Player player = Bukkit.getPlayerExact(raw);
        if (player == null || !nickManager.isNicked(player)) {
            return raw;
        }
        String packetName = nickManager.resolvePacketProfileName(player);
        return packetName == null || packetName.isBlank() ? raw : packetName;
    }

    private String mapTabSuggestionName(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        Player player = Bukkit.getPlayerExact(raw);
        if (player == null || !nickManager.isNicked(player)) {
            return raw;
        }
        DisplayState display = nickManager.resolveDisplay(player);
        String effective = display.effectiveName();
        return effective == null || effective.isBlank() ? raw : effective;
    }
}
