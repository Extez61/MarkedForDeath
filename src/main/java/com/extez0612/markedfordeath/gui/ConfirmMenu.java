package com.extez0612.markedfordeath.gui;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.managers.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.function.Consumer;

/**
 * Bütün onay ekranları için ortak menü.
 *
 *   Satır 1: G G [Onay=11] G [Bilgi=13] G [İptal=15] G G
 *
 * Onay butonu ilk açılışta gri betondur ve isminde geri sayım anlık güncellenir
 * (3, 2, 1). Süre dolunca yeşil betona döner ve ancak o zaman tıklanabilir —
 * yanlışlıkla onaylamayı engeller.
 */
public final class ConfirmMenu implements ClickableMenu {

    public static final int SIZE = 27;
    public static final int SLOT_CONFIRM = 11;
    public static final int SLOT_INFO    = 13;
    public static final int SLOT_CANCEL  = 15;

    private final MarkedForDeath plugin;
    private final Player viewer;
    private final Inventory inventory;
    private final String confirmName;
    private final List<String> confirmLore;
    private final Consumer<Player> onConfirm;
    private final Consumer<Player> onCancel;

    private int remaining;
    private boolean ready;
    private boolean handled;
    private BukkitTask countdown;

    /**
     * @param onConfirm onaylanınca (pencere kapandıktan sonra) çalışır
     * @param onCancel  iptal edilince çalışır; null olabilir
     */
    public static void open(MarkedForDeath plugin, Player p, String title, ItemStack info,
                            String confirmName, List<String> confirmLore,
                            Consumer<Player> onConfirm, Consumer<Player> onCancel) {
        ConfirmMenu menu = new ConfirmMenu(plugin, p, title, info, confirmName, confirmLore, onConfirm, onCancel);
        p.openInventory(menu.inventory);
        menu.startCountdown();
    }

    private ConfirmMenu(MarkedForDeath plugin, Player viewer, String title, ItemStack info,
                        String confirmName, List<String> confirmLore,
                        Consumer<Player> onConfirm, Consumer<Player> onCancel) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.confirmName = confirmName;
        this.confirmLore = confirmLore;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
        this.inventory = Bukkit.createInventory(this, SIZE, title);
        this.remaining = Math.max(0, plugin.getConfig().getInt("ui.confirm-delay-seconds", 3));

        LangManager lang = plugin.getLangManager();
        ItemStack border = HeadFactory.decorate(new ItemStack(Material.BLACK_STAINED_GLASS_PANE), " ", null);
        ItemStack inner  = HeadFactory.decorate(new ItemStack(Material.GRAY_STAINED_GLASS_PANE), " ", null);
        for (int i = 0; i < SIZE; i++) {
            boolean edge = i < 9 || i >= SIZE - 9 || i % 9 == 0 || i % 9 == 8;
            inventory.setItem(i, edge ? border : inner);
        }
        inventory.setItem(SLOT_INFO, info);
        inventory.setItem(SLOT_CANCEL, HeadFactory.decorate(new ItemStack(Material.RED_CONCRETE),
                lang.getRaw(viewer, "confirm.cancel"), lang.getRawList(viewer, "confirm.cancel-lore")));
        renderConfirm();
    }

    @Override
    public Inventory getInventory() { return inventory; }

    private void startCountdown() {
        if (ready) return;
        countdown = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            // Pencere kapandıysa (veya başka menüye geçildiyse) sayacı durdur.
            if (handled || !viewer.isOnline() || !inventory.getViewers().contains(viewer)) {
                stopCountdown();
                return;
            }
            remaining--;
            renderConfirm();
            if (ready) {
                stopCountdown();
                sound(Sound.BLOCK_NOTE_BLOCK_PLING, 1.4f);
            } else {
                sound(Sound.UI_BUTTON_CLICK, 0.8f);
            }
        }, 20L, 20L);
    }

    private void stopCountdown() {
        if (countdown != null) {
            countdown.cancel();
            countdown = null;
        }
    }

    private void renderConfirm() {
        LangManager lang = plugin.getLangManager();
        if (remaining <= 0) {
            ready = true;
            inventory.setItem(SLOT_CONFIRM, HeadFactory.decorate(new ItemStack(Material.LIME_CONCRETE),
                    confirmName, confirmLore));
        } else {
            String sec = String.valueOf(remaining);
            inventory.setItem(SLOT_CONFIRM, HeadFactory.decorate(new ItemStack(Material.GRAY_CONCRETE),
                    lang.getRaw(viewer, "confirm.wait-name", "{seconds}", sec),
                    lang.getRawList(viewer, "confirm.wait-lore", "{seconds}", sec)));
        }
    }

    @Override
    public void handleClick(Player p, int slot) {
        if (handled) return;
        if (slot == SLOT_CONFIRM) {
            if (!ready) {
                sound(Sound.ENTITY_VILLAGER_NO, 1f);
                return;
            }
            handled = true;
            stopCountdown();
            Bukkit.getScheduler().runTask(plugin, () -> {
                p.closeInventory();
                if (p.isOnline()) onConfirm.accept(p);
            });
        } else if (slot == SLOT_CANCEL) {
            handled = true;
            stopCountdown();
            Bukkit.getScheduler().runTask(plugin, () -> {
                p.closeInventory();
                if (onCancel != null && p.isOnline()) onCancel.accept(p);
            });
        }
    }

    @Override
    public void onClose(Player player) {
        stopCountdown();
    }

    private void sound(Sound s, float pitch) {
        try {
            viewer.playSound(viewer.getLocation(), s, 0.7f, pitch);
        } catch (Throwable ignored) {}
    }
}
