package com.Acrobot.ChestShop.Plugins;

import com.Acrobot.Breeze.Utils.BlockUtil;
import com.Acrobot.ChestShop.Events.PreShopCreationEvent;
import com.Acrobot.ChestShop.Events.PreShopCreationEvent.CreationOutcome;
import com.Acrobot.ChestShop.Events.Protection.BuildPermissionEvent;
import com.Acrobot.ChestShop.Events.Protection.ProtectionCheckEvent;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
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
    private volatile Object containerFlag;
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
                    Object resolvedBuildFlag = null;
                    Object resolvedContainerFlag = null;
                    if (flagType.isEnum()) {
                        for (Object constant : flagType.getEnumConstants()) {
                            String name = constant.toString();
                            if ("BLOCK_PLACE".equals(name) || "BUILD".equals(name)) {
                                if (resolvedBuildFlag == null || "BLOCK_PLACE".equals(name)) {
                                    resolvedBuildFlag = constant;
                                }
                            } else if ("INTERACT_CONTAINER".equals(name)) {
                                resolvedContainerFlag = constant;
                            }
                        }
                    } else if (flagType == String.class) {
                        resolvedBuildFlag = "BLOCK_PLACE";
                        resolvedContainerFlag = "INTERACT_CONTAINER";
                    }
                    if (resolvedBuildFlag != null) {
                        this.isAllowedMethod = m;
                        this.buildFlag = resolvedBuildFlag;
                        this.containerFlag = resolvedContainerFlag != null ? resolvedContainerFlag : resolvedBuildFlag;
                        break;
                    }
                }
            }
            this.reflectionResolved = true;
        }
    }

    private boolean isFlagAllowed(Player player, Location loc, boolean containerAccess) {
        if (getLandManagerMethod == null || player == null || loc == null) {
            return true;
        }
        if (player.hasPermission("bharatlands.admin.bypass")) {
            return true;
        }
        try {
            Object landManager = getLandManagerMethod.invoke(bharatLands);
            if (landManager == null) return true;
            ensureIsAllowedResolved(landManager);
            if (isAllowedMethod == null) return true;

            Object flag = containerAccess ? containerFlag : buildFlag;
            Object allowed = isAllowedMethod.invoke(landManager, player, loc, flag);
            return !(allowed instanceof Boolean) || (Boolean) allowed;
        } catch (Throwable ignored) {
            // Gracefully ignore if BharatLands API signature differs
            return true;
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPreShopCreation(PreShopCreationEvent event) {
        if (event.getSign() == null) {
            return;
        }
        if (!isFlagAllowed(event.getPlayer(), event.getSign().getLocation(), false)) {
            event.setOutcome(CreationOutcome.NO_PERMISSION);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBuildPermission(BuildPermissionEvent event) {
        Player player = event.getPlayer();
        if (!isFlagAllowed(player, event.getSign(), false)
                || (event.getChest() != null && !isFlagAllowed(player, event.getChest(), true))) {
            event.disallow();
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onProtectionCheck(ProtectionCheckEvent event) {
        if (event.getResult() == Event.Result.DENY) {
            return;
        }
        Block block = event.getBlock();
        if (block == null) {
            return;
        }
        boolean containerAccess = event.isBuiltInProtectionIgnored() || !BlockUtil.isSign(block);
        if (!isFlagAllowed(event.getPlayer(), block.getLocation(), containerAccess)) {
            event.setResult(Event.Result.DENY);
        }
    }
}
