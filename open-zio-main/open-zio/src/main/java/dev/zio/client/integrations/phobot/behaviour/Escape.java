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
import dev.zio.client.utils.world.BlockStateUtils;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Escapes a trap with a chorus fruit once a golden apple has been eaten.
 *
 * <p>Phobot detected traps with its navigation mesh. Zio has no mesh, so this checks whether
 * the feet and head blocks are enclosed horizontally instead.</p>
 */
public final class Escape extends Behaviour {
   private static final long CHORUS_COOLDOWN_MS = 500L;
   private long lastChorus;
   private boolean holdingUse;

   public Escape(PhobotBrain brain) {
      super(brain, PRIORITY_ESCAPE);
   }

   @EventHandler(priority = PRIORITY_ESCAPE)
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

      if (this.brain.isAboveSpawn(player) || !this.isTrapped(player)) {
         this.brain.getRunningAwayRequests().remove(this);
         if (this.holdingUse) {
            this.holdingUse = false;
            this.brain.getInventory().releaseUse();
            this.brain.getInventory().restoreItem(player);
         }
         return;
      }

      this.brain.getRunningAwayRequests().add(this);
      long now = System.currentTimeMillis();
      if (player.getAbsorptionAmount() >= 16.0F && now - this.lastChorus >= CHORUS_COOLDOWN_MS) {
         if (this.brain.getInventory().useChorus(player)) {
            this.lastChorus = now;
            this.holdingUse = true;
         }
      }
   }

   private boolean isTrapped(LocalPlayer player) {
      BlockPos feet = player.blockPosition();
      BlockPos head = feet.above();

      // A normal hole is enclosed on the sides but open above, so we could still jump out.
      if (!BlockStateUtils.isBlocking(feet.above(2))) {
         return false;
      }

      for (Direction direction : Direction.Plane.HORIZONTAL) {
         if (!BlockStateUtils.isBlocking(feet.relative(direction))) {
            return false;
         }
         if (!BlockStateUtils.isBlocking(head.relative(direction))) {
            return false;
         }
      }

      return true;
   }
}
