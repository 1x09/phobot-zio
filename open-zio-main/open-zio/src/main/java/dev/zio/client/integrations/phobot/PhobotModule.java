/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot;

import dev.zio.client.integrations.phobot.learn.PlayerStyle;
import dev.zio.client.managers.ModuleRegistry;
import dev.zio.client.modules.Module;
import dev.zio.client.modules.ModuleCategory;
import dev.zio.client.settings.BooleanSetting;
import dev.zio.client.settings.NumberSetting;
import dev.zio.client.settings.Setting;
import net.minecraft.world.entity.Entity;

/**
 * Configures and turns the crystal-PvP bot on and off.
 *
 * <p>The original Phobot is a PingBypass plugin for Minecraft 1.20.4. This port keeps its
 * behaviour pipeline (a priority ordered list of behaviours ticking every client tick) but
 * drives Zio's own modules and Baritone instead of Phobot's modules and custom pathfinder.</p>
 */
public final class PhobotModule extends Module {
   private final Setting<Integer> buildHeight;
   private final Setting<Double> leaveHealth;
   private final Setting<Boolean> rotate;
   private final Setting<Boolean> duel;
   private final Setting<Boolean> aura;
   private final Setting<Boolean> suicide;
   private final Setting<Boolean> gapple;
   private final Setting<Double> gappleHealth;
   private final Setting<Boolean> rush;
   private final Setting<Boolean> autoMend;
   private final PhobotBrain brain;

   public PhobotModule() {
      super("Phobot", "Turns the Phobot crystal-PvP bot on and off.", ModuleCategory.CLIENT, "bot", "phobot");
      this.buildHeight = this.add(
         new NumberSetting<>("BuildHeight", 57, -64, 320)
      );
      this.leaveHealth = this.add(
         new NumberSetting<>("LeaveHealth", 15.0, 0.0, 20.0)
      );
      this.rotate = this.add(new BooleanSetting("Rotate", true));
      this.duel = this.add(new BooleanSetting("Duel", false));
      this.aura = this.add(new BooleanSetting("Aura", true));
      this.suicide = this.add(new BooleanSetting("Suicide", false));
      this.gapple = this.add(new BooleanSetting("Gapple", true));
      this.gappleHealth = this.add(
         new NumberSetting<>("GappleHealth", 16.0, 0.0, 20.0)
      );
      this.rush = this.add(new BooleanSetting("Rush", false));
      this.autoMend = this.add(new BooleanSetting("AutoMend", true));
      this.brain = new PhobotBrain(this);
   }

   @Override
   public void onEnable() {
      this.brain.start();
   }

   @Override
   public void onDisable() {
      this.brain.stop();
   }

   @Override
   public String getInfo() {
      if (!this.isToggled()) {
         return "watching you";
      }

      Entity target = this.brain.getTarget();
      if (target == null) {
         return this.shouldRush() ? "rushing" : null;
      }

      PlayerStyle style = this.brain.getStyle(target);
      return target.getScoreboardName()
         + " "
         + style.category().label()
         + " "
         + (int)(style.confidence() * 100.0)
         + "%";
   }

   public static void bindReferencedModules(ModuleRegistry registry) {
      PhobotModules.bind(registry);
   }

   public int getBuildHeight() {
      return this.buildHeight.getValue();
   }

   public double getLeaveHealth() {
      return this.leaveHealth.getValue();
   }

   public boolean shouldRotate() {
      return this.rotate.getValue();
   }

   public boolean isDueling() {
      return this.duel.getValue();
   }

   public boolean shouldUseAura() {
      return this.aura.getValue();
   }

   public boolean shouldSuicide() {
      return this.suicide.getValue();
   }

   public boolean shouldUseGapple() {
      return this.gapple.getValue();
   }

   public double getGappleHealth() {
      return this.gappleHealth.getValue();
   }

   /** Rush mode: skip the hole camping and run straight at the enemy. */
   public boolean shouldRush() {
      return this.rush.getValue();
   }

   /** AutoMend: repair mending gear with XP bottles while nobody is around. */
   public boolean shouldAutoMend() {
      return this.autoMend.getValue();
   }

   public PhobotBrain getBrain() {
      return this.brain;
   }
}
