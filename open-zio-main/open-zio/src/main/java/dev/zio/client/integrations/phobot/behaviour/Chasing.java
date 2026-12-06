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
import dev.zio.client.integrations.phobot.PhobotNavigation;
import dev.zio.client.integrations.phobot.learn.PlayerStyle;
import dev.zio.client.utils.world.HoleInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * AutoChase: takes the bot to the enemy and keeps it in fighting range.
 *
 * <p>The route is chosen from what the bot has learned about the target:</p>
 * <ul>
 *    <li>players who push get baited into our hole, we stand still and fight;</li>
 *    <li>hole campers and tunnel rats get dug out, we take the hole next to theirs;</li>
 *    <li>kiters get intercepted, the destination is where they are going, not where they are;</li>
 *    <li>burrowers get their feet mined, which forces them out of the block.</li>
 * </ul>
 *
 * <p>Paths are refreshed only when the destination actually moved, so Baritone is not
 * restarted every tick, and when the target disappears the bot walks to the last place it
 * saw them instead of stopping dead.</p>
 */
public final class Chasing extends Behaviour {
   private static final double HOLD_IN_HOLE_RANGE_SQ = 14.0 * 14.0;
   private static final double MIN_ENGAGE_RANGE = 2.8;
   private static final double MAX_ENGAGE_RANGE = 6.0;
   private static final double MAX_HOLE_RANGE_SQ = 12.0 * 12.0;
   private static final double NEIGHBOUR_HOLE_RANGE_SQ = 8.0 * 8.0;
   private static final long REPATH_INTERVAL_MS = 300L;
   private static final long REPATH_OK_MS = 900L;
   private static final long LAST_KNOWN_MS = 3000L;
   private static final double GOAL_EPSILON_SQ = 2.25;

   private BlockPos goal;
   private long lastPath;
   private BlockPos lastKnown;
   private long lastKnownAt;
   private double lastGoalDistance = Double.MAX_VALUE;
   private long lastProgressAt;

   public Chasing(PhobotBrain brain) {
      super(brain, PRIORITY_CHASE);
   }

