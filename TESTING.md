# Test checklist

Nothing below has been run yet. The code was written without access to the NeoForge toolchain, so
**no item is verified.** Mark an item only after you have seen it work in a running game.

## Stage 1

| # | Check | Verified (date / client or server) |
|---|---|---|
| 1 | `./gradlew build` succeeds | |
| 2 | `./gradlew runClient` reaches the main menu | |
| 3 | Mod appears in the Mods list as CloneWars, config button opens a screen | |
| 4 | Creative tab "CloneWars" shows 5 entries with correct names and textures (no purple/black) | |
| 5 | Placed machine blocks render correctly; breaking with a pickaxe drops the block itself | |
| 6 | `/clonewars ping` prints both chat messages in singleplayer | |
| 7 | `./gradlew runServer` starts without client-class errors | |
| 8 | `/clonewars ping` works from a client connected to the dedicated server | |
| 9 | `serverconfig/clonewars-server.toml` is generated with all options | |
| 10 | Clone Tank places as a 2 wide x 3 tall x 2 deep multiblock extending +X/+Y/+Z from the clicked block, and refuses to place if any of the 12 cells is blocked | |
| 11 | Breaking any of the 12 parts removes the whole tank and drops exactly one Clone Tank (survival), none in creative | |
| 12 | Tank is about 2.85 blocks tall, glass and fluid are clearly see-through, no horizontal planes or seam lines inside | |
| 12b | Bubbles rise in the fluid (animated texture), visible from outside and from all four sides | |
| 12c | Clone Tank item icon in the inventory and creative tab shows the whole tank (no missing/purple model) | |
| 13 | Sequencer and Fabricator show their front panels on all four sides, metal top and bottom | |

## Stage 2 (nothing here has been run either)

| # | Check | Verified (date / client or server) |
|---|---|---|
| 20 | `/clonewars clone spawn mojang <real username>` spawns a clone wearing that skin | |
| 21 | Same with `elyby <username>` | |
| 22 | `auto <username>` reports which provider answered | |
| 23 | `server <online player>` uses that player's skin (online-mode server), and reports "no custom skin" on an offline server that supplies none | |
| 24 | A slim-model skin shows slim arms, a classic skin shows classic arms, side by side | |
| 25 | Outer layers (jacket, sleeves, hat) render; a legacy 64x32 skin renders with both arms/legs | |
| 26 | `spawn mojang NoSuchPlayerXyz123` still spawns a clone with a default skin and a clear message | |
| 27 | With the network blocked, spawning still works (default skin); a clone with a cached skin keeps it | |
| 28 | Spawning the same username twice makes one lookup (see debug log), not two | |
| 29 | `clone skin <clone> ...` changes only the skin; inventory, armor, held item and health unchanged; failed lookup keeps old skin | |
| 30 | Armor and held items render on the clone | |
| 31 | Right-click own clone opens the inventory; another player is refused; walking away closes it | |
| 32 | Save, quit, reload: clone, name, skin, inventory, equipment, health all intact | |
| 33 | Unload the chunk (walk away), return: still exactly one clone, same inventory | |
| 34 | `maxClonesPerOwner` is enforced (set it to 1 and try a second) | |
| 35 | Kill a clone: inventory and equipment drop once, `clone list` shows it as lost, it does not come back after reload | |
| 36 | `/summon clonewars:clone` is refused (log warning), no ownerless clone appears | |
| 37 | `custom` with a non-allowlisted host, `http://localhost/...` and a private IP are all refused | |
| 38 | Dedicated server starts and a client connects and sees clones with skins, with no client-class errors | |
| 39 | `sh tools/selftest/run.sh` passes (142 checks passed in the authoring sandbox, offline) | |
| 40 | Another player cannot rename (name tag) or open your clone; you can | |
| 41 | `clone refresh` on a clone that spawned during a skin outage gives it the real skin; restart with the outage over does the same automatically | |
| 42 | `clone remove` drops equipment and inventory exactly once and the record shows as lost | |
| 43 | `clone forget` frees a slot; `list` shows the clone as lost | |
| 44 | Duplicate guard: copy a clone's entity data into a second body (for example with a data pack or `/data merge`) and confirm only one stays | |
| 45 | A piston cannot push the tank; TNT next to the tank leaves it intact | |
| 46 | Tab completion for `spawn`/`skin` name suggests online players | |
| 47 | While a skin downloads, the clone shows a matching default (no wrong-arm-width flicker) | |
| 48 | Genetic Sampler: use on another player and on your own clone stores a sample (tooltip shows name and source, item glows); sneak + use in air empties it | |
| 49 | Sampler on a clone you do not own is refused; `allowPlayerSampling=false` blocks player samples | |
| 50 | `clone spawn_template` with a filled sampler spawns a clone with the sampled skin, also with the network blocked | |
| 51 | Right-click a clone holding armor, a sword, a shield: it equips and renders; old item returns to you; sneak + right-click still opens the inventory | |
| 52 | `clone unequip` returns everything to you | |
| 53 | Kill a clone while online: owner gets the loss message. Kill one while the owner is offline: message appears at next login, once | |
| 54 | Skin cache: quit, go offline, rejoin: previously seen skins still show (files in `<game dir>/clonewars/skin-cache`) | |
| 55 | Block the skin service (firewall) and spawn 3+ clones with `mojang`: after 3 failures the provider is paused and answers fast; `auto` moves on to the next provider | |
| 56 | `clone info` shows sensible values; `clone list` shows the state names | |
| 57 | Spawning at a cliff edge or over a void places the clone on the owner's spot instead of in the air | |
| 58 | A saved sample with damaged data (edit the item NBT) loads as an empty sampler instead of crashing | |

