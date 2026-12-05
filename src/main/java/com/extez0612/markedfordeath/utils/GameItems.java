package com.extez0612.markedfordeath.utils;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Oyunda verilen kit eşyalarına görünmez bir işaret koyar (eşyanın kendi verisinde).
 * Böylece oyun dışına kaçırılan bir kit eşyası (yerde kalan, huniye giren, sonradan
 * yerden alınmaya çalışılan) tanınır ve oyun dışında kimse onu alamaz.
 */
public final class GameItems {

    private static NamespacedKey key;

    private GameItems() {}

    public static void init(Plugin plugin) {
        key = new NamespacedKey(plugin, "game_item");
    }

    public static void tag(ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
    }

    public static boolean isTagged(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** Envanterdeki (zırh ve sol el dahil) bütün eşyaları işaretler. */
    public static void tagAll(PlayerInventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            tag(it);
            inv.setItem(i, it);
        }
    }
}
