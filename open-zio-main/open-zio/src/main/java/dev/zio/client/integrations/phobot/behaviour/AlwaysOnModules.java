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

/**
 * Keeps the modules the bot always wants enabled on.
 */
public final class AlwaysOnModules extends Behaviour {
   public AlwaysOnModules(PhobotBrain brain) {
      super(brain, PRIORITY_FIRST);
   }

   @EventHandler(priority = PRIORITY_FIRST)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable() || !this.brain.isReady()) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      PhobotModules.setToggled(PhobotModules.autoEat(), true);
      PhobotModules.setToggled(PhobotModules.autoCrystal(), true);
   }
}
