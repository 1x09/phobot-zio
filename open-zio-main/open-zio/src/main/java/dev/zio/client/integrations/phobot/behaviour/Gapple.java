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
import dev.zio.client.integrations.phobot.learn.PlayerStyle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;

/**
 * Eats enchanted golden apples when the bot is missing absorption and is either hurt or
 * fighting. God apples are the main way Phobot survives crystal damage.
 */
public final class Gapple extends Behaviour {
   private static final float ABSORPTION_THRESHOLD = 4.0F;
   private static final double ENEMY_RANGE_SQ = 12.0 * 12.0;
   private static final long RETRY_COOLDOWN_MS = 1000L;
   private long lastAttempt;
   private boolean wasUsingItem;

   public Gapple(PhobotBrain brain) {
      super(brain, PRIORITY_GAPPLE);
   }

   @EventHandler(priority = PRIORITY_GAPPLE)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable()) {
         return;
      }
      if (!this.bot.shouldUseGapple()) {
         if (this.wasUsingItem) {
            this.wasUsingItem = false;
            this.brain.getInventory().releaseUse();
            this.brain.getInventory().restoreItem(this.mc.player);
         }
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      LocalPlayer player = this.mc.player;
      if (player == null || player.isSpectator()) {
         return;
      }
      if (this.mc.screen != null) {
         if (this.wasUsingItem) {
            this.wasUsingItem = false;
            this.brain.getInventory().releaseUse();
            this.brain.getInventory().restoreItem(player);
         }
         return;
      }

      if (player.isUsingItem()) {
         this.wasUsingItem = true;
         // Keep the use key held: releasing it cancels the eat before the gapple is consumed.
         if (player.getUseItem().is(Items.ENCHANTED_GOLDEN_APPLE)) {
            this.brain.getInventory().holdUse();
         }
         return;
      }

      // Eating finished (or was interrupted): let go of use and go back to the previous item.
      if (this.wasUsingItem) {
         this.wasUsingItem = false;
         this.brain.getInventory().releaseUse();
         this.brain.getInventory().restoreItem(player);
      }

      if (player.getAbsorptionAmount() >= ABSORPTION_THRESHOLD) {
         return;
      }

      Entity target = this.brain.getTarget();
      boolean enemyNear = target != null && player.distanceToSqr(target) <= ENEMY_RANGE_SQ;
      PlayerStyle opponent = this.brain.getStyle(target);
      PlayerStyle mine = this.brain.getImitatedStyle();
      // When the bot has been taught your style it eats at the health you eat at.
      double threshold = mine.confidence() >= 0.5
         ? mine.preferredEatHealth()
         : this.bot.getGappleHealth();
      if (opponent.appliesPressure()) {
         threshold += 2.0;
      }
      boolean lowHealth = player.getHealth() <= Math.max(4.0, Math.min(20.0, threshold));
      if (!enemyNear && !lowHealth) {
         return;
      }

      long now = System.currentTimeMillis();
      if (now - this.lastAttempt < RETRY_COOLDOWN_MS) {
         return;
      }

      if (this.brain.getInventory().useItem(player, Items.ENCHANTED_GOLDEN_APPLE)) {
         this.lastAttempt = now;
      }
   }
}
