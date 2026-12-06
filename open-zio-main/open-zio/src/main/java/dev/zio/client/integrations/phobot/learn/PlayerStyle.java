/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot.learn;

import com.google.gson.JsonObject;
import java.util.Locale;

/**
 * What Phobot has learned about one player's habits, and the scores and behaviour hints derived
 * from them.
 *
 * <p>Every counter is collected while the player is within a few chunks of us, so the numbers
 * describe how they play <em>against us</em>: do they push, do they sit in holes, do they run,
 * do they trap, do they eat. The scores are long-run percentages (0-100) and the category is a
 * label derived from them. Behaviours read the hints instead of the raw counters.</p>
 */
public final class PlayerStyle {
   /** Counters are halved once they pass this, so recent fights weigh more than old ones. */
   private static final double MAX_SAMPLES = 120000.0;

   private static final PlayerStyle UNKNOWN = new PlayerStyle("?");

   private final String name;
   private long samples;
   private long holeSamples;
   private long burrowSamples;
   private long approachSamples;
   private long retreatSamples;
   private long stillSamples;
   private long sprintSamples;
   private long jumpSamples;
   private long gappleCount;
   private long hitsOnUs;
   private long totemPops;
   private long deaths;
   private long pearls;
   private long surroundSamples;
   private long surroundChecks;
   private double hitDistanceSum;
   private long hitDistanceCount;
   private double eatHealthSum;
   private long eatHealthCount;
   private long lastSeen;

   private PlayerStyle(String name) {
      this.name = name;
   }

   public static PlayerStyle create(String name) {
      return new PlayerStyle(name);
   }

   public static PlayerStyle unknown() {
      return UNKNOWN;
   }

   public String getName() {
      return this.name;
   }

   public long getSamples() {
      return this.samples;
   }

   public long getLastSeen() {
      return this.lastSeen;
   }

   public void seen(long now) {
      this.lastSeen = now;
   }

   /** One observation tick: the player was alive, close and in our world. */
   public void sample() {
      if (++this.samples > MAX_SAMPLES) {
         this.samples /= 2L;
         this.holeSamples /= 2L;
         this.burrowSamples /= 2L;
         this.approachSamples /= 2L;
         this.retreatSamples /= 2L;
         this.stillSamples /= 2L;
         this.sprintSamples /= 2L;
         this.jumpSamples /= 2L;
         this.gappleCount /= 2L;
         this.hitsOnUs /= 2L;
         this.totemPops /= 2L;
         this.deaths /= 2L;
         this.pearls /= 2L;
         this.surroundSamples /= 2L;
         this.surroundChecks /= 2L;
         this.hitDistanceSum /= 2.0;
         this.hitDistanceCount /= 2L;
         this.eatHealthSum /= 2.0;
         this.eatHealthCount /= 2L;
      }
   }

   public void hole() {
      this.holeSamples++;
   }

   /** Environment is checked every few ticks; weight it so scores stay per-tick fractions. */
   public void hole(int ticks) {
      this.holeSamples += Math.max(1, ticks);
   }

   public void burrowSample() {
      this.burrowSamples++;
   }

   public void burrowSample(int ticks) {
      this.burrowSamples += Math.max(1, ticks);
   }

   public void approach() {
      this.approachSamples++;
   }

   public void retreat() {
      this.retreatSamples++;
   }

   public void still() {
      this.stillSamples++;
   }

   public void sprint() {
      this.sprintSamples++;
   }

   public void jump() {
      this.jumpSamples++;
   }

   public void gapple() {
      this.gappleCount++;
   }

   /** We ate at this health: how low the player lets themselves get before gappling. */
   public void eat(float health) {
      this.eatHealthSum += health;
      this.eatHealthCount++;
   }

   public double preferredEatHealth() {
      if (this.eatHealthCount < 3L) {
         return 16.0;
      }

      return clampBetween(this.eatHealthSum / this.eatHealthCount, 4.0, 20.0);
   }

   public void hitOnUs(double distance) {
      this.hitsOnUs++;
      this.hitDistanceSum += distance;
      this.hitDistanceCount++;
   }

   public void totemPop() {
      this.totemPops++;
   }

   public void death() {
      this.deaths++;
   }

   public void pearl() {
      this.pearls++;
   }

   public void surroundCheck() {
      this.surroundChecks++;
   }

   public void surround() {
      this.surroundSamples++;
   }

