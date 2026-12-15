
package com.bloodguard;

import net.luckperms.api.model.group.Group;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

public final class BloodGuardListener implements Listener {

    private final BloodGuardPlugin plugin;

    public BloodGuardListener(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    private String getCommandLabel(String commandLine) {

        if (commandLine == null || commandLine.isBlank()) {
            return "";
        }

        String[] parts = commandLine.trim().split("\\s+", 2);

        String label = parts[0]
                .replaceFirst("^/", "")
                .toLowerCase(Locale.ROOT);

        if (!label.matches("[a-z0-9_.:-]+")) {
            return "";
        }

        return label;
    }

    private Command getRegisteredCommand(String label) {

        if (label == null || label.isBlank()) {
            return null;
        }

        return Bukkit.getCommandMap().getCommand(label);
    }

    private String getCanonicalLabel(String label) {

        Command registered = getRegisteredCommand(label);

        if (registered == null) {
            return label;
        }

        return registered.getName().toLowerCase(Locale.ROOT);
    }

    private boolean isBloodGuardCommand(String message) {

        String label = getCommandLabel(message);

        if (label.isBlank()) {
            return false;
        }

        Command registered = getRegisteredCommand(label);

        if (!(registered instanceof PluginCommand)) {
            return false;
        }

        PluginCommand pluginCommand = (PluginCommand) registered;

        return pluginCommand.getPlugin() == plugin
                && pluginCommand.getName()
                .equalsIgnoreCase("bloodguard");
    }

    private Optional<Group> getPlayerRank(Player player) {
        return plugin.getHighestPriorityGroup(player);
    }

    private boolean isAllowed(
            Player player,
            String commandLabel
    ) throws SQLException {

        if (commandLabel == null || commandLabel.isBlank()) {
            return false;
        }

        Optional<Group> highest = getPlayerRank(player);

        if (highest.isEmpty()) {
            return false;
        }

        String rank = highest.get().getName();

        String canonicalLabel = getCanonicalLabel(commandLabel);

        // First check the exact command label.
        if (plugin.getDatabaseManager()
                .hasCommand(rank, commandLabel)) {
            return true;
        }

        // Also support registered aliases and namespaced commands.
        return !canonicalLabel.equalsIgnoreCase(commandLabel)
                && plugin.getDatabaseManager()
                .hasCommand(rank, canonicalLabel);
    }

    private void sendWarning(Player player, String command) {

        String message = plugin.getMessage("permission-denied")
                .replace("%command%", command);

        player.sendMessage(
                plugin.getPrefix() + plugin.color(message)
        );

        if (plugin.getMessages() == null
                || !plugin.getMessages().getBoolean(
                "messages.warning.enabled", true
        )) {
            return;
        }

        String soundName = plugin.getMessages().getString(
                "messages.warning.sound",
                "minecraft:block.note_block.bass"
        );

        float volume = (float) plugin.getMessages().getDouble(
                "messages.warning.volume", 1.0
        );

        float pitch = (float) plugin.getMessages().getDouble(
                "messages.warning.pitch", 0.7
        );

        try {

            String keyText = soundName.trim()
                    .toLowerCase(Locale.ROOT);

            if (!keyText.contains(":")
                    && keyText.startsWith("block_note_block_")) {

                keyText = "minecraft:block.note_block."
                        + keyText.substring(
                        "block_note_block_".length()
                ).replace('_', '.');

            } else if (!keyText.contains(":")) {

                keyText = "minecraft:"
                        + keyText.replace('_', '.');
            }

            NamespacedKey key = NamespacedKey.fromString(keyText);

            if (key == null) {
                throw new IllegalArgumentException(
                        "Invalid sound key: " + soundName
                );
            }

            Sound sound = Registry.SOUND_EVENT.get(key);

            if (sound == null) {
                throw new IllegalArgumentException(
                        "Sound not found: " + soundName
                );
            }

            player.playSound(
                    player.getLocation(),
                    sound,
                    volume,
                    pitch
            );

        } catch (IllegalArgumentException exception) {

            plugin.getLogger().warning(
                    "Invalid warning sound in messages.yml: "
                            + soundName
                            + ". Use a valid namespaced sound key."
            );
        }
    }

    @EventHandler
    public void onPlayerCommand(
            PlayerCommandPreprocessEvent event
    ) {

        Player player = event.getPlayer();

        // BloodGuard administrators bypass BloodGuard restrictions.
        // Native permissions are never bypassed.
        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        String message = event.getMessage();

        if (isBloodGuardCommand(message)) {
            return;
        }

        String commandLabel = getCommandLabel(message);

        if (commandLabel.isBlank()) {
            event.setCancelled(true);
            return;
        }

        try {

            if (!isAllowed(player, commandLabel)) {

                event.setCancelled(true);

                sendWarning(
                        player,
                        "/" + commandLabel
                );
            }

        } catch (SQLException exception) {

            event.setCancelled(true);

            plugin.getLogger().severe(
                    "Could not check command access for "
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );

            sendWarning(
                    player,
                    "/" + commandLabel
            );
        }
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {

        Player player = event.getPlayer();

        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        try {

            Optional<Group> highest = getPlayerRank(player);

            if (highest.isEmpty()) {
                event.getCommands().clear();
                return;
            }

            String rank = highest.get().getName();

            /*
             * Remove commands not assigned to this rank.
             */
            event.getCommands().removeIf(commandLabel -> {

                String normalizedLabel =
                        getCommandLabel(commandLabel);

                if (normalizedLabel.isBlank()) {
                    return true;
                }

                try {
                    return !isAllowed(player, normalizedLabel);

                } catch (SQLException exception) {

                    plugin.getLogger().severe(
                            "Could not check command suggestions for "
                                    + player.getName()
                                    + ": "
                                    + exception.getMessage()
                    );

                    return true;
                }
            });

            /*
             * Add manually saved command labels to the suggestion set.
             * This also includes labels that were not in the original
             * autocomplete list.
             */
            event.getCommands().addAll(
                    plugin.getDatabaseManager().getCommands(rank)
            );

        } catch (SQLException exception) {

            event.getCommands().clear();

            plugin.getLogger().severe(
                    "Could not load allowed commands for "
                            + player.getName()
                            + ": "
                            + exception.getMessage()
            );
        }
    }
}
