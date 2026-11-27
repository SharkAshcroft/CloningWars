# Architecture notes

## Who owns what

| Concept | Owner of the truth | Lives in |
|---|---|---|
| Clone identity (`cloneId`), owner, name, lifecycle state, last position | `CloneRegistry` (world saved data `clonewars_clones.dat`) | `clone/` |
| The body in the world | `CloneEntity` (a mob, not a player) | `entity/` |
| The body *out of* the world (incubating, ready, stored, recovering, unhoused) | the clone's `CloneRecord.body` (frozen entity NBT) in the same registry | `clone/` |
| Which tank holds a clone | `CloneRecord.tankDim/tankPos`; the tank's block entity only holds a pointer (`occupant`) back | `clone/`, `blockentity/` |
| What a clone looks like | the skin snapshot on the entity (`skinUrl`, `slim`) plus the request it came from (`skinRequest`) | `entity/`, `skin/` |
| A collected sample | `CloneTemplate` item component on the Genetic Sampler | `clone/`, `item/` |

The registry decides; the entity follows. An entity that disagrees with its record is refused when it joins the world
(`CloneManager.onJoin`): no identity or owner, recorded as lost, recorded as having no body (for example stored in a tank),
or a second live body for the same clone id.

## Lifecycle (`CloneState`)

`TEMPLATE -> MANUFACTURING -> INCUBATING -> READY -> DEPLOYED/STORED`, with `DEPLOYED <-> AUTONOMOUS / REMOTE_CONTROLLED`,
`RECALLING -> STORED`, `STORED <-> RECOVERING`, and any state `-> DEAD` (final). Changes go through
`CloneRegistry.transition(id, state)`, which refuses anything the table in `CloneState` does not allow. Stage 3 uses INCUBATING, READY, STORED, RECOVERING and RECALLING. The table is tested in `tools/selftest`.

### Stage 3: how storage works (as built)
The frozen body of a housed clone lives in the **registry record**, not in the tank's block entity. Reasons: one authoritative copy
(nothing to keep in sync, so nothing to duplicate); destroying, unloading or corrupting a tank cannot take the clone with it; and later
stages (remote panel, return commands) can reach a stored clone without its tank's chunk being loaded. The block entity holds the
owner, a pointer to the occupant, nutrient and settings.

- **Store** (`CloneStorage.store`): validate everything -> close any inventory screens on the clone -> freeze the entity -> `DEPLOYED/AUTONOMOUS
  -> RECALLING -> STORED` and write body + tank link into the record -> clear the entity's inventory -> `discard()` the entity -> point the tank
  at the record. A failure before the transitions changes nothing; `onJoin` refuses a body for a STORED clone, so a crash between steps
  cannot leave two.
- **Deploy** (`CloneStorage.deploy`): validate (state, health rule, safe spot, readable body whose id and owner match the record) -> thaw the
  body into an entity (not in the world yet) -> transition to DEPLOYED -> `addFreshEntity`. If that returns false (including the engine's own
  duplicate-UUID refusal) the state is rolled back and the body, tank link and everything else are untouched. Only after success is the body
  dropped from the record and the tank emptied.
- **Embryo**: the item is the finished output of manufacturing. Inserting it creates the record directly in INCUBATING with a freshly built body;
  incubation progress is kept in the record (`incubationTicks`), so it survives losing the tank's block entity. The tank's `TankPhase` is derived
  from the record's state and is never stored separately, so the two cannot disagree (unit-tested).
- **Tank vs registry**: the registry is the authority. `CloneTankBlockEntity.validate` (first tick, then every 5 s) drops a pointer the registry
  does not back and adopts a clone the registry places at this tank. `CloneStorage.reconcile` (login, every 30 s) unhouses clones whose tank
  block is gone while its chunk is loaded.
- **Tank destroyed**: `CloneTankBlock.onRemove` -> `CloneStorage.onTankDestroyed` (rules in README). Never erases a clone.
- **GUI**: the screen only sends `handleInventoryButtonClick`; `CloneTankMenu.clickMenuButton` re-validates ownership, distance and state on the
  server for every press. All numbers shown come from the server through `ContainerData`; the name/skin for the 3D portrait and the in-world
  renderer come from the block entity's update tag.
- Dimension changes keep the entity UUID; `CloneEntity.remove` skips the duplicate-guard cleanup for `CHANGED_DIMENSION`.
- Not yet: moving a stored clone between dimensions, cross-tank transfer without deploying, and any remote (Stage 5) access to stored clones.

