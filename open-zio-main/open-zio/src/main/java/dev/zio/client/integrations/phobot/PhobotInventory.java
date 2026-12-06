/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot;

import dev.zio.client.ClientAccess;
import dev.zio.client.utils.inventory.InventoryUtils;
import dev.zio.client.utils.inventory.ItemUtils;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Inventory access for the bot, built on Zio's {@link InventoryUtils}.
 */
public final class PhobotInventory implements ClientAccess {
   private int previousSlot = -1;
   private int swappedFromInventory = -1;

   public int count(Item item) {
      return InventoryUtils.countItems(stack -> stack.is(item));
   }

   public boolean equipWeapon() {
      InventoryUtils.SwapSlot weapon = InventoryUtils.findSwapSlot(
         (ItemStack stack) -> ItemUtils.isSword(stack) || ItemUtils.isAxe(stack), true
      );
      if (!weapon.isFound()) {
         return false;
      }

      InventoryUtils.swapTo(weapon);
      return true;
   }

   /**
    * Uses a chorus fruit to escape a trap, like Phobot's Escape behaviour.
    */
   public boolean useChorus(LocalPlayer player) {
      return this.useItem(player, Items.CHORUS_FRUIT);
   }

   /**
    * Eats an item (typically an enchanted golden apple).
    *
    * <p>Eating is not a click: the use key has to stay down for the whole use duration or the
    * client cancels it on release. This selects the item, presses use and leaves the key held;
    * call {@link #releaseUse()} once eating is done.</p>
    */
   public boolean useItem(LocalPlayer player, Item item) {
      if (ClientAccess.zioMinecraft.gameMode == null || ClientAccess.zioMinecraft.options == null) {
         return false;
      }

      // Remember what was in hand so eating can put it back afterwards.
      if (this.previousSlot == -1) {
         this.previousSlot = player.getInventory().getSelectedSlot();
      }

      InteractionHand hand;
      if (player.getOffhandItem().is(item)) {
         hand = InteractionHand.OFF_HAND;
      } else {
         int hotbarSlot = InventoryUtils.findHotbarSlot(item);
         if (hotbarSlot != -1) {
            InventoryUtils.selectHotbarSlot(hotbarSlot);
         } else {
            int inventorySlot = InventoryUtils.findInventorySlot(item);
            if (inventorySlot == -1) {
               this.forgetSelection();
               return false;
            }
            InventoryUtils.swapIntoSelectedSlot(inventorySlot);
            this.swappedFromInventory = inventorySlot;
         }
         hand = InteractionHand.MAIN_HAND;
      }

      this.holdUse();
      if (!player.isUsingItem()) {
         ClientAccess.zioMinecraft.gameMode.useItem(player, hand);
      }

      return true;
   }

   /**
    * Returns to the slot and item the player was holding before eating: the item pulled out of
    * the inventory is swapped back and the previous hotbar slot is selected again.
    */
   public void restoreItem(LocalPlayer player) {
      int restoreSlot = this.previousSlot;
      int swapped = this.swappedFromInventory;
      this.forgetSelection();

      if (swapped != -1) {
         InventoryUtils.swapIntoSelectedSlot(swapped);
      }
      if (restoreSlot >= 0 && InventoryUtils.getSelectedSlot() != restoreSlot) {
         InventoryUtils.selectHotbarSlot(restoreSlot);
      }
      if (player != null && player.getMainHandItem().isEmpty()) {
         this.equipWeapon();
      }
   }

   public void forgetSelection() {
      this.previousSlot = -1;
      this.swappedFromInventory = -1;
   }

   /** Presses and keeps the use key down, the way a player holds right click to eat. */
   public void holdUse() {
      if (ClientAccess.zioMinecraft.options != null) {
         ClientAccess.zioMinecraft.options.keyUse.setDown(true);
      }
   }

   /** Lets go of use, stopping any item that is still being used. */
   public void releaseUse() {
      if (ClientAccess.zioMinecraft.options != null) {
         ClientAccess.zioMinecraft.options.keyUse.setDown(false);
      }

      LocalPlayer player = ClientAccess.zioMinecraft.player;
      if (player != null && player.isUsingItem() && ClientAccess.zioMinecraft.gameMode != null) {
         ClientAccess.zioMinecraft.gameMode.releaseUsingItem(player);
      }
   }
}
