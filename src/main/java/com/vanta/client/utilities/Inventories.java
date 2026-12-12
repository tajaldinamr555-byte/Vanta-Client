package com.vanta.client.utilities;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.ClickType;

/** Helpers for the player's own inventory screen handler. */
public final class Inventories {
    private Inventories() { }

    /** True when it is safe to move items: no container is open. */
    public static boolean idle() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen == null && mc.player.containerMenu == mc.player.inventoryMenu
                && mc.player.inventoryMenu.getCarried().isEmpty();
    }

    /** Converts a player inventory index (0-35) to its menu slot. */
    public static int menuSlot(int index) { return index < 9 ? 36 + index : index; }

    public static void click(int slot, int button, ClickType type) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, slot, button, type, mc.player);
    }
}
