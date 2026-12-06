/*
 * ─────────────────────────────────────────────
 * Licensed under the MIT License.
 *
 * Zio is not affiliated with or endorsed by Mio.
 * Provided "as is", without warranty of any kind.
 * ─────────────────────────────────────────────
 */

package dev.zio.client.commands;

import dev.zio.client.ClientContext;
import dev.zio.client.integrations.phobot.PhobotModule;
import dev.zio.client.integrations.phobot.learn.PlayerStyle;
import dev.zio.client.integrations.phobot.learn.PlaystyleTracker;
import dev.zio.client.utils.chat.ChatUtils;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.Collection;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Shows what Phobot has learned about the players it has fought.
 */
public final class PhobotstylesCommand extends Command {
   private static final int SUMMARY_LIMIT = 12;

   public PhobotstylesCommand() {
      super("phobotstyles");
      this.setAliases("styles", "playstyles");
   }

   @Override
   public void exec(LiteralArgumentBuilder root) {
      RequiredArgumentBuilder nameBuilder = Command.argument("name", StringArgumentType.greedyString());
      nameBuilder.executes(commandContext -> {
         String name = (String)commandContext.getArgument("name", String.class);
         this.printStyle(name);
         return 1;
      });
      root.then(nameBuilder);
      root.executes(commandContext -> {
         this.printSummary();
         return 1;
      });
   }

   private PlaystyleTracker tracker() {
      PhobotModule module = ClientContext.getModule(PhobotModule.class);
      return module == null ? null : module.getBrain().getPlaystyles();
   }

   private void printSummary() {
      PlaystyleTracker tracker = this.tracker();
      if (tracker == null) {
         this.print(Component.literal("Phobot is not loaded.").withStyle(ChatFormatting.RED));
         return;
      }

      this.print(Component.literal(tracker.isRecording()
         ? "Learning: watching your fights now (Phobot is off)."
         : "Learning paused: switch Phobot off to teach it your style.")
         .withStyle(tracker.isRecording() ? ChatFormatting.GREEN : ChatFormatting.GRAY));

      PlayerStyle own = tracker.getSelfStyle();
      boolean hasOwn = own.getSamples() > 0L;
      if (hasOwn) {
         this.print(Component.literal("Your style (learned while Phobot is off): " + own.getName()
            + "  " + own.category().label()).withStyle(ChatFormatting.AQUA));
         this.print(Component.literal(String.format(
            Locale.ROOT,
            "confidence %d%%   range %.1f   eats at %.0f   aggr %.0f   hole %.0f",
            (int)(own.confidence() * 100.0),
            own.preferredRange(),
            own.preferredEatHealth(),
            own.aggression(),
            own.holeAffinity()
         )).withStyle(ChatFormatting.GRAY));
      }

      Collection<PlayerStyle> styles = tracker.getStyles();
      if (styles.isEmpty()) {
         this.print(Component.literal(hasOwn
            ? "No other players learned yet."
            : "Nothing learned yet. Play normally with Phobot off and it will pick up your style.")
            .withStyle(ChatFormatting.GRAY));
         return;
      }

      this.print(Component.literal("Learned playstyles:").withStyle(ChatFormatting.GOLD));
      int shown = 0;

      for (PlayerStyle style : styles) {
         if (shown++ >= SUMMARY_LIMIT) {
            break;
         }

         MutableComponent line = Component.literal(style.getName() + " ")
            .withStyle(ChatFormatting.WHITE)
            .append(Component.literal(style.category().label()).withStyle(ChatFormatting.AQUA))
            .append(Component.literal(String.format(
               Locale.ROOT,
               "  %d%%  aggr %.0f  hole %.0f  kite %.0f",
               (int)(style.confidence() * 100.0),
               style.aggression(),
               style.holeAffinity(),
               style.kiting()
            )).withStyle(ChatFormatting.GRAY));
         this.print(line);
      }
   }

   private void printStyle(String name) {
      PlaystyleTracker tracker = this.tracker();
      if (tracker == null) {
         this.print(Component.literal("Phobot is not loaded.").withStyle(ChatFormatting.RED));
         return;
      }

      PlayerStyle style = tracker.findStyle(name);
      if (style == null) {
         this.print(Component.literal("Nothing learned about " + name + " yet.")
            .withStyle(ChatFormatting.GRAY));
         return;
      }

      this.print(Component.literal(style.getName() + "  " + style.category().label())
         .withStyle(ChatFormatting.GOLD));
      this.print(Component.literal(String.format(
         Locale.ROOT,
         "confidence %d%%   samples %d",
         (int)(style.confidence() * 100.0),
         style.getSamples()
      )).withStyle(ChatFormatting.GRAY));
      this.print(Component.literal(String.format(
         Locale.ROOT,
         "aggression %.0f   hole %.0f   camping %.0f   kiting %.0f",
         style.aggression(),
         style.holeAffinity(),
         style.camping(),
         style.kiting()
      )).withStyle(ChatFormatting.GRAY));
      this.print(Component.literal(String.format(
         Locale.ROOT,
         "mobility %.0f   tank %.0f   pressure %.0f   trap %.0f   burrow %.0f",
         style.mobility(),
         style.tankiness(),
         style.pressure(),
         style.trapping(),
         style.burrow()
      )).withStyle(ChatFormatting.GRAY));
      this.print(Component.literal(String.format(
         Locale.ROOT,
         "range %.1f   pushes %s   camps %s   runs %s",
         style.preferredRange(),
         style.willPush() ? "yes" : "no",
         style.campsHoles() ? "yes" : "no",
         style.runsAway() ? "yes" : "no"
      )).withStyle(ChatFormatting.GRAY));
   }

   private void print(Component component) {
      ChatUtils.printChat(component, ChatUtils.objectSignature(this));
   }
}
