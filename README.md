# Quest

Quest is a production-oriented quest journal for **Paper** servers. Every player
receives their own randomly generated quests: **7 daily** and **5 weekly**, drawn
from bundled templates with randomized objectives, amounts and money rewards.
It also ships multi-stage **quest chains**, an RPG-style inventory GUI, SQLite
persistence, automatic cycle resets and durable Vault reward payments.

- **Target:** Minecraft 26.4 / Paper (`api-version: '26.4'`)
- **Java:** 25
- **Build:** Maven, output `Quest.jar`
- **Storage:** SQLite (bundled JDBC driver)
- **Economy:** existing Vault economy provider

## Features

- 7 daily and 5 weekly quests per player, randomized individually.
- Weighted template selection with difficulty balancing, category caps and
  recent-template avoidance. The same template is never assigned twice in one cycle.
- Deterministic per player + cycle + period (no rerolls on relog; assignments are
  persisted immediately).
- 8 categories: Mining, Combat, Farming, Fishing, Crafting, Gathering, Exploration,
  Building.
- 12 objective types with multiple objectives per quest, optional world conditions
  and group aliases (`ORES`, `LOGS`, `LEAVES`, `MONSTER`, `ANIMAL`).
- Quest chains with stored stage progress, per-stage rewards and optional weekly
  reset (`continue-across-cycles`). Each chain has a stage-by-stage detail menu.
- Automatic money rewards through the server's existing Vault economy, with
  action-bar objective feedback and a completion title (both configurable).
- Durable reward transactions (`PENDING → PROCESSING → PAID/FAILED`), unique per
  quest, with an admin reconciliation flow for crash-ambiguous payments.
- Fully configurable 54-slot journal GUI with paging, tabs, category filters, quest
  details, chain progress, history and statistics. All clicks are cancelled and GUI
  items are identified by persistent data, never display names.
- Daily/weekly resets in the server's configured timezone using `java.time`
  (DST-safe), with cycle ids stored in the database.
- SQLite WAL mode, foreign keys, indexes, sequential migrations and consistent backups.
- Admin commands with tab completion and offline-player support.

## Requirements

- Paper server for Minecraft **26.4**.
- **Java 25** runtime.
- **Vault** plus an actual Vault-compatible economy plugin (EssentialsX Economy,
  CMI, iConomy-style providers, ...). Quest does not ship an economy.
- Maven 3.9+ and JDK 25+ to build.

> Vault is only an *economy bridge*. Quest needs a provider registered behind it;
> without one, rewards cannot be paid and Quest logs a clear error at startup.

## Installation

1. Build `Quest.jar` (see below) or use the packaged jar.
2. Put the Vault plugin and an economy provider in `plugins/`.
3. Put `Quest.jar` in `plugins/`.
4. Start the server once to generate `plugins/Quest/` with default YAML files.
5. Adjust `config.yml`, `quests.yml`, `chains.yml` and `gui.yml`, then run
   `/quest admin reload` (or restart).
6. Players open the journal with `/quests`.

## Building

Verified dependencies (pinned, not guessed):

| Dependency | Coordinates | Scope |
|---|---|---|
| Paper API | `io.papermc.paper:paper-api:26.4.build.71-alpha` | provided |
| Vault API | `com.github.MilkBowl:VaultAPI:1.7` (JitPack) | provided |
| SQLite JDBC | `org.xerial:sqlite-jdbc:3.55.0.0` | shaded |
| JUnit Jupiter | `org.junit.jupiter:junit-jupiter:5.11.4` | test |

The Paper version was verified against
`https://repo.papermc.io/repository/maven-public/io/papermc/paper/paper-api/maven-metadata.xml`
on 2026-12-17; `26.4.build.71-alpha` was the latest 26.4 build. The 26.4 line only
publishes alpha builds so far. Bump `<paper.version>` when a newer 26.4 build appears.

The build machine may run a newer JDK; the pom compiles with `--release 25`, so the
resulting bytecode targets Java 25.

```bash
mvn clean test
mvn package
# -> target/Quest.jar
```

The shaded jar contains only the SQLite JDBC driver; Paper and Vault APIs are not
bundled.

## Configuration files

All files live in `plugins/Quest/` and are validated on startup and reload. An
invalid value aborts startup with the exact YAML path instead of silently using a
default. Missing keys in `gui.yml`/`messages.yml` are filled from the bundled
defaults in memory, so plugin upgrades never break an older config file.
`database.file`, `economy.*` and `gui.refresh-seconds` are read at startup
only; the rest hot-reloads with `/quest admin reload`.

### config.yml

