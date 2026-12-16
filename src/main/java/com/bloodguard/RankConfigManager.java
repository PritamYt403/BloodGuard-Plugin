
package com.bloodguard;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.group.Group;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public final class RankConfigManager {

    private final BloodGuardPlugin plugin;
    private final LuckPerms luckPerms;
    private final DatabaseManager databaseManager;

    private final File file;
    private YamlConfiguration config;

    public RankConfigManager(
            BloodGuardPlugin plugin,
            LuckPerms luckPerms,
            DatabaseManager databaseManager
    ) {
        this.plugin = plugin;
        this.luckPerms = luckPerms;
        this.databaseManager = databaseManager;
        this.file = new File(plugin.getDataFolder(), "ranks.yml");
    }

    public void initialize() throws IOException {
        if (!plugin.getDataFolder().exists()
                && !plugin.getDataFolder().mkdirs()) {
            throw new IOException("Could not create plugin folder.");
        }

        if (!file.exists() && !file.createNewFile()) {
            throw new IOException("Could not create ranks.yml.");
        }

        config = YamlConfiguration.loadConfiguration(file);

        syncLuckPermsGroups();
        save();
    }

    public void reload() throws IOException {
        config = YamlConfiguration.loadConfiguration(file);

        syncLuckPermsGroups();
        save();
    }

    private void syncLuckPermsGroups() {

        ConfigurationSection ranks =
                config.getConfigurationSection("ranks");

        if (ranks == null) {
            config.createSection("ranks");
        }

        Set<String> loadedGroups = new TreeSet<>(
                String.CASE_INSENSITIVE_ORDER
        );

        for (Group group : luckPerms.getGroupManager().getLoadedGroups()) {

            String rank = normalizeRank(group.getName());

            if (rank.isEmpty()) {
                continue;
            }

            loadedGroups.add(rank);

            String path = "ranks." + rank + ".commands";

            // Preserve existing YAML commands.
            if (!config.contains(path)) {

                List<String> oldCommands;

                try {
                    oldCommands = databaseManager.getCommands(rank);
                } catch (SQLException exception) {
                    plugin.getLogger().severe(
                            "Could not read old commands for rank "
                                    + rank + ": "
                                    + exception.getMessage()
                    );

                    oldCommands = Collections.emptyList();
                }

                config.set(path, oldCommands);
            }
        }

        plugin.getLogger().info(
                "LuckPerms groups synchronized: "
                        + loadedGroups.size()
        );
    }

    public List<String> getCommands(String rank) {

        if (config == null || rank == null) {
            return Collections.emptyList();
        }

        String path = "ranks." + normalizeRank(rank) + ".commands";

        List<String> configured = config.getStringList(path);

        Set<String> commands = new TreeSet<>(
                String.CASE_INSENSITIVE_ORDER
        );

        for (String command : configured) {

            String normalized = normalizeCommand(command);

            if (!normalized.isEmpty()) {
                commands.add(normalized);
            }
        }

        return new ArrayList<>(commands);
    }

    public boolean hasCommand(String rank, String command) {

        String normalized = normalizeCommand(command);

        if (normalized.isEmpty()) {
            return false;
        }

        return getCommands(rank).contains(normalized);
    }

    public boolean addCommand(String rank, String command) {

        String normalizedRank = normalizeRank(rank);
        String normalizedCommand = normalizeCommand(command);

        if (normalizedRank.isEmpty()
                || normalizedCommand.isEmpty()) {
            return false;
        }

        String path = "ranks." + normalizedRank + ".commands";

        List<String> commands = getCommands(normalizedRank);

        if (commands.contains(normalizedCommand)) {
            return false;
        }

        commands.add(normalizedCommand);

        commands.sort(String.CASE_INSENSITIVE_ORDER);

        config.set(path, commands);

        saveSafely();

        return true;
    }

    public boolean removeCommand(String rank, String command) {

        String normalizedRank = normalizeRank(rank);
        String normalizedCommand = normalizeCommand(command);

        if (normalizedRank.isEmpty()
                || normalizedCommand.isEmpty()) {
            return false;
        }

        List<String> commands = getCommands(normalizedRank);

        boolean removed = commands.removeIf(
                existing -> existing.equalsIgnoreCase(normalizedCommand)
        );

        if (removed) {

            config.set(
                    "ranks." + normalizedRank + ".commands",
                    commands
            );

            saveSafely();
        }

        return removed;
    }

    public List<String> getRanks() {

        if (config == null) {
            return Collections.emptyList();
        }

        ConfigurationSection section =
                config.getConfigurationSection("ranks");

        if (section == null) {
            return Collections.emptyList();
        }

        List<String> ranks = new ArrayList<>(
                section.getKeys(false)
        );

        ranks.sort(String.CASE_INSENSITIVE_ORDER);

        return ranks;
    }

    private String normalizeRank(String rank) {

        if (rank == null) {
            return "";
        }

        return rank.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeCommand(String command) {

        if (command == null) {
            return "";
        }

        String normalized = command
                .trim()
                .toLowerCase(Locale.ROOT);

        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }

        if (!normalized.matches("[a-z0-9_.:-]+")) {
            return "";
        }

        return normalized;
    }

    private void save() throws IOException {
        config.save(file);
    }

    private void saveSafely() {

        try {
            save();

        } catch (IOException exception) {

            plugin.getLogger().severe(
                    "Could not save ranks.yml: "
                            + exception.getMessage()
            );

            exception.printStackTrace();
        }
    }
}
