package net.mwtw.hippoNick;

import net.mwtw.hippoNick.command.NickAdminCommand;
import net.mwtw.hippoNick.command.NickCommand;
import net.mwtw.hippoNick.command.RealNameCommand;
import net.mwtw.hippoNick.gui.NickGuiService;
import net.mwtw.hippoNick.gui.RealNameGuiService;
import net.mwtw.hippoNick.listener.CommandNicknameBridgeListener;
import net.mwtw.hippoNick.listener.PlayerLifecycleListener;
import net.mwtw.hippoNick.message.Messages;
import net.mwtw.hippoNick.papi.HippoNickPlaceholderExpansion;
import net.mwtw.hippoNick.service.LuckPermsRankService;
import net.mwtw.hippoNick.service.NametagService;
import net.mwtw.hippoNick.service.NickedActionBarService;
import net.mwtw.hippoNick.service.NickManager;
import net.mwtw.hippoNick.service.RankService;
import net.mwtw.hippoNick.service.SimpleNametagService;
import net.mwtw.hippoNick.service.TabPacketNameService;
import net.mwtw.hippoNick.storage.FileNickRepository;
import net.mwtw.hippoNick.storage.MariaDbNickRepository;
import net.mwtw.hippoNick.storage.NickRepository;
import net.mwtw.hippoNick.storage.StorageType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Locale;

public final class Core extends JavaPlugin {
    private NickRepository nickRepository;
    private RankService rankService;
    private NametagService nametagService;
    private NickManager nickManager;
    private NickGuiService nickGuiService;
    private RealNameGuiService realNameGuiService;
    private Messages messages;
    private HippoNickPlaceholderExpansion placeholderExpansion;
    private NickedActionBarService nickedActionBarService;
    private TabPacketNameService tabPacketNameService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.messages = new Messages(this);

        this.nickRepository = createRepository();
        this.rankService = new LuckPermsRankService(this);
        this.nametagService = new SimpleNametagService(rankService);
        this.nickManager = new NickManager(this, nickRepository, rankService, nametagService);
        this.nickGuiService = new NickGuiService(this, nickManager, rankService, messages);
        this.realNameGuiService = new RealNameGuiService(nickManager, messages);
        this.nickedActionBarService = new NickedActionBarService(this, nickManager, rankService, messages);
        this.tabPacketNameService = new TabPacketNameService(this, nickManager, rankService);
        registerCommands();
        getServer().getPluginManager().registerEvents(nickGuiService, this);
        getServer().getPluginManager().registerEvents(realNameGuiService, this);
        getServer().getPluginManager().registerEvents(new PlayerLifecycleListener(this, nickManager), this);
        getServer().getPluginManager().registerEvents(new CommandNicknameBridgeListener(nickManager), this);
        registerPlaceholderExpansion();
        nickedActionBarService.start();
        tabPacketNameService.startIfAvailable();

        nickManager.applyDisplayToOnlinePlayers();
        getLogger().info("HippoNick enabled.");
    }

    @Override
    public void onDisable() {
        if (nametagService != null) {
            nametagService.shutdown();
        }
        if (nickedActionBarService != null) {
            nickedActionBarService.stop();
        }
        if (tabPacketNameService != null) {
            tabPacketNameService.stop();
        }
        if (placeholderExpansion != null) {
            placeholderExpansion.unregister();
            placeholderExpansion = null;
        }
        if (nickRepository != null) {
            nickRepository.close();
        }
        getLogger().info("HippoNick disabled.");
    }

    private NickRepository createRepository() {
        String rawType = getConfig().getString("storage.type", "file");
        StorageType type = StorageType.from(rawType);
        try {
            if (type == StorageType.MARIADB) {
                return new MariaDbNickRepository(this);
            }
            return new FileNickRepository(defaultDataFile());
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to initialize storage backend: " + type, exception);
        }
    }

    private Path defaultDataFile() {
        String configured = getConfig().getString("storage.file.name", "nick-data.yml");
        return getDataFolder().toPath().resolve(configured);
    }

    private void registerCommands() {
        NickCommand nickCommand = new NickCommand(this, nickManager, nickGuiService, messages);
        RealNameCommand realNameCommand = new RealNameCommand(nickManager, messages, realNameGuiService);
        NickAdminCommand nickAdminCommand = new NickAdminCommand(this, nickManager, rankService, nickRepository, messages);

        requireCommand("nick").setExecutor(nickCommand);
        requireCommand("nick").setTabCompleter(nickCommand);
        requireCommand("realname").setExecutor(realNameCommand);
        requireCommand("realname").setTabCompleter(realNameCommand);
        requireCommand("nickadmin").setExecutor(nickAdminCommand);
        requireCommand("nickadmin").setTabCompleter(nickAdminCommand);
        requireCommand("unnick").setExecutor(nickCommand);
        requireCommand("unnick").setTabCompleter(nickCommand);
    }

    private org.bukkit.command.PluginCommand requireCommand(String name) {
        org.bukkit.command.PluginCommand command = getCommand(name.toLowerCase(Locale.ROOT));
        if (command == null) {
            throw new IllegalStateException("Missing command in plugin.yml: " + name);
        }
        return command;
    }

    private void registerPlaceholderExpansion() {
        if (!getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        this.placeholderExpansion = new HippoNickPlaceholderExpansion(this, nickManager, rankService);
        this.placeholderExpansion.register();
        getLogger().info("Registered PlaceholderAPI expansion: %hipponick_*%");
    }

    public void reloadRuntimeState() {
        reloadConfig();
        messages.load();
        if (nickedActionBarService != null) {
            nickedActionBarService.stop();
            nickedActionBarService.start();
        }
        nickManager.applyDisplayToOnlinePlayers();
    }
}