| Key | Meaning |
|---|---|
| `quests.daily-count` / `weekly-count` | Quests per cycle (default 7 / 5) |
| `quests.max-per-category` | Soft/hard category cap per cycle (0 disables) |
| `quests.recent-template-avoidance-days` | Avoid recently completed templates |
| `quests.reward-multiplier` | Multiplies generated money rewards |
| `quests.difficulty-weights` | Weight per difficulty |
| `quests.category-weights` | Weight per category |
| `notifications.actionbar` / `titles` | Objective action bar / quest completion title |
| `reset.timezone` | IANA zone or `auto` (server JVM zone) |
| `reset.daily-time` / `weekly-day` / `weekly-time` | Reset schedule |
| `database.file` | SQLite file name inside the plugin folder |
| `database.backup.*` | Automatic backups (`enabled`, `every-hours`, `keep`) |
| `economy.enabled` / `currency-name` | Vault reward settings |
| `anti-farming.*` | Creative, placed-block, spawner and crop protections |
| `chains.enabled` | Enable quest chains |
| `gui.enabled` / `refresh-seconds` | GUI toggle and refresh interval |
| `logging.debug` | Verbose objective logging |

### quests.yml

Each entry under `templates:` defines a template:

```yaml
templates:
  coal_seams:
    name: "Coal Seams"
    category: MINING
    difficulty: EASY          # EASY, NORMAL, HARD, EPIC
    weight: 12
    periods: [DAILY, WEEKLY]   # optional, defaults to both
    reward: { min: 80, max: 140 }
    objectives:
      - type: MINE_BLOCK
        targets: [COAL_ORE, DEEPSLATE_COAL_ORE]
        amount: { min: 16, max: 32 }
      - type: KILL_ENTITY
        targets: [MONSTER]
        world: world_nether   # optional condition
        amount: 10
```

`amount` is either a number or `{ min, max }`. Targets are canonical names
(materials, entity types, biome keys, world names) or group aliases.

### Objective types

| Type | Counts | Target kind |
|---|---|---|
| `MINE_BLOCK` | Broken blocks (player-placed blocks ignored by default) | Material / `ORES`, `LOGS`, `LEAVES` |
| `KILL_ENTITY` | Player kills (spawner mobs ignored by default) | EntityType / `MONSTER`, `ANIMAL` |
| `HARVEST_CROP` | Harvest events and fully-grown crop breaks | Material |
| `BREED_ANIMAL` | Animals bred by the player | EntityType |
| `COLLECT_FARM_PRODUCT` | Farm items picked up | Material |
| `CATCH_FISH` | Caught fish/treasure items (empty targets = any catch) | Material |
| `CRAFT_ITEM` | Crafted result items | Material |
| `COLLECT_ITEM` | Items picked up | Material |
| `TRAVEL_DISTANCE` | Blocks walked/flown (teleports ignored) | none |
| `DISCOVER_BIOME` | Entering a biome (counted once per biome) | Biome key |
| `VISIT_WORLD` | Entering a world (counted once) | World name |
| `VISIT_LOCATION` | Standing within a radius of a point (counted once) | `world,x,y,z,radius` |
| `PLACE_BLOCK` | Placed blocks | Material |

Anti-exploit defaults: creative-mode actions are ignored, placed blocks cannot be
mined for quest progress, spawner-spawned and spawner-egg mobs do not count, and
crops must be fully grown. Each can be changed under `anti-farming`.

### chains.yml

```yaml
chains:
  miners_journey:
    name: "The Miner's Journey"
    description: "..."
    icon: DIAMOND_PICKAXE
    continue-across-cycles: true   # false resets to stage 1 at the next reset-period boundary
    reset-period: WEEKLY           # DAILY or WEEKLY (only used when not continuing)
    stages:
      - name: "First Steps"
        reward: 150
        objectives:
          - type: MINE_BLOCK
            targets: [COAL_ORE, DEEPSLATE_COAL_ORE]
            amount: 32
```

Players start a chain from the Chains menu. Completing a stage pays its reward and
assigns the next stage; skipped or duplicate stages are impossible because progress
is compared against the stored current stage.

### gui.yml

Controls every menu title, size, border, slot, material, name, lore, page layout,
category icon and sound. Placeholders are documented at the top of the file.
`{objectives}` on its own lore line expands to one line per objective.

## Commands

| Command | Permission | Description |
|---|---|---|
| `/quests` | `quest.use` | Open the journal |
| `/quests daily` / `weekly` / `chains` / `history` / `stats` | `quest.use` | Open a section |
| `/quest admin reload` | `quest.admin.reload` | Validate and reload all YAML |
| `/quest admin info [player]` | `quest.admin.info` | Plugin or player state |
| `/quest admin debug` | `quest.admin.debug` | Toggle debug logging |
| `/quest admin reset <player>` | `quest.admin.reset` | Expire and regenerate a player's timed quests |
| `/quest admin regenerate <player>` | `quest.admin.regenerate` | Delete and regenerate a player's timed quests |
| `/quest admin resetall` | `quest.admin.resetall` | Reset every known player |
| `/quest admin transactions [player]` | `quest.admin.transactions` | Recent reward transactions, or every transaction needing attention when no player is given |
| `/quest admin reconcile <id> [mark-paid\|retry\|mark-failed]` | `quest.admin.reconcile` | Resolve uncertain rewards |
| `/quest admin backup` | `quest.admin.backup` | Write a database backup |

`/quests admin ...` works as an alias for players. Offline players are resolved from
the `players` table (they must have joined once). Tab completion covers subcommands,
online player names, recent transaction ids and reconcile actions.

