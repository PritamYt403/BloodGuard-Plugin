
package com.bloodguard;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

import net.luckperms.api.model.group.Group;

import java.util.List;
import java.util.Optional;

public final class BloodGuardListener implements Listener {

    private final BloodGuardPlugin plugin;

    public BloodGuardListener(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message);
    }

    private String getPrefix() {
        return color(plugin.getConfig().getString(
                "settings.prefix",
                "&c&lBLOOD &4&lGUARD &8»"
        )) + " &f";
    }

    private String getCommandPermission(String commandLine) {
        String[] parts = commandLine.split("\\s+", 2);

        if (parts.length == 0) {
            return null;
        }

        String label = parts[0].replaceFirst("^/", "");
        PluginCommand command = Bukkit.getPluginCommand(label);

        if (command == null && label.contains(":")) {
            label = label.substring(label.indexOf(':') + 1);
            command = Bukkit.getPluginCommand(label);
        }

        if (command == null) {
            return null;
        }

        return command.getPermission();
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

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();

        if (player.hasPermission("bloodguard.admin")) {
            return;
        }

        String message = event.getMessage();
        String lowerMessage = message.toLowerCase();

        if (lowerMessage.startsWith("/bloodguard")
                || lowerMessage.startsWith("/bg")
                || lowerMessage.startsWith("/bloodgaurd")) {
            return;
        }

        String permission = getCommandPermission(message);

        if (permission != null && !isAllowed(player, permission)) {
            event.setCancelled(true);

            player.sendMessage(
                    getPrefix() + color(
                            "&cYour rank does not have permission &f"
                                    + permission
                    )
            );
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
