
package com.bloodguard;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.query.QueryOptions;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

public final class BloodGuardPlugin extends JavaPlugin {

    private LuckPerms luckPerms;

    @Override
    public void onEnable() {
        saveDefaultConfig();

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
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        BloodGuardCommand command = new BloodGuardCommand(this);

        Objects.requireNonNull(
                getCommand("bloodguard"),
                "bloodguard command is missing from plugin.yml"
        ).setExecutor(command);

        getCommand("bloodguard").setTabCompleter(command);

        getServer().getPluginManager().registerEvents(
                new BloodGuardListener(this),
                this
        );

        getLogger().info("LuckPerms connected successfully!");
        getLogger().info("Rank Weight System initialized.");
        getLogger().info("Command protection listener registered.");
        getLogger().info("Made by PritamGaming");
    }

    public Optional<Group> getHighestPriorityGroup(Player player) {
        if (luckPerms == null) {
            return Optional.empty();
        }

        User user = luckPerms
                .getPlayerAdapter(Player.class)
                .getUser(player);

        QueryOptions options = luckPerms
                .getPlayerAdapter(Player.class)
                .getQueryOptions(player);

        String primaryGroup = user.getPrimaryGroup();

        return user.getInheritedGroups(options).stream()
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
    }

    public LuckPerms getLuckPerms() {
        return luckPerms;
    }

    @Override
    public void onDisable() {
        getLogger().info("BLOOD GUARD has been disabled.");
    }
}
