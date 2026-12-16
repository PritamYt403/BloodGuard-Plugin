
package com.bloodguard;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

import java.util.List;
import java.util.Locale;

public final class BloodGuardListener implements Listener {

    private final BloodGuardPlugin plugin;

    public BloodGuardListener(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        String message = event.getMessage();

        if (message == null || !message.startsWith("/")) {
            return;
        }

        String[] parts = message.substring(1).split("\\s+", 2);

        if (parts.length == 0 || parts[0].isBlank()) {
            return;
        }

        String label = normalize(parts[0]);

        // Always allow BloodGuard management command.
        if (label.equals("bloodguard")
                || label.equals("bg")
                || label.equals("bloodgaurd")) {
            return;
        }

        String rank = plugin.getHighestPriorityGroup(player);

        if (!plugin.getRankConfigManager().hasCommand(rank, label)) {
            event.setCancelled(true);

            player.sendMessage(
                    plugin.getPrefix()
                            + plugin.getMessage("no-permission")
            );

            String soundName = plugin.getMessages().getString(
                    "denied-sound",
                    "BLOCK_NOTE_BLOCK_BASS"
            );

            try {
                player.playSound(
                        player.getLocation(),
                        org.bukkit.Sound.valueOf(
                                soundName.toUpperCase(Locale.ROOT)
                        ),
                        1.0f,
                        0.8f
                );
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning(
                        "Invalid denied-sound in messages.yml: "
                                + soundName
                );
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        String rank = plugin.getHighestPriorityGroup(player);

        List<String> allowedCommands =
                plugin.getRankConfigManager().getCommands(rank);

        event.getCommands().clear();

        for (String command : allowedCommands) {
            event.getCommands().add(command);
        }

        // BloodGuard management aliases are not exposed to normal players.
    }

    private String normalize(String command) {
        if (command == null) {
            return "";
        }

        String normalized = command
                .trim()
                .toLowerCase(Locale.ROOT);

        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }

        return normalized;
    }
}
