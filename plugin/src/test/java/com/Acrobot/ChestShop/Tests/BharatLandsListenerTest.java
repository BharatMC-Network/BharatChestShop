package com.Acrobot.ChestShop.Tests;

import com.Acrobot.ChestShop.Events.PreShopCreationEvent;
import com.Acrobot.ChestShop.Events.PreShopCreationEvent.CreationOutcome;
import com.Acrobot.ChestShop.Events.Protection.BuildPermissionEvent;
import com.Acrobot.ChestShop.Events.Protection.ProtectionCheckEvent;
import com.Acrobot.ChestShop.Plugins.BharatLandsListener;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

public class BharatLandsListenerTest {

    public enum FakeLandFlag {
        BLOCK_BREAK,
        BLOCK_PLACE,
        INTERACT_CONTAINER
    }

    public static class FakeLandManager {
        private final boolean allowed;
        private final java.util.function.Predicate<Location> locationAllowed;
        final AtomicReference<FakeLandFlag> capturedFlag = new AtomicReference<>();

        FakeLandManager(boolean allowed) {
            this(allowed, null);
        }

        FakeLandManager(boolean allowed, java.util.function.Predicate<Location> locationAllowed) {
            this.allowed = allowed;
            this.locationAllowed = locationAllowed;
        }

        public boolean isAllowed(Player player, Location loc, FakeLandFlag flag) {
            capturedFlag.set(flag);
            return locationAllowed != null ? locationAllowed.test(loc) : allowed;
        }
    }

    public interface FakeBharatLandsPlugin extends Plugin {
        FakeLandManager getLandManager();
    }

    @Test
    void deniesShopCreationWhenBlockPlaceDisallowed() {
        FakeLandManager manager = new FakeLandManager(false);
        Plugin fakePlugin = fakePlugin(manager);
        Player player = fakePlayer(false);
        Sign sign = fakeSign(new Location(null, 10, 64, 10));

        PreShopCreationEvent event = new PreShopCreationEvent(player, sign, new String[]{"Test", "1", "B 10", "Stone"});
        new BharatLandsListener(fakePlugin).onPreShopCreation(event);

        assertEquals(FakeLandFlag.BLOCK_PLACE, manager.capturedFlag.get());
        assertEquals(CreationOutcome.NO_PERMISSION, event.getOutcome());
    }

    @Test
    void allowsShopCreationWhenBlockPlaceAllowedOrAdminBypass() {
        FakeLandManager allowedManager = new FakeLandManager(true);
        Player normalPlayer = fakePlayer(false);
        Sign sign = fakeSign(new Location(null, 10, 64, 10));

        PreShopCreationEvent allowedEvent = new PreShopCreationEvent(normalPlayer, sign, new String[]{"Test", "1", "B 10", "Stone"});
        new BharatLandsListener(fakePlugin(allowedManager)).onPreShopCreation(allowedEvent);
        assertEquals(FakeLandFlag.BLOCK_PLACE, allowedManager.capturedFlag.get());
        assertNotEquals(CreationOutcome.NO_PERMISSION, allowedEvent.getOutcome());

        FakeLandManager deniedManager = new FakeLandManager(false);
        Player adminPlayer = fakePlayer(true);
        PreShopCreationEvent bypassEvent = new PreShopCreationEvent(adminPlayer, sign, new String[]{"Test", "1", "B 10", "Stone"});
        new BharatLandsListener(fakePlugin(deniedManager)).onPreShopCreation(bypassEvent);
        assertNotEquals(CreationOutcome.NO_PERMISSION, bypassEvent.getOutcome());
    }

    @Test
    void deniesBuildPermissionWhenChestInsideProtectedClaimEvenIfSignOutside() {
        Location signLoc = new Location(null, 15, 64, 15);
        Location chestLoc = new Location(null, 16, 64, 15);
        FakeLandManager manager = new FakeLandManager(true, loc -> !chestLoc.equals(loc));
        Player player = fakePlayer(false);
        BuildPermissionEvent event = new BuildPermissionEvent(player, chestLoc, signLoc);

        new BharatLandsListener(fakePlugin(manager)).onBuildPermission(event);

        assertEquals(FakeLandFlag.INTERACT_CONTAINER, manager.capturedFlag.get());
        assertEquals(false, event.isAllowed());
    }

    @Test
    void deniesProtectionCheckForProtectedContainerUnlessBypass() {
        FakeLandManager deniedManager = new FakeLandManager(false);
        Block chestBlock = fakeBlock(Material.CHEST, new Location(null, 20, 64, 20));

        ProtectionCheckEvent deniedEvent = new ProtectionCheckEvent(chestBlock, fakePlayer(false));
        new BharatLandsListener(fakePlugin(deniedManager)).onProtectionCheck(deniedEvent);

        assertEquals(FakeLandFlag.INTERACT_CONTAINER, deniedManager.capturedFlag.get());
        assertEquals(Event.Result.DENY, deniedEvent.getResult());

        ProtectionCheckEvent bypassEvent = new ProtectionCheckEvent(chestBlock, fakePlayer(true));
        new BharatLandsListener(fakePlugin(deniedManager)).onProtectionCheck(bypassEvent);
        assertEquals(Event.Result.DEFAULT, bypassEvent.getResult());
    }

    private static Block fakeBlock(Material material, Location loc) {
        World world = (World) Proxy.newProxyInstance(
                BharatLandsListenerTest.class.getClassLoader(),
                new Class<?>[]{World.class},
                (proxy, method, args) -> "isChunkLoaded".equals(method.getName()) ? true : defaultValue(method.getReturnType())
        );
        return (Block) Proxy.newProxyInstance(
                BharatLandsListenerTest.class.getClassLoader(),
                new Class<?>[]{Block.class},
                (proxy, method, args) -> {
                    if ("getType".equals(method.getName())) return material;
                    if ("getLocation".equals(method.getName())) return loc;
                    if ("getWorld".equals(method.getName())) return world;
                    return defaultValue(method.getReturnType());
                }
        );
    }

    private static Plugin fakePlugin(FakeLandManager manager) {
        return (Plugin) Proxy.newProxyInstance(
                BharatLandsListenerTest.class.getClassLoader(),
                new Class<?>[]{FakeBharatLandsPlugin.class},
                (proxy, method, args) -> "getLandManager".equals(method.getName()) ? manager : null
        );
    }

    private static Player fakePlayer(boolean bypass) {
        return (Player) Proxy.newProxyInstance(
                BharatLandsListenerTest.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("hasPermission".equals(method.getName()) && args != null && args.length == 1) {
                        return bypass && "bharatlands.admin.bypass".equals(args[0]);
                    }
                    return defaultValue(method.getReturnType());
                }
        );
    }

    private static Sign fakeSign(Location loc) {
        return (Sign) Proxy.newProxyInstance(
                BharatLandsListenerTest.class.getClassLoader(),
                new Class<?>[]{Sign.class},
                (proxy, method, args) -> "getLocation".equals(method.getName()) ? loc : defaultValue(method.getReturnType())
        );
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        if (type == float.class) return 0.0f;
        return null;
    }
}
