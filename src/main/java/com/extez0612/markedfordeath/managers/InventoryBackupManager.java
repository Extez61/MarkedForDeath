package com.extez0612.markedfordeath.managers;

import com.extez0612.markedfordeath.MarkedForDeath;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/**
 * Kit düzenleme moduna giren oyuncunun asıl envanterini ve oyun modunu
 * DİSKE yedekler (plugins/MarkedForDeath/edit-backups/&lt;uuid&gt;.yml).
 *
 * Bellekte tutmak yerine diske yazmanın sebebi: oyuncu çıkarsa, sunucu
 * kapanırsa veya çökerse yedek kaybolmaz; oyuncu tekrar girdiğinde geri
 * yüklenir (bkz. PlayerJoinListener).
 */
public class InventoryBackupManager {

    private final MarkedForDeath plugin;
    private final File folder;

    public InventoryBackupManager(MarkedForDeath plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "edit-backups");
    }

    private File fileOf(UUID uuid) {
        return new File(folder, uuid + ".yml");
    }

    public boolean hasBackup(UUID uuid) {
        return fileOf(uuid).exists();
    }

    /** @return yedek diske yazılabildiyse true */
    public boolean save(Player p) {
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("Could not create edit-backups folder.");
            return false;
        }

        YamlConfiguration y = new YamlConfiguration();
        y.set("name", p.getName());
        y.set("gamemode", p.getGameMode().name());

        ItemStack[] contents = p.getInventory().getContents();   // depo + zırh + offhand
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item != null && !item.getType().isAir()) {
                y.set("slots." + i, item.clone());                 // derin kopya
            }
        }

        try {
            y.save(fileOf(p.getUniqueId()));
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save inventory backup of " + p.getName() + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Yedeği oyuncuya uygular ve dosyayı siler.
     * @return bir yedek bulunup uygulandıysa true
     */
    public boolean restore(Player p) {
        File file = fileOf(p.getUniqueId());
        if (!file.exists()) return false;

        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        PlayerInventory inv = p.getInventory();
        inv.clear();

        ConfigurationSection slots = y.getConfigurationSection("slots");
        if (slots != null) {
            int size = inv.getSize();
            for (String key : slots.getKeys(false)) {
                int slot;
                try { slot = Integer.parseInt(key); } catch (NumberFormatException e) { continue; }
                ItemStack item = slots.getItemStack(key);
                if (item != null && slot >= 0 && slot < Math.max(size, 41)) {
                    try {
                        inv.setItem(slot, item);
                    } catch (Throwable ignored) {
                        // Slot bu sürümde yoksa envantere eklemeyi dene, sığmazsa yere bırak.
                        inv.addItem(item).values().forEach(rest ->
                                p.getWorld().dropItemNaturally(p.getLocation(), rest));
                    }
                }
            }
        }

        GameMode gm = GameMode.SURVIVAL;
        try {
            gm = GameMode.valueOf(y.getString("gamemode", "SURVIVAL"));
        } catch (IllegalArgumentException ignored) {}
        p.setGameMode(gm);
        p.updateInventory();

        if (!file.delete()) {
            plugin.getLogger().warning("Could not delete inventory backup file: " + file.getName());
        }
        return true;
    }

    /** Yedeği uygulamadan siler. */
    public void discard(UUID uuid) {
        File file = fileOf(uuid);
        if (file.exists() && !file.delete()) {
            plugin.getLogger().warning("Could not delete inventory backup file: " + file.getName());
        }
    }
}
