# CloneWars

NeoForge 1.21.1 / Java 21 mod: manufacture persistent player clones in a laboratory, house them in
tanks, command them as companions, and operate them through a remote-control panel.

Built on the official NeoForge MDK template (MIT, see `TEMPLATE_LICENSE.txt`). The six reference mods
are design inspiration only; no code, models or textures are copied from them.

## Status

| Stage | Scope | State |
|---|---|---|
| 1 | Buildable foundation: registries, server config, networking, command, resources | Built and launched by the author; checklist in `TESTING.md` not yet completed |
| 2 | Clone entity, skin providers, identity, owner, basic inventory, persistence | Built and launched (spawn with an Ely.by skin and the death notice were seen in the run log); checklist not completed |
| 3 | Tank, block entity, GUI, incubation, storage, recovery, deploy, recall (reviewed and hardened, see `REVIEW-STAGE3.md`) | **Written; the review changes below are unit-tested but have not been compiled against Minecraft or run in game** (see `TESTING.md`) |
| 4 | Companion AI: modes, orders, combat, retreat, curiosity | **Written; the decision logic is unit-tested, the game code is not yet compiled or run** (see `TESTING.md`) |
| 5 | Remote control: roster panel, taking over a clone (camera, movement, attacks, bow, doors) | **Written; not yet compiled against Minecraft or run in game** |
| 6 | Laboratory: the **control panel** and the redesigned tank screen. The DNA Sequencer and Clone Fabricator were removed; recipes for the four items are done (see Recipes) | **In progress**; not yet compiled or run in game |
| 7 | Release validation | Not started |

The DNA Sequencer and Clone Fabricator blocks were removed (they did nothing), and with them the `manufacturingTicks` and `sequencingTicks` config options. The earlier plan had a combat-and-squads stage; it was dropped, and the later stages were renumbered.

## Requirements

- JDK 21
- Internet access on first build (Gradle, NeoForge, Minecraft and Parchment mappings are downloaded)

## Build and run

```
chmod +x gradlew          # Linux/macOS only
./gradlew build           # jar in build/libs/
./gradlew runClient       # development client
./gradlew runServer       # dedicated server (accept the EULA in run/eula.txt first)
```

Versions are pinned in `gradle.properties` (NeoForge 21.1.264, Parchment 2024.11.17) and `build.gradle`
(ModDevGradle 2.0.148). Gradle wrapper 9.2.1.

## Project layout (`com.clonewars.streamend`)

| Package | Purpose |
|---|---|
| root | `CloneWars` (common entry), `CloneWarsClient` (client-only entry) |
| `registry` | Blocks, block entities, items, menus, tags, creative tab, entity types |
| `entity` | `CloneEntity` |
| `clone` | `CloneRegistry` (saved data), `CloneManager` (spawn, join checks, death), events |
| `clone.storage` | `CloneStorage` (insert embryo, store, deploy, adopt, destroyed-tank rules, reconcile), `CloneBodies` (freeze/thaw, safe spots) |
| `blockentity` | `CloneTankBlockEntity` (tick logic, validation, client sync) |
| `menu` | `CloneTankMenu` (server-validated buttons), `TankButton` |
| `tank` | `TankLogic` (pure maths, unit-tested), `TankPhase` |
| `skin` | Providers, validator, safe HTTP, cache, `SkinService` |
| `client` | Skin download/cache, renderers, tank screen (client only) |
| `config` | `ServerConfig` (clonewars-server.toml), `DeathPolicy` |
| `network` | Payloads, handlers, registration, per-player validation state |
| `command` | Brigadier commands |

Later stages add `ai` and the remote-control packages.

## Commands

All commands need permission level 2 for now (they are also the Stage 2 test tools).

