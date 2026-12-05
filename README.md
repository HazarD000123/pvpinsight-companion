# PvPInsight Companion

A client-side Fabric mod that explains PvPInsight's fights in plain words and pictures.

## Versions

| Jar | Minecraft |
|---|---|
| `mc1.21.8` | 1.21.8 |
| `mc1.21.10` | 1.21.9, 1.21.10 |
| `mc1.21.11` | 1.21.11 |
| `mc26.1` | 26.1.x |
| `mc26.2` | 26.2.x |

PvPInsight 0.1.9-alpha.16.1 is released for 1.21.8 to 1.21.11, 26.1 to 26.1.2 and 26.2.

## How it fits together

| Area | Package |
|---|---|
| Reading one fight, averages, coaching, scaling, reports (no Minecraft code, unit tested) | `logic` |
| Reading PvPInsight's files off the game thread | `data` |
| Drawing kit, pages, setup, search, tour | `ui` |
| Settings | `Settings`, stored in `config/pvpinsight-companion.json` |
| PvPInsight's popup switches | `PreLaunch` |

It reads `config/pvpinsight/insight-sealed-index.jsonl` and, for a fight's timeline, `cwa-m7/*.canonical.json`. It never changes fights. It opens PvPInsight by pressing its menu key and adds its button through Fabric's screen events, so it has no mixins into PvPInsight.

The only PvPInsight file it ever writes is `pvpinsight-gui.properties`, only for popups the player chose to hide, and only before the game starts. PvPInsight reads that file once and saves its own copy over it later.

## Honesty rules

- Players are compared only with their own fights. There is no public benchmark.
- "Better" and "Worse" are shown only when chance is an unlikely reason.
- What was not measured is shown as not measured, never as 0.
- General advice is labelled and kept apart from what the data shows.

## Build

```bash
./gradlew build
```

Jars land in `dist/`. Add `-PgameDir=<instance>` to also test against that instance's real fights.

Fonts: Geist (SIL OFL 1.1). Icons: Lucide (ISC). Licence texts are in the assets.

## Moments and fight cards

`logic/Replay` rebuilds both players' positions per tick from the full fight record; `logic/Moments` picks up to three costly moments (by hearts really lost) and the best run. Moments that cross a teleport are dropped. `logic/FightCard` draws the shareable picture with plain Java, off the game thread; cards are saved in `pvpinsight-companion/`.

## PvPInsight's 3D replay

`replay/PvpReplay` finds PvPInsight's replay classes by shape, since their names are scrambled differently in each release. Unless each piece has exactly one match, the replay extras stay off. `ui/ReplayControls` draws the clean bar, `replay/Panels` hides PvPInsight's panels where Fabric keeps them, and `replay/AimRecorder` keeps the aim of every frame in `pvpinsight-companion/aim` (200 MB at most, oldest removed first). A recording is only used after it matches what the replay shows.
