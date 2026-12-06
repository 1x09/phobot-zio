/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot.behaviour;

import dev.zio.client.events.EventHandler;
import dev.zio.client.events.LocalPlayerTickEvent;
import dev.zio.client.integrations.phobot.PhobotBrain;
import dev.zio.client.integrations.phobot.PhobotModules;
import dev.zio.client.modules.combat.AutoExpModule;
import dev.zio.client.utils.combat.DamageUtils;
import dev.zio.client.utils.inventory.EnchantmentUtils;
import dev.zio.client.utils.inventory.EquipmentUtils;
import dev.zio.client.utils.inventory.InventoryUtils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * AutoMend: repairs mending gear between fights.
 *
 * <p>When no enemy is close and the bot is not eating, holding or being hit, damaged mending
 * armour or tools are repaired by letting Zio's AutoExp throw XP bottles. The moment danger
 * shows up, AutoExp is switched back off and the sword goes back in hand, so gear maintenance
 * never costs a fight.</p>
 */
public final class Mending extends Behaviour {
   private static final double SAFE_DISTANCE_SQ = 16.0 * 16.0;
   private static final int MEND_BELOW_PERCENT = 90;
   private boolean toggledByBot;

   public Mending(PhobotBrain brain) {
      super(brain, PRIORITY_MEND);
   }

   @EventHandler(priority = PRIORITY_MEND)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable() || !this.brain.isReady()) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      LocalPlayer player = this.mc.player;
      ClientLevel level = this.mc.level;
      if (player == null || level == null) {
         return;
      }

      if (!this.bot.shouldAutoMend()) {
         this.stop();
         return;
      }

      boolean busy = player.isUsingItem() || this.brain.isHolding() || player.hurtTime > 0;
      if (busy
         || this.enemyNear(player, level)
         || !this.hasBottles()
         || !this.needsMending(player)) {
         this.stop();
         return;
      }

      AutoExpModule autoExp = PhobotModules.autoExp();
      if (autoExp == null) {
         return;
      }

      if (!autoExp.isToggled()) {
         autoExp.setToggled(true);
         this.toggledByBot = true;
      }
   }

   /** Stops mending and only touches modules this behaviour switched on itself. */
   private void stop() {
      if (!this.toggledByBot) {
         return;
      }

      this.toggledByBot = false;
      AutoExpModule autoExp = PhobotModules.autoExp();
      if (autoExp != null) {
         autoExp.setToggled(false);
      }
      this.brain.getInventory().equipWeapon();
   }

   private boolean enemyNear(LocalPlayer player, ClientLevel level) {
      for (Player other : level.players()) {
         if (other == player || this.brain.isFriend(other) || other.getHealth() <= 0.0F) {
            continue;
         }
         if (other.distanceToSqr(player) <= SAFE_DISTANCE_SQ) {
            return true;
         }
      }

      return false;
   }

   private boolean hasBottles() {
      return InventoryUtils.countItems(stack -> stack.is(Items.EXPERIENCE_BOTTLE)) > 0;
   }

   private boolean needsMending(LocalPlayer player) {
      for (ItemStack stack : EquipmentUtils.getArmorStacks(player)) {
         if (this.needsMending(stack)) {
            return true;
         }
      }

      return this.needsMending(player.getMainHandItem()) || this.needsMending(player.getOffhandItem());
   }

   private boolean needsMending(ItemStack stack) {
      return !stack.isEmpty()
         && stack.isDamageableItem()
         && EnchantmentUtils.hasEnchantment(Enchantments.MENDING, stack)
         && DamageUtils.getDurabilityPercent(stack) < MEND_BELOW_PERCENT;
   }
}
