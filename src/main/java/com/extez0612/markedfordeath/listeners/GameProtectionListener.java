package com.extez0612.markedfordeath.listeners;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.ClickableMenu;
import com.extez0612.markedfordeath.managers.GameManager;
import com.extez0612.markedfordeath.utils.GameItems;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Oyun sırasında kit eşyalarının oyun dışına kaçırılmasını (dupe) engeller.
 *
 * Kit eşyaları oyun sonunda envanterden silinir. Ama bir oyuncu onları oyun sırasında
 * bir yere saklarsa oyundan sonra geri alabilirdi. Bu yüzden katılımcılar oyun sürerken:
 *  - eşya saklayan bir konteyner açamaz (sandık, ender sandığı, varil, shulker, huni,
 *    fırın, damlatıcı, at/eşek/sandıklı vagon ...),
 *  - eşya çerçevesine, zırh askısına, allay'e eşya veremez,
 *  - plak çalara, saksıya, süslü küpe, kitaplığa, kürsüye eşya koyamaz.
 * Ayrıca yere atılan eşyalar ve konan bloklar takip edilir, oyun sonunda temizlenir
 * (GameManager#cleanupLeftovers). İşaretli kit eşyalarını oyun dışında kimse yerden
 * alamaz, huniler çekemez.
 */
public class GameProtectionListener implements Listener {

    /** Eşya saklayan envanter türleri (sürüm güvenli: isimle). */
    private static final Set<String> STORAGE_INVENTORIES = new HashSet<>(Arrays.asList(
            "CHEST", "ENDER_CHEST", "BARREL", "SHULKER_BOX", "HOPPER", "DROPPER", "DISPENSER",
            "FURNACE", "BLAST_FURNACE", "SMOKER", "BREWING", "LECTERN", "CRAFTER", "BEACON"));

    /** Sağ tıkla içine eşya konan bloklar. */
    private static final Set<String> STORAGE_BLOCKS = new HashSet<>(Arrays.asList(
            "JUKEBOX", "FLOWER_POT", "DECORATED_POT", "CHISELED_BOOKSHELF", "LECTERN", "SHELF"));

    private final MarkedForDeath plugin;
    private final GameManager gm;
    private final Map<UUID, Long> lastWarn = new HashMap<>();

    public GameProtectionListener(MarkedForDeath plugin) {
        this.plugin = plugin;
        this.gm = plugin.getGameManager();
    }

    /** Aktif oyunun katılımcısı mı (izleyiciler kit almaz, onları kısıtlamaya gerek yok)? */
    private boolean playing(Entity e) {
        return e instanceof Player && gm.isActive() && gm.isPlayerInGame(e.getUniqueId());
    }

    private void deny(org.bukkit.event.Cancellable event, Player p) {
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = lastWarn.get(p.getUniqueId());
        if (last == null || now - last > 2000L) {
            lastWarn.put(p.getUniqueId(), now);
            plugin.getLangManager().send(p, "game.storage-blocked");
        }
    }

    // ── Konteynerler ───────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!playing(e.getPlayer())) return;
        InventoryHolder holder = e.getInventory().getHolder();
        if (holder instanceof ClickableMenu) return;   // eklentinin kendi menüleri
        // Varlık envanterleri: at, eşek, lama, sandıklı vagon/tekne ...
        boolean entityInventory = holder instanceof Entity && !(holder instanceof Player);
        if (entityInventory || STORAGE_INVENTORIES.contains(e.getInventory().getType().name())) {
            deny(e, (Player) e.getPlayer());
        }
    }

    // ── Eşya koyulan bloklar ve varlıklar ─────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractBlock(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!playing(e.getPlayer())) return;
        String type = e.getClickedBlock().getType().name();
        if (STORAGE_BLOCKS.contains(type) || type.startsWith("POTTED_") || type.endsWith("_SHELF")) {
            deny(e, e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (!playing(e.getPlayer())) return;
        Entity target = e.getRightClicked();
        if (target instanceof ItemFrame || target instanceof ArmorStand
                || "ALLAY".equals(target.getType().name())) {
            deny(e, e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (playing(e.getPlayer())) deny(e, e.getPlayer());
    }

    // ── Takip: yere atılan eşyalar, konan bloklar, ölümde düşenler ─────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (playing(e.getPlayer())) gm.trackDrop(e.getItemDrop());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!playing(e.getPlayer())) return;
        Block b = e.getBlockPlaced();
        gm.trackPlace(b);
    }

    /** keep-inventory kapalıysa ölünce düşen eşyalar da işaretlenir (oyun sonunda silinir). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        if (!playing(e.getEntity())) return;
        for (ItemStack drop : e.getDrops()) GameItems.tag(drop);
    }

    // ── İşaretli kit eşyası oyun dışında alınamaz ─────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        Item item = e.getItem();
        if (!GameItems.isTagged(item.getItemStack())) return;
        if (playing(e.getEntity())) return;   // oyundaki oyuncu oyun içinde alabilir
        e.setCancelled(true);
        if (!gm.isActive()) item.remove();    // oyun bitmiş: kaçırılmış eşya, sil
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopper(InventoryPickupItemEvent e) {
        if (GameItems.isTagged(e.getItem().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        lastWarn.remove(e.getPlayer().getUniqueId());
    }
}
