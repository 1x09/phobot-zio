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
import dev.zio.client.utils.world.HoleInfo;
import net.minecraft.client.player.LocalPlayer;

/**
 * Runs back into a hole when another behaviour requested us to get away.
 */
public final class RunningAway extends Behaviour {
   public RunningAway(PhobotBrain brain) {
      super(brain, PRIORITY_RUN_AWAY);
   }

   @EventHandler(priority = PRIORITY_RUN_AWAY)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable()) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      LocalPlayer player = this.mc.player;
      if (player == null
         || this.brain.isHolding()
         || this.brain.getRunningAwayRequests().isEmpty()
         || this.brain.isAboveSpawn(player)
         || player.getAbsorptionAmount() < 16.0F) {
         return;
      }

      if (this.brain.isSafe()) {
         this.brain.getRunningAwayRequests().clear();
         return;
      }

      if (this.brain.getNavigation().isPathing()) {
         return;
      }

      HoleInfo hole = this.brain.getNavigation().closestHole(player.position(), 64.0, candidate -> true);
      if (hole == null) {
         hole = this.brain.getNavigation().closestHole(player.position(), 4096.0, candidate -> true);
      }
      if (hole != null) {
         this.brain.getNavigation().pathTo(hole.pos());
      }
   }
}
