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
import dev.zio.client.integrations.phobot.learn.PlayerStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Handles surrounding ourselves while enemies are near.
 *
 * <p>Zio has no separate Surround module; SelfTrap fills the blocks around the player, which is
 * what Phobot's Surround module did.</p>
 */
public final class Surrounding extends Behaviour {
   private static final double ENEMY_RANGE_SQ = 40.0 * 40.0;
   private boolean toggledByBot;

   public Surrounding(PhobotBrain brain) {
      super(brain, PRIORITY_LAST);
   }

   @EventHandler(priority = PRIORITY_LAST)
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

      // Rush mode never boxes itself in: the whole point is to keep moving at them.
      if (this.bot.shouldRush()
         || this.brain.isSelfTrapSuppressed()
         || this.brain.getNavigation().isPathing()
         || this.brain.isAboveSpawn(player)) {
         this.disableIfOurs();
         return;
      }

      boolean enemyNear = false;
      for (Player other : level.players()) {
         if (other == player || this.brain.isFriend(other) || this.brain.isAboveSpawn(other)) {
            continue;
         }
         if (other.distanceToSqr(player) < ENEMY_RANGE_SQ) {
            enemyNear = true;
            break;
         }
      }

      if (!enemyNear) {
         this.disableIfOurs();
         return;
      }

      // Boxing ourselves in against someone who runs just loses the chase: leave the exit open.
      PlayerStyle style = this.brain.getStyle(this.brain.getTarget());
      if (style.runsAway()) {
         this.disableIfOurs();
         return;
      }

      if (!PhobotModules.selfTrap().isToggled()) {
         PhobotModules.setToggled(PhobotModules.selfTrap(), true);
         this.toggledByBot = true;
      }
   }

   private void disableIfOurs() {
      if (this.toggledByBot) {
         PhobotModules.setToggled(PhobotModules.selfTrap(), false);
         this.toggledByBot = false;
      }
   }

}
