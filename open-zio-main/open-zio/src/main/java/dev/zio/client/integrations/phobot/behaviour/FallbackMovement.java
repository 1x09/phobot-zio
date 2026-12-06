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

/**
 * Advances the walking fallback used when Baritone is unavailable.
 */
public final class FallbackMovement extends Behaviour {
   private static final int PRIORITY = 50;

   public FallbackMovement(PhobotBrain brain) {
      super(brain, PRIORITY);
   }

   @EventHandler(priority = PRIORITY)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable() || this.brain.isHolding()) {
         return;
      }

      this.brain.getNavigation().tickFallback();
   }

   @Override
   protected void update() {
   }
}