   private double percent(long count) {
      return this.samples <= 0L ? 0.0 : clamp(100.0 * count / this.samples);
   }

   /** How often they stay in a hole. */
   public double holeAffinity() {
      return this.percent(this.holeSamples);
   }

   /** How often they stand inside a block (burrowed). */
   public double burrow() {
      return this.percent(this.burrowSamples);
   }

   /** How often they stand still while near us. */
   public double camping() {
      return this.percent(this.stillSamples);
   }

   /** How often they move away while near us. */
   public double kiting() {
      return this.percent(this.retreatSamples);
   }

   /** How often they close the distance and land hits on us. */
   public double aggression() {
      double pushing = this.percent(this.approachSamples);
      double hitting = Math.min(100.0, this.percent(this.hitsOnUs) * 12.0);
      return clamp(pushing * 0.65 + hitting * 0.35);
   }

   /** How quickly they damage us, normalised to 100 at roughly two hits a second. */
   public double pressure() {
      double seconds = Math.max(1.0, this.samples / 20.0);
      double hitsPerSecond = this.hitsOnUs / seconds;
      return clamp(Math.min(100.0, hitsPerSecond * 50.0));
   }

   /** Sprinting, jumping and pearling. */
   public double mobility() {
      double pearlScore = Math.min(100.0, this.pearls * 20.0);
      return clamp(this.percent(this.sprintSamples) * 0.6
         + this.percent(this.jumpSamples) * 0.25
         + pearlScore * 0.15);
   }

   /** Totems and golden apples: how hard they are to actually kill. */
   public double tankiness() {
      double seconds = Math.max(1.0, this.samples / 20.0);
      double gappleRate = this.gappleCount / seconds;
      return clamp(Math.min(100.0, this.totemPops * 10.0) * 0.6
         + Math.min(100.0, gappleRate * 150.0) * 0.4);
   }

   /** How often they box themselves in while fighting. */
   public double trapping() {
      return this.surroundChecks <= 0L ? 0.0 : clamp(100.0 * this.surroundSamples / this.surroundChecks);
   }

   /** 0-1: how much of the label and hints can be trusted yet. */
   public double confidence() {
      return Math.min(1.0, this.samples / 600.0);
   }

   public double preferredRange() {
      if (this.hitDistanceCount < 5L) {
         return 4.0;
      }

      return clampBetween(this.hitDistanceSum / this.hitDistanceCount, 2.0, 10.0);
   }

   public Category category() {
      if (this.confidence() < 0.25) {
         return Category.UNKNOWN;
      }
      if (this.trapping() >= 35.0) {
         return Category.TRAPPER;
      }
      if (this.burrow() >= 30.0) {
         return Category.BURROWER;
      }
      if (this.holeAffinity() >= 55.0) {
         if (this.kiting() >= 45.0) {
            return Category.TUNNEL_RAT;
         }
         return this.aggression() >= 45.0 ? Category.HOLE_FIGHTER : Category.HOLE_CAMPER;
      }
      if (this.kiting() >= 50.0) {
         return Category.KITER;
      }
      if (this.mobility() >= 55.0 && this.aggression() >= 50.0) {
         return Category.AGGRO_PUSHER;
      }
      if (this.camping() >= 55.0 && this.aggression() < 35.0) {
         return Category.SITTER;
      }
      if (this.tankiness() >= 60.0 && this.aggression() < 40.0) {
         return Category.TANK;
      }
      return Category.BALANCED;
   }

   /** They will not come to us: we have to go into their hole and dig them out. */
   public boolean campsHoles() {
      Category category = this.category();
      return category == Category.HOLE_CAMPER
         || category == Category.TUNNEL_RAT
         || category == Category.SITTER
         || category == Category.TANK
         || this.holeAffinity() >= 55.0;
   }

   /** They walk at us, so sitting in a hole and letting them arrive is the better play. */
   public boolean willPush() {
      Category category = this.category();
      return this.aggression() >= 50.0
         || category == Category.AGGRO_PUSHER
         || category == Category.HOLE_FIGHTER;
   }

   /** They run, so we should lead the target instead of aiming at where they are. */
   public boolean runsAway() {
      Category category = this.category();
      return category == Category.KITER
         || category == Category.TUNNEL_RAT
         || this.kiting() >= 50.0;
   }

   /** They burrow or sit in holes, so mining their feet is the way to force them out. */
   public boolean mineFeet() {
      return this.burrow() >= 20.0 || this.holeAffinity() >= 65.0;
   }

