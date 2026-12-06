/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot;

import dev.zio.client.ClientAccess;
import dev.zio.client.ClientContext;
import dev.zio.client.integrations.baritone.BaritoneBridge;
import dev.zio.client.managers.HoleManager;
import dev.zio.client.utils.world.HoleInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Movement for the bot.
 *
 * <p>Phobot used its own navigation mesh and A* implementation. Zio already ships a Baritone
 * bridge, so the bot paths with Baritone and uses Zio's {@link HoleManager} to pick goals.
 * When Baritone is not installed the bot falls back to walking with Zio's input overrides.</p>
 */
public final class PhobotNavigation implements ClientAccess {
   private static final double ARRIVAL_DISTANCE_SQ = 4.0;
   private BlockPos fallbackGoal;

   public boolean isAvailable() {
      BaritoneBridge bridge = ClientContext.baritoneBridge;
      return bridge != null && bridge.isAvailable();
   }

   public boolean isPathing() {
      if (this.isAvailable()) {
         return ClientContext.baritoneBridge.isPathingOrCalculating();
      }

      return this.fallbackGoal != null;
   }

   public void pathTo(BlockPos position) {
      if (this.isAvailable()) {
         ClientContext.baritoneBridge.pathTo(position);
         return;
      }

      this.fallbackGoal = position.immutable();
   }

   public void cancel() {
      if (this.isAvailable()) {
         ClientContext.baritoneBridge.cancelPathing();
      }

      this.fallbackGoal = null;
      this.resetInputs();
   }

   /**
    * Walks towards {@link #fallbackGoal} with normal movement input, for setups without Baritone.
    */
   public void tickFallback() {
      if (this.fallbackGoal == null || this.isWorldUnavailable()) {
         this.fallbackGoal = null;
         return;
      }

      LocalPlayer player = ClientAccess.zioMinecraft.player;
      if (player == null || ClientContext.inputOverrides == null) {
         return;
      }

      double deltaX = this.fallbackGoal.getX() + 0.5 - player.getX();
      double deltaZ = this.fallbackGoal.getZ() + 0.5 - player.getZ();
      if (deltaX * deltaX + deltaZ * deltaZ <= ARRIVAL_DISTANCE_SQ) {
         this.cancel();
         return;
      }

      float yaw = (float)(Math.toDegrees(Math.atan2(deltaZ, deltaX)) - 90.0);
      player.setYRot(yaw);
      player.setYHeadRot(yaw);

      ClientContext.inputOverrides.requestForward(true);
      ClientContext.inputOverrides.requestSprint(true);
      if (player.horizontalCollision
         || this.fallbackGoal.getY() > player.getBlockY() && player.onGround()) {
         ClientContext.inputOverrides.requestJump(true);
      }
   }

   /** Stops any movement input this navigation requested. */
   public void resetInputs() {
      if (ClientContext.inputOverrides != null) {
         ClientContext.inputOverrides.requestForward(false);
         ClientContext.inputOverrides.requestSprint(false);
         ClientContext.inputOverrides.requestJump(false);
      }
   }

   public List<HoleInfo> holes() {
      HoleManager manager = ClientContext.holeManager;
      if (manager == null) {
         return List.of();
      }

      List<?> rawHoles = manager.getHoles();
      ArrayList<HoleInfo> holes = new ArrayList<>(rawHoles.size());
      for (Object rawHole : rawHoles) {
         if (rawHole instanceof HoleInfo hole) {
            holes.add(hole);
         }
      }

      return holes;
   }

   public HoleInfo closestHole(Vec3 origin, double maxDistanceSq, Predicate<HoleInfo> filter) {
      HoleInfo closest = null;
      double closestDistance = Double.MAX_VALUE;

      for (HoleInfo hole : this.holes()) {
         if (!filter.test(hole)) {
            continue;
         }

         double distance = hole.pos().distToCenterSqr(origin.x, origin.y, origin.z);
         if (distance <= maxDistanceSq && distance < closestDistance) {
            closest = hole;
            closestDistance = distance;
         }
      }

      return closest;
   }

   public HoleInfo closestHole(BlockPos origin, double maxDistanceSq) {
      return this.closestHole(Vec3.atCenterOf(origin), maxDistanceSq, hole -> true);
   }
}
