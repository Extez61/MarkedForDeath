package com.extez0612.markedfordeath.utils;

import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;

/**
 * Oyuna katılan (veya oyunu izleyen) oyuncuların üzerine kalıcı bir işaret koyar.
 *
 * İşaret oyuncunun kendi PersistentDataContainer'ında, yani oyuncu dosyasında
 * saklanır. Böylece oyun bittiğinde çevrimdışı olan ya da sunucu çöktüğünde
 * oyunda olan biri tekrar girdiğinde envanteri/oyun modu temizlenebilir;
 * spectator modunda takılı kalmaz.
 */
public final class PlayerState {

    private static NamespacedKey needsResetKey;
    private static NamespacedKey spectatorKey;

    private PlayerState() {}

    public static void init(Plugin plugin) {
        needsResetKey = new NamespacedKey(plugin, "needs_reset");
        spectatorKey  = new NamespacedKey(plugin, "spectating");
    }

    public static void markInGame(Player p) {
        p.getPersistentDataContainer().set(needsResetKey, PersistentDataType.BYTE, (byte) 1);
    }

    public static boolean isMarked(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        return pdc.has(needsResetKey, PersistentDataType.BYTE);
    }

    public static void unmark(Player p) {
        p.getPersistentDataContainer().remove(needsResetKey);
    }

    /** Oyun sırasında giren izleyici: sadece oyun modu işaretlenir, envanterine dokunulmaz. */
    public static void markSpectator(Player p) {
        p.getPersistentDataContainer().set(spectatorKey, PersistentDataType.BYTE, (byte) 1);
    }

    public static boolean isSpectatorMarked(Player p) {
        return p.getPersistentDataContainer().has(spectatorKey, PersistentDataType.BYTE);
    }

    /** İzleyiciyi geri alır: Survival, işaret kalkar. Envanter SİLİNMEZ (kit almadı). */
    public static void resetSpectator(Player p) {
        p.getPersistentDataContainer().remove(spectatorKey);
        if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(GameMode.SURVIVAL);
    }

    public static void clearPotionEffects(Player p) {
        for (PotionEffect effect : new ArrayList<>(p.getActivePotionEffects())) {
            p.removePotionEffect(effect.getType());
        }
    }

    /** Oyun sonu temizliği: efektler, envanter, Survival; işareti kaldırır. */
    public static void resetAfterGame(Player p) {
        clearPotionEffects(p);
        p.getInventory().clear();
        p.setGameMode(GameMode.SURVIVAL);
        p.setFireTicks(0);
        unmark(p);
        p.updateInventory();
    }

    @SuppressWarnings("deprecation")
    public static void heal(Player p) {
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
    }
}
