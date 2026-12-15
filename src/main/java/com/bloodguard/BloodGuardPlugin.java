
package com.bloodguard;

import org.bukkit.plugin.java.JavaPlugin;

public final class BloodGuardPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        getLogger().info("================================");
        getLogger().info("       BLOOD GUARD ENABLED");
        getLogger().info("       Made by PritamGaming");
        getLogger().info("================================");
    }

    @Override
    public void onDisable() {
        getLogger().info("BLOOD GUARD has been disabled.");
    }
}
