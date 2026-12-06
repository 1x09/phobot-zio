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
import dev.zio.client.utils.world.HoleInfo;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;

/**
 * What the bot does when there is nobody to fight.
 *
 * <p>It looks for a hole nearby and holds it, so it is already in cover when a player shows
 * up. When no hole is close (or it has camped one long enough with nobody around) it scouts
 * in a rotating direction, which keeps it moving over new ground and finding both players and
 * holes instead of standing at a fixed spawn anchor.</p>
 */
public final class Roaming extends Behaviour {
   private static final double SUICIDE_DISTANCE_SQ = 200.0 * 200.0;
   private static final long ROAM_INTERVAL_MS = 1500L;
   private static final long KILL_COOLDOWN_MS = 5000L;
   private static final long CAMP_MS = 12000L;
   private static final double HOLE_RANGE_SQ = 48.0 * 48.0;
   private static final double SCOUT_DISTANCE = 45.0;
   private static final double[] SCOUT_ANGLES = {0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0};

   private int scoutIndex;
   private long lastPath;
   private long lastKill;
   private long campUntil;

   public Roaming(PhobotBrain brain) {
      super(brain, PRIORITY_ROAM);
   }

   @EventHandler(priority = PRIORITY_ROAM)
   private void onTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable()) {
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

      if (this.brain.isHolding()
         || this.brain.getTarget() != null
         || this.brain.getNavigation().isPathing()
         || this.brain.isAboveSpawn(player)
         || this.hasOtherPlayers(player, level)) {
         return;
      }

      long now = System.currentTimeMillis();

      if (player.position().distanceToSqr(0.0, player.getY(), 0.0) > SUICIDE_DISTANCE_SQ
         && !this.bot.isDueling()
         && this.bot.shouldSuicide()) {
         if (now - this.lastKill >= KILL_COOLDOWN_MS && player.connection != null) {
            player.connection.sendCommand("kill");
            this.lastKill = now;
         }
         return;
      }

      // Already in cover: hold the hole for a while instead of walking out of it.
      if (this.isInHole(player)) {
         if (this.campUntil == 0L) {
            this.campUntil = now + CAMP_MS;
         }
         if (now < this.campUntil) {
            return;
         }
      } else {
         this.campUntil = 0L;
      }

      if (now - this.lastPath < ROAM_INTERVAL_MS) {
         return;
      }

      // Nothing to fight: find a hole and get in it.
      HoleInfo hole = this.brain.getNavigation().closestHole(
         player.position(), HOLE_RANGE_SQ, candidate -> !candidate.trapped()
      );
      if (hole != null && player.blockPosition().distSqr(hole.pos()) > 4) {
         this.lastPath = now;
         this.brain.getNavigation().pathTo(hole.pos());
         return;
      }

      // No hole worth holding: scout around, looking for players (and holes on the way).
      this.lastPath = now;
      this.scout(player);
   }

   private void scout(LocalPlayer player) {
      double angle = Math.toRadians(SCOUT_ANGLES[this.scoutIndex++ % SCOUT_ANGLES.length]);
      double offsetX = Math.cos(angle) * SCOUT_DISTANCE;
      double offsetZ = Math.sin(angle) * SCOUT_DISTANCE;
      BlockPos scoutTarget = BlockPos.containing(
         player.getX() + offsetX, player.getY(), player.getZ() + offsetZ
      );
      this.brain.getNavigation().pathTo(scoutTarget);
   }

   private boolean isInHole(LocalPlayer player) {
      return ClientContext.holeManager != null
         && ClientContext.holeManager.findIntersectingHole(player.blockPosition()) != null;
   }

   private boolean hasOtherPlayers(LocalPlayer player, ClientLevel level) {
      for (Player other : level.players()) {
         if (other != player && !this.brain.isFriend(other) && !this.brain.isAboveSpawn(other)) {
            return true;
         }
      }

      return false;
   }
}
