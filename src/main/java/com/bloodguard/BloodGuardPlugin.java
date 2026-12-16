
package com.bloodguard;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.query.QueryOptions;

import org.bukkit.ChatColor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

public final class BloodGuardPlugin extends JavaPlugin {

    private static final long BACKUP_INTERVAL_TICKS =
            20L * 60L * 60L * 6L;

    private LuckPerms luckPerms;
    private DatabaseManager databaseManager;

    private File messagesFile;
    private YamlConfiguration messages;

    @Override
    public void onEnable() {

        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().severe("Could not create plugin data folder!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();

        messagesFile = new File(getDataFolder(), "messages.yml");

        if (!messagesFile.exists()) {
            try {
                saveResource("messages.yml", false);
            } catch (IllegalArgumentException exception) {
                getLogger().severe("messages.yml is missing from the plugin JAR!");
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
        }

        if (!reloadMessages()) {
            getLogger().severe("Could not load messages.yml!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getLogger().info("================================");
        getLogger().info("       BLOOD GUARD");
        getLogger().info("       Made by PritamGaming");
        getLogger().info("================================");

        if (!getServer().getPluginManager().isPluginEnabled("LuckPerms")) {
            getLogger().severe("LuckPerms was not found!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        try {
            luckPerms = LuckPermsProvider.get();

        } catch (IllegalStateException exception) {
            getLogger().severe("Could not connect to LuckPerms!");
            getLogger().severe(exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        try {
            databaseManager = new DatabaseManager(this);

            File configFile = new File(getDataFolder(), "config.yml");

            YamlConfiguration legacyConfig =
                    YamlConfiguration.loadConfiguration(configFile);

            databaseManager.initialize(legacyConfig);

        } catch (SQLException | IOException exception) {

            getLogger().severe("Database initialization failed!");
            getLogger().severe(exception.getMessage());

            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        startAutomaticBackups();

        BloodGuardCommand bloodGuardCommand =
                new BloodGuardCommand(this);

        var command = Objects.requireNonNull(
                getCommand("bloodguard"),
                "bloodguard command is missing from plugin.yml"
        );

        command.setExecutor(bloodGuardCommand);
        command.setTabCompleter(bloodGuardCommand);

        getServer().getPluginManager().registerEvents(
                new BloodGuardListener(this),
                this
        );

        getLogger().info("LuckPerms connected successfully!");
        getLogger().info("SQLite database initialized successfully!");
        getLogger().info("Automatic database backups enabled (every 6 hours).");
        getLogger().info("Messages system initialized.");
        getLogger().info("Rank Weight System initialized.");
        getLogger().info("Command protection listener registered.");
        getLogger().info("BLOOD GUARD enabled successfully!");
        getLogger().info("Made by PritamGaming");
    }

    private void startAutomaticBackups() {

        if (databaseManager == null) {
            getLogger().severe(
                    "Automatic backups could not start: database is unavailable."
            );
            return;
        }

        getServer().getScheduler().runTaskTimerAsynchronously(
                this,
                () -> {
                    try {
                        databaseManager.backupNow();

                    } catch (SQLException | IOException exception) {
                        getLogger().severe(
                                "Automatic database backup failed: "
                                        + exception.getMessage()
                        );
                    }
                },
                BACKUP_INTERVAL_TICKS,
                BACKUP_INTERVAL_TICKS
        );
    }

    public boolean reloadMessages() {

        if (messagesFile == null) {
            messagesFile = new File(getDataFolder(), "messages.yml");
        }

        YamlConfiguration loadedMessages = new YamlConfiguration();

        try {
            loadedMessages.load(messagesFile);
            messages = loadedMessages;
            return true;

        } catch (IOException | InvalidConfigurationException exception) {

            getLogger().severe(
                    "Failed to load messages.yml: "
                            + exception.getMessage()
            );

            return false;
        }
    }

    public String getMessage(String path) {

        if (messages == null) {
            return "&cMissing message: " + path;
        }

        return messages.getString(
                "messages." + path,
                "&cMissing message: " + path
        );
    }

    public YamlConfiguration getMessages() {
        return messages;
    }

    public String getPrefix() {

        String prefix = getConfig().getString(
                "settings.prefix",
                "&c&lBLOOD &4&lGUARD &8»"
        );

        // Removed visible &f from the prefix.
        return color(prefix) + " ";
    }

    public String color(String message) {

        if (message == null) {
            return "";
        }

        return ChatColor.translateAlternateColorCodes('&', message);
    }

    public Optional<Group> getHighestPriorityGroup(Player player) {

        if (luckPerms == null || player == null) {
            return Optional.empty();
        }

        User user = luckPerms
                .getPlayerAdapter(Player.class)
                .getUser(player);

        QueryOptions options = luckPerms
                .getPlayerAdapter(Player.class)
                .getQueryOptions(player);

        String primaryGroup = user.getPrimaryGroup();

        Optional<Group> highestGroup = user.getInheritedGroups(options)
                .stream()
                .max(
                        Comparator.<Group>comparingInt(
                                group -> group.getWeight().orElse(0)
                        )
                        .thenComparingInt(
                                group -> group.getName()
                                        .equalsIgnoreCase(primaryGroup) ? 1 : 0
                        )
                        .thenComparing(
                                Group::getName,
                                String.CASE_INSENSITIVE_ORDER.reversed()
                        )
                );

        if (highestGroup.isPresent()) {
            return highestGroup;
        }

        return Optional.ofNullable(
                luckPerms.getGroupManager().getGroup(primaryGroup)
        );
    }

    public LuckPerms getLuckPerms() {
        return luckPerms;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    @Override
    public void onDisable() {

        if (databaseManager != null) {
            try {
                databaseManager.close();

                getLogger().info(
                        "Database connection closed safely."
                );

            } catch (SQLException exception) {

                getLogger().severe(
                        "Could not close database safely: "
                                + exception.getMessage()
                );
            }
        }

        getLogger().info("BLOOD GUARD has been disabled.");
    }
}
