# Warband 1.1.0: PvP bots for scripted SMPs (Fabric, Minecraft 1.21.11)

Server-side mod. Players join with a vanilla client. Needs Fabric Loader 0.18.1+, Fabric API and Java 21.

**Status: this source has not been compiled or run yet.** If the build fails, copy the red error
lines back to Claude to get them fixed.

## Get the .jar

### Option A: GitHub (nothing to install)
1. Unzip this download.
2. On github.com, create a new repository.
3. Choose "uploading an existing file" and drag in everything INSIDE the warband folder, then commit.
4. Check that `.github/workflows/build.yml` is in the repository. Hidden folders are sometimes skipped:
   if it is missing, use "Add file > Create new file", type that path as the name and paste the file's contents.
5. Open the **Actions** tab, pick "Build mod jar" (use "Run workflow" if nothing has started).
6. When it is green, download **warband-jar** at the bottom of the run and unzip it.

### Option B: your own PC
Install JDK 21, then double-click `build-windows.bat` (Mac/Linux: `sh gradlew build`).

The mod is `warband-1.1.0+1.21.11.jar` (not the `-sources` one). Put it and Fabric API in the server's `mods` folder.
Test on a copy of your world first.

## Quick start (op level 2)
    /wb spawn Guard axe hard        spawn a bot where you stand
    /wb bot set Guard behavior aggressive
    /wb mass Soldier 12 soldier     spawn 12
    /wb march follow all YourName
    /wb remove all

Bots start as `defensive`: they only fight back. `/warband` and `/wb` are the same command.
Names: up to 16 letters, digits or `_`. `<bots>` means a bot name, `all`, or `team.NAME`.

## New in 1.1
**Spawning**
- `team massspawn <team> <count> [kit] [difficulty]` spawns bots with pooled names on a team (creates the team if needed).
- `massspawn <count> [kit] [difficulty]` does the same without a team. `spawn random` spawns one pooled name.
- Name pool: `names list/add/remove/reload`, file `config/warband/names.json`.

**Orders**
| Command | What the bots do |
|---|---|
| `mine <bots> area <from> <to>` | clear a box, top layer first, sharing the work |
| `mine <bots> block <logs/iron_ore/...> [count]` | find and mine that block nearby (count is shared, default 64) |
| `collect <bots> [radius]` | pick up dropped items |
| `deposit <bots> <chest pos>` | put loot in a chest (keeps tools, armor, food, potions, arrows) |
| `goto <bots> <pos>` | walk there and hold |
| `wander <bots> [radius]` | stroll around, for ambient villagers or guards |
| `protect <bots> <player>` | follow and fight whoever that player fights or is hit by |
| `battle <bots> <enemy bots>` | two groups of bots fight (both become aggressive) |
| `behavior <bots> <passive/defensive/aggressive>` | change stance |
| `sneak <bots> <true/false>`, `jump`, `swing`, `look <bots> <pos>`, `drop` | acting for scenes |

Mining skips containers and other block entities, unbreakable blocks, fluids and blocks touching lava.
Use the `miner` kit. It breaks real blocks, so try it somewhere safe first.

**Combat settings**
- `combat <bots> <key> <value|default>` and `team combat <team> <key> <value|default>`.
  Keys: useShield, useBow, useGapples, usePotions, useTotems, usePearls, useCobwebs, targetPlayers, targetBots, targetMobs, aggroRange.
- `difficulty gui <name>` edits a difficulty by clicking. Impossible values are now limited to a working range.
- `bot set <bots> deathScript <script>` runs a scene when a bot dies.

**Fixed**
- A hurt bot with nothing to heal with kept dropping its shield and bow.
- Short-reach difficulties could stand too far away to hit.
- Out-of-range difficulty values could stop bots attacking.
- Crossbows stopped firing at mid range; crit jumps could leave sprint stuck off.
- Bots at a cliff searched for a path every tick.
- Marching or following bots could fall asleep and be left behind.
- Skin lookups let two bots take one name; scripts running together shared one position.
- Horn charges could target your own bots; retreat now ignores fights.

