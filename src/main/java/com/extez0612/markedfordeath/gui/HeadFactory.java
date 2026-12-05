package com.extez0612.markedfordeath.gui;

import com.extez0612.markedfordeath.managers.SkinManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Menülerde kullanılan eşyaları üretir.
 *
 * - Oyuncu kafaları oyuncunun sunucuda görünen skin'ini gösterir (SkinManager'daki
 *   doku adresi; crack oyuncular ve SkinsRestorer dahil). Bilinmiyorsa
 *   SkullMeta#setOwningPlayer'a düşülür. Kafalar önbelleğe alınır.
 * - Saat kafası özel bir dokudur. Doku API'si (PlayerProfile) 1.18.1'de geldi;
 *   eski sürümlerde normal saat (CLOCK) eşyası kullanılır.
 */
public final class HeadFactory {

    /** /give komutundaki saat kafasının profil kimliği ve dokusu. */
    private static final UUID CLOCK_PROFILE_ID = UUID.fromString("f5f2f9f1-7656-5a74-a643-37141d169ef2");
    private static final String CLOCK_TEXTURE =
            "http://textures.minecraft.net/texture/ef9ba0e1c032862881fc53da68b62bd53a3c367f7a9f45a7518b2a4b8ad49bff";

    private final SkinManager skins;
    /** "uuid|doku" → kafa. Skin değişince anahtar değişir, eski kafa kullanılmaz. */
    private final Map<String, ItemStack> playerHeads = new HashMap<>();
    private ItemStack clockHead;

    public HeadFactory(SkinManager skins) {
        this.skins = skins;
    }

    // ── Oyuncu kafası ──────────────────────────────────────────────────────

    public ItemStack playerHead(UUID uuid, String name, List<String> lore) {
        return playerHead(uuid, null, name, lore);
    }

    /**
     * @param ownerName profil adı (oyuncunun adı); kafanın kime ait olduğunu gösterir.
     */
    public ItemStack playerHead(UUID uuid, String ownerName, String name, List<String> lore) {
        String url = skins != null ? skins.getSkinUrl(uuid) : null;
        String key = uuid + "|" + url;
        ItemStack base = playerHeads.computeIfAbsent(key, k -> buildPlayerHead(uuid, ownerName, url));
        return decorate(base.clone(), name, lore);
    }

    private ItemStack buildPlayerHead(UUID uuid, String ownerName, String url) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = head.getItemMeta();
        if (meta instanceof SkullMeta) {
            SkullMeta skull = (SkullMeta) meta;
            // 1) Sunucuda görünen skin'i doğrudan yaz (crack oyuncular dahil).
            boolean textured = url != null && applyTexture(skull, uuid, validName(ownerName), url);
            // 2) Bilinmiyorsa istemcinin Mojang'dan çözmesine bırak.
            if (!textured) {
                try {
                    OfflinePlayer owner = Bukkit.getOfflinePlayer(uuid);   // UUID: ağ isteği yok
                    skull.setOwningPlayer(owner);
                } catch (Throwable ignored) {}
            }
            head.setItemMeta(skull);
        }
        return head;
    }

    /** Profil adı Mojang kurallarına uymalı (en fazla 16 harf/rakam/_), yoksa adsız profil. */
    private static String validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,16}") ? name : null;
    }

    // ── Saat kafası ───────────────────────────────────────────────────────

    public ItemStack clock(String name, List<String> lore) {
        if (clockHead == null) clockHead = buildClockHead();
        return decorate(clockHead.clone(), name, lore);
    }

    private ItemStack buildClockHead() {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = head.getItemMeta();
        if (meta instanceof SkullMeta && applyTexture((SkullMeta) meta, CLOCK_PROFILE_ID, "mfd_clock", CLOCK_TEXTURE)) {
            head.setItemMeta(meta);
            return head;
        }
        return new ItemStack(Material.CLOCK);
    }

    /**
     * Reflection ile: Bukkit.createPlayerProfile → getTextures().setSkin(url)
     * → setTextures → SkullMeta#setOwnerProfile. (1.18.1+)
     */
    private static boolean applyTexture(SkullMeta meta, UUID id, String profileName, String textureUrl) {
        try {
            // Metotlar public arayüzlerden alınır (uygulama sınıfları erişilemez olabilir).
            Class<?> profileType  = Class.forName("org.bukkit.profile.PlayerProfile");
            Class<?> texturesType = Class.forName("org.bukkit.profile.PlayerTextures");

            Object profile = Bukkit.class.getMethod("createPlayerProfile", UUID.class, String.class)
                    .invoke(null, id, profileName);
            Object textures = profileType.getMethod("getTextures").invoke(profile);
            texturesType.getMethod("setSkin", URL.class).invoke(textures, new URL(textureUrl));
            profileType.getMethod("setTextures", texturesType).invoke(profile, textures);
            SkullMeta.class.getMethod("setOwnerProfile", profileType).invoke(meta, profile);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ── Basit eşya ────────────────────────────────────────────────────────

    public ItemStack item(Material material, String name, List<String> lore) {
        return decorate(new ItemStack(material), name, lore);
    }

    /** Material adını sürüm güvenli çözer (yoksa yedeği kullanır). */
    public ItemStack item(String materialName, Material fallback, String name, List<String> lore) {
        Material m = Material.matchMaterial(materialName);
        return item(m != null ? m : fallback, name, lore);
    }

    @SuppressWarnings("deprecation")
    public static ItemStack decorate(ItemStack item, String name, List<String> lore) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        if (name != null) meta.setDisplayName(name);
        if (lore != null) meta.setLore(lore);
        try {
            meta.addItemFlags(ItemFlag.values());
        } catch (Throwable ignored) {}
        item.setItemMeta(meta);
        return item;
    }

    /** Seçili eşya parlasın (büyü gizli). "unbreaking" anahtarı 1.17'den beri aynı. */
    public static void glow(ItemStack item) {
        try {
            org.bukkit.enchantments.Enchantment e =
                    org.bukkit.enchantments.Enchantment.getByKey(org.bukkit.NamespacedKey.minecraft("unbreaking"));
            ItemMeta meta = item.getItemMeta();
            if (e == null || meta == null) return;
            meta.addEnchant(e, 1, true);
            try {
                meta.addItemFlags(ItemFlag.values());
            } catch (Throwable ignored) {}
            item.setItemMeta(meta);
        } catch (Throwable ignored) {}
    }

    public void clearCache() {
        playerHeads.clear();
        clockHead = null;
    }
}