## Stage 3 (tank and storage)

**What was actually verified while writing it (in the authoring sandbox, which cannot run Minecraft or Gradle):**
- All Java in `src/main/java` type-checks with zero errors against the real Minecraft 1.21.1 + NeoForge 21.1.264 classes taken from
  your build (`neoforge-21.1.264-merged.jar`), using Brigadier and DataFixerUpper built from their sources and small stand-ins for FML,
  the event bus and authlib. This catches wrong method names/signatures; it does **not** catch runtime behaviour, mixins-free
  registration mistakes, resource-loading problems, rendering glitches or GUI layout problems.
- `sh tools/selftest/run.sh`: 142 skin/state checks and 921 tank checks pass (progress/nutrient/healing maths, health rule, tank phases
  agree with the state machine, every Stage 3 lifecycle path allowed and every forbidden one refused).
- All JSON resources parse. No client-only class is referenced outside `client/` and `CloneWarsClient`.

**Nothing below has been run in a game yet.** Fill in the last column as you go. Start with 51-53, then 61 (the automated duplicate check).

| # | Check | Verified (date / client or server) |
|---|---|---|
| 51 | Game starts with the new registries (block entity, menu, item) and no errors in `latest.log` | |
| 52 | `/clonewars clone embryo elyby <name>` gives an embryo with a tooltip showing the template; the icon renders | |
| 53 | Place the tank, right-click it: the GUI opens, readable, buttons and slot where drawn, no overlap with the inventory | |
| 54 | Right-click the empty tank with the embryo: message, embryo used up, a small clone appears inside and visibly grows | |
| 55 | The clone inside wears the right skin (classic and slim both), floats and turns slowly, is lit, and is visible from every side through the glass | |
| 56 | Save and reload (or restart) while incubating: progress is kept, the clone is still inside, still growing | |
| 57 | At 100% it announces ready; Deploy puts exactly one clone next to the tank, tank empties | |
| 58 | Give the clone items, hurt it, walk next to the empty tank, Recall: it is stored, nothing left in the world, no inventory in your hands | |
| 59 | Stored injured clone: no healing without nutrient (GUI says so); with a golden carrot in the slot it heals; Heal OFF stops it; Deploy below 25% is refused with a reason | |
| 60 | Deploy: its items, equipment, health and name are exactly as before | |
| 61 | **`/clonewars debug cycle 50` while looking at the tank passes** (this is acceptance test 15) | |
| 62 | Save/reload with a stored clone: still stored, deploy works; same after a full game restart | |
| 63 | Another player cannot open the tank, insert an embryo or take the clone (message shown); a second player's own tank works independently | |
| 64 | Two tanks, two clones, different names/skins: independent | |
| 65 | Break the tank while incubating: embryo drops as an item, no clone, slot freed (`clone list`) | |
| 66 | Break the tank holding a stored clone: it climbs out safely, items intact, message shown | |
| 67 | Break the tank in a closed 1-block hole (no room) or set `tankDestroyedPolicy = PRESERVE`: clone kept unhoused, message shown, `clone list` says so; an empty tank offers "Take in unhoused clone" and it works; `clone release` works | |
| 68 | Open the clone's inventory screen, Recall it in the same moment (two players or a quick click): nothing duplicated, nothing lost | |
| 69 | `deathPolicy = RECOVER_AT_TANK`: kill a clone whose Home tank is empty and loaded: it returns with 1 health and no items; the items dropped where it died. With the default policy it is lost | |
| 70 | `/fill` the tank to air while its chunk is unloaded (or edit with a tool), log in: the clone is reported unhoused, not lost | |
| 71 | Dedicated server: starts, a client connects, tank renders and GUI works, no client-class errors | |
| 72 | Tab-navigate the GUI buttons; tooltips show; the GUI is usable at GUI scale 2, 3 and Auto on a small window | |
| 73 | `maxClonesPerOwner` also stops inserting an embryo when you are at the limit | |

