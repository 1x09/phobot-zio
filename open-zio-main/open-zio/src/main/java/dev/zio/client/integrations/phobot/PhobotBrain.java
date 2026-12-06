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
import dev.zio.client.integrations.phobot.behaviour.AlwaysOnModules;
import dev.zio.client.integrations.phobot.behaviour.Behaviour;
import dev.zio.client.integrations.phobot.behaviour.Chasing;
import dev.zio.client.integrations.phobot.behaviour.Defend;
import dev.zio.client.integrations.phobot.behaviour.Escape;
import dev.zio.client.integrations.phobot.behaviour.FallbackMovement;
import dev.zio.client.integrations.phobot.behaviour.Gapple;
import dev.zio.client.integrations.phobot.behaviour.JumpDownFromSpawn;
import dev.zio.client.integrations.phobot.behaviour.Mending;
import dev.zio.client.integrations.phobot.behaviour.Roaming;
import dev.zio.client.integrations.phobot.behaviour.Rotate;
import dev.zio.client.integrations.phobot.behaviour.RunningAway;
import dev.zio.client.integrations.phobot.behaviour.Suiciding;
import dev.zio.client.integrations.phobot.behaviour.Surrounding;
import dev.zio.client.integrations.phobot.behaviour.Swording;
import dev.zio.client.integrations.phobot.behaviour.Targeting;
import dev.zio.client.integrations.phobot.learn.PlayerStyle;
import dev.zio.client.integrations.phobot.learn.PlaystyleTracker;
import dev.zio.client.managers.HoleManager;
import dev.zio.client.managers.SocialRegistry;
import dev.zio.client.modules.Module;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * The ported brain of Phobot: target selection, shared state and the behaviour pipeline.
 */
public final class PhobotBrain implements ClientAccess {
   private final PhobotModule module;
   private final Minecraft mc = ClientAccess.zioMinecraft;
   private final PhobotNavigation navigation = new PhobotNavigation();
   private final PhobotInventory inventory = new PhobotInventory();
   private final PlaystyleTracker playstyles;
   private final Set<Object> runningAwayRequests = new CopyOnWriteArraySet<>();
   private final Map<Integer, Long> invalidTargets = new ConcurrentHashMap<>();
   private final List<Behaviour> behaviours = new ArrayList<>();
   private volatile Entity target;
   private long holdUntil;
   private long selfTrapOffUntil;
   private boolean autoCrystalWasEnabled;
   private boolean auraWasEnabled;
   private boolean selfTrapWasEnabled;
   private boolean autoEatWasEnabled;
   private boolean feetPlaceWasEnabled;
   private boolean speedMineWasEnabled;
   private boolean autoExpWasEnabled;

   PhobotBrain(PhobotModule module) {
      this.module = module;
      this.playstyles = new PlaystyleTracker(module);
   }

   public void start() {
      if (!this.behaviours.isEmpty()) {
         return;
      }

      this.playstyles.start();
      this.autoCrystalWasEnabled = this.isToggled(PhobotModules.autoCrystal());
      this.auraWasEnabled = this.isToggled(PhobotModules.aura());
      this.selfTrapWasEnabled = this.isToggled(PhobotModules.selfTrap());
      this.autoEatWasEnabled = this.isToggled(PhobotModules.autoEat());
      this.feetPlaceWasEnabled = this.isToggled(PhobotModules.feetPlace());
      this.speedMineWasEnabled = this.isToggled(PhobotModules.speedMine());
      this.autoExpWasEnabled = this.isToggled(PhobotModules.autoExp());

      this.behaviours.add(new AlwaysOnModules(this));
      this.behaviours.add(new FallbackMovement(this));
      this.behaviours.add(new JumpDownFromSpawn(this));
      this.behaviours.add(new Targeting(this));
      this.behaviours.add(new Defend(this));
      this.behaviours.add(new Suiciding(this));
      this.behaviours.add(new Gapple(this));
      this.behaviours.add(new RunningAway(this));
      this.behaviours.add(new Escape(this));
      this.behaviours.add(new Chasing(this));
      this.behaviours.add(new Rotate(this));
      this.behaviours.add(new Swording(this));
      this.behaviours.add(new Mending(this));
      this.behaviours.add(new Surrounding(this));
      this.behaviours.add(new Roaming(this));
      this.behaviours.forEach(ClientAccess.eventBus::subscribe);
   }