   /** They hit hard and fast, so eat earlier and hold position longer. */
   public boolean appliesPressure() {
      return this.pressure() >= 45.0 || this.category() == Category.AGGRO_PUSHER;
   }

   /** Multiplier for how long the bot holds still under fire. */
   public double holdMultiplier() {
      return 0.85 + this.aggression() / 100.0 * 0.8;
   }

   public JsonObject toJson() {
      JsonObject object = new JsonObject();
      object.addProperty("name", this.name);
      object.addProperty("samples", this.samples);
      object.addProperty("hole", this.holeSamples);
      object.addProperty("burrow", this.burrowSamples);
      object.addProperty("approach", this.approachSamples);
      object.addProperty("retreat", this.retreatSamples);
      object.addProperty("still", this.stillSamples);
      object.addProperty("sprint", this.sprintSamples);
      object.addProperty("jump", this.jumpSamples);
      object.addProperty("gapple", this.gappleCount);
      object.addProperty("hits", this.hitsOnUs);
      object.addProperty("pops", this.totemPops);
      object.addProperty("deaths", this.deaths);
      object.addProperty("pearls", this.pearls);
      object.addProperty("surround", this.surroundSamples);
      object.addProperty("surroundChecks", this.surroundChecks);
      object.addProperty("hitDistanceSum", this.hitDistanceSum);
      object.addProperty("hitDistanceCount", this.hitDistanceCount);
      object.addProperty("eatHealthSum", this.eatHealthSum);
      object.addProperty("eatHealthCount", this.eatHealthCount);
      object.addProperty("lastSeen", this.lastSeen);
      return object;
   }

   public static PlayerStyle fromJson(JsonObject object) {
      String name = object.has("name") ? object.get("name").getAsString() : "?";
      PlayerStyle style = new PlayerStyle(name);
      style.samples = getLong(object, "samples");
      style.holeSamples = getLong(object, "hole");
      style.burrowSamples = getLong(object, "burrow");
      style.approachSamples = getLong(object, "approach");
      style.retreatSamples = getLong(object, "retreat");
      style.stillSamples = getLong(object, "still");
      style.sprintSamples = getLong(object, "sprint");
      style.jumpSamples = getLong(object, "jump");
      style.gappleCount = getLong(object, "gapple");
      style.hitsOnUs = getLong(object, "hits");
      style.totemPops = getLong(object, "pops");
      style.deaths = getLong(object, "deaths");
      style.pearls = getLong(object, "pearls");
      style.surroundSamples = getLong(object, "surround");
      style.surroundChecks = getLong(object, "surroundChecks");
      style.hitDistanceSum = object.has("hitDistanceSum") ? object.get("hitDistanceSum").getAsDouble() : 0.0;
      style.hitDistanceCount = getLong(object, "hitDistanceCount");
      style.eatHealthSum = object.has("eatHealthSum") ? object.get("eatHealthSum").getAsDouble() : 0.0;
      style.eatHealthCount = getLong(object, "eatHealthCount");
      style.lastSeen = getLong(object, "lastSeen");
      return style;
   }

   private static long getLong(JsonObject object, String key) {
      return object.has(key) ? object.get(key).getAsLong() : 0L;
   }

   private static double clamp(double value) {
      return clampBetween(value, 0.0, 100.0);
   }

   private static double clampBetween(double value, double minimum, double maximum) {
      return Math.max(minimum, Math.min(maximum, value));
   }

   @Override
   public String toString() {
      return String.format(
         Locale.ROOT,
         "%s [%s %d%%] aggr %.0f hole %.0f kite %.0f mob %.0f tank %.0f dps %.0f",
         this.name,
         this.category().label(),
         (int)(this.confidence() * 100.0),
         this.aggression(),
         this.holeAffinity(),
         this.kiting(),
         this.mobility(),
         this.tankiness(),
         this.pressure()
      );
   }

   public enum Category {
      UNKNOWN("Unknown"),
      BALANCED("Balanced"),
      HOLE_CAMPER("Hole camper"),
      HOLE_FIGHTER("Hole fighter"),
      TUNNEL_RAT("Tunnel rat"),
      AGGRO_PUSHER("Aggro pusher"),
      KITER("Kiter"),
      SITTER("Sitter"),
      BURROWER("Burrower"),
      TRAPPER("Trapper"),
      TANK("Tank");

      private final String label;

      Category(String label) {
         this.label = label;
      }

      public String label() {
         return this.label;
      }
   }
}
