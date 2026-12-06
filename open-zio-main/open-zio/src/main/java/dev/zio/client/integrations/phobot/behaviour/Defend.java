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
import dev.zio.client.modules.combat.FeetPlaceModule;
import dev.zio.client.modules.player.SpeedMineModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;

/**
 * Holds position when the bot is hit.
 *
 * <p>While damage keeps coming in the bot stops moving, turns FeetPlace on and mines the
 * attacker's feet with SpeedMine. When the target dies it breaks out of whatever traps it and
 * hands control back to Chasing, which moves on to the next player.</p>
 */
public final class Defend extends Behaviour {
   private static final long HOLD_MS = 2500L;
   private static final long BREAK_OUT_MS = 2500L;
   private static final double MINE_DISTANCE_SQ = 4.5 * 4.5;

   /** Do not mine a target this close: the sword should be out instead. */
   private static final double MINE_MIN_DISTANCE_SQ = 3.0 * 3.0;
   private boolean feetPlaceByBot;
   private boolean speedMineByBot;
   private boolean wasHolding;
   private float lastHealthPool = -1.0F;
   private Entity lastTarget;
   private long breakOutUntil;
   private BlockPos minePos;
   private long mineRetargetAt;

   public Defend(PhobotBrain brain) {
      super(brain, PRIORITY_DEFEND);
   }

   @EventHandler(priority = PRIORITY_DEFEND)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable()) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      LocalPlayer player = this.mc.player;
      if (player == null || this.mc.level == null || this.mc.gameMode == null) {
         return;
      }

      this.detectDamage(player);
      this.detectKill(player);

      boolean holding = this.brain.isHolding();
      if (holding) {
         if (!this.wasHolding) {
            this.brain.getNavigation().cancel();
         }
         // Stay exactly where we are; FeetPlace keeps us alive through crystal damage.
         this.brain.getNavigation().resetInputs();
         this.setFeetPlace(true);
         this.setSpeedMine(true);
         this.mineAttacker(player, this.brain.getTarget());
      } else {
         this.setFeetPlace(false);
         this.setSpeedMine(false);
      }
      this.wasHolding = holding;

      if (this.breakOutUntil > 0L) {
         this.tickBreakOut();
      }
   }

   private void detectDamage(LocalPlayer player) {
      float pool = player.getHealth() + player.getAbsorptionAmount();
      boolean damaged = this.lastHealthPool >= 0.0F && pool < this.lastHealthPool - 0.01F;
      if (damaged || player.hurtTime > 0) {
         PlayerStyle style = this.brain.getStyle(this.brain.getTarget());
         PlayerStyle mine = this.brain.getImitatedStyle();
         if (mine.confidence() >= 0.5) {
            style = mine;
         }
         this.brain.holdFor((long)(HOLD_MS * style.holdMultiplier()));
         this.breakOutUntil = 0L;
      }
      this.lastHealthPool = pool;
   }

   private void detectKill(LocalPlayer player) {
      Entity target = this.brain.getTarget();
      if (this.lastTarget != null
         && this.lastTarget != target
         && (this.lastTarget.isRemoved() || !this.lastTarget.isAlive())) {
         this.startBreakOut(player);
      }
      this.lastTarget = target;
   }

   /**
    * Auto-mines the attacker with SpeedMine. Only done while they are out of sword range or
    * hiding behind blocks, so melee is not interrupted.
    */
   private void mineAttacker(LocalPlayer player, Entity target) {
      if (target == null || !target.isAlive() || this.mc.level == null || this.mc.gameMode == null) {
         return;
      }

      double distanceSq = player.distanceToSqr(target);
      if (distanceSq > MINE_DISTANCE_SQ) {
         return;
      }

      BlockPos feet = target.blockPosition();
      boolean burrowed = !this.mc.level.isEmptyBlock(feet);
      if (!burrowed && distanceSq <= MINE_MIN_DISTANCE_SQ) {
         return;
      }

      BlockPos candidate = burrowed
         ? feet
         : (!this.mc.level.isEmptyBlock(feet.below()) ? feet.below() : feet.above());
      if (this.mc.level.isEmptyBlock(candidate)) {
         this.minePos = null;
         return;
      }

      // Keep mining the same block instead of retargeting every tick, or progress never adds up.
      long now = System.currentTimeMillis();
      if (this.minePos == null || !this.minePos.equals(candidate)) {
         if (now < this.mineRetargetAt) {
            return;
         }
         this.minePos = candidate;
         this.mineRetargetAt = now + 400L;
      }

      this.mc.gameMode.startDestroyBlock(this.minePos, Direction.UP);
   }

   private void startBreakOut(LocalPlayer player) {
      this.brain.clearHold();
      this.brain.getNavigation().cancel();
      this.setFeetPlace(false);
      // We cannot walk out of a box we are placing around ourselves.
      this.brain.disableSelfTrap(BREAK_OUT_MS);
      this.setSpeedMine(true);
      this.breakOutUntil = System.currentTimeMillis() + BREAK_OUT_MS;
      this.lastHealthPool = player.getHealth() + player.getAbsorptionAmount();
   }

   /** Mines the ceiling/head block so the bot can leave a trap after a kill. */
   private void tickBreakOut() {
      if (System.currentTimeMillis() > this.breakOutUntil || this.mc.player == null || this.mc.level == null) {
         this.breakOutUntil = 0L;
         return;
      }

      BlockPos base = this.mc.player.blockPosition();
      BlockPos[] candidates = new BlockPos[]{base.above(2), base.above(), base};
      for (BlockPos candidate : candidates) {
         if (!this.mc.level.isEmptyBlock(candidate)) {
            this.mc.gameMode.startDestroyBlock(candidate, Direction.UP);
            return;
         }
      }

      this.breakOutUntil = 0L;
   }

   private void setFeetPlace(boolean on) {
      FeetPlaceModule module = PhobotModules.feetPlace();
      if (module == null) {
         return;
      }

      if (on) {
         if (!module.isToggled()) {
            module.setToggled(true);
            this.feetPlaceByBot = true;
         }
      } else if (this.feetPlaceByBot) {
         module.setToggled(false);
         this.feetPlaceByBot = false;
      }
   }

   private void setSpeedMine(boolean on) {
      SpeedMineModule module = PhobotModules.speedMine();
      if (module == null) {
         return;
      }

      if (on) {
         if (!module.isToggled()) {
            module.setToggled(true);
            this.speedMineByBot = true;
         }
      } else if (this.speedMineByBot) {
         module.setToggled(false);
         this.speedMineByBot = false;
      }
   }


   public boolean isSpeedMineByBot() {
      return this.speedMineByBot;
   }
}
