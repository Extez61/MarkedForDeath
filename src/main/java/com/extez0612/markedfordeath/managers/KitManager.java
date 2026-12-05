package com.extez0612.markedfordeath.managers;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.utils.VersionUtil;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;

import java.util.HashMap;
import java.util.Map;

/**
 * kits.yml okuma/yazma.
 *
 * İki eşya biçimi desteklenir:
 *  1) Sade biçim (varsayılan kits.yml, elle düzenleme için):
 *       material, amount, unbreakable, potion-type, extended, upgraded
 *  2) Tam biçim (oyun içinde düzenlenen kitler):
 *       item: &lt;Bukkit ItemStack serileştirmesi&gt;
 *     Büyüler, isim, lore, zırh boyası vb. her şey korunur. Bukkit, eski bir
 *     sürümde kaydedilen eşyayı yeni sunucuda yüklerken otomatik dönüştürür.
 *
 * Slotlar: 0-35 envanter, 36-39 zırh (botlar→kask), 40 sol el (offhand).
 */
public class KitManager {

    /** PlayerInventory'nin depo + zırh + offhand slot sayısı. */
    public static final int KIT_SLOTS = 41;

    private final MarkedForDeath plugin;

    public KitManager(MarkedForDeath plugin) {
        this.plugin = plugin;
    }

    /** kitType: "runner" | "guardian" | "imposter" */
    public Map<Integer, ItemStack> getKit(String kitType) {
        Map<Integer, ItemStack> result = new HashMap<>();
        FileConfiguration kits = plugin.getKitsConfig();
        ConfigurationSection section = kits.getConfigurationSection(kitType + ".items");
        if (section == null) return result;

        for (String slotStr : section.getKeys(false)) {
            int slot;
            try { slot = Integer.parseInt(slotStr); }
            catch (NumberFormatException e) { continue; }
            if (slot < 0 || slot >= KIT_SLOTS) continue;

            ConfigurationSection is = section.getConfigurationSection(slotStr);
            if (is == null) continue;

            ItemStack item = readItem(is, kitType, slot);
            if (item != null) result.put(slot, item);
        }
        return result;
    }

    private ItemStack readItem(ConfigurationSection is, String kitType, int slot) {
        // 1) Tam biçim
        if (is.contains("item")) {
            try {
                ItemStack full = is.getItemStack("item");
                if (full != null && !full.getType().isAir()) return full;
            } catch (Throwable t) {
                plugin.getLogger().warning("Kit '" + kitType + "' slot " + slot
                        + " could not be loaded on this server version: " + t.getMessage());
            }
            // Tam biçim okunamadıysa (örn. daha yeni bir sürümde kaydedilmiş) sade alanlara düş.
        }

        // 2) Sade biçim
        String matName = is.getString("material", "AIR");
        Material mat = Material.matchMaterial(matName);
        if (mat == null || mat.isAir()) {
            if (!"AIR".equalsIgnoreCase(matName)) {
                plugin.getLogger().warning("Kit '" + kitType + "' slot " + slot
                        + ": material '" + matName + "' does not exist on this server version, skipped.");
            }
            return null;
        }

        ItemStack item = new ItemStack(mat, Math.max(1, is.getInt("amount", 1)));
        ItemMeta  meta = item.getItemMeta();

        if (meta != null) {
            if (is.getBoolean("unbreakable", false)) VersionUtil.setUnbreakable(meta);

            if (meta instanceof PotionMeta && is.contains("potion-type")) {
                boolean ok = VersionUtil.applyPotion((PotionMeta) meta,
                        is.getString("potion-type"),
                        is.getBoolean("extended", false),
                        is.getBoolean("upgraded", false));
                if (!ok) {
                    plugin.getLogger().warning("Kit '" + kitType + "' slot " + slot
                            + ": unknown potion type '" + is.getString("potion-type") + "'.");
                }
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Kitteki bir eşyayı doğru slota koyar (zırh/offhand dahil). */
    public void placeItem(PlayerInventory inv, int slot, ItemStack item) {
        if (item == null || slot < 0 || slot >= KIT_SLOTS) return;
        try {
            inv.setItem(slot, item.clone());
        } catch (Throwable t) {
            inv.addItem(item.clone());
        }
    }

    public void saveKit(String kitType, PlayerInventory inv) {
        FileConfiguration kits = plugin.getKitsConfig();
        String path = kitType + ".items";
        kits.set(path, null);

        int size = Math.min(KIT_SLOTS, inv.getContents().length);
        for (int i = 0; i < size; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir()) continue;

            String base = path + "." + i;
            // Okunabilirlik için sade alanlar + her şeyi koruyan tam kopya.
            kits.set(base + ".material", item.getType().name());
            kits.set(base + ".amount",   item.getAmount());
            ItemMeta meta = item.getItemMeta();
            if (meta instanceof PotionMeta) {
                String pt = VersionUtil.getPotionTypeName((PotionMeta) meta);
                if (pt != null) kits.set(base + ".potion-type", pt);
            }
            kits.set(base + ".item", item.clone());
        }
        plugin.saveKitsConfig();
    }
}
