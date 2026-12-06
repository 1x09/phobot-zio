# Zio client with the Phobot crystal-PvP port

Fabric 1.21.11 client source with Phobot's crystal-PvP bot integrated into it.

## Layout

| Path | What it is |
| --- | --- |
| `open-zio-main/open-zio/` | Gradle project: client source, resources, build scripts |
| `open-zio-main/open-zio/src/main/java/dev/zio/client/integrations/phobot/` | Phobot port: behaviours, navigation, inventory, playstyle learning |
| `zio-2.4.4-phobot.jar` | Prebuilt mod jar built from this source |
| `Nouveau dossier.rar` | Upstream Phobot 1.20.4 distribution kept as reference (MIT) |

## Build

JDK 25 runs Gradle (Loom 1.18.4) and the Java toolchain is 21.

```sh
cd open-zio-main/open-zio
./gradlew remapJar
```

The jar is written to `build/libs/`.

## Using the bot

- Click GUI is bound to `P`; the module is `Phobot`.
- Phobot fights with AutoCrystal and Aura, feetplaces when it takes damage, eats
  enchanted golden apples by holding use, mines out of its trap after a kill,
  repairs mending gear between fights, and camps or pushes depending on its mode.
- `Rush` skips hole camping and runs straight at the enemy.
- `AutoMend` repairs mending gear with XP bottles while nobody is nearby.
- `.styles` lists what it has learned; `.styles <name>` shows a player's scores.
- It records your own playstyle whenever Phobot is off, and imitates it once it
  has enough data. Styles live in `zio/phobot_styles.json`.

## License

The Phobot portions are MIT licensed; see `NOTICE`. The rest of the client keeps
its original terms.