## Permissions

`quest.use` (default true), `quest.admin` (default op) with children
`quest.admin.reload`, `.info`, `.debug`, `.reset`, `.regenerate`, `.resetall`,
`.transactions`, `.reconcile`, `.backup`.

## Economy and reward reliability

Quest reads balances and deposits rewards through Vault. Each completed quest gets
exactly one row in `reward_transactions` (unique index on `quest_instance_id`), so a
quest can never be paid twice through this path.

Payment flow: persist `PENDING` → persist `PROCESSING` → call Vault → persist `PAID`
(with the provider response) or `FAILED`. If the server crashes after `PROCESSING`
was stored, the row is flagged `NEEDS_RECONCILIATION` on the next start and is **not**
retried automatically. Check the economy plugin's log/balance, then:

```bash
/quest admin transactions <player>
/quest admin reconcile <transaction-id> mark-paid    # money was received
/quest admin reconcile <transaction-id> mark-failed  # not received
/quest admin reconcile <transaction-id> retry        # FAILED rows only
```

Vault cannot guarantee exactly-once delivery across crashes; Quest guarantees at
most one payment per quest and an explicit audit trail for the ambiguous window.

## Database, backups and recovery

- File: `plugins/Quest/quests.db` (SQLite, WAL mode, foreign keys on).
- Schema version tracked in `PRAGMA user_version`; migrations run automatically and
  transactionally at startup. A newer schema than the plugin supports is refused.
- Before any migration, the existing database is copied to `quests.db.pre-v<N>-<time>.bak`
  so a failed upgrade is always recoverable.
- Backups: `plugins/Quest/backups/quests-YYYYMMDD-HHmmss.db`, written after a WAL
  checkpoint on the database thread. Automatic backups follow `database.backup.*`;
  `/quest admin backup` forces one; old files are pruned to `keep`.
- Recovery: stop the server, replace `quests.db` (remove `-wal`/`-shm` files) with a
  backup, start again. Never edit the database while the server runs.

## Performance and safety notes

- All database work runs on one dedicated database thread; results return to the
  main thread before any Bukkit API is touched. Saves are dirty-flagged and batched
  (every 30 s, on quit and on shutdown).
- Objective matching uses a per-player index (`type → target → objectives`), so an
  event does not scan every quest.
- Player caches are dropped on quit; exploration accumulators are cleared.
- GUI clicks, shift-clicks, number keys, drops, double clicks and drags are cancelled.
- SQL uses prepared statements only.

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| "Vault is not installed" | Install Vault. |
| "no economy provider is registered" | Install an economy plugin behind Vault. |
| Plugin disables on startup | A YAML error; the log names the exact file and path. |
| `NEEDS_RECONCILIATION` transactions | A crash during payment; reconcile manually. |
| Quests not resetting | Check `reset.timezone` / times; the log prints the resolved zone. |
| Unknown biome/material at startup | The target does not exist on this server version; edit quests.yml. |
| No quests generated | Not enough distinct eligible templates for the configured counts; the log warns. |

## Compatibility and known limitations

- Built and unit-tested against Paper API `26.4.build.71-alpha` (the only channel
  currently published for 26.4). Live-server verification follows `TESTING.md`.
- Vault rewards are at-most-once with manual reconciliation, not exactly-once.
- Shift-click crafting counts the smallest ingredient stack as the number of crafts
  (the server fires a single event for the batch).
- Travel distance is 3D movement; single movements above 32 blocks (teleports) are ignored.
- World targets use exact world names (`world`, `world_nether`, `world_the_end` by
  default) - adjust them for custom world layouts.
- Biome targets must exist on the server version; invalid ones fail startup with a
  clear error.
- History and statistics menus load asynchronously and open when the query returns.

## Tests

Automated: quest generation (counts, duplicates, determinism, exclusion, balancing),
objective progress and completion, world conditions, snapshots, daily/weekly cycles
including DST, reward transaction state machine, SQLite migrations and repository
round-trips, validation helpers and bundled YAML integrity (`mvn test`).

Manual Paper checklist: see [TESTING.md](TESTING.md).

## Verification on a live Paper 26.4 server

Besides the automated tests, the built jar was exercised on a real Paper 26.4 server
(Vault + EssentialsX economy) with a headless 26.1 client connected through
ViaBackwards:

- Joining assigned exactly 7 daily and 5 weekly quests, persisted in SQLite.
- GUI navigation worked: journal, daily list, quest details, chains, chain details.
- Objective progress persisted for block mining, material group aliases, crop
  harvesting and mob kills.
- A completed quest paid its reward through Vault: transaction `PAID`, history
  `PAID`, quest `REWARDED`, balance updated.
- A two-stage chain started from the GUI, advanced after stage 1 and completed,
  paying both stage rewards.
- A daily reset boundary regenerated the cycle: old quests `EXPIRED`, 7 new
  `ACTIVE`, weekly quests untouched, no duplicate templates.

Caveats: single-player flows only (multi-player load was not stress tested), and
the GUI was verified structurally, not visually.
