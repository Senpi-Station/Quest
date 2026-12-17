# Manual test checklist (Paper 26.4)

Automated tests cover the pure logic (`mvn test`). This checklist covers what needs
a running Paper 26.4 server with Vault and an economy provider.

## Setup

1. Start Paper 26.4 with `Quest.jar`, Vault and an economy plugin.
2. Join with an op account and confirm the startup log shows:
   `Hooked into Vault economy provider: ...` and `Reset timezone resolved to ...`.
3. Run `/quest admin info` and `/quest admin backup`.

## Players and persistence

| # | Step | Expected |
|---|---|---|
| 1 | First join (new player) | 7 daily + 5 weekly quests assigned, journal opens with `/quests` |
| 2 | Relog | Same quests, same progress - no reroll |
| 3 | Progress a quest, disconnect, reconnect | Progress restored |
| 4 | Restart the server | All assignments and progress restored |
| 5 | Two players online | Different quest sets, independent progress |
| 6 | Offline admin: `/quest admin info <name>` | Counts and balance shown from DB |

## Cycles

| # | Step | Expected |
|---|---|---|
| 7 | Set `reset.daily-time` to 2 minutes ahead, wait | Exactly 7 new daily quests, old ones expired, history preserved |
| 8 | Same for weekly (`weekly-day`/`weekly-time`) | Exactly 5 new weekly quests |
| 9 | Restart across a reset boundary | No double reset, no skipped reset |
| 10 | Set `reset.timezone` to a zone with DST | Cycle boundaries follow local wall-clock time |
| 11 | GUI while waiting | Time remaining counts down |

## Objectives (one quest of each category, via admin `/quest admin regenerate`)

| # | Action | Expected |
|---|---|---|
| 12 | Break a naturally generated block | Mining progress |
| 13 | Place a block, break it | No mining progress (placed-block guard) |
| 14 | Break blocks in creative mode | No progress |
| 15 | Kill a naturally spawned mob | Combat progress |
| 16 | Kill a spawner mob | No progress by default |
| 17 | Right-click a berry bush / break a fully grown crop | Farming progress |
| 18 | Break an unripe crop | No progress by default |
| 19 | Catch a fish | Fishing progress |
| 20 | Craft an item | Crafting progress |
| 21 | Pick up a dropped item | Gathering progress |
| 22 | Walk ~50 blocks | Exploration distance progress |
| 23 | Teleport 1000 blocks | No distance progress |
| 24 | Enter a new biome / world | Discovery progress (once per biome) |
| 25 | Place blocks | Building progress |

## Completion and rewards

| # | Step | Expected |
|---|---|---|
| 26 | Finish every objective of a quest | "Quest complete" message, money added once, status Completed in GUI |
| 27 | Check economy balance | Exactly the displayed reward was added |
| 28 | Re-trigger events for the finished quest | No double reward, transaction count stays 1 |
| 29 | `/quest admin transactions <player>` | One PAID row with provider response |
| 30 | Stop the server, restart | No automatic repayment |

## Failure paths

| # | Step | Expected |
|---|---|---|
| 31 | Start without Vault | Clear severe log, plugin still loads, rewards fail with a message |
| 32 | Vault without an economy provider | Clear severe log |
| 33 | Make the provider reject a deposit (if supported) | Transaction FAILED, player informed, admin can retry |
| 34 | Simulate a crash window: stop the server after a PROCESSING row exists | On restart it becomes NEEDS_RECONCILIATION, no auto retry |
| 35 | `/quest admin reconcile <id> mark-paid` | Status PAID, history paid, no second deposit |
| 36 | `/quest admin reconcile <id> retry` on a FAILED row | New deposit attempt with the same transaction row |

## Chains

| # | Step | Expected |
|---|---|---|
| 37 | Open Chains, start one | Stage 1 quest appears |
| 38 | Complete stage 1 | Reward paid, stage 2 assigned, no stage skipping |
| 39 | Relog mid-chain | Same stage and quest restored |
| 40 | Finish the final stage | Chain marked completed, no new stage |
| 41 | `continue-across-cycles: false` chain across a weekly reset | Chain restarts at stage 1 |

## GUI and exploits

| # | Step | Expected |
|---|---|---|
| 42 | Click every button | Correct menu opens |
| 43 | Shift-click, number keys, drag, double-click in the GUI | Nothing moves, no item leaves the GUI |
| 44 | Shift-click a GUI item into the player inventory | Cancelled |
| 45 | Close and reopen menus | State correct, no duplicated items |
| 46 | Quests page beyond one page | Prev/next work, tabs switch daily/weekly |
| 47 | Category icon | Filtered list opens |
| 48 | Edit gui.yml title/material, `/quest admin reload` | New look applied |
| 49 | Break gui.yml (invalid material), reload | Reload fails, old GUI kept, exact error message |

## Config validation

| # | Step | Expected |
|---|---|---|
| 50 | Set `daily-count: -1`, reload | Error naming `quests.daily-count`, nothing applied |
| 51 | Set an unknown material in quests.yml, reload | Error naming the template and target |
| 52 | Set `reset.weekly-day: FUNDAY`, reload | Error naming `reset.weekly-day` |
| 53 | Set a negative reward, reload | Error naming the reward range |

## Load

| # | Step | Expected |
|---|---|---|
| 54 | 20+ players breaking blocks/farming simultaneously | No lag spikes, no lost progress, no duplicate rewards |
| 55 | `/quest admin resetall` on a populated server | Completes without blocking the main thread |

## Packaging check

```bash
unzip -l target/Quest.jar | grep -E "plugin.yml|config.yml|quests.yml|gui.yml|messages.yml|chains.yml"
unzip -l target/Quest.jar | grep -E "com/quest/QuestPlugin.class|org/xerial/sqlite"
```
The jar must contain the plugin classes, all five YAML resources and the SQLite
driver - and no `io/papermc` or `net/milkbowl` classes.

## Recent additions

| # | Step | Expected |
|---|---|---|
| 56 | Click a chain in the Chains menu | Stage detail menu opens, each stage shows status and reward |
| 57 | Press "Start / continue chain" in the detail menu | Chain starts (or reconciles), stage 1 quest is assigned |
| 58 | Complete one objective | Action bar shows "objective (x/y)" |
| 59 | Complete a whole quest | Completion title and subtitle appear |
| 60 | Keep an older gui.yml/messages.yml, upgrade the plugin | Server starts; new menus/messages come from bundled defaults |
| 61 | Stop the server while a reward row is PROCESSING, restart | Row becomes NEEDS_RECONCILIATION and is listed by `/quest admin transactions` with no player argument |
| 62 | Set `notifications.actionbar: false` and reload | No action bar messages; the rest still works |
