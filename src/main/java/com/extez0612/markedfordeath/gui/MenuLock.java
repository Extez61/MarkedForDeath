package com.extez0612.markedfordeath.gui;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Aynı anda tek kişinin kullanabileceği yönetici menüleri (görev seçme, runner seçme).
 * İki yönetici aynı menüyü açıp birbirinin seçimini bozmasın diye: menü açıkken
 * başkası açmaya çalışırsa "X şu anda seçiyor" uyarısı alır.
 *
 * Kilit, menü kapanınca (çıkış dahil) bırakılır. Sahibi menüye artık bakmıyorsa
 * (ör. başka bir pencere açıldı) kilit bayat sayılır ve devralınabilir.
 * Not: InventoryView kullanılmaz (1.21'de sınıftan arayüze döndü); menünün kendi
 * envanterinin izleyicilerine bakılır.
 */
public final class MenuLock {

    private static final class Hold {
        final UUID owner;
        final Inventory inventory;

        Hold(UUID owner, Inventory inventory) {
            this.owner = owner;
            this.inventory = inventory;
        }
    }

    private static final Map<String, Hold> HOLDS = new HashMap<>();

    private MenuLock() {}

    /** Menüyü başka biri kullanıyorsa onun adını, kullanmıyorsa null döndürür. */
    public static String busyBy(String menu, Player p) {
        Hold h = HOLDS.get(menu);
        if (h == null || h.owner.equals(p.getUniqueId())) return null;
        Player owner = Bukkit.getPlayer(h.owner);
        if (owner == null || !owner.isOnline() || !h.inventory.getViewers().contains(owner)) {
            HOLDS.remove(menu);   // bayat kilit
            return null;
        }
        return owner.getName();
    }

    public static void acquire(String menu, Player p, Inventory inventory) {
        HOLDS.put(menu, new Hold(p.getUniqueId(), inventory));
    }

    public static void release(String menu, Player p) {
        Hold h = HOLDS.get(menu);
        if (h != null && h.owner.equals(p.getUniqueId())) HOLDS.remove(menu);
    }
}
