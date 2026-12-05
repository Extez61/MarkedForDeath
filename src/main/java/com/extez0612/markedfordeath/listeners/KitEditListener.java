package com.extez0612.markedfordeath.listeners;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.commands.KitEditCommand;
import com.extez0612.markedfordeath.commands.KitEditGUICommand;
import com.extez0612.markedfordeath.gui.ClickableMenu;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.projectiles.ProjectileSource;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Kit düzenleme modundaki oyuncu (Creative) kit eşyalarını envanterinden DIŞARI
 * çıkaramaz: yere atamaz, sandığa/fırına/varile koyamaz, eşya çerçevesine,
 * zırh askısına, allay'e veremez, blok/varlık olarak yerleştiremez, fırlatamaz.
 * Yetkisi (OP dahil) ne olursa olsun geçerlidir — atlatma izni yoktur.
 *
 * Kendi envanteri içinde (zırh, sol el, hotbar) serbestçe düzenleyebilir.
 */
public class KitEditListener implements Listener {

    private final MarkedForDeath plugin;
    private final KitEditCommand kitEdit;
    /** Uyarı mesajı spam'ini önlemek için son uyarı zamanı. */
    private final Map<UUID, Long> lastWarn = new HashMap<>();

    public KitEditListener(MarkedForDeath plugin, KitEditCommand kitEdit) {
        this.plugin = plugin;
        this.kitEdit = kitEdit;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        lastWarn.remove(p.getUniqueId());
        if (!kitEdit.isEditing(p)) return;

        // Kiti kaydet + asıl envanteri ve oyun modunu GERİ YÜKLE.
        // Oyuncu verisi bu event'ten sonra diske yazılır; geri yükleme kalıcıdır.
        kitEdit.forceLeave(p);
    }

    // ── Yardımcı ───────────────────────────────────────────────────────────

    private boolean editing(Entity e) {
        return e instanceof Player && kitEdit.isEditing((Player) e);
    }

    private void block(Cancellable event, Player p) {
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = lastWarn.get(p.getUniqueId());
        if (last == null || now - last > 1500L) {
            lastWarn.put(p.getUniqueId(), now);
            plugin.getLangManager().send(p, "commands.kitedit-locked");
        }
    }

    /** Oyuncunun kendi envanteri (survival/creative görünümü) veya eklentinin menüsü mü? */
    private static boolean isOwnOrPluginInventory(Inventory top) {
        if (top == null) return true;
        InventoryType type = top.getType();
        if (type == InventoryType.CRAFTING || type == InventoryType.CREATIVE || type == InventoryType.PLAYER) return true;
        InventoryHolder holder = top.getHolder();
        return holder instanceof KitEditGUICommand.Holder || holder instanceof ClickableMenu;
    }

    // ── Yere atma ──────────────────────────────────────────────────────────

    /** Q tuşu, envanter dışına sürükleme ve creative envanterinden atma dahil. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (editing(e.getPlayer())) block(e, e.getPlayer());
    }

    // ── Konteynerler (sandık, varil, fırın, shulker, ender sandığı, at/eşek ...) ──

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(InventoryOpenEvent e) {
        if (!editing(e.getPlayer())) return;
        if (isOwnOrPluginInventory(e.getInventory())) return;
        block(e, (Player) e.getPlayer());
    }

    /** Açık kalmış bir konteyner olursa diye ikinci kilit. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!editing(e.getWhoClicked())) return;
        if (isOwnOrPluginInventory(e.getInventory())) return;
        block(e, (Player) e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (!editing(e.getWhoClicked())) return;
        if (isOwnOrPluginInventory(e.getInventory())) return;
        block(e, (Player) e.getWhoClicked());
    }

    // ── Bloklara sağ tık: eşya çerçevesi/tablo asma, saksı, kitaplık, kamp ateşi,
    //    besteci, plak çalar, kürsü, kova boşaltma, blok koyma ... hepsi ──

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && editing(e.getPlayer())) block(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) {
        if (editing(e.getPlayer())) block(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (e.getPlayer() != null && editing(e.getPlayer())) block(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityPlace(EntityPlaceEvent e) {
        if (e.getPlayer() != null && editing(e.getPlayer())) block(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (editing(e.getPlayer())) block(e, e.getPlayer());
    }

    // ── Varlıklar: eşya çerçevesi, zırh askısı, allay, köylü, at ... ──────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (editing(e.getPlayer())) block(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent e) {
        if (editing(e.getPlayer())) block(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (editing(e.getPlayer())) block(e, e.getPlayer());
    }

    // ── Fırlatma (kartopu, yumurta, iksir, mızrak, inci, ok ...) ──────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLaunch(ProjectileLaunchEvent e) {
        ProjectileSource shooter = e.getEntity().getShooter();
        if (shooter instanceof Player && editing((Player) shooter)) block(e, (Player) shooter);
    }

    // ── Yerden eşya almak da kiti kirletmesin ─────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        if (editing(e.getEntity())) e.setCancelled(true);
    }

    // ── Ölürse kit eşyaları yere saçılmasın ──────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        if (!kitEdit.isEditing(e.getEntity())) return;
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setKeepLevel(true);
        e.setDroppedExp(0);
    }
}