## Stage 3 review additions (not run in game yet)

| # | Check | Verified (date / client or server) |
|---|---|---|
| 74 | `sh tools/selftest/run.sh` passes (142 + 944 checks when last run offline) | |
| 75 | Set `tankRecoveryHealthPerSecond` to 0 with an injured stored clone: the tank stays in "stored", no constant updates or flicker | |
| 76 | Incubate, walk far enough to unload the tank's chunk for a few minutes, come back: progress advanced (up to `tankOfflineProgressMinutes`) and, if it finished meanwhile, the ready message appears | |
| 77 | Same with an injured stored clone and nutrient in the tank: health went up while away | |
| 78 | `/fill` one cell of an occupied tank with air using a mode that skips updates (for example `/fill ... air replace` then check): within ~5 seconds the tank is taken apart safely, the clone is released or kept per `tankDestroyedPolicy`, and one Clone Tank item drops | |
| 79 | Tank is destroyed while its owner is offline: at next login the message is shown once | |
| 80 | `clone forget <id>` on a stored clone is refused with the explanation; with `confirm` it is forgotten and the tank shows empty | |
| 81 | Hover the name in the tank screen: clone id and skin identity tooltip; name and health text no longer overlap | |
| 82 | `clone mode <clone> follow`: the clone walks to you and stops close; walk 30+ blocks away: it teleports next to you (when allowed) | |
| 83 | Store a following clone in a tank (Recall), deploy it: it follows again, `clone info` shows mode follow and state autonomous | |
| 84 | `clone recall <clone>` with a loaded, empty home tank within range stores it; with no home / tank full / too far / other dimension each gives its own message | |
| 85 | `clone mode <clone> idle` returns the state to deployed; killing a following clone records it as lost normally | |
| 86 | `tank debug` cycle test still passes, now including the mode in what must not change | |
| 87 | Corrupt the registry on purpose (edit one record in `clonewars_clones.dat` with an NBT editor so it cannot be read), start the world: the log names the record as kept unchanged; save and reload, the record is still in the file | |
| 88 | Right-click your clone with an empty hand: it follows (action-bar hint), again: it stays; sneak + right-click opens the inventory; items still equip | |
| 89 | A following clone walks through a closed wooden door and closes it behind it | |
| 90 | Hurt a following clone below 20% with its home tank loaded, empty and in range: it retreats into the tank, you get the message, the tank heals it, and it can be deployed again once it is above the deploy line | |
| 91 | Same with no home tank, a full tank, or an unloaded one: nothing happens, no log spam (it retries every 5 s) | |
| 92 | `emergencyRecallHealthPercent = 0` turns the retreat off | |
| 93 | `clone forget <id>` on a living clone is refused with an explanation; with `confirm` a loaded one is removed and its items drop, an unloaded one is marked lost | |
| 94 | Watch a tank for a minute: no periodic flicker of the block (updates only when something changes) | |
| 95 | Leave honey in the nutrient slot, unload the tank's chunk while incubating with nutrient required, come back: progress used the slot's nutrient | |
| 96 | `python3 tools/selftest/check_duplicates.py` and `python3 tools/selftest/check_symbols.py` both report nothing | |

## Gameplay pass (tank, sampler, feed, build animation)

