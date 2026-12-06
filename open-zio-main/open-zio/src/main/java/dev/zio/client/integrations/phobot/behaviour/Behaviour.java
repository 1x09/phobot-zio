/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Phobot is a port of https://github.com/3arthqu4ke/phobot (MIT) to Zio.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.integrations.phobot.behaviour;

import dev.zio.client.ClientAccess;
import dev.zio.client.integrations.phobot.PhobotBrain;
import dev.zio.client.integrations.phobot.PhobotModule;
import net.minecraft.client.Minecraft;

/**
 * Base class for a {@link PhobotBrain} behaviour.
 *
 * <p>Phobot ordered its behaviours through a priority on its tick listener. Zio's event bus
 * orders listeners the same way (higher priority first), so every behaviour subscribes its own
 * tick handler with its priority.</p>
 */
public abstract class Behaviour implements ClientAccess {
   public static final int PRIORITY_FIRST = 0;
   public static final int PRIORITY_JUMP_DOWN = -1;
   public static final int PRIORITY_TARGET = -2;
   public static final int PRIORITY_DEFEND = -2;
   public static final int PRIORITY_SUICIDE = -3;
   public static final int PRIORITY_GAPPLE = -4;
   public static final int PRIORITY_RUN_AWAY = -5;
   public static final int PRIORITY_ESCAPE = -6;
   public static final int PRIORITY_CHASE = -7;
   public static final int PRIORITY_MEND = -8;
   public static final int PRIORITY_SWORD = -9;
   public static final int PRIORITY_LAST = -10;
   public static final int PRIORITY_ROAM = -12;
   public static final int PRIORITY_ROTATE = 100;

   protected final PhobotBrain brain;
   protected final PhobotModule bot;
   protected final Minecraft mc;
   protected final int priority;

   protected Behaviour(PhobotBrain brain, int priority) {
      this.brain = brain;
      this.bot = brain.getModule();
      this.mc = ClientAccess.zioMinecraft;
      this.priority = priority;
   }

   protected abstract void update();
}
