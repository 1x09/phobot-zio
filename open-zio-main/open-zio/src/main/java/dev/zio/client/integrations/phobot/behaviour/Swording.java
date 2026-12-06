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
import dev.zio.client.modules.combat.AutoMineModule;
import dev.zio.client.modules.player.SpeedMineModule;
import net.minecraft.client.player.LocalPlayer;

/**
 * Swords enemies with Aura when AutoCrystal has no target.
 *
 * <p>Unlike the original Phobot this does not require standing in a hole: the bot also has to
 * fight players it is still walking towards. It does stand down while a mining module is
 * breaking a block, so the sword does not replace the pickaxe.</p>
 */
public final class Swording extends Behaviour {
   private static final double ATTACK_RANGE_SQ = 6.0 * 6.0;
   private boolean auraToggledByBot;

   public Swording(PhobotBrain brain) {
      super(brain, PRIORITY_SWORD);
   }

   @EventHandler(priority = PRIORITY_SWORD)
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

      boolean autoCrystalTarget = PhobotModules.autoCrystal().target != null;
      boolean canSword = this.bot.shouldUseAura()
         && this.brain.getTarget() != null
         && !this.brain.isAboveSpawn(player)
         && !autoCrystalTarget
         && !this.isMining()
         // Do not pull a weapon out of the hand while a gapple is being eaten.
         && !player.isUsingItem()
         && player.distanceToSqr(this.brain.getTarget()) <= ATTACK_RANGE_SQ;

      if (!canSword) {
         this.disableIfOurs();
         return;
      }

      if (!PhobotModules.aura().isToggled()) {
         PhobotModules.setToggled(PhobotModules.aura(), true);
         this.auraToggledByBot = true;
      }
      this.brain.getInventory().equipWeapon();
   }

   private boolean isMining() {
      SpeedMineModule speedMine = ClientContext.getModule(SpeedMineModule.class);
      if (speedMine != null && speedMine.isActivelyMining()) {
         return true;
      }

      AutoMineModule autoMine = ClientContext.getModule(AutoMineModule.class);
      return autoMine != null && autoMine.isToggled() && autoMine.isMiningActive();
   }

   private void disableIfOurs() {
      if (this.auraToggledByBot) {
         PhobotModules.setToggled(PhobotModules.aura(), false);
         this.auraToggledByBot = false;
      }
   }

}
