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
import dev.zio.client.integrations.phobot.PhobotInventory;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Kills the player once it runs out of gear and no enemy is around to take the loot.
 */
public final class Suiciding extends Behaviour {
   private static final long DECISION_DELAY_MS = 1000L;
   private static final long KILL_COOLDOWN_MS = 5000L;
   private boolean decisionMade;
   private long decisionAt;
   private long lastKill;

   public Suiciding(PhobotBrain brain) {
      super(brain, PRIORITY_SUICIDE);
   }

   @EventHandler(priority = PRIORITY_SUICIDE)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable()) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      LocalPlayer player = this.mc.player;
      if (player == null) {
         return;
      }

      if (this.brain.isAboveSpawn(player) || this.bot.isDueling() || !this.bot.shouldSuicide()) {
         this.decisionMade = false;
         this.brain.getRunningAwayRequests().remove(this);
         return;
      }

      if (!this.lacksGear()) {
         this.decisionMade = false;
         this.brain.getRunningAwayRequests().remove(this);
         return;
      }

      Player closestEnemy = this.findClosestEnemy(player);
      long now = System.currentTimeMillis();
      if (closestEnemy != null && closestEnemy.distanceToSqr(player) <= 36.0) {
         this.brain.getRunningAwayRequests().add(this);
         return;
      }

      this.brain.getRunningAwayRequests().remove(this);
      if (!this.decisionMade) {
         this.decisionMade = true;
         this.decisionAt = now;
         return;
      }

      if (now - this.decisionAt >= DECISION_DELAY_MS
         && now - this.lastKill >= KILL_COOLDOWN_MS
         && player.connection != null) {
         player.connection.sendCommand("kill");
         this.lastKill = now;
      }
   }

   private boolean lacksGear() {
      PhobotInventory inventory = this.brain.getInventory();
      return this.below(inventory, Items.END_CRYSTAL, 64)
         || this.below(inventory, Items.EXPERIENCE_BOTTLE, 8)
         || this.below(inventory, Items.ENCHANTED_GOLDEN_APPLE, 8)
         || this.below(inventory, Items.NETHERITE_SWORD, 1)
         || this.below(inventory, Items.NETHERITE_PICKAXE, 1)
         || this.below(inventory, Items.NETHERITE_HELMET, 1)
         || this.below(inventory, Items.NETHERITE_CHESTPLATE, 1)
         || this.below(inventory, Items.NETHERITE_LEGGINGS, 1)
         || this.below(inventory, Items.NETHERITE_BOOTS, 1)
         || this.below(inventory, Items.CHORUS_FRUIT, 1)
         || this.below(inventory, Items.ENDER_CHEST, 1) && this.below(inventory, Items.OBSIDIAN, 1);
   }

   private boolean below(PhobotInventory inventory, Item item, int minimum) {
      return inventory.count(item) < minimum;
   }

   private Player findClosestEnemy(LocalPlayer player) {
      Player closest = null;
      double closestDistance = Double.MAX_VALUE;

      if (this.mc.level == null) {
         return null;
      }

      for (Player other : this.mc.level.players()) {
         if (other == player || this.brain.isFriend(other)) {
            continue;
         }

         double distance = player.distanceToSqr(other);
         if (distance < closestDistance) {
            closest = other;
            closestDistance = distance;
         }
      }

      return closest;
   }
}