| # | Check | Verified (date / client or server) |
|---|---|---|
| 97 | Right-click in the air with an empty sampler: you take a sample of yourself (a little damage; none in creative), the tooltip shows your name; right-click again: refused with "already holding"; sneak + right-click empties it | |
| 98 | Right-click the tank with a filled sampler: it starts growing, the sample is used up (kept in creative), the sampler is empty again | |
| 99 | Watch the tank while it grows: skin pixels appear from the feet up, new ones glowing cyan and sliding in, finished clone matches the walking clone (classic and slim) | |
| 100 | The clone is visible inside the tank when Ready, Stored and Recovering (not just while growing); it floats, bobs and slowly turns | |
| 101 | Cancel growth: you get a filled sampler back. Break a growing tank: a filled sampler drops | |
| 102 | Put bread, an apple, a steak and a golden apple in the feed slot one at a time: each is accepted and the Feed bar rises by different amounts (steak > bread > apple); a non-food, non-tagged item is refused | |
| 103 | Hover the empty feed slot: the explanation tooltip appears | |
| 104 | Tank screen at GUI scale 2, 3 and 4: no text overlaps a button or leaves its box; hints stay inside the box under the portrait; names and numbers stay inside the right column | |
| 105 | Empty tank with an unhoused clone: the button says "Take in clone (N)" and fits | |
| 106 | Right-click a clone with an empty hand: it follows or stays, and the message no longer mentions sneaking | |

## Stage 4: companion AI (nothing here has been run in game yet)

| # | Check | Verified (date / client or server) |
|---|---|---|
| 107 | `sh tools/selftest/run.sh` passes all three suites (142 + 968 + 156 when last run offline) | |
| 108 | `mode follow`: it follows, stops at about 3 blocks, opens and closes doors, and teleports next to you only when far away or stuck, never more than 3 times a minute | |
| 109 | `mode stay` and walk away: it stays; push it away: it walks back; `sit`: it sits down visibly (lowered, legs forward) | |
| 110 | `mode wander`: it strolls within the wander radius, rests between strolls, and does not keep trying a spot it cannot reach | |
| 111 | `guard <clone>` while standing at a spot: it holds that spot, fights what comes near and walks back after | |
| 112 | `waypoint add` at 3 spots, `mode patrol`: it walks them in order and loops; block one waypoint with walls: it skips it and carries on; `waypoint clear` ends the patrol | |
| 113 | `mode pickup`: it collects dropped items within the radius into its own inventory (not yours), skips fresh drops, stops when its inventory is full | |
| 114 | `mode return`: it walks to its home tank and goes in; with no home tank, or the tank full or unreachable, you are told and it follows you | |
| 115 | `mode hunt` / `defend`: it goes after hostile mobs near you / protects you first | |
| 116 | Fighting: a following clone fights a zombie that attacks you or that you attack, and does not attack passive animals, players, other clones, tamed pets, or start fights with creepers/endermen | |
| 117 | A clone keeps one target while two zombies are near (no swapping back and forth), and gives up if a target leads it far from you | |
| 118 | `hold <clone> true`: it stops walking but still hits something that comes into reach; `hold false` resumes the mode | |
| 119 | `cleartarget`: it drops its target and does not pick a new one for about 5 seconds | |
| 120 | `aggression passive`: it never fights and runs; `aggressive`: it goes after hostiles it sees even when following; `assist false`: it only defends itself | |
| 121 | Below the retreat line it stops fighting and runs to you; with a home tank it then retreats into it below the emergency line | |
| 122 | Curiosity: near an animal or flower a following clone stops, crouches (normal sneak pose, visible to other players), points with an arm swing, looks back at you, looks at it again, stands up and carries on | |
| 123 | Curiosity variants: a rare animal (axolotl, fox...) gets the excited version, a zombie a cautious one from a distance, a moving chicken head tracking, and it points a second time if you look elsewhere | |
| 124 | Curiosity never hurts anything (point at a cow: no damage, no knockback), is cut short by damage, a new order or you walking away, and a clone does not stop more often than every ~20 s | |
| 125 | `curious <clone> false` or `curiosityEnabled=false` stops it completely | |
| 126 | Store a clone that is following or guarding, deploy it: it has the same mode, hold state, guard post and waypoints; save and reload does the same | |
| 127 | `clone info` shows mode, what it is doing, hold, stance, assist, curious, guard post, stay spot and waypoint count | |
| 128 | With 10+ clones around, the game stays smooth (curiosity scans once a second per clone, targeting twice a second) | |
