package com.Acrobot.ChestShop.Plugins;

import com.Acrobot.ChestShop.Events.PreShopCreationEvent;
import com.Acrobot.ChestShop.Events.PreShopCreationEvent.CreationOutcome;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Optional BharatLands claim-protection integration.
 * Uses reflection so BharatChestShop compiles and runs without BharatLands present.
 */
public class BharatLandsListener implements Listener {

    private final Plugin bharatLands;

    public BharatLandsListener(Plugin bharatLands) {
        this.bharatLands = bharatLands;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPreShopCreation(PreShopCreationEvent event) {
        Player player = event.getPlayer();
        if (player == null || player.hasPermission("bharatlands.admin.bypass")) {
            return;
        }
        Location loc = event.getSign().getLocation();
        try {
            Method getLandManager = bharatLands.getClass().getMethod("getLandManager");
            Object landManager = getLandManager.invoke(bharatLands);
            if (landManager == null) return;

            for (Method m : landManager.getClass().getMethods()) {
                if (m.getName().equals("isAllowed") && m.getParameterCount() == 3) {
                    Class<?> flagType = m.getParameterTypes()[2];
                    Object buildFlag = "BUILD";
                    if (flagType.isEnum()) {
                        for (Object constant : flagType.getEnumConstants()) {
                            if ("BUILD".equals(constant.toString())) {
                                buildFlag = constant;
                                break;
                            }
                        }
                    }
                    Object allowed = m.invoke(landManager, player, loc, buildFlag);
                    if (allowed instanceof Boolean && !((Boolean) allowed)) {
                        event.setOutcome(CreationOutcome.NO_PERMISSION_FOR_THIS_AREA);
                    }
                    return;
                }
            }
        } catch (Throwable ignored) {
            // Gracefully ignore if BharatLands API signature differs
        }
    }
}
