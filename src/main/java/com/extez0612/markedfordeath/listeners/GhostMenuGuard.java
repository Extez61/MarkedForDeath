package com.extez0612.markedfordeath.listeners;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.commands.KitEditGUICommand;
import com.extez0612.markedfordeath.gui.ClickableMenu;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Hayalet menü" koruması.
 *
 * Değiştirilmiş bir istemci menüyü sunucuya "kapattım" paketi göndermeden kendi ekranında
 * kapatabilir. Sunucu menüyü hâlâ açık sanır: kilitler (görev/runner seçimi) bırakılmaz,
 * menü durumu askıda kalır. Vanilla istemcide bir menü açıkken yapılamayan bir şey
 * (yürümek, blok kırmak/koymak, sağ/sol tık, kol sallamak, elindeki slotu değiştirmek,
 * sohbet yazmak, komut girmek) gelirse menü sunucu tarafından kapatılır; bu, istemciye
 * de kapatma paketi gönderir ve iki taraf yeniden aynı duruma gelir.
 *
 * Gerçek oyuncular etkilenmesin diye:
 *  - açıldıktan sonra kısa bir süre (gecikmeyle sırası karışan paketler için) hiçbir şey sayılmaz,
 *  - hareket yalnızca yatayda, açıldığı yerden belirgin uzaklaşınca sayılır; düşme, su/lav
 *    akıntısı, araç, elytra, geri tepme gibi menü açıkken de olabilen hareketler sayılmaz,
 *  - eylem iptal edilmez, sadece menü kapatılır (oyuncu menüyü tekrar açabilir).
 */
public class GhostMenuGuard implements Listener {

    /** Açılıştan sonra hiçbir şeyin sayılmadığı süre (ms). */
    private static final long GRACE_MS = 750L;
    /** Açıldığı yerden bu kadar yatay uzaklaşma "yürüyor" demektir (blok). */
    private static final double WALK_DISTANCE_SQ = 1.5 * 1.5;

    private static final class Open {
        final Location at;
        final long since;
        Open(Location at, long since) { this.at = at; this.since = since; }
    }

    private final MarkedForDeath plugin;
    private final Map<UUID, Open> open = new ConcurrentHashMap<>();

    public GhostMenuGuard(MarkedForDeath plugin) { this.plugin = plugin; }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("ui.ghost-menu-protection", true);
    }

    private static boolean ours(Inventory inv) {
        if (inv == null) return false;
        InventoryHolder h = inv.getHolder();
        return h instanceof ClickableMenu || h instanceof KitEditGUICommand.Holder;
    }

    // ── Takip ──────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        if (ours(e.getInventory())) {
            open.put(e.getPlayer().getUniqueId(), new Open(e.getPlayer().getLocation(), System.currentTimeMillis()));
        } else {
            open.remove(e.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        open.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        open.remove(e.getPlayer().getUniqueId());
    }

    /** Menü açık sayılıyor ve bekleme süresi geçti mi? */
    private Open suspect(Player p) {
        Open o = open.get(p.getUniqueId());
        if (o == null || !enabled()) return null;
        if (System.currentTimeMillis() - o.since < GRACE_MS) return null;
        return o;
    }

    /** Menüyü sunucu tarafından kapatır (istemciye kapatma paketi gider). Ana iş parçacığında. */
    private void forceClose(Player p) {
        if (open.remove(p.getUniqueId()) == null) return;
        if (plugin.getServer().isPrimaryThread()) {
            p.closeInventory();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) p.closeInventory();
            });
        }
    }

    private void check(Player p) {
        if (suspect(p) != null) forceClose(p);
    }

    // ── Menü açıkken yapılamayan şeyler ────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        Open o = suspect(p);
        if (o == null || e.getTo() == null) return;
        Location to = e.getTo();
        if (!to.getWorld().equals(o.at.getWorld())) { forceClose(p); return; }

        // Menü açıkken de olabilen hareketler: sayma.
        if (p.isInsideVehicle() || p.isGliding() || p.isFlying() || !p.isOnGround()) return;
        String block = to.getBlock().getType().name();
        if (block.contains("WATER") || block.contains("LAVA") || block.contains("BUBBLE")
                || block.contains("COBWEB") || block.contains("POWDER_SNOW")) return;
        // Buzda kayma ve balçık zıplaması menü açıkken de sürer.
        String below = to.clone().subtract(0, 0.5, 0).getBlock().getType().name();
        if (below.contains("ICE") || below.contains("SLIME") || below.contains("HONEY")) return;
        if (p.getVelocity().lengthSquared() > 0.09) return;   // geri tepme / itilme

        double dx = to.getX() - o.at.getX();
        double dz = to.getZ() - o.at.getZ();
        if (dx * dx + dz * dz > WALK_DISTANCE_SQ) forceClose(p);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        // PHYSICAL = basınç plakasına basmak / ekin çiğnemek: menü açıkken de olabilir.
        if (e.getAction() == org.bukkit.event.block.Action.PHYSICAL) return;
        check(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteractEntity(PlayerInteractEntityEvent e) { check(e.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent e) { check(e.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(BlockBreakEvent e) { check(e.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlace(BlockPlaceEvent e) { check(e.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHeld(PlayerItemHeldEvent e) { check(e.getPlayer()); }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(AsyncPlayerChatEvent e) { check(e.getPlayer()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent e) { check(e.getPlayer()); }
}
