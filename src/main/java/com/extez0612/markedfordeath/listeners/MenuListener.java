package com.extez0612.markedfordeath.listeners;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.ClickableMenu;
import com.extez0612.markedfordeath.utils.ViaHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * Geçmiş, istatistik ve onay menüleri: salt-görüntü. Her tıklama ve sürükleme iptal
 * edilir; sadece üst envanterdeki slot menüye bildirilir.
 */
public class MenuListener implements Listener {

    private final MarkedForDeath plugin;

    public MenuListener(MarkedForDeath plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getInventory();
        if (top == null || !(top.getHolder() instanceof ClickableMenu)) return;

        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        ViaHook.resyncIfOld(plugin, p);

        int slot = e.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) return;   // alt envanter / pencere dışı
        ((ClickableMenu) top.getHolder()).handleClick(p, slot);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getInventory().getHolder() instanceof ClickableMenu)) return;
        e.setCancelled(true);
        if (e.getWhoClicked() instanceof Player) ViaHook.resyncIfOld(plugin, (Player) e.getWhoClicked());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof ClickableMenu && e.getPlayer() instanceof Player) {
            ((ClickableMenu) e.getInventory().getHolder()).onClose((Player) e.getPlayer());
        }
    }
}
