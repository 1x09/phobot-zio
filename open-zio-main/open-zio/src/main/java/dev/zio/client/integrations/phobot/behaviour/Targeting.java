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
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;

/**
 * Finds targets for the bot: the AutoCrystal target first, then the Aura target, then the
 * closest enemy and finally the closest player.
 */
public final class Targeting extends Behaviour {
   private static final long INVALID_TARGET_TIMEOUT_MS = 1000L;

   public Targeting(PhobotBrain brain) {
      super(brain, PRIORITY_TARGET);
   }

   @EventHandler(priority = PRIORITY_TARGET)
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

      long now = System.currentTimeMillis();
      this.brain.getInvalidTargets().entrySet().removeIf(
         (Map.Entry<Integer, Long> entry) -> now - entry.getValue() > INVALID_TARGET_TIMEOUT_MS
      );

      if (this.brain.isAboveSpawn(player)) {
         return;
      }
      if (!this.brain.isTargetInvalid(this.brain.getTarget())) {
         return;
      }

      this.brain.setTarget(this.brain.findTarget(player, level));
      if (this.brain.getTarget() == null && !this.brain.getInvalidTargets().isEmpty()) {
         this.brain.getInvalidTargets().clear();
         this.brain.setTarget(this.brain.findTarget(player, level));
      }
   }
}
