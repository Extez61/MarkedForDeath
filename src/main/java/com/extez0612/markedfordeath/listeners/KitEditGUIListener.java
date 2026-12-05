package com.extez0612.markedfordeath.listeners;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.commands.KitEditCommand;
import com.extez0612.markedfordeath.commands.KitEditGUICommand;
import com.extez0612.markedfordeath.utils.ViaHook;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

public class KitEditGUIListener implements Listener {

    private final MarkedForDeath plugin;

    public KitEditGUIListener(MarkedForDeath plugin) { this.plugin = plugin; }

    private static boolean isOurGui(Inventory top) {
        return top != null && top.getHolder() instanceof KitEditGUICommand.Holder;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        // getInventory() = üst envanter (GUI penceresi). InventoryView'a hiç dokunmuyoruz:
        // 1.21'de sınıftan arayüze dönüştü, doğrudan çağrı eski/yeni sürümde kırılır.
        Inventory top = e.getInventory();
        if (!isOurGui(top)) return;

        // 1) KOŞULSUZ İPTAL — shift-click, sayı tuşu, çift tık, F, Q hepsi dahil.
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        ViaHook.resyncIfOld(plugin, p);

        // 2) Sadece GUI'nin kendi slotlarına yapılan tıklamalar işlenir.
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) return;

        // 3) İzin her tıklamada yeniden kontrol edilir (GUI açıkken izin alınmış olabilir).
        if (!p.hasPermission(KitEditCommand.PERMISSION)) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.no-permission"));
            closeNextTick(p);
            return;
        }

        KitEditCommand kitEdit = plugin.getKitEditCommand();

        String targetKit = null;
        if      (slot == KitEditGUICommand.SLOT_RUNNER)   targetKit = "runner";
        else if (slot == KitEditGUICommand.SLOT_GUARDIAN) targetKit = "guardian";
        else if (slot == KitEditGUICommand.SLOT_IMPOSTER) targetKit = "imposter";
        else if (slot == KitEditGUICommand.SLOT_LEAVE) {
            // Envanter açma/kapama click event'i İÇİNDE yapılmamalı → bir sonraki tick.
            runNextTick(() -> {
                p.closeInventory();
                plugin.getKitEditCommand().leaveEditMode(p);
            });
            return;
        }

        // Cam dolgu veya başka slot — işlem yok
        if (targetKit == null) return;

        // Kendi düzenlediği kitten farklı bir kite geçmeye çalışıyor
        if (kitEdit.isEditing(p) && !targetKit.equals(kitEdit.getEditingKit(p))) {
            String editingKit = kitEdit.getEditingKit(p);
            runNextTick(() -> top.setItem(slot, plugin.getKitEditGUICommand().buildBlockedItem(p)));
            p.sendMessage(plugin.getLangManager().get(p, 
                    "commands.kitedit-switch-blocked", "{kit}", editingKit));
            playNo(p);
            return;
        }

        // Aynı kit başka biri tarafından düzenleniyorsa engelle
        String editorName = kitEdit.getEditorNameForKit(targetKit);
        if (editorName != null && !kitEdit.isEditing(p)) {
            p.sendMessage(plugin.getLangManager().get(p, 
                    "commands.kitedit-busy", "{player}", editorName));
            playNo(p);
            return;
        }

        final String kit = targetKit;
        runNextTick(() -> {
            p.closeInventory();
            plugin.getKitEditCommand().enterEditMode(p, kit);
        });
    }

    /** Sürükleme InventoryClickEvent'i HİÇ tetiklemez — ayrıca yakalanmalı. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent e) {
        Inventory top = e.getInventory();
        if (!isOurGui(top)) return;
        int topSize = top.getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < topSize) {
                e.setCancelled(true);
                if (e.getWhoClicked() instanceof Player) ViaHook.resyncIfOld(plugin, (Player) e.getWhoClicked());
                return;
            }
        }
    }

    // ── Yardımcı ──────────────────────────────────────────────────────────

    private void runNextTick(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    private void closeNextTick(Player p) {
        runNextTick(p::closeInventory);
    }

    private void playNo(Player p) {
        try {
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        } catch (Throwable ignored) {}
    }
}
