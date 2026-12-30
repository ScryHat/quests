# ScryHat Quests

Data-driven delivery quests, branching conversations, overhead markers and a
per-player journal for Minecraft Java 26.2. Install matching `scryhat_quests`
builds on the server and clients. Use Fabric Loader 0.20.1 with Fabric API
0.156.0+26.2, or NeoForge 26.2.0.95. No other gameplay mods are required.
The runtime jars contain no quest content. Server datapack edits use `/reload`.

## Try a delivery

Add `data/example/wr_quests/supplies.json` to an enabled server datapack:

```json
{
  "title": "Workshop supplies",
  "description": "Bring three oak planks to the carpenter.",
  "npc_tag": "example.carpenter",
  "category": "side",
  "objective": {"item": "minecraft:oak_planks", "count": 3},
  "rewards": [{"item": "minecraft:emerald", "count": 1}]
}
```

Run `/reload`, then `/summon minecraft:villager ~ ~ ~2 {Tags:["example.carpenter"]}`.
Right-click with an empty main hand and select **Accept**. Sneak or hold an
item to bypass quests. Use `/journal` to select a Main, Side or Completed
entry. Return with three plain oak planks in the hotbar or main inventory,
select an empty slot and choose **Deliver**. Opening a conversation does not
consume items. Equipment, offhand and modified stacks do not count. Excess
rewards drop at the player.

Each player gets one payout per quest ID per world, not per NPC or party.
Any eligible mob with the matching tag can take the delivery. A tracked
mob within 32 blocks shows `!` for new offers and `?` for ready deliveries.
The server checks every ten ticks. Each symbol independently prioritizes
gold (main) over blue (side). Both can appear together.

## Authoring and migration

The stable ID above is `example:supplies`. Keep `data/<namespace>/wr_quests/<path>.json`,
`wr_dialogues` paths, namespaces and IDs unchanged when migrating. Back up
the world and remove the embedded quest implementation before starting
the standalone mod. Never run two owners of `/journal` or the same saved
data. The overworld `wayward_realms_core:quests` key and UUID history codec
are intentionally unchanged. Removing a definition hides its history;
restoring the same ID restores it. Renaming starts a different quest.
Packet IDs now use `scryhat_quests`, so update both sides together.

Use nonblank `title` and `npc_tag` (up to 128 characters), `description`
(up to 4096), one objective and one to three rewards. Each stack requires a
registered, enabled non-air item and count 1–2304; choose attainable counts
for the item's stack size. `category` defaults to `side`, or use `main`.
Optional `grant_advancements` lists advancement IDs. Successful turn-in
awards remaining criteria for unfinished advancements, including their
vanilla rewards. A hidden story flag can use an advancement with no `display`
and `{"criteria":{"delivered":{"trigger":"minecraft:impossible"}}}`.

For optional dialogue, add `data/example/wr_dialogues/carpenter.json`:

```json
{
  "npc_tag": "example.carpenter",
  "speaker": "Carpenter",
  "branches": [
    {"conditions":{"quest_completed":["example:supplies"]},"text":"The repairs are finished."},
    {"conditions":{"quest_active":["example:supplies"]},"text":"Have you brought the planks?"}
  ],
  "fallback": {"text":"Could you help with a repair?", "offers":["example:supplies"]}
}
```

Use one dialogue per tag and one dialogue tag per mob. The first matching
branch wins, otherwise the unconditional fallback. Only listed `offers` are
newly available, in order; omit them for dialogue alone. Eligible ongoing
turn-ins remain accessible before new offers. Without dialogue, tagged
mobs offer quests directly.

Both branches and quests support `conditions`. All nonempty arrays must pass:
`requires_all`, `requires_any`, `requires_none` check advancement IDs;
`quest_active` and `quest_completed` check every listed quest ID. Quest
conditions must still hold at delivery. For a chain, grant an advancement on
one quest and require it on the next quest and its dialogue branch.

Reload invalidates open actions. On first use after reload the server checks
references, including negative conditions. Invalid definitions are logged
and skipped. Broken or duplicate dialogue blocks direct offers for that tag;
if its tag cannot be read, direct offers are suspended until fixed.

## Integration

Server-thread APIs in `com.scryhat.quests`:

- `Quests.history(player)` returns an immutable ID-to-Boolean snapshot:
  missing = unstarted, `false` = active, `true` = paid.
- `Quests.markers(player, mob)` returns optional offer and delivery categories
  without the tracking range filter.
- `Quests.registerNpcVeto(predicate)` reserves matching entities for another
  interaction. Register once at startup. Predicates also suppress markers and
  invalidate open actions. They should be cheap and side-effect free.
- `QuestJournal.of(player)` provides `journal`, `interact` (static) and `act`
  for server adapters. Opening a page replaces that player's current view;
  use `history` for read-only queries. `QuestJournal.CODEC` reads saved history.
  Both loaders already register commands, interactions and packets.

The standalone client draws its own panels and uses native text markers.
For a custom resource set call `com.scryhat.quests.client.QuestSkin.useNamespace(namespace)`
on the client during setup. Supply GUI sprites `quest/{paper,ribbon,tab,main,side}`
under `assets/<namespace>/textures/gui/sprites/` and `textures/entity/quest_markers.png`
under the same namespace. The latter is a 2×2 atlas: `!` then `?`, main above side.

## Build and test

With JDK 25 installed, run `./gradlew :fabric:build :neoforge:build`
(`gradlew.bat :fabric:build :neoforge:build` on Windows). Use the JAR for
your loader from `fabric/build/libs/` or `neoforge/build/libs/`, not both.

Run `./gradlew :fabric:runGameTest :neoforge:runGameTestServer` for the shared
server scenarios. Test worlds are under each loader's `build/` directory.
Synthetic entries in `common/src/gametest` are not included in runtime jars.

## Releases

Pushes and pull requests run the read-only Java 25 build and server GameTests
for both loaders. Only a push to `main` that passes those checks can call
ScryHat's shared release and catalog workflow.

Quests is unpublished. A root `release.json` is the only release request;
without it, a successful build does not publish anything. Merge the shared
catalog entry first. For an intentional release, update `subprojects.version`
in the root `build.gradle` alongside `release.json`. The workflow does not
inject a version. The manifest must contain exactly three fields:

- `version`: must match the version embedded in both JAR descriptors exactly.
- `channel`: `stable` for `x.y.z`, or `beta` for `x.y.z-beta.N`.
- `changelog`: plain text describing the release.

A version change or tag alone does not request a release.
