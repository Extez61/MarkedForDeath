package com.extez0612.markedfordeath.commands;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.HeadFactory;
import com.extez0612.markedfordeath.managers.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public class KitEditGUICommand implements CommandExecutor {

    /*
     * ── 27-slot simetrik yerleşim (3 satır × 9 sütun) ───────────────────
     *
     *  Satır 0 (0-8)  : Tümü cam dolgu
     *  Satır 1 (9-17) : G G [Runner=11] G [Guardian=13] G [Imposter=15] G G
     *  Satır 2 (18-26): G G G G [Leave=22] G G G G
     */
    public static final int SIZE          = 27;
    public static final int SLOT_RUNNER   = 11;
    public static final int SLOT_GUARDIAN = 13;
    public static final int SLOT_IMPOSTER = 15;
    public static final int SLOT_LEAVE    = 22;

    /**
     * GUI'yi başlığı yerine sahibine (holder) göre tanımak için işaretçi.
     * Başlık karşılaştırması güvenilir değildir: aynı isimde başka bir envanter
     * GUI sanılabilir; ayrıca InventoryView API'si sürümler arasında değişti.
     */
    public static final class Holder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private final MarkedForDeath plugin;

    public KitEditGUICommand(MarkedForDeath plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.player-only"));
            return true;
        }
        Player p = (Player) sender;
        if (!p.hasPermission(KitEditCommand.PERMISSION)) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.no-permission"));
            return true;
        }
        openGUI(p);
        return true;
    }

    // ── GUI builder ────────────────────────────────────────────────────────

    public void openGUI(Player p) {
        LangManager lang = plugin.getLangManager();

        Holder holder = new Holder();
        Inventory inv = Bukkit.createInventory(holder, SIZE, lang.getRaw(p, "gui.title"));
        holder.inventory = inv;

        KitEditCommand kitEdit = plugin.getKitEditCommand();

        // Kenarlar siyah, iç kısım gri cam: butonlar öne çıkar.
        ItemStack border = filler(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack inner  = filler(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < SIZE; i++) {
            boolean edge = i < 9 || i >= SIZE - 9 || i % 9 == 0 || i % 9 == 8;
            inv.setItem(i, edge ? border : inner);
        }

        inv.setItem(SLOT_RUNNER,   buildKitItem(p, kitEdit, "runner",   "gui.kit-runner",   Material.PLAYER_HEAD));
        inv.setItem(SLOT_GUARDIAN, buildKitItem(p, kitEdit, "guardian", "gui.kit-guardian", Material.SHIELD));
        inv.setItem(SLOT_IMPOSTER, buildKitItem(p, kitEdit, "imposter", "gui.kit-imposter", Material.IRON_SWORD));
        inv.setItem(SLOT_LEAVE,    buildLeaveItem(p, kitEdit.isEditing(p)));

        p.openInventory(inv);
    }

    /** Kilitli kit butonunun yerine konan bariyer. */
    public ItemStack buildBlockedItem(Player p) {
        return HeadFactory.decorate(new ItemStack(Material.BARRIER),
                plugin.getLangManager().getRaw(p, "gui.switch-blocked-name"),
                plugin.getLangManager().getRawList(p, "gui.switch-blocked-lore"));
    }

    // ── Item builder'ları ──────────────────────────────────────────────────

    private ItemStack buildKitItem(Player p, KitEditCommand kitEdit,
                                   String kit, String nameKey, Material material) {
        LangManager lang = plugin.getLangManager();
        String items = String.valueOf(plugin.getKitManager().getKit(kit).size());

        if (kitEdit.isEditing(p) && kit.equals(kitEdit.getEditingKit(p))) {
            return HeadFactory.decorate(new ItemStack(material),
                    lang.getRaw(p, "gui.editing-prefix") + lang.getRaw(p, nameKey),
                    lang.getRawList(p, "gui.editing-lore", "{items}", items));
        }

        String editor = kitEdit.getEditorNameForKit(kit);
        if (editor != null) {
            return HeadFactory.decorate(new ItemStack(material), lang.getRaw(p, nameKey),
                    lang.getRawList(p, "gui.kit-busy-lore", "{player}", editor, "{items}", items));
        }
        return HeadFactory.decorate(new ItemStack(material), lang.getRaw(p, nameKey),
                lang.getRawList(p, "gui.kit-lore", "{items}", items));
    }

    private ItemStack buildLeaveItem(Player p, boolean isEditing) {
        LangManager lang = plugin.getLangManager();
        return HeadFactory.decorate(new ItemStack(isEditing ? Material.LIME_CONCRETE : Material.RED_CONCRETE),
                lang.getRaw(p, "gui.leave"),
                lang.getRawList(p, isEditing ? "gui.leave-lore" : "gui.not-editing-lore"));
    }

    private ItemStack filler(Material m) {
        return HeadFactory.decorate(new ItemStack(m), " ", null);
    }
}
