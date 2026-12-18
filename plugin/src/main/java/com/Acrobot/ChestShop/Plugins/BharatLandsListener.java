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
    private final Method getLandManagerMethod;
    private volatile Method isAllowedMethod;
    private volatile Object buildFlag;
    private volatile boolean reflectionResolved;

    public BharatLandsListener(Plugin bharatLands) {
        this.bharatLands = bharatLands;
        Method resolvedGetLandManager = null;
        try {
            resolvedGetLandManager = bharatLands.getClass().getMethod("getLandManager");
        } catch (Throwable ignored) {
            // Gracefully ignore if BharatLands API signature differs
        }
        this.getLandManagerMethod = resolvedGetLandManager;
    }

    private void ensureIsAllowedResolved(Object landManager) {
        if (reflectionResolved || landManager == null) {
            return;
        }
        synchronized (this) {
            if (reflectionResolved) {
                return;
            }
            for (Method m : landManager.getClass().getMethods()) {
                if (m.getName().equals("isAllowed") && m.getParameterCount() == 3) {
                    Class<?>[] params = m.getParameterTypes();
                    if (!Player.class.isAssignableFrom(params[0]) || !Location.class.isAssignableFrom(params[1])) {
                        continue;
                    }
                    Class<?> flagType = params[2];
                    Object resolvedFlag = null;
                    if (flagType.isEnum()) {
                        for (Object constant : flagType.getEnumConstants()) {
                            String name = constant.toString();
                            if ("BLOCK_PLACE".equals(name) || "BUILD".equals(name)) {
                                resolvedFlag = constant;
                                if ("BLOCK_PLACE".equals(name)) {
                                    break;
                                }
                            }
                        }
                    } else if (flagType == String.class) {
                        resolvedFlag = "BLOCK_PLACE";
                    }
                    if (resolvedFlag != null) {
                        this.isAllowedMethod = m;
                        this.buildFlag = resolvedFlag;
                        break;
                    }
                }
            }
            this.reflectionResolved = true;
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPreShopCreation(PreShopCreationEvent event) {
        if (getLandManagerMethod == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || player.hasPermission("bharatlands.admin.bypass")) {
            return;
        }
        Location loc = event.getSign().getLocation();
        try {
            Object landManager = getLandManagerMethod.invoke(bharatLands);
            if (landManager == null) return;
            ensureIsAllowedResolved(landManager);
            if (isAllowedMethod == null) return;

            Object allowed = isAllowedMethod.invoke(landManager, player, loc, buildFlag);
            if (allowed instanceof Boolean && !((Boolean) allowed)) {
                event.setOutcome(CreationOutcome.NO_PERMISSION);
            }
        } catch (Throwable ignored) {
            // Gracefully ignore if BharatLands API signature differs
        }
    }
}