## Commands (after /wb)
| Area | Commands |
|---|---|
| Bots | `spawn <name> [kit] [difficulty]`, `mass <prefix> <count> [kit] [difficulty]`, `remove <bots>`, `list`, `tp <bots> <pos>`, `say <bots> <message>` |
| Orders | `attack <bots> <target>`, `stop`, `follow <bots> <player>`, `guard <bots> [pos]`, `retreat <bots>` |
| March | `march follow <bots> <player>`, `march to <bots> <pos>`, `march stop <bots>`, `march formation <column/line/square/wedge/circle>`, `horn <order> <bots>` |
| Patrol | `patrol addpoint <route>`, `patrol start <bots> <route>`, `patrol clear <route>` (routes reset on restart) |
| Per bot | `bot set <bots> <difficulty/behavior/invulnerable/respawn/dropItems/kit/owner/skin> <value>`, `bot home <bots>`, `bot info <bots>` |
| Kits | `kit save <name>`, `kit give <bots> <kit>`, `kit apply <player> <kit>`, `kit delete`, `kit list` |
| Teams | `team create/delete/add/remove/leader/war/peace/list`, `team set <team> <friendlyFire/hostileToAll> <true/false>` |
| Spawners | `spawner create <id>`, `spawner set <id> <kit/difficulty/team/behavior/count/respawnSeconds/activationRange> <value>`, `spawner start/stop/delete/list` |
| Settings | `gui`, `config list/get/set/reload/reset`, `difficulty list/show/create/set` |
| Scripts | `script run/stop/list` |
| Performance | `perf` |

## Goat horns
Blow a horn near bots you spawned, or whose team you lead.

| Horn | Order |
|---|---|
| Ponder | march behind you |
| Sing | halt |
| Seek | follow |
| Feel | guard where they stand |
| Admire | next formation |
| Call | charge (at who you look at, else team enemies) |
| Yearn | return home |
| Dream | disband |

Remap with `/wb config set hornPonder charge` and so on. Vanilla horn cooldown applies.

## Kits
Built in: sword, axe, archer, crossbow, nethpot, soldier, miner. Files are in `config/warband/kits`.
To make one, arrange your own inventory and run `/wb kit save myKit`.

## Scripted scenes
Text files in `config/warband/scripts` (see `example.txt`): one command per line, plus `wait <ticks>`, `loop` and `#` comments.
Scripts run with full server permissions, so only let trusted people edit them.

## Combat
Attack cooldown, crits, sprint resets, strafing, shields, axe against shields, bow/crossbow, golden apples,
food, healing and buff potions, totems, simple mace use, optional pearls and temporary cobwebs.
Not included: crystal, anchor, TNT cart, elytra, wind charge or spear techniques.
Difficulties: easy, medium, hard, expert, perfect (all editable).

## Lag settings (`/wb config set ...`)
| Setting | Default | Lower lag by |
|---|---|---|
| maxBots | 100 | lowering it |
| sleepRange | 128 | lowering it (bots with no real player in range stop AI and physics; 0 = never sleep) |
| thinkInterval | 5 | raising it |
| aiBudgetMs | 5.0 | lowering it (limits target searching only) |
| pathNodesPerTick | 600 | lowering it |
| spawnsPerTick | 2 | lowering it |
| idleTickRate | 4 | raising it (idle bots with nobody within 32 blocks tick less often) |
| skipBotChunkData | true | leaving it on (no chunk data is built for bots) |
| botCollision | true | setting false (bots stop pushing; helps big crowds) |

Each bot is a real server-side player, so it also loads chunks like one. No performance testing has been done, so the speed-ups are unmeasured.
Start with 10-20 bots and watch `/wb perf`. Set `sleepRange 0` for scenes that must play with nobody nearby.

## Good to know
- Bots count toward `max-players`; raise it in server.properties so real players are not blocked.
- Bots can affect sleeping through the night (`playersSleepingPercentage` game rule).
- After a restart, bots return with a fresh copy of their kit, not their old inventory.
- Spawner bots are refilled at most once every `respawnSeconds`.

## Credits
The fake-player technique follows Carpet mod by gnembon (MIT, see LICENSE-carpet.txt).
Gradle wrapper files come from Fabric API (Apache 2.0).