   @EventHandler(priority = PRIORITY_CHASE)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable() || !this.brain.isReady()) {
         return;
      }

      this.update();
   }

   @Override
   protected void update() {
      LocalPlayer player = this.mc.player;
      if (player == null || this.mc.level == null) {
         return;
      }

      long now = System.currentTimeMillis();
      Entity target = this.brain.getTarget();
      boolean rushing = this.bot.shouldRush();

      // Feetplacing: hold the current block, do not walk anywhere.
      if (this.brain.isHolding()) {
         this.clearPath();
         return;
      }

      if (!this.brain.getRunningAwayRequests().isEmpty() || this.brain.isAboveSpawn(player)) {
         this.clearPath();
         return;
      }

      if (this.brain.isTargetInvalid(target)) {
         this.chaseLastKnown(player, now);
         return;
      }

      this.remember(target, now);

      // Stay in the hole while healing: walking out with no absorption just feeds kills.
      // Rush mode skips this and keeps the pressure on.
      if (!rushing
         && this.brain.isSafe()
         && (player.getAbsorptionAmount() < 16.0F || player.getHealth() < this.bot.getLeaveHealth())) {
         return;
      }

      PlayerStyle opponent = this.brain.getStyle(target);
      PlayerStyle mine = this.brain.getImitatedStyle();
      boolean imitating = mine.confidence() >= 0.5;

      // Imitating the player: fight at your range, camp when you camp, push when you push.
      PlayerStyle rhythm = imitating ? mine : opponent;
      double distanceSq = player.distanceToSqr(target);
      double engageRange = rushing
         ? MIN_ENGAGE_RANGE
         : clamp(rhythm.preferredRange(), MIN_ENGAGE_RANGE, MAX_ENGAGE_RANGE);
      double engageSq = engageRange * engageRange;
      boolean inHole = this.isInHole(player);

      // Already in sword range: let Aura and AutoCrystal fight instead of strafing away.
      if (distanceSq <= engageSq) {
         this.clearPath();
         return;
      }

      // They are coming to us, or you play from a hole: stay and let them arrive.
      boolean campy = imitating && mine.holeAffinity() >= 55.0;
      boolean letThemCome = !rushing && (opponent.willPush() || (campy && !opponent.runsAway()));
      if (inHole && distanceSq <= HOLD_IN_HOLE_RANGE_SQ && letThemCome) {
         this.clearPath();
         return;
      }

      // Rush mode goes straight at the enemy instead of taking a hole next to them.
      HoleInfo destinationHole = null;
      if (!rushing) {
         HoleInfo targetHole = this.findHole(target.blockPosition());
         if (targetHole != null && !inHole) {
            destinationHole = this.holeNextTo(player, target, targetHole);
         }
         if (destinationHole == null) {
            destinationHole = this.bestFightHole(player, target);
         }
      }

      BlockPos destination = destinationHole != null
         ? destinationHole.pos()
         : this.predictedGoal(player, target, rhythm);

      if (destination == null || destination.equals(player.blockPosition())) {
         this.clearPath();
         return;
      }

      this.path(player, destination, now);
   }

   /**
    * Where the target will be in a moment. Only mobile players are led; against someone
    * standing in a hole the straight line to them is correct.
    */
   private BlockPos predictedGoal(LocalPlayer player, Entity target, PlayerStyle style) {
      Vec3 position = target.position();
      Vec3 movement = target.getDeltaMovement();
      double speed = Math.hypot(movement.x, movement.z);

      if (speed < 0.06) {
         return target.blockPosition();
      }

      double weighting = this.bot.shouldRush()
         ? 0.4
         : (style.runsAway() || style.mobility() >= 55.0 ? 0.35 : 0.18);
      double leadTicks = Math.min(10.0, player.distanceTo(target) / speed * weighting);
      Vec3 offset = new Vec3(movement.x * leadTicks, 0.0, movement.z * leadTicks);
      if (offset.length() > 6.0) {
         offset = offset.normalize().scale(6.0);
      }

      return BlockPos.containing(position.x + offset.x, position.y, position.z + offset.z);
   }

   /**
    * Picks the hole next to the one the target is sitting in, so AutoCrystal can reach them
    * without us having to stand in the open.
    */
   private HoleInfo holeNextTo(LocalPlayer player, Entity target, HoleInfo targetHole) {
      PhobotNavigation navigation = this.brain.getNavigation();
      Vec3 holeCentre = Vec3.atCenterOf(targetHole.pos());
      HoleInfo best = null;
      double bestScore = Double.MAX_VALUE;

      for (HoleInfo hole : navigation.holes()) {
         if (hole.trapped() || hole.pos().equals(targetHole.pos())) {
            continue;
         }

         double toTarget = hole.pos().distToCenterSqr(holeCentre.x, holeCentre.y, holeCentre.z);
         if (toTarget > NEIGHBOUR_HOLE_RANGE_SQ || toTarget < 2.25) {
            continue;
         }

         double toPlayer = hole.pos().distToCenterSqr(player.getX(), player.getY(), player.getZ());
         double score = toPlayer + toTarget * 1.5 + Math.abs(hole.pos().getY() - target.getY()) * 6.0;
         if (score < bestScore) {
            bestScore = score;
            best = hole;
         }
      }

      return best;
   }

   /** A hole close enough to the target that we can hit them from it. */
   private HoleInfo bestFightHole(LocalPlayer player, Entity target) {
      PhobotNavigation navigation = this.brain.getNavigation();
      HoleInfo best = null;
      double bestScore = Double.MAX_VALUE;

      for (HoleInfo hole : navigation.holes()) {
         if (hole.trapped()) {
            continue;
         }

         double toTarget = hole.pos().distToCenterSqr(target.getX(), target.getY(), target.getZ());
         if (toTarget > MAX_HOLE_RANGE_SQ || toTarget < 2.25) {
            continue;
         }

         double toPlayer = hole.pos().distToCenterSqr(player.getX(), player.getY(), player.getZ());
         double score = toPlayer * 0.65 + toTarget * 0.35 + Math.abs(hole.pos().getY() - target.getY()) * 4.0;
         if (score < bestScore) {
            bestScore = score;
            best = hole;
         }
      }

      return best;
   }

   private void path(LocalPlayer player, BlockPos destination, long now) {
      PhobotNavigation navigation = this.brain.getNavigation();
      double distance = player.blockPosition().distSqr(destination);
      boolean sameGoal = destination.equals(this.goal);
      long sincePath = now - this.lastPath;

      if (sameGoal && navigation.isPathing() && sincePath < REPATH_OK_MS) {
         return;
      }
      if (sameGoal && !navigation.isPathing() && distance <= 4.0) {
         return;
      }

      // Stuck against a wall or a hole edge: force a fresh path instead of waiting it out.
      boolean stuck = sameGoal
         && navigation.isPathing()
         && now - this.lastProgressAt > 1500L
         && distance >= this.lastGoalDistance - 0.1;

      if (sincePath < REPATH_INTERVAL_MS && !stuck) {
         return;
      }

      if (!sameGoal || distance < this.lastGoalDistance - 0.1) {
         this.lastProgressAt = now;
         this.lastGoalDistance = distance;
      } else if (stuck) {
         this.lastProgressAt = now;
      }

      // Leaving the hole: stop surrounding ourselves so the path is not blocked.
      this.brain.disableSelfTrap(stuck ? 2500L : 1200L);
      this.goal = destination;
      this.lastPath = now;
      navigation.pathTo(destination);
   }

   private void remember(Entity target, long now) {
      if (target == null) {
         return;
      }

      BlockPos position = target.blockPosition();
      if (this.lastKnown == null || this.lastKnown.distSqr(position) > GOAL_EPSILON_SQ) {
         this.lastKnown = position;
      }
      this.lastKnownAt = now;
   }

   /** Keeps walking to where the target was last seen so kills are not lost to a step out of range. */
   private void chaseLastKnown(LocalPlayer player, long now) {
      BlockPos known = this.lastKnown;
      if (known == null || now - this.lastKnownAt > LAST_KNOWN_MS) {
         this.clearPath();
         this.lastKnown = null;
         return;
      }
      if (player.blockPosition().distSqr(known) <= 9.0) {
         this.clearPath();
         return;
      }

      this.path(player, known, now);
   }

   private HoleInfo findHole(BlockPos position) {
      return ClientContext.holeManager == null
         ? null
         : ClientContext.holeManager.findIntersectingHole(position);
   }

   private boolean isInHole(LocalPlayer player) {
      return this.findHole(player.blockPosition()) != null;
   }

   private void clearPath() {
      if (this.goal != null) {
         this.goal = null;
         this.brain.getNavigation().cancel();
      }
      this.lastGoalDistance = Double.MAX_VALUE;
   }

   private static double clamp(double value, double minimum, double maximum) {
      return Math.max(minimum, Math.min(maximum, value));
   }
}
