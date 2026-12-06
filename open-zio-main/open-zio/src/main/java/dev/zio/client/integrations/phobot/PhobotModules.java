/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot;

import dev.zio.client.managers.ModuleRegistry;
import dev.zio.client.modules.Module;
import dev.zio.client.modules.combat.AutoCrystalModule;
import dev.zio.client.modules.combat.AuraModule;
import dev.zio.client.modules.combat.AutoExpModule;
import dev.zio.client.modules.combat.FeetPlaceModule;
import dev.zio.client.modules.combat.SelfTrapModule;
import dev.zio.client.modules.player.AutoEatModule;
import dev.zio.client.modules.player.SpeedMineModule;

/**
 * Modules Phobot actively makes use of.
 *
 * <p>Zio replaces Phobot's own KillAura, AutoCrystal, AutoTrap, SelfTrap and AutoEat modules
 * with its own implementations, so the bot only orchestrates them.</p>
 */
public final class PhobotModules {
   private static AutoCrystalModule autoCrystal;
   private static AuraModule aura;
   private static SelfTrapModule selfTrap;
   private static AutoEatModule autoEat;
   private static FeetPlaceModule feetPlace;
   private static SpeedMineModule speedMine;
   private static AutoExpModule autoExp;

   private PhobotModules() {
   }

   @SuppressWarnings("deprecation")
   public static void bind(ModuleRegistry registry) {
      autoCrystal = (AutoCrystalModule)registry.getModule(AutoCrystalModule.class);
      aura = (AuraModule)registry.getModule(AuraModule.class);
      selfTrap = (SelfTrapModule)registry.getModule(SelfTrapModule.class);
      autoEat = (AutoEatModule)registry.getModule(AutoEatModule.class);
      feetPlace = (FeetPlaceModule)registry.getModule(FeetPlaceModule.class);
      speedMine = (SpeedMineModule)registry.getModule(SpeedMineModule.class);
      autoExp = (AutoExpModule)registry.getModule(AutoExpModule.class);
   }

   public static boolean isReady() {
      return autoCrystal != null
         && aura != null
         && selfTrap != null
         && autoEat != null;
   }

   public static AutoCrystalModule autoCrystal() {
      return autoCrystal;
   }

   public static AuraModule aura() {
      return aura;
   }

   public static SelfTrapModule selfTrap() {
      return selfTrap;
   }

   public static AutoEatModule autoEat() {
      return autoEat;
   }

   public static FeetPlaceModule feetPlace() {
      return feetPlace;
   }

   public static SpeedMineModule speedMine() {
      return speedMine;
   }

   public static AutoExpModule autoExp() {
      return autoExp;
   }

   public static void setToggled(Module module, boolean toggled) {
      if (module != null) {
         module.setToggled(toggled);
      }
   }
}
