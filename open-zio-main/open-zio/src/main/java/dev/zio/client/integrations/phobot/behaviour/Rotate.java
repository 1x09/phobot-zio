/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot.behaviour;

import dev.zio.client.ClientContext;
import dev.zio.client.events.EventHandler;
import dev.zio.client.events.LocalPlayerTickEvent;
import dev.zio.client.integrations.phobot.PhobotBrain;
import dev.zio.client.integrations.phobot.PhobotModules;
import dev.zio.client.managers.RotationManager;
import net.minecraft.world.entity.Entity;

/**
 * Makes the player look at the current target.
 */
public final class Rotate extends Behaviour {
   private static final int ROTATION_PRIORITY = 100;

   public Rotate(PhobotBrain brain) {
      super(brain, PRIORITY_ROTATE);
   }

   @EventHandler(priority = PRIORITY_ROTATE)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable() || !this.bot.shouldRotate() || this.mc.screen != null) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      Entity target = this.brain.getTarget();
      if (target == null && PhobotModules.autoCrystal() != null) {
         target = PhobotModules.autoCrystal().target;
      }
      if (target == null && PhobotModules.aura() != null) {
         target = PhobotModules.aura().getTarget();
      }
      if (target == null || !target.isAlive()) {
         return;
      }

      ClientContext.rotationManager.requestRotation(
         RotationManager.getRotationsToEntity(target), ROTATION_PRIORITY
      );
   }
}
