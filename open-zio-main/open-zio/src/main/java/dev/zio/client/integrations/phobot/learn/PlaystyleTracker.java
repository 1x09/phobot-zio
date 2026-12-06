/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot.learn;

import dev.zio.client.ClientAccess;
import dev.zio.client.ClientContext;
import dev.zio.client.events.EventHandler;
import dev.zio.client.events.LocalPlayerTickEvent;
import dev.zio.client.events.PlayerTotemEvent;
import dev.zio.client.integrations.phobot.PhobotModule;
import dev.zio.client.managers.ConfigurationManager;
import dev.zio.client.managers.HoleManager;
import dev.zio.client.managers.SocialRegistry;
import dev.zio.client.utils.FileUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Watches how players fight and stores it so the bot can use it later.
 *
 * <p>Two things are recorded:</p>
 * <ul>
 *    <li>every nearby player, so AutoChase can counter hole campers, kiters and pushers;</li>
 *    <li>you, whenever Phobot is switched off. There is no recording mode: normal play with
 *        the bot disabled teaches it your fighting range, gapple health, camping and pushing
 *        habits. It watches in the background from client start.</li>
 * </ul>
 *
 * <p>Only ticks with an enemy within {@link #FIGHT_RANGE_SQ} are sampled, so walking around,
 * mining and standing AFK do not dilute the fight scores. Everything is written to
 * {@code zio/phobot_styles.json} so it survives restarts.</p>
 */
public final class PlaystyleTracker implements ClientAccess {
   private static final String FILE_NAME = "phobot_styles.json";
   private static final double OBSERVE_RANGE_SQ = 28.0 * 28.0;
   private static final double FIGHT_RANGE_SQ = 20.0 * 20.0;
   private static final long SAVE_INTERVAL_MS = 30000L;
   private static final long STALE_MS = 30L * 24L * 60L * 60L * 1000L;
   private static final long MIN_STALE_SAMPLES = 20L;
   private static final int MAX_STYLES = 400;
   private static final int MAX_SAMPLE_ENTRIES = 256;
   private static final int HEAVY_CHECK_INTERVAL = 4;

   private final PhobotModule module;
   private final Map<String, PlayerStyle> styles = new ConcurrentHashMap<>();
   private final Map<String, Sample> samples = new HashMap<>();
   private final List<PlayerStyle> scratch = new ArrayList<>();
   private PlayerStyle self;
   private Sample selfSample;
   private boolean loaded;
   private boolean dirty;
   private boolean recording;
   private long lastSave;
   private long ticks;
   private int lastHurtTime;

   public PlaystyleTracker(PhobotModule module) {
      this.module = module;
      // Always watching: normal play teaches it your style even while Phobot itself is off.
      ClientAccess.eventBus.subscribe(this);
   }

   public void start() {
      this.ensureLoaded();
   }

   /** Phobot was switched off: flush what was learned. The tracker itself keeps running. */
   public void stop() {
      this.save();
      this.samples.clear();
      this.selfSample = null;
      this.recording = false;
      LocalPlayer current = ClientAccess.zioMinecraft.player;
      this.lastHurtTime = current == null ? 0 : current.hurtTime;
   }

   public PlayerStyle getStyle(Player player) {
      return this.getStyle(player.getGameProfile().name());
   }

   public PlayerStyle getStyle(String name) {
      if (name == null || name.isBlank()) {
         return PlayerStyle.unknown();
      }

      return this.styles.computeIfAbsent(name.toLowerCase(Locale.ROOT), key -> PlayerStyle.create(name));
   }

   /** The playstyle recorded from the local player, or an empty style if none was recorded yet. */
   public PlayerStyle getSelfStyle() {
      return this.self == null ? PlayerStyle.unknown() : this.self;
   }

   public PlayerStyle findStyle(String name) {
      if (name == null || name.isBlank()) {
         return null;
      }
      if (this.self != null && this.self.getName().equalsIgnoreCase(name)) {
         return this.self;
      }

      return this.styles.get(name.toLowerCase(Locale.ROOT));
   }

   /** Known players, most observed first. */
   public Collection<PlayerStyle> getStyles() {
      this.scratch.clear();
      this.scratch.addAll(this.styles.values());
      this.scratch.sort(Comparator.comparingLong(PlayerStyle::getSamples).reversed());
      return new ArrayList<>(this.scratch);
   }

   /** True while the player is playing with Phobot off, which is when their style is recorded. */
   public boolean isRecording() {
      return this.recording;
   }

   @EventHandler
   private void onLocalPlayerTick(LocalPlayerTickEvent event) {
      if (this.isWorldUnavailable()) {
         return;
      }

      LocalPlayer player = ClientAccess.zioMinecraft.player;
      ClientLevel level = ClientAccess.zioMinecraft.level;
      if (player == null || level == null) {
         return;
      }

      this.ensureLoaded();
      this.ticks++;
      long now = System.currentTimeMillis();

      int hurtTime = player.hurtTime;
      if (hurtTime > this.lastHurtTime) {
         this.recordDamage(player, level);
      }
      this.lastHurtTime = hurtTime;

      // The player is in control whenever Phobot itself is off: that is the play we learn from.
      boolean playerInControl = this.module == null || !this.module.isToggled();
      if (playerInControl) {
         if (!this.recording) {
            this.recording = true;
            // Deltas from the last session are stale; start the window fresh.
            this.selfSample = null;
         }
         this.recordSelf(player, level, now);
         this.recordOwnHits(player, level);
      } else if (this.recording) {
         this.recording = false;
         this.save();
      }

      this.observePlayers(player, level, now);

      if (this.dirty && now - this.lastSave >= SAVE_INTERVAL_MS) {
         this.save();
      }
   }

   /**
    * Records the player's own habits. This only runs while Phobot is off, so everything here is
    * what the human did, never the bot. Only ticks with an enemy in fight range are sampled.
    */
   private void recordSelf(LocalPlayer player, ClientLevel level, long now) {
      if (ClientAccess.zioMinecraft.screen != null
         || player.isSpectator()
         || player.isDeadOrDying()
         || player.getHealth() <= 0.0F) {
         return;
      }

      String name = player.getGameProfile().name();
      if (name == null || name.isBlank()) {
         return;
      }

      // Friends count here: duelling a friend is still how the player fights.
      Player enemy = this.closestPlayer(player, level, FIGHT_RANGE_SQ, true);
      if (enemy == null) {
         // No fight: nothing here would describe how the player fights.
         this.selfSample = null;
         return;
      }

      PlayerStyle style = this.selfStyle(name);
      style.seen(now);
      style.sample();
      this.dirty = true;

      double distanceSq = player.distanceToSqr(enemy);
      if (this.selfSample == null) {
         this.selfSample = new Sample(
            player.position(), player.getAbsorptionAmount(), player.getHealth(), enemy.hurtTime
         );
         this.selfSample.distanceSq = -1.0;
      }

      this.applyMovement(style, player, this.selfSample, distanceSq);
      this.applyAbsorption(style, player, this.selfSample, true);
      this.applyEnvironment(style, player, level, this.selfSample);
      this.selfSample.moveTo(player.position(), distanceSq);
   }

   /** Attributes damage on us to the attacker, or to the closest enemy when the source is a crystal. */
   private void recordDamage(LocalPlayer player, ClientLevel level) {
      DamageSource source = player.getLastDamageSource();
      Entity attacker = source == null ? null : source.getEntity();
      Player culprit = null;

      if (attacker instanceof Player other && other != player) {
         culprit = other;
      }
      if (culprit == null || culprit.distanceToSqr(player) > OBSERVE_RANGE_SQ) {
         // Only guess from proximity when the human is playing; while the bot is on, its own
         // crystal damage would be blamed on whoever happens to stand next to us.
         if (this.module != null && this.module.isToggled()) {
            return;
         }
         culprit = this.closestEnemy(player, level, 6.0 * 6.0);
      }
      if (culprit == null) {
         return;
      }

      this.getStyle(culprit).hitOnUs(player.distanceTo(culprit));
      this.dirty = true;
   }

   private Player closestEnemy(LocalPlayer player, ClientLevel level, double maxDistanceSq) {
      return this.closestPlayer(player, level, maxDistanceSq, false);
   }

   private Player closestPlayer(
      LocalPlayer player, ClientLevel level, double maxDistanceSq, boolean includeFriends
   ) {
      Player closest = null;
      double closestDistance = maxDistanceSq;

      for (Player other : level.players()) {
         if (other == player || other.getHealth() <= 0.0F || (!includeFriends && this.isFriend(other))) {
            continue;
         }

         double distance = other.distanceToSqr(player);
         if (distance <= closestDistance) {
            closest = other;
            closestDistance = distance;
         }
      }

      return closest;
   }

   private void observePlayers(LocalPlayer player, ClientLevel level, long now) {
      if (this.samples.size() > MAX_SAMPLE_ENTRIES) {
         this.samples.clear();
      }

      for (Player other : level.players()) {
         if (other == player || this.isFriend(other) || other.getHealth() <= 0.0F) {
            continue;
         }

         String name = other.getGameProfile().name();
         if (name == null || name.isBlank()) {
            continue;
         }

         String key = name.toLowerCase(Locale.ROOT);
         Sample sample = this.samples.computeIfAbsent(
            key,
            ignored -> new Sample(other.position(), other.getAbsorptionAmount(), other.getHealth(), other.hurtTime)
         );
         Vec3 position = other.position();
         double distanceSq = player.distanceToSqr(other);

         if (distanceSq > OBSERVE_RANGE_SQ) {
            sample.moveTo(position, distanceSq);
            continue;
         }

         PlayerStyle style = this.getStyle(name);
         style.seen(now);
         style.sample();
         this.dirty = true;

         this.applyMovement(style, other, sample, distanceSq);
         this.applyAbsorption(style, other, sample, false);
         sample.moveTo(position, distanceSq);

         if (distanceSq <= FIGHT_RANGE_SQ) {
            this.applyEnvironment(style, other, level, sample);
         }
      }
   }

   /**
    * Credits a hit to the player only when the nearest enemy in melee reach takes damage, so
    * a duel happening next to us does not inflate the player's own aggression.
    */
   private void recordOwnHits(LocalPlayer player, ClientLevel level) {
      Player nearest = this.closestPlayer(player, level, 6.0 * 6.0, true);

      for (Player other : level.players()) {
         if (other == player || other.distanceToSqr(player) > OBSERVE_RANGE_SQ) {
            continue;
         }

         String name = other.getGameProfile().name();
         if (name == null || name.isBlank()) {
            continue;
         }

         Sample sample = this.samples.computeIfAbsent(
            name.toLowerCase(Locale.ROOT),
            ignored -> new Sample(other.position(), other.getAbsorptionAmount(), other.getHealth(), other.hurtTime)
         );
         int hurtTime = other.hurtTime;
         if (hurtTime > sample.enemyHurtTime && other == nearest && this.self != null) {
            this.self.hitOnUs(player.distanceTo(other));
            this.dirty = true;
         }
         sample.enemyHurtTime = hurtTime;
      }
   }

   private void applyMovement(PlayerStyle style, Player entity, Sample sample, double distanceSq) {
      Vec3 movement = entity.getDeltaMovement();
      double speed = Math.hypot(movement.x, movement.z);
      double travelledSq = entity.position().distanceToSqr(sample.x, sample.y, sample.z);

      if (travelledSq > 36.0) {
         style.pearl();
      }
      if (entity.isSprinting() && speed > 0.08) {
         style.sprint();
      }
      if (!entity.onGround() && movement.y > 0.05) {
         style.jump();
      }
      if (speed < 0.035) {
         style.still();
      } else if (sample.distanceSq > 0.0 && sample.distanceSq <= FIGHT_RANGE_SQ) {
         if (distanceSq < sample.distanceSq - 0.05) {
            style.approach();
         } else if (distanceSq > sample.distanceSq + 0.5) {
            style.retreat();
         }
      }
   }

   /**
    * Counts golden apples from a sudden absorption gain, but not totem pops: those drop health
    * to near zero at the same moment.
    */
   private void applyAbsorption(PlayerStyle style, Player entity, Sample sample, boolean localPlayer) {
      float health = entity.getHealth();
      float absorption = entity.getAbsorptionAmount();

      if (absorption > sample.absorption + 0.5F && health > 4.0F && health >= sample.health - 1.0F) {
         style.gapple();
         if (localPlayer) {
            style.eat(health);
         }
      }

      sample.absorption = absorption;
      sample.health = health;
   }

   private void applyEnvironment(PlayerStyle style, Player entity, ClientLevel level, Sample sample) {
      if (this.ticks - sample.lastHeavyCheck < HEAVY_CHECK_INTERVAL) {
         return;
      }

      sample.lastHeavyCheck = this.ticks;
      BlockPos feet = entity.blockPosition();
      HoleManager holes = ClientContext.holeManager;
      boolean inHole = holes != null && holes.findIntersectingHole(feet) != null;
      if (inHole) {
         style.hole(HEAVY_CHECK_INTERVAL);
      }
      if (!level.isEmptyBlock(feet)) {
         style.burrowSample(HEAVY_CHECK_INTERVAL);
      }
      style.surroundCheck();
      // Only boxing up out in the open counts as trapping; a hole already has four walls.
      if (!inHole && this.blockedSides(level, feet) >= 3) {
         style.surround();
      }
   }

   /** Counts blocked horizontal sides around the feet and head, 0-4. */
   private int blockedSides(ClientLevel level, BlockPos feet) {
      int blocked = 0;
      BlockPos head = feet.above();

      for (Direction direction : Direction.Plane.HORIZONTAL) {
         boolean feetBlocked = !level.isEmptyBlock(feet.relative(direction));
         boolean headBlocked = !level.isEmptyBlock(head.relative(direction));
         if (feetBlocked && headBlocked) {
            blocked++;
         }
      }

      return blocked;
   }

   private PlayerStyle selfStyle(String name) {
      if (this.self == null || !this.self.getName().equalsIgnoreCase(name)) {
         this.self = PlayerStyle.create(name);
      }

      return this.self;
   }

   private boolean isFriend(Player player) {
      SocialRegistry socials = ClientContext.socialRegistry;
      return socials != null && socials.isFriendPlayer(player);
   }

   @EventHandler
   private void onPlayerTotem(PlayerTotemEvent event) {
      if (this.isWorldUnavailable()) {
         return;
      }

      Player player = event.getPlayer();
      LocalPlayer local = ClientAccess.zioMinecraft.player;
      if (player == null || local == null || player == local) {
         return;
      }
      if (player.distanceToSqr(local) > OBSERVE_RANGE_SQ) {
         return;
      }

      PlayerStyle style = this.getStyle(player);
      if (event.getKind() == PlayerTotemEvent.Kind.DEATH) {
         style.death();
      } else {
         style.totemPop();
      }
      this.dirty = true;
   }

   private void ensureLoaded() {
      if (this.loaded) {
         return;
      }
      this.loaded = true;
      this.lastSave = System.currentTimeMillis();
      this.load();
   }

   private Path path() {
      return ConfigurationManager.ROOT_DIRECTORY.resolve(FILE_NAME);
   }

   private void load() {
      Path path = this.path();

      try {
         if (!Files.exists(path)) {
            return;
         }

         JsonElement root = JsonParser.parseString(FileUtils.readUtf8(path));
         if (!root.isJsonObject()) {
            return;
         }

         JsonObject object = root.getAsJsonObject();
         if (object.has("players")) {
            JsonArray players = object.getAsJsonArray("players");
            for (JsonElement entry : players) {
               if (!entry.isJsonObject()) {
                  continue;
               }

               PlayerStyle style = PlayerStyle.fromJson(entry.getAsJsonObject());
               this.styles.put(style.getName().toLowerCase(Locale.ROOT), style);
            }
         }

         if (object.has("self") && object.get("self").isJsonObject()) {
            this.self = PlayerStyle.fromJson(object.getAsJsonObject("self"));
         }
      } catch (Throwable failure) {
         ClientAccess.logger.warn("Could not read Phobot playstyles", failure);
      }
   }

   public void save() {
      if (!this.dirty || (this.styles.isEmpty() && this.self == null)) {
         return;
      }

      this.prune();
      Path path = this.path();
      JsonObject root = new JsonObject();
      JsonArray players = new JsonArray();

      for (PlayerStyle style : this.styles.values()) {
         players.add(style.toJson());
      }

      root.add("players", players);
      if (this.self != null) {
         root.add("self", this.self.toJson());
      }

      try {
         Files.createDirectories(path.getParent());
         FileUtils.writeUtf8(path, ClientAccess.gson.toJson(root));
         this.dirty = false;
         this.lastSave = System.currentTimeMillis();
      } catch (IOException failure) {
         ClientAccess.logger.warn("Could not write Phobot playstyles", failure);
      }
   }

   /** Drops players that were barely seen and are long gone, and caps the file size. */
   private void prune() {
      long now = System.currentTimeMillis();
      this.styles.entrySet().removeIf(entry -> {
         PlayerStyle style = entry.getValue();
         return style.getSamples() < MIN_STALE_SAMPLES && now - style.getLastSeen() > STALE_MS;
      });

      if (this.styles.size() <= MAX_STYLES) {
         return;
      }

      List<PlayerStyle> byRecency = new ArrayList<>(this.styles.values());
      byRecency.sort(Comparator.comparingLong(PlayerStyle::getLastSeen).reversed());
      for (int index = MAX_STYLES; index < byRecency.size(); index++) {
         this.styles.remove(byRecency.get(index).getName().toLowerCase(Locale.ROOT));
      }
   }

   /** Per-player scratch state used to compute deltas between ticks. */
   private static final class Sample {
      private double x;
      private double y;
      private double z;
      private double distanceSq;
      private float absorption;
      private float health;
      private long lastHeavyCheck;
      private int enemyHurtTime;

      private Sample(Vec3 position, float absorption, float health, int hurtTime) {
         this.x = position.x;
         this.y = position.y;
         this.z = position.z;
         this.absorption = absorption;
         this.health = health;
         this.enemyHurtTime = hurtTime;
      }

      private void moveTo(Vec3 position, double distanceSq) {
         this.x = position.x;
         this.y = position.y;
         this.z = position.z;
         this.distanceSq = distanceSq;
      }
   }
}
