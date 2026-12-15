
package com.bloodguard;

import net.luckperms.api.model.group.Group;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class BloodGuardListener implements Listener {

    private final BloodGuardPlugin plugin;

    public BloodGuardListener(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    private void sendWarning(Player player, String command) {
        String message = plugin.getMessage("permission-denied")
                .replace("%command%", command);

        player.sendMessage(
                plugin.getPrefix() + plugin.color(message)
        );

        if (!plugin.getMessages().getBoolean(
                "messages.warning.enabled", true
        )) {
            return;
        }

        String soundName = plugin.getMessages().getString(
                "messages.warning.sound",
                "BLOCK_NOTE_BLOCK_BASS"
        );

        float volume = (float) plugin.getMessages().getDouble(
                "messages.warning.volume", 1.0
        );

        float pitch = (float) plugin.getMessages().getDouble(
                "messages.warning.pitch", 0.7
        );

        try {
            Sound sound = Sound.valueOf(
                    soundName.toUpperCase(Locale.ROOT)
            );

            player.playSound(
                    player.getLocation(),
                    sound,
                    volume,
                    pitch
            );

        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning(
                    "Invalid warning sound in messages.yml: " + soundName
            );
        }
    }

    private String getCommandPermission(String commandLine) {
        if (commandLine == null || commandLine.isBlank()) {
            return null;
        }

        String[] parts = commandLine.trim().split("\\s+", 2);

        String label = parts[0].replaceFirst("^/", "")
                .toLowerCase(Locale.ROOT);

        if (label.isBlank()) {
            return null;
        }

        String commandName = label;

        if (label.contains(":")) {
            commandName = label.substring(label.indexOf(':') + 1);
        }

        Command command = Bukkit.getCommandMap().getCommand(label);

        if (command == null && !commandName.equals(label)) {
            command = Bukkit.getCommandMap().getCommand(commandName);
        }

        if (command != null) {
            String permission = command.getPermission();

            if (permission != null && !permission.isBlank()) {
                return permission;
            }

            if (command instanceof PluginCommand) {
                return "bloodguard.command."
                        + command.getName().toLowerCase(Locale.ROOT);
            }

            return "minecraft.command."
                    + command.getName().toLowerCase(Locale.ROOT);
        }

        if (label.startsWith("minecraft:")) {
            return "minecraft.command." + commandName;
        }

        boolean blockUnknown = plugin.getConfig().getBoolean(
                "settings.block-unknown-ranks", true
        );

        if (blockUnknown) {
            return "minecraft.command." + commandName;
        }

        return null;
    }

    private boolean isAllowed(Player player, String permission) {
        if (permission == null || permission.isBlank()) {
            return true;
        }

        Optional<Group> highest =
                plugin.getHighestPriorityGroup(player);

        if (highest.isEmpty()) {
            return false;
        }

        String rank = highest.get().getName();

        List<String> allowed = plugin.getConfig()
                .getStringList("ranks." + rank + ".permissions");

        return allowed.stream()
                .anyMatch(permission::equalsIgnoreCase);
    }

    private boolean isBloodGuardCommand(String message) {
        String lower = message.toLowerCase(Locale.ROOT);

        return lower.equals("/bloodguard")
                || lower.startsWith("/bloodguard ")
                || lower.equals("/bg")
                || lower.startsWith("/bg ")
                || lower.equals("/bloodgaurd")
                || lower.startsWith("/bloodgaurd ");
    }

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        String message = event.getMessage();

        if (isBloodGuardCommand(message)) {
            return;
        }

        String permission = getCommandPermission(message);

        if (permission == null) {
            return;
        }

        if (!isAllowed(player, permission)) {
            event.setCancelled(true);

            String command = message.split("\\s+", 2)[0];

            sendWarning(player, command);
        }
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        event.getCommands().removeIf(label -> {
            String permission = getCommandPermission("/" + label);

            return permission != null
                    && !isAllowed(player, permission);
        });
    }
}
