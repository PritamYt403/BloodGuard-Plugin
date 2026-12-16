
package com.bloodguard;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.util.Locale;

public final class BloodGuardPlugin extends JavaPlugin {

    private static final long BACKUP_INTERVAL_TICKS =
            20L * 60L * 60L * 6L;

    private LuckPerms luckPerms;
    private DatabaseManager databaseManager;
    private RankConfigManager rankConfigManager;

    private File messagesFile;
    private YamlConfiguration messages;

    @Override
    public void onEnable() {

        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().severe("Could not create plugin folder!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
        loadMessages();

        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            getLogger().severe("LuckPerms is required!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        try {
            luckPerms = LuckPermsProvider.get();

            databaseManager = new DatabaseManager(this);

            File configFile = new File(getDataFolder(), "config.yml");

            YamlConfiguration legacyConfig =
                    YamlConfiguration.loadConfiguration(configFile);

            databaseManager.initialize(legacyConfig);

            rankConfigManager = new RankConfigManager(
                    this,
                    luckPerms,
                    databaseManager
            );

            rankConfigManager.initialize();

        } catch (Exception exception) {

            getLogger().severe(
                    "BloodGuard initialization failed: "
                            + exception.getMessage()
            );

            exception.printStackTrace();

            if (databaseManager != null) {
                try {
                    databaseManager.close();
                } catch (SQLException closeException) {
                    getLogger().severe(
                            "Database cleanup failed: "
                                    + closeException.getMessage()
                    );
                }
            }

            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Automatic database backup every 6 hours.
        getServer().getScheduler().runTaskTimerAsynchronously(
                this,
                () -> {
                    try {
                        databaseManager.backupNow();
                    } catch (Exception exception) {
                        getLogger().severe(
                                "Automatic database backup failed: "
                                        + exception.getMessage()
                        );
                    }
                },
                BACKUP_INTERVAL_TICKS,
                BACKUP_INTERVAL_TICKS
        );

        BloodGuardCommand commandHandler =
                new BloodGuardCommand(this);

        if (getCommand("bloodguard") != null) {
            getCommand("bloodguard").setExecutor(commandHandler);
            getCommand("bloodguard").setTabCompleter(commandHandler);
        }

        getServer().getPluginManager().registerEvents(
                new BloodGuardListener(this),
                this
        );

        getLogger().info("--------------------------------");
        getLogger().info("BLOOD-GUARD ENABLED");
        getLogger().info("LuckPerms integration enabled");
        getLogger().info("Rank Weight System enabled");
        getLogger().info("ranks.yml configuration loaded");
        getLogger().info("Automatic database backup enabled");
        getLogger().info("--------------------------------");
    }

    private void loadMessages() {

        messagesFile = new File(getDataFolder(), "messages.yml");

        if (!messagesFile.exists()) {
            saveResource("messages.yml", false);
        }

        messages = YamlConfiguration.loadConfiguration(messagesFile);
    }

    public void reloadMessages() {
        messages = YamlConfiguration.loadConfiguration(messagesFile);
    }

    public String getMessage(String path) {

        String message = messages.getString(
                path,
                "&cMessage not found: " + path
        );

        return color(message);
    }

    public YamlConfiguration getMessages() {
        return messages;
    }

    public String getPrefix() {

        String prefix = messages.getString(
                "prefix",
                "&8[&cBloodGuard&8]"
        );

        return color(prefix) + " ";
    }

    public String color(String text) {

        if (text == null) {
            return "";
        }

        return org.bukkit.ChatColor.translateAlternateColorCodes(
                '&',
                text
        );
    }

    public String getHighestPriorityGroup(
            org.bukkit.entity.Player player
    ) {

        var user = luckPerms.getUserManager()
                .getUser(player.getUniqueId());

        if (user == null) {
            return "default";
        }

        var queryOptions = luckPerms.getContextManager()
                .getQueryOptions(user)
                .orElse(
                        luckPerms.getContextManager()
                                .getStaticQueryOptions()
                );

        return user.getInheritedGroups(queryOptions)
                .stream()
                .max((first, second) -> {

                    int weightCompare = Integer.compare(
                            first.getWeight().orElse(0),
                            second.getWeight().orElse(0)
                    );

                    if (weightCompare != 0) {
                        return weightCompare;
                    }

                    boolean firstPrimary = first.getName()
                            .equalsIgnoreCase(user.getPrimaryGroup());

                    boolean secondPrimary = second.getName()
                            .equalsIgnoreCase(user.getPrimaryGroup());

                    if (firstPrimary != secondPrimary) {
                        return firstPrimary ? 1 : -1;
                    }

                    return first.getName().compareToIgnoreCase(
                            second.getName()
                    );
                })
                .map(group -> group.getName().toLowerCase(Locale.ROOT))
                .orElse(user.getPrimaryGroup().toLowerCase(Locale.ROOT));
    }

    public LuckPerms getLuckPerms() {
        return luckPerms;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public RankConfigManager getRankConfigManager() {
        return rankConfigManager;
    }

    @Override
    public void onDisable() {

        if (databaseManager != null) {
            try {
                databaseManager.close();
                getLogger().info("Database closed successfully.");

            } catch (SQLException exception) {
                getLogger().severe(
                        "Failed to close database: "
                                + exception.getMessage()
                );

                exception.printStackTrace();
            }
        }

        getLogger().info("BLOOD-GUARD disabled.");
    }
}