## Modes and home (Stage 4 groundwork)

`CloneMode` (IDLE, FOLLOW) is saved in the clone's entity data, so it travels with the frozen body: store a following clone, deploy it
later, and it follows again. `CloneManager.setMode` keeps the lifecycle state in step (DEPLOYED while idle, AUTONOMOUS while acting on
orders); `CloneStorage.deploy` resumes AUTONOMOUS for a clone that had orders. New orders in Stage 4 only need a new `CloneMode`
value, a goal under `entity/ai/`, and (if they move the clone) the same registry transitions.

`CloneStorage.storeAtHome(clone)` is the one call a "Return" order or the remote panel needs to put a loaded clone into its home tank
(tank loaded, empty, same dimension, within `recallDistance`, store rules apply). `CloneEntity.tick` uses it for the emergency retreat (`TankLogic.shouldEmergencyRecall`): a hurt deployed clone calls `storeAtHome` on itself and,
when that works, the tank's normal recovery takes over. Stage 5's remote-controlled state must pause this check while a player is driving the clone.
`CloneBodies.findNear` finds a safe spot next to
the owner for teleport recovery. `Notifier.tell` is the one way to message an owner: online now, otherwise queued until login.

## Threading rules
- Everything touching the world, registry, entities or config runs on the server thread.
- Network work (skins) runs on the `clonewars-skin` pool in `SkinService`. Inputs are snapshotted first (`SkinSettings`,
  `ResolveContext`), and results come back through `server.execute(...)`.
- Client skin downloads run on the same pool and finish through `Minecraft.getInstance().execute(...)`.
- Client-only code lives under `client/` and `CloneWarsClient`; nothing in common code may import `net.minecraft.client`.

## Skin pipeline
`SkinService.resolve` (server thread) -> snapshot -> async `run` -> per provider: cache -> backoff -> `SkinProvider.resolve` ->
cache/backoff update -> result. Every URL passes `UrlValidator`; every response is size-capped. The server never downloads
images except to sanity-check headers for custom/extra sources; the client downloads, validates and caches (memory + disk).

## Extension points
- New skin source: implement `SkinProvider`, register it in `SkinProviders` (or add an entry to `extraSkinServers` with no code).
- New clone data: add it to `CloneEntity` save/load and, if it must survive without a body, to `CloneRecord`.
- New permission model (shared control): replace `CloneEntity.isOwnedBy` and the `CloneEvents.onEntityInteract` check together.


## Companion AI layers (Stage 4)

Decisions are plain Java with no Minecraft types (package `ai`, `ai.curiosity`) and are tested without the game; `entity/ai` only turns those
decisions into movement, looking and attacking.

| Piece | Role |
|---|---|
| `CloneMode`, `Aggression`, `CloneOrders` | What the clone was told: mode, stance, and the positions the orders refer to (guard post, stay spot, wander origin, waypoints). Saved in the entity data, so they travel with the stored body. |
| `CloneBehavior` | The priority table: RETREAT > COMBAT > RETURNING > CURIOSITY > MODE. `CloneEntity.customServerAiStep` recomputes it every 5 ticks; every goal checks it before running. |
| `TargetPolicy` + `CloneTargeting` | Scores candidates, applies the may-attack rules, leash and anti-flapping, never targets players, clones, tamed animals. Runs every 10 ticks. |
| `StuckTracker`, `UnreachableMemory`, `TeleportGovernor` | Shared by the movement goals: give up on a spot that cannot be reached, remember it for 30 s, and cap teleport recovery (gap plus per-minute limit). |
| `CuriosityMachine` + `CuriosityGoal` | A small interruptible state machine for one curious moment (timings, five variants), and the goal that sneaks, looks and swings. `InterestScore`/`InterestMemory` decide what is worth a look. |

Goal order in `CloneEntity.registerGoals` (lower number is more important): float, open doors, retreat, attack, return home, curiosity, pickup,
patrol, guard, follow, stay, wander, look at player, look around. Adding a behaviour means a new `CloneMode` value, a goal that checks
`clone.getMode()` and `clone.getActivity() == MODE`, and (if it needs data) a field in `CloneOrders`.

Stage 5 note: a remote-controlled clone must suppress these goals while a player drives it (add a check next to `isHolding()` in `CloneBehavior`).