| Command | Effect |
|---|---|
| `/clonewars ping` | Network self-test (server -> client -> server, validated). |
| `/clonewars clone spawn <provider> <name or url>` | Spawns a clone beside you with that skin. Never blocked by a failed lookup: you get a default skin and a message. Counts against `maxClonesPerOwner`. |
| `/clonewars clone spawn_template` | Spawns a clone from the sample on the Genetic Sampler in your main hand. The sample carries a skin snapshot, so no lookup (and no outage) is involved. |
| `/clonewars clone list` | Lists your clones from the registry (name, short id, lifecycle state, skin identity), and which tank each stored one is in. |
| `/clonewars clone embryo <provider> <name or url>` | Gives you a Clone Embryo for that skin. A failed skin lookup still gives you an embryo; the clone retries the skin once deployed. |
| `/clonewars clone embryo_from_sampler` | Gives you an embryo from the sample on the Genetic Sampler in your main hand (the sampler keeps its sample). |
| `/clonewars clone release <id prefix>` | Rescue: brings one of your stored or unhoused clones out next to you, ignoring the minimum-health rule. Use it if a tank is gone. |
| `/clonewars debug cycle <1-50>` | **Self-test.** Look at your tank, run it: stores and deploys the clone in it N times and checks, every time, that exactly one body exists, the registry and tank agree, and health/equipment/inventory/name/skin/owner did not change. Reports Passed or the first failure. |
| `/clonewars clone info <clone>` | Shows id, owner, state, health, location, skin identity, original skin request, and whether a custom texture is loaded. |
| `/clonewars clone mode <clone> <mode>` | Sets what the clone does on its own: `idle`, `follow`, `stay`, `sit`, `wander`, `guard`, `defend`, `patrol`, `hunt`, `pickup`, `return` (see below). The mode is saved with the clone, so a stored clone resumes it when deployed. |
| `/clonewars clone recall <clone>` | Sends a loaded clone of yours into its home tank from wherever it is (same dimension, within `recallDistance` of the tank, tank loaded and empty). |
| `/clonewars clone unequip <clone>` | Hands all of a clone's worn and held equipment to you (stopgap until the equipment screen). |
| `/clonewars clone skin <clone> <provider> <name or url>` | Changes a clone's skin only. Identity, inventory, equipment and health are untouched; on failure it keeps its current skin. |
| `/clonewars clone refresh <clone>` | Looks the skin up again from what was originally requested (for a changed skin, or one that failed at spawn). A failed refresh keeps the current skin. A clone that spawned with a default skin also retries once automatically each time it loads. |
| `/clonewars clone remove <clone>` | Drops the clone's equipment and inventory, records it as lost, and removes it. |
| `/clonewars clone forget <id prefix> [confirm]` | Marks a registry record as lost when its clone is gone for good (frees the owner's slot). Needs 6+ characters of the id from `clone list`. If that clone's body still exists in an unloaded chunk it is discarded when the chunk loads, and its items do not drop. |

Providers: `auto`, `mojang` (aliases official, minecraft), `elyby` (ely.by), `server` (aternos), `custom` (url), plus any id you
define in `extraSkinServers`. For `custom`, add ` slim` after the URL for the slim model.
### Using clones without commands
- **Genetic Sampler** (creative tab for now): use it on another player or on one of your own clones to take a sample; sneak + use in
  the air empties it. A sample holds only a public name, a provider and a skin snapshot (`allowPlayerSampling` turns player sampling off).
- **Right-click your clone with an empty hand** to make it follow you, or to make it stay put again. **Sneak + right-click** opens its inventory.
- **Right-click your clone** with an armor piece, sword, tool, bow, crossbow, trident or shield to equip it (what was there comes back to you).
  With anything else, or sneaking, it opens the 27-slot inventory. Other players are refused.
- If a clone dies, you get a message with where and why, or at your next login if you were offline.

## The clone tank

Craft it (iron, glass, a water bucket and a diamond; see **Recipes**) or take it from the creative tab. It is a 2 x 3 x 2 multiblock; place it, and you
are its owner. Only the owner can use it (a tank placed by a command is claimed by the first player to use it).

**The control panel.** You cannot use the tank directly (right-clicking it only tells you so). Place a **Control Panel** next to it, on any
side, and use that instead. The panel is two blocks tall: a console below and a **monitor** above that shows the clone in the tank (name, whether
it is growing, ready, stored or recovering, its health, and a growth bar while it grows). Right-click either half to open the tank screen (the lower half is the usual inventory layout, the upper half is a CRT monitor with the clone's portrait, health, growth and feed bars, a message line, and the controls as buttons on its bezel); right-click
with a filled sampler or an embryo to start a clone. The panel keeps no link: it finds the tank beside it each time, so it works with whichever
tank is next to it. Breaking either half removes both and drops one panel. The monitor is a small live CRT: the readout flickers, a bright band rolls down the glass, a heartbeat trace scrolls across it (flat when the tank is empty), the cursor blinks, there is static when no tank is next to it, and the glass glows at night. The Remote Controller's roster screen uses the same CRT look as the tank screen.

**Incubation mode.** Get an embryo (`/clonewars clone embryo ...`) and right-click the control panel with it (the tank must be next to the panel). The embryo is drawn small
inside the glass and grows until the bar is full (`incubationTicks`, default 2400 ticks = 2 minutes); the clone is then *Ready*. Nothing is lost if
the server restarts. Cancel any time from the GUI to get the embryo back (growth is lost). If `incubationRequiresNutrient` is on, it
only grows while the tank has nutrient.

**Storage and recovery mode.** Open the screen of an **empty** tank and press **Recall**: your nearest loaded clone (within `recallDistance`, same
dimension) **walks to the tank** and steps in (this tank becomes its home; if its way is blocked it gives up and follows you again). **Deploy** brings it out next to the tank. While stored, an injured clone heals using nutrient
(`tankRecoveryHealthPerSecond`); **Heal: ON/OFF** switches that. A clone below `minDeployHealthPercent` must recover before it can leave
(Ready clones are exempt). **Home** makes the tank the one the clone returns to.

**Nutrient.** Put items from the `clonewars:tank_nutrients` tag in the slot (honey bottle, glistering melon, golden carrot, golden
apple, enchanted golden apple; a data pack can change the tag). Each adds `tankNutrientUnitsPerItem` units; one unit pays one tick of
recovery.

**Safety rules (what the tank guarantees).**
- The frozen body lives in the registry, not in the tank. The tank only points to it, and a tank that disagrees with the registry fixes
  itself (it drops a stale pointer, or adopts a clone the registry places there).
- A clone is never in the world and in a tank at once. Storing updates the record first and removes the body last; deploying updates the
  record first and rolls back if the body cannot be placed. Nothing is changed when an operation is refused, and you are told why.
- **Tank destroyed while occupied** (broken, `/setblock`, anything): an incubating embryo drops as an item. Any other clone climbs out
  next to the tank (`tankDestroyedPolicy = RELEASE`, default), or, if there is no safe spot or the policy is `PRESERVE`, is kept *unhoused*
  in the registry and you are told. Unhoused clones are taken in by any empty tank of yours (GUI button) or `clone release`. Nutrient
  already absorbed is lost with the tank; the item in the slot drops.
- A tank whose block vanished while its chunk was unloaded is noticed at your login and every 30 s, and its clone is unhoused the same way.
- `deathPolicy = RECOVER_AT_TANK` (off by default; the default is that a dead clone is lost): a clone that dies comes back with 1 health and
  nothing on it in its return tank, if that tank is loaded, empty and yours. Its items still drop where it died.
- Known limits: a hard crash exactly while the world is being written can leave the registry and the chunk one save apart; a body is
  never duplicated by this, but in the worst case a just-deployed clone could be missing until `clone release`. Cross-dimension recall is
  not supported yet. Armour and held items are not drawn on the clone inside the tank.

## Skin system

Resolution is server-side and asynchronous; the server tick never waits on the network. Identical requests share one lookup,
results are cached (bounded, with a TTL) and a stale cached skin is used if a provider is down.

| Provider | Source | Notes |
|---|---|---|
| mojang | `api.mojang.com` profile lookup, then the session server profile | Public endpoints, no login. Rate limits (HTTP 429) are reported as such. |
| elyby | `skinsystem.ely.by/textures/{nick}`, falling back to `/skins/{nick}.png` | Per Ely.by's docs. Ely.by proxies premium skins for names it does not hold, so it can return Mojang skins. Requests use HTTPS only. |
| server | Skin data the server already holds for a player **online right now** | Works with online-mode servers and with offline/proxy servers that attach skins. Aternos is only a host: you get what the server's own setup provides. Offline-mode names are not verified identities. |
| custom | Direct HTTPS URL to a 64x64 / 64x32 PNG | Only hosts on `customSkinHostAllowlist`. |
| extra | Servers you list in `extraSkinServers` | For example a TLauncher-compatible skin server, once you have confirmed its address. No TLauncher endpoint is built in because none is publicly documented. |

`auto` tries `skinProviderOrder` (default server, mojang, elyby) and reports which provider answered. A username does not
identify the same person across providers, so identities are stored provider-qualified (`mojang:<uuid>`, `ely.by:<name>`).
Clone ID, owner, skin identity and clone state are separate; many clones can share one skin.

Safety: every request (including redirects) must be HTTPS to a public host: no credentials, no odd ports, no IP literals, no
names that resolve to loopback/private/link-local addresses. Responses are size-capped. Clients download the skin themselves,
with the same checks, validate the PNG, convert legacy 64x32 skins, and cache textures (max 64). No passwords, tokens or
sessions are ever requested or stored.

Other safeguards: only the owner can interact with a clone at all (this also blocks name tags); a second live body for the
same clone id is refused; the tank cannot be pushed by pistons and resists explosions, because any part lost would collapse
the whole multiblock and lose the item.

Known limits and design notes:
- Mojang texture URLs are content-addressed, so a player's new skin only appears after `clone refresh`; nothing refreshes automatically yet.
- `auto` on an offline-mode server can fall through to Mojang/Ely.by and pick up an unrelated real account's skin with the same name. The result always reports which provider supplied it; use `server` or `custom` when that matters.
- Clients download skins from the skin host directly, so the host sees their IP address (same as vanilla).
- The duplicate-body guard lives in memory: after a restart, if two bodies of one clone exist, whichever loads first wins.
- Ely.by is requested over HTTPS; if HTTPS fails to connect for the Ely.by hosts only, one plain-HTTP retry is made (public, non-secret data).
- Right-click equipping and `unequip` still work; the inventory screen now also has the clone's armor and hand slots.
- Config options marked "Not used until Stage N" in the config file do nothing yet.
- A host could change its DNS answer between the check and the request; the legacy-skin limb mapping and the
Ely.by `/skins` fallback have not been exercised against the live services.

## Configuration

`clonewars-server.toml` lives in the world's `serverconfig` folder. All gameplay values (timings, clone limits,
AI radii, remote range, death policy, debug logging) are defined in `ServerConfig`. Stage 3 reads `incubationTicks`,
`tankRecoveryHealthPerSecond`, `recallDistance`, `deathPolicy` and the new `incubationRequiresNutrient`, `tankNutrientCapacity`,
`tankNutrientUnitsPerItem`, `minDeployHealthPercent`, `tankDestroyedPolicy`. Some others are not read by any code until their stage lands.

## Art

All textures and models are original. Textures are generated by `tools/generate_textures.py` (Pillow). The clone tank
is a 2 wide x 3 tall x 2 deep multiblock, about 2.85 blocks tall; `tools/generate_models.py` defines it once and slices
it into 12 cell models, plus the item model. The fluid is an animated 32-frame texture (`tank_fluid.png`) so the bubbles
are visible from outside: Minecraft hides particles behind translucent blocks. Replace any PNG or model with your own
art; only the filenames matter (keep `render_type: minecraft:translucent` on tank models).

## Lifecycle states

Clones have an explicit lifecycle state in the registry (`CloneState`): template, manufacturing, incubating, ready, stored, deployed,
autonomous, remote controlled, recalling, recovering, lost. Illegal changes are refused. See `ARCHITECTURE.md`.

## Tests that need no Minecraft

`sh tools/selftest/run.sh` (JDK 21) compiles and runs checks (the companion AI's decision logic included: priorities, targeting, anti-flapping, stuck handling, orders, and the curiosity state machine) on the Minecraft-free skin classes: URL/SSRF rejection, restricted
address ranges, host allowlist, PNG header check, the bounded cache, the clone state machine, name sanitising,
provider backoff and the on-disk skin cache, and (Stage 3) the tank's progress, nutrient and healing maths and that tank phases agree
with the state machine. CI runs it on every push. 142 skin/state checks and 944 tank checks passed when last run (without internet
access, so public host names stop at the DNS step).

Three more scripts (Python 3 plus a JDK) catch mistakes inside our own code without the Minecraft jars; CI runs all of them:

- `python3 tools/selftest/check_duplicates.py`: the same method declared twice in one class. (javac skips this check for a class whose
  Minecraft superclass it cannot find, which is how a duplicate `render` got through once.)
- `python3 tools/selftest/check_symbols.py`: calls to methods or fields that do not exist on our own classes, and wrong argument counts to them.
- The self-tests above.

What they cannot see: anything that depends on Minecraft or NeoForge itself (a method that does not exist in 1.21.1, a wrong override signature,
a type mismatch with a Minecraft class). Only a real `./gradlew compileJava` shows those.

## Troubleshooting

- *Gradle cannot download dependencies*: check proxy/firewall access to `maven.neoforged.net` and `piston-meta.mojang.com`.
- *Wrong Java version*: run `java -version`; it must be 21.
- *The tank says "no safe, open space"*: Deploy needs a free, solid, dry spot with headroom in the ring around the tank; clear some space.
- *A clone has no tank*: see "Tank destroyed" above; open an empty tank and press the unhoused button, or `/clonewars clone release <id>`.
- *`/clonewars` not found*: you need operator permission (level 2) or cheats on.


## Growing a clone, start to finish (no commands)

1. Craft (or take from the creative tab) a **Genetic Sampler**, a **Clone Tank** and a **Control Panel**; see **Recipes**.
2. **Right-click in the air with the sampler** to prick yourself and take a sample of your own name and skin (costs a little health,
   `samplerSelfDamage`). Or use it on another player or on one of your own clones. Sneak + right-click empties it.
3. Place the tank (2 wide, 3 tall, 2 deep), put a **Control Panel** next to it, and **right-click the panel holding the filled sampler**. The sample is used up and the clone starts
   growing: you can watch it being built pixel by pixel from the feet up, inside the glass.
4. When the bar is full (the monitor shows it too), open the panel and press **Deploy**. **Recall** calls a clone back to the tank (it walks); **Heal** and **Home** are in the same screen.
5. **Feed slot:** put any food in it. It is used up to heal a stored clone (and to grow one, if the server requires feed:
   `incubationRequiresNutrient`). Better food lasts longer; hover the empty slot for a reminder.

What is an "embryo"? It is the item a lab will make from a sample in a later update (Stage 6). You never need one now: a filled sampler goes
straight into the tank, and cancelling growth, or breaking a growing tank, hands you the sample back as a filled sampler.

## Companion AI (Stage 4)

### Modes

| Mode | What the clone does |
|---|---|
| `idle` | Stands around and looks about. |
| `follow` | Stays near you (starts walking at 6 blocks, stops at 3). |
| `stay` | Stays at the spot where it was set (walks back if it drifts more than `stayRadius`). |
| `sit` | Sits down where it is. |
| `wander` | Strolls around within `wanderRadius` of where it was set, resting between strolls. |
| `guard` | Holds a post (the spot where you stood when you gave `guard`) and fights anything that comes near, then walks back. |
| `defend` | Stays very close to you and protects you first. |
| `patrol` | Walks between saved waypoints (2 to 8), pausing at each. |
| `hunt` | Follows loosely and goes after hostile mobs within `aiSearchRadius`. |
| `pickup` | Follows loosely and collects dropped items within `pickupRadius` into its own inventory. |
| `return` | Really walks back to its home tank and goes in (the `recall` command is the instant version). |

Orders: `guard <clone> [radius]`, `waypoint add|list|clear|remove <clone>` (the waypoint is where you stand), `hold <clone> true|false`
(stop walking but keep the mode), `cleartarget <clone>`, `assist <clone> true|false`, `aggression <clone> passive|defensive|aggressive`,
`curious <clone> true|false`, plus `recall`, `info` and the others above. Only the owner can give them. Empty-hand right-click toggles follow and stay.

### Who wins when several things want to happen

`retreat` (badly hurt and in trouble: beats everything, even hold) > `combat` (a valid target near its post: beats following) >
`returning` > `curiosity` > what the mode normally does. `clone info` shows what a clone is doing right now.

### Fighting

- Melee only for now; damage is the clone's attack value plus whatever weapon it holds.
- It defends itself and (with `assist` on) whatever attacked you or whatever you are fighting. `defensive` clones start a fight themselves only in
  `guard`, `hunt` and `defend`; `aggressive` ones anywhere; `passive` ones never.
- It never attacks players, other clones, tamed animals or anything it should not poke on its own (endermen, wardens, neutral piglins, and creepers unless it has a bow and arrows, see below).
- A target is kept unless a clearly better one appears (no flapping), and dropped if it leads the clone too far from its post.
- Below `retreatHealthPercent` a clone stops fighting and runs to you; below `emergencyRecallHealthPercent` it retreats into its home tank.

### Curiosity

In `idle`, `follow`, `stay` and `wander`, when nothing more important is happening, a clone may stop for something that catches its attention (animals,
other mobs, dropped items, minecarts, boats, flowers, beehives, bells): it turns to it, crouches, points with the ordinary arm swing (cosmetic only: it
never damages anything), looks back at you as if to share the discovery, looks at it again, stands up and carries on. There are five variations
(ordinary, excited for rare or new things, cautious for dangerous ones, tracking for moving ones, shared if you look too), the timings vary, and a clone
pauses `curiosityCooldownSeconds` (or up to 1.75 times that) between moments. Damage, a threat, a new order, the target leaving or turning dangerous, or
you walking off (in follow mode) ends it at once. Turn it off with `curiosityEnabled` or per clone with `curious`.

### The clone's inventory screen

Sneak + right-click on your clone (or right-click it holding something other than an equipment item) opens a screen laid out like your own inventory: the clone in the
middle following your mouse, its four armor slots down the left, its main hand and off hand on the right, its health as hearts beside the portrait, then its 27-slot backpack,
then your inventory. The armor and hand slots are the clone's real equipment: what you put there is what it wears and holds (armor slots only take their own kind of
armor, and shift-click puts armor on). The screen closes if the clone is stored, dies or is more than 8 blocks away.

### Small signs of life

- **Looking around:** a clone with nothing to do does not stare at nothing. Every second or two it looks at something nearby (a player, an animal, a mob, a dropped
  item) for a few seconds, or glances off to the side. This is plain looking, separate from the curious moment above.
- **Getting scared:** in the owner-following modes, a creeper or a lit TNT within about 8 blocks makes the clone run behind you (on the far side from the danger),
  crouch and watch it, instead of just following. It stands up again a moment after the danger is gone.
- **Mimicry:** next to you, it sneaks when you sneak and does a little hop when you jump, each a random fraction of a second late.
- **Loose follow:** it trails a little off to one side and drifts a bit, and now and then changes sides, instead of walking straight behind you.
- **Restless:** if it has stayed in one place for 7 to 15 seconds (idle, following or staying) it ambles a few blocks and glances about, then settles again.
- **Emotes:** it greets you (a wave and two hops) when you come back after being away, celebrates a win (hops, swings, looks up), and looks at you worried with a hop when
  you get hurt. Now and then, every 8 to 20 seconds when it has nothing to do, it also does a small gesture: shadow punches, a hop or two, a quick look left and right, looking up,
  spinning on the spot, scuffing at the ground, a little squat bounce, or waving at a player nearby. In the rain it shivers.
- **Mirroring you:** besides your sneak and your jump it also copies your arm swing (punching, mining, placing), a moment late; now and then it looks where you are looking; and it
  sprints along when you sprint.
- **Sprint-jumping:** when it circles you, and when it is far behind and catching up while following, it sprint-jumps instead of walking.
- **Dodging blasts:** in a fight (or when it is not following you) a swelling or lit creeper, a lit TNT or a lit TNT minecart within 8 blocks makes it drop everything,
  even an attack, and sprint-jump away until it is about 10 blocks clear. In a fight an unlit creeper that gets within 4 blocks counts too.
- **Using its inventory:** when a fight starts it puts the best melee weapon from its inventory (sword, axe, trident, then other tools) into its hand; what it was
  holding goes back into the slot the new one came from.
- **Bow, crossbow and arrows:** with a bow or crossbow and arrows in its inventory it shoots enemies that are 8 or more blocks away and switches to melee once they are closer than 5.
  It also fights creepers, always from a distance: it keeps 7 blocks away, backs off sprint-jumping, and shoots only from 4 blocks or more. Each shot uses one arrow and wears
  the weapon. A bow is drawn and loosed; a crossbow is cranked until loaded, held up aimed, then fired (stronger, slower to load). The clone shows the matching arm poses.
- **Melee:** it strikes from a player's reach (3 blocks) and stops walking once it is within about 2.5, instead of standing in its target's face. Every strike swings its arm (the server also tells every client to play the hit animation). A trident is used as a
  melee weapon (it is not thrown).
- **Excited hop:** in an excited curious moment (something rare or new) it does a small hop on each point.
- **Sneak spam** (when you stare at it): each down and up of the taps lasts a random 2 to 4 ticks.

## Remote control (Stage 5)

**Remote Controller** (creative tab, stack of 1): use it to open the **roster** of all your clones, loaded or not: name, state, health, and where it is (distance in
blocks, "Unloaded", "In a tank", "Other dimension"). Pick one, then:
- **Control**: take over a clone that is loaded, in your dimension and within `remoteControlRange` (default 128; clones are only shown to the client up to 160 blocks).
- **Follow me / Stay**: switch it between following you and standing still.

**While you control a clone** its own AI is off and you see through its eyes, with the clone's hand and what it holds in your view (your arm swings when you punch, dig or place, and draws a bow, crossbow or trident when it does), and its health, armor and hands as the HUD. Your keys drive it like a player: WASD, jump, sneak, sprint, mouse look. Left click attacks what is
within 3 blocks (anything alive except your own body, players only where the server allows PvP), right click works doors, trapdoors, fence gates, buttons and levers, draws and looses a bow (hold, release) and
cranks and fires a crossbow (hold to load, click to fire), and raises and throws a trident (hold, release; it returns to the clone when it comes near). Your own body stays where it is and is defenceless: you can see it from the clone, clicks do not affect the world
in front of it, and **being hurt ends the control**. Press **R** (rebindable, "Release remote control") or use the controller again to let go. Control also ends when you log out,
die, change dimension or go out of range, or when the clone dies or its chunk unloads. With `signalDegradation` on, from half the range more and more of your input is lost.

While controlled the clone's state is REMOTE_CONTROLLED (it cannot be stored); it goes back to what it was. A stale REMOTE_CONTROLLED record (after a crash) is reset to
AUTONOMOUS when its owner logs in or every 30 seconds.

**It is meant to feel like being a player.** The HUD shows the clone's **hotbar** (its first nine inventory slots, the selected one marked), hearts, armor and off hand, and the
screen flashes red when it is hurt. **Number keys and the scroll wheel** pick the clone's hotbar slot (your own hotbar selection is never touched). **Q** (and **Ctrl+Q**) drops what
the clone holds, **F** swaps its hands, and the clone **picks up** items it walks over, and arrows that have landed (its own shots can be picked up again). **E** opens the **clone's inventory only** (armor, hands, hotbar and two backpack rows, laid out like a
player's; clicks, drops and number-key swaps there never touch your real inventory). The arm you see in first person is the **clone's** arm in its skin and model. **Shift** lowers the clone's eyes,
and the camera with them, in first and third person. Hold left click at a block to **dig** it (speed follows the tool in its hand, tools wear, spawn protection applies to you); right click with a
block in its hand to **place** it; **V** (or F5) switches between first and third person. A feed frame shows the clone's name, its distance to your body against the range, the signal quality when
`signalDegradation` is on, and static when it is bad.

Not included: opening chests, using other items (buckets, food, potions) and crafting.

### Not in this stage
Following through portals and a graphical orders menu.

## Stage 3 review changes

Found in review and fixed (details and the reasoning in `REVIEW-STAGE3.md`):

- A registry record that cannot be read is now kept exactly as it was (and written back on save) instead of being dropped, which would
  have erased that clone permanently on the next save. The log says which record, and `clone info` is unaffected.
- A tank with healing set to 0 no longer flips between stored and recovering every tick.
- Messages about tanks and clones (ready, recovered, destroyed, missing) are queued if the owner is offline and shown at next login.
- A tank missing parts (changed with `/fill`, WorldEdit, another mod) is detected and taken apart safely: the clone is released or kept
  under the destroyed-tank rules, any embryo is returned, and the tank item drops.
- A tank whose chunk was unloaded catches up on growth and healing when it loads again (`tankOfflineProgressMinutes`, default 60, 0 = off).
- `clone forget` refuses to destroy a clone that is safe in a tank unless you add `confirm`; a clone recorded as lost no longer keeps its frozen body.
- The tank screen shows the clone id and skin identity (hover the name), and the name/health rows no longer touch.
- Second pass: the tank no longer forces a client update every 5 s; `clone forget` removes a loaded clone properly and needs `confirm` for anything
  alive; clones open doors; a badly hurt clone retreats into its home tank by itself (`emergencyRecallHealthPercent`, default 20, 0 = off);
  right-click with an empty hand toggles follow/stay.
- Removed leftovers: an unregistered particle class, `TankPart`, four unused tank models and three unused textures.

## Recipes

All shaped, in a crafting table (`data/clonewars/recipe/`). Clone embryos have no recipe: each carries a sample, so they are made from a filled sampler (commands for now).

| Item | Pattern (top to bottom) | Ingredients |
|---|---|---|
| Genetic Sampler | `.N.` / `GBG` / `.D.` | iron nugget (plunger), 2 gold ingots (finger grips), glass bottle (barrel), diamond (needle) |
| Control Panel | `PPP` / `ILI` / `ICI` | 3 glass panes (screen), 4 iron ingots (case), redstone lamp (display), comparator (circuitry) |
| Clone Tank | `III` / `GWG` / `BDB` | 3 iron ingots, 2 glass, water bucket (nutrient fluid, the bucket comes back), 2 iron blocks, diamond |
| Remote Controller | `.L.` / `GEG` / `IRI` | lightning rod (antenna), 2 gold ingots, eye of ender (link), 2 iron ingots, redstone |
