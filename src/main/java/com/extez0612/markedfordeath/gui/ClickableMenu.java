package com.extez0612.markedfordeath.gui;

import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;

/** Eklentinin salt-görüntü menüleri: tüm tıklamalar iptal edilir, sadece slot bildirilir. */
public interface ClickableMenu extends InventoryHolder {

    /** Üst envanterdeki bir slota tıklandı (event zaten iptal edildi). */
    void handleClick(Player player, int slot);

    /** Menü kapandı. */
    default void onClose(Player player) {}
}
