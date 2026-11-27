# Stage 3 review

Scope: everything Stage 3 added or changed (tank block, block entity, menu, screen, renderer, storage layer, registry changes,
commands, tests, resources). Method: read all of it against the spec and the lifecycle rules, ran the existing self-tests and a
parser-level compile pass over every file (no Minecraft jars were available, so API signatures were not type-checked here), and
extracted the decision logic that could be tested without Minecraft so it is now tested.

## Weak points found, and what was done

| # | Severity | Finding | Fix |
|---|---|---|---|
| 1 | High (data loss) | `CloneRegistry.load` skipped a record it could not read; the next save then wrote the file without it, deleting that clone for good | Unreadable records are kept as raw data and written back on save; the log names them |
| 2 | Medium | Healing set to 0 (a legal value) made a stored clone flip between STORED and RECOVERING every tick, with a state change and a client update each time | Decision moved into `TankLogic.storedAction` (tested, including a flap simulation); healing off means nothing to start or wait for |
| 3 | Medium | Messages about a tank or clone only reached owners who were online; an offline owner never learned a tank was destroyed or a clone was ready | `Notifier` and a persistent queue (25 per owner), delivered at login |
| 4 | Medium | A tank damaged without neighbour updates (`/fill`, WorldEdit, other mods) stayed half-standing and half-working | `CloneTankBlock.integrity` is checked every 5 s; a broken tank is taken apart through the normal destroyed-tank rules and its item is dropped |
| 5 | Medium | `clone forget` could destroy a clone that was safe in a tank with one typo | Needs `confirm` when a frozen body exists; a lost record now drops its body, tank link and progress |
| 6 | Medium (feel) | Growth and healing stopped whenever the tank's chunk was unloaded | Catch-up on load, capped by `tankOfflineProgressMinutes`; `catchUpIncubation` / `catchUpRecovery` are tested against tick-by-tick results in ~900 combinations |
| 7 | Low | Tank screen: the name and the health label were 3 px apart and could touch | Rows moved; identity (clone id, skin) added as a tooltip on the name |
| 8 | Low | Dead code and stale files: unregistered bubble particle, `TankPart`, 4 unused tank models, 3 unused textures | Removed |
| 9 | Low | `release` used `toLowerCase()` without a locale | `Locale.ROOT` |

## Checked and found sound (no change)
- Store/deploy ordering: the record changes first, the entity is removed last, and `onJoin` refuses a body for a housed clone.
- Duplicate guard, owner checks on every menu button, and the destroyed-tank rules.
- `syncRecord` does not overwrite a housed clone's location; `deploy` rolls the state back if the entity cannot be added.

## Added to prepare for Stage 4
- `CloneMode` (IDLE, FOLLOW) saved with the body, a real FOLLOW goal, `clone mode`, lifecycle state kept in step, resumed on deploy.
- `CloneStorage.storeAtHome` + `clone recall`: the call a Return order and the remote panel will use.
- `CloneBodies.findNear`: safe spot beside the owner for teleport recovery.
- `Notifier`: one way to tell an owner something, online or not.

## Still open (deliberately)
- The tank's clone is drawn without armour or held items (the GUI portrait too); needs equipment synced in the tank's update tag and an armour render pass.
- The Deploy/Recall buttons act on the nearest clone; choosing among several needs the Stage 5 roster.
- `adopt` takes the first unhoused clone; with several, a picker is needed.
- A tank is claimed by the first player to use it if it was placed by a command (owner is unset).

## Second pass (re-checking my own changes and the gameplay flow)

Method: re-read every changed region, traced a player's whole loop (place tank, incubate, deploy, follow, get hurt, recall, heal,
deploy again), audited translation strings (only `%s` and `%%` are valid in Minecraft; argument counts vs placeholders; duplicate
keys), checked that no client-only class is referenced from common code, and forced javac through its flow-analysis phase
(unreported exceptions, missing returns, unassigned variables) after proving with a planted bug that the check works.

| # | Severity | Finding | Fix |
|---|---|---|---|
| 10 | Medium (mine) | The tank forced a client update every 5 s, re-meshing the block on every client for nothing | Forced only on the first tick; later updates only when something changed |
| 11 | Medium | `clone forget` on a clone that was loaded and walking around left a ghost body that would vanish with its items when the chunk reloaded | A loaded body is removed properly (items drop); any living clone now needs `confirm` |
| 12 | Medium (gameplay) | Following clones could not get through closed doors, so they stalled and then teleported | Clones open and close doors |
| 13 | Medium (gameplay) | A following clone has no defence yet and a lost clone is gone for good | Emergency recall: below `emergencyRecallHealthPercent` (default 20) it retreats into its home tank if possible, then heals there |
| 14 | Low | Catch-up ignored nutrient still waiting in the slot | The slot is used up first |
| 15 | Gameplay | Follow/stay needed a command | Right-click with an empty hand toggles it; sneak + right-click opens the inventory |

Checked and clean: translation formats and counts, duplicate keys, client/server separation, flow analysis, the new
transitions against the state table, the duplicate-body guard with the new forget path.

### Gameplay limits that remain (known, not bugs)
- A clone only follows while its chunk is loaded; if you travel far and fast it is left behind, and it does not follow through portals.
  A clone in an unloaded chunk cannot be recalled until the Stage 5 panel can load it (the panel should show it as "unloaded").
- Until Stage 4 combat, a clone cannot fight back; emergency recall is the safety net. With no home tank set, or a full or unloaded one, it does not trigger.
- There are no crafting recipes yet (Stage 7): tanks, samplers and embryos come from the creative tab and the debug commands.

## Build break found by running it, and what it taught

The first real build after the second pass failed: `CloneTankScreen` had two `render(GuiGraphics, int, int, float)` methods (my new one,
plus the one already there). My earlier checks missed it because javac skips the duplicate-member check for a class whose superclass
(here the Minecraft screen class) it cannot resolve, and by default it also stops before attributing method calls. Fixed by merging the
two into one `render` (slot tooltip first, then the identity tooltip).

Added so this kind of mistake is caught without the Minecraft jars: `tools/selftest/check_duplicates.py` and `tools/selftest/check_symbols.py`
(javac forced through attribution and flow, then filtered to errors on our own plain classes). Each was proven against deliberately planted
bugs (duplicate method, missing method, missing field, wrong argument count) before being trusted, and both run in CI.

## Gameplay pass

Requested changes, done: tank screen text re-laid out (hints wrapped in their own box, every label cut to its column, shorter button text,
feed-slot tooltip); prick yourself with the sampler; the tank takes a filled sampler directly (embryos are no longer needed by players, and
cancelling or destroying hands back a sampler); any food works as feed, scaled by how nourishing it is (`TankLogic.foodUnits`, tested);
the clone in the tank is built pixel by pixel while it grows (the vanilla player model's own faces are captured and split into one quad per
skin pixel, `PixelGrid`, tested), and drawn whole once grown; the follow/stay message no longer mentions sneaking.

Why the clone could not be seen in the tank: the server-to-client sync and the renderer registration were checked and are correct, so the
likely cause was that there was no practical way to fill a tank (embryos were not in the creative tab and only came from a debug command).
If a tank that is definitely occupied still shows nothing, that is a rendering bug and needs a look at the game log.
