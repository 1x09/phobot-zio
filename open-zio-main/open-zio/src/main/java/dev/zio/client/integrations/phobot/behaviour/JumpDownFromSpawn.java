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
 * Detects that we are up at spawn and then paths down into a hole below the build height.
 */
public final class JumpDownFromSpawn extends Behaviour {
   private static final long DROP_DELAY_MS = 3000L;
   private long dropStartedAt;

   public JumpDownFromSpawn(PhobotBrain brain) {
      super(brain, PRIORITY_JUMP_DOWN);
   }

   @EventHandler(priority = PRIORITY_JUMP_DOWN)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable() || !this.brain.isReady()) {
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

      if (this.brain.isHolding()
         || !this.brain.isAboveSpawn(player)
         || this.brain.getNavigation().isPathing()
         || this.bot.isDueling()) {
         this.dropStartedAt = 0L;
         return;
      }

      long now = System.currentTimeMillis();
      if (this.dropStartedAt == 0L) {
         this.dropStartedAt = now;
         return;
      }
      if (now - this.dropStartedAt < DROP_DELAY_MS) {
         return;
      }

      int buildHeight = this.bot.getBuildHeight();
      HoleInfo hole = this.brain.getNavigation().closestHole(
         player.position(), 4096.0, candidate -> candidate.pos().getY() < buildHeight
      );
      if (hole != null) {
         this.brain.getNavigation().pathTo(hole.pos());
      }
   }
}