   public void stop() {
      this.behaviours.forEach(ClientAccess.eventBus::unsubscribe);
      this.behaviours.clear();
      this.playstyles.stop();
      this.inventory.releaseUse();
      this.inventory.forgetSelection();
      this.navigation.cancel();
      this.runningAwayRequests.clear();
      this.invalidTargets.clear();
      this.target = null;
      this.holdUntil = 0L;
      this.selfTrapOffUntil = 0L;

      PhobotModules.setToggled(PhobotModules.autoCrystal(), this.autoCrystalWasEnabled);
      PhobotModules.setToggled(PhobotModules.aura(), this.auraWasEnabled);
      PhobotModules.setToggled(PhobotModules.selfTrap(), this.selfTrapWasEnabled);
      PhobotModules.setToggled(PhobotModules.autoEat(), this.autoEatWasEnabled);
      PhobotModules.setToggled(PhobotModules.feetPlace(), this.feetPlaceWasEnabled);
      PhobotModules.setToggled(PhobotModules.speedMine(), this.speedMineWasEnabled);
      PhobotModules.setToggled(PhobotModules.autoExp(), this.autoExpWasEnabled);
   }

   private boolean isToggled(Module module) {
      return module != null && module.isToggled();
   }

   public PhobotModule getModule() {
      return this.module;
   }

   public Minecraft getMinecraft() {
      return this.mc;
   }

   public PhobotNavigation getNavigation() {
      return this.navigation;
   }

   public PhobotInventory getInventory() {
      return this.inventory;
   }

   public Set<Object> getRunningAwayRequests() {
      return this.runningAwayRequests;
   }

   public Map<Integer, Long> getInvalidTargets() {
      return this.invalidTargets;
   }

   public Entity getTarget() {
      return this.target;
   }

   /** Requested by Defend: stop moving for a while and feetplace. */
   public void holdFor(long millis) {
      this.holdUntil = Math.max(this.holdUntil, System.currentTimeMillis() + millis);
   }

   public boolean isHolding() {
      return System.currentTimeMillis() < this.holdUntil;
   }

   public void clearHold() {
      this.holdUntil = 0L;
   }

   /** Turns SelfTrap off so the bot can walk or mine out of its own trap. */
   public void disableSelfTrap(long millis) {
      PhobotModules.setToggled(PhobotModules.selfTrap(), false);
      this.selfTrapOffUntil = Math.max(this.selfTrapOffUntil, System.currentTimeMillis() + millis);
   }

   public boolean isSelfTrapSuppressed() {
      return System.currentTimeMillis() < this.selfTrapOffUntil;
   }

   public PlaystyleTracker getPlaystyles() {
      return this.playstyles;
   }

   /** Your own recorded playstyle, used once the bot is imitating you. */
   public PlayerStyle getImitatedStyle() {
      return this.playstyles.getSelfStyle();
   }

   /** What the bot has learned about how this player fights. */
   public PlayerStyle getStyle(Entity entity) {
      return entity instanceof Player player ? this.playstyles.getStyle(player) : PlayerStyle.unknown();
   }

   public void setTarget(Entity target) {
      this.target = target;
   }

   public boolean isAboveSpawn(Entity entity) {
      return entity != null && entity.getY() >= this.module.getBuildHeight();
   }

   public boolean isDueling() {
      return this.module.isDueling();
   }

   public boolean isReady() {
      return PhobotModules.isReady();
   }

   public boolean isSafe() {
      HoleManager holeManager = ClientContext.holeManager;
      return holeManager != null && holeManager.isInHole();
   }

   public boolean isEnemy(Player player) {
      SocialRegistry socials = ClientContext.socialRegistry;
      return socials != null && socials.isEnemyPlayer(player);
   }

   public boolean isFriend(Entity entity) {
      SocialRegistry socials = ClientContext.socialRegistry;
      return socials != null && entity instanceof Player player && socials.isFriendPlayer(player);
   }

   public boolean isTargetInvalid(Entity candidate) {
      if (candidate == null
         || candidate == this.mc.player
         || candidate.isRemoved()
         || !candidate.isAlive()
         || this.invalidTargets.containsKey(candidate.getId())
         || !(candidate instanceof Player)
         || this.isFriend(candidate)) {
         return true;
      }

      return candidate.getY() > this.module.getBuildHeight() + 10.0;
   }

   public Entity findTarget(LocalPlayer player, ClientLevel level) {
      Entity candidate = PhobotModules.autoCrystal() == null
         ? null
         : PhobotModules.autoCrystal().target;
      if (this.isTargetInvalid(candidate)) {
         candidate = PhobotModules.aura() == null ? null : PhobotModules.aura().getTarget();
      }
      if (this.isTargetInvalid(candidate)) {
         candidate = this.findClosest(player, level, true);
      }
      if (this.isTargetInvalid(candidate)) {
         candidate = this.findClosest(player, level, false);
      }

      return candidate;
   }

   private Entity findClosest(Player localPlayer, ClientLevel level, boolean enemiesOnly) {
      Entity closest = null;
      double closestDistance = Double.MAX_VALUE;

      for (Player player : level.players()) {
         if (this.isTargetInvalid(player)) {
            continue;
         }
         if (enemiesOnly && !this.isEnemy(player)) {
            continue;
         }

         double distance = localPlayer.distanceToSqr(player);
         if (closest == null || distance < closestDistance) {
            closest = player;
            closestDistance = distance;
         }
      }

      return closest;
   }
}
