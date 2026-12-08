# CATACLYSM

**Military combat and destruction overhaul for Minecraft 1.20.1 (Forge 47+).**

CATACLYSM is an advanced military combat and destruction overhaul for Minecraft. Experience cinematic battlefield environments with realistic explosions, weapon systems, devastating environmental destruction, advanced particle effects, and immersive combat visuals.

Featuring firearms, explosive effects, shockwaves, collapsing structures, realistic smoke, flying debris, dynamic lighting, fire propagation, and detailed battlefield aftermaths.

Transform Minecraft into a cinematic military combat sandbox where every firefight leaves its mark on the environment.

Mod id: `cataclysmx` (the shorter `cataclysm` belongs to L_Ender's Cataclysm, so both mods can be installed together).

## Download

* **Latest build:** the [`dev-build` release](https://github.com/D4V1D-X/CATACLYSM/releases/tag/dev-build) is rebuilt automatically from `main` once the build and the server self-test pass.
* Put `cataclysm-<version>.jar` into your `mods` folder. It needs Minecraft **1.20.1** and Forge **47.x**, and has no other dependencies.
* Install it on the **server and every client** to get the full experience. Vanilla clients can still join a server running CATACLYSM; they get the destruction but vanilla visuals.

## Weapons

### M9 Pistol
It's in the **Combat** creative tab (`/give @s cataclysmx:pistol`, ammo: `cataclysmx:pistol_ammo`).
* **Right-click** to fire. It's semi-automatic: hold to keep firing. **R** reloads (rebindable).
* Full first-person view model: skinned arms and pistol with idle, walk, fire, tactical-reload and empty-reload animations, blended live. There's a muzzle flash at the muzzle and reload sounds timed to the magazine and slide.
* Hitscan ballistics on the server: 12-round magazine, spread that grows when moving or jumping, damage falloff and headshots (×1.6). Shots shatter glass and crack blocks. You get tracers, impact sparks, dust, chips and bullet holes.
* Recoil climb, an ammo counter in the bottom right, and auto-reload when you fire on empty.
* In third person, the player holds the real 3D pistol two-handed in an aiming pose.
* Recipes: pistol = 3 iron ingots, tripwire hook, gunpowder and an iron block. 12× 9mm Rounds = copper ingot + gunpowder + iron nugget.

**Credits:** first-person arms, pistol model and animations are ["FPS pistol animations"](https://sketchfab.com/3d-models/fps-pistol-animations-0d7a343dcb6f401197a73c91aee93f6d) by **Cransh**, licensed under [CC BY 4.0](http://creativecommons.org/licenses/by/4.0/). The model was converted with `tools/convert_glb.py` and its textures downscaled.

## Strike Designator
Find it in the **Tools & Utilities** or **Combat** creative tab (`/give @s cataclysmx:strike_designator`).
* **Right-click a block** to call a strike on it, or **aim at anything up to 256 blocks away and right-click the air**.
* A **countdown** appears in the top-right corner, with beeps that speed up. About two seconds out you hear the incoming whistle, and the glowing round streaks down out of the sky.
* **Sneak + right-click** cycles the yield: TNT (4), Heavy (8), Bomb (16, the default), Massive (32), Cataclysmic (64).
* The countdown length, the strike limit per player and the range are configurable.

## Grouped TNT
TNT packed together goes off as **one big charge** instead of a crackle of small pops. When primed TNT detonates, every TNT block connected to it and every primed TNT nearby is consumed, and the blast power becomes `4 × N^0.42`:

| TNT in the group | 8 | 27 | 64 | 125 | 500 |
|---|---|---|---|---|---|
| Blast power | 9.6 | 15.9 | 23.2 | 30.4 | 54 (cap 64) |

You can change the exponent, the radius and the maximum power in the config. Use 0.33 for the physically realistic cube-root law.

## Features

### 1. Destruction simulation (server-authoritative)
* **Ray-marched craters.** Hundreds to thousands of rays per blast, depending on power. Each ray loses energy to every block it passes through, weighted by the block's blast resistance × its material durability × a global multiplier × existing crack damage. Noise over the sphere of directions gives every crater its own lobed, ragged outline. Downward rays are damped, so craters form bowls.
* **Progressive cracking.** Blocks just outside the crater are cracked instead of destroyed. They show the vanilla breaking overlay, synced to every nearby player, and are weaker against the next blast. Cracks are saved with the world and can heal over time if you enable it.
* **Travelling blast front.** Blocks break outward from the centre over several ticks (`progressiveDestructionTicks`), cracking just before they go. Core blocks still go through the vanilla pipeline, so loot, explosion decay, TNT chain priming and `onBlockExploded` on modded blocks all behave normally.
* **Overpressure wave.** After the crater, rays keep going as a pressure wave that shatters glass and ice, flattens plants and strips leaves until it hits something solid. A pane behind a stone wall survives; one with a clear line to the blast does not.
* **Structural collapse (chain reactions).** After the blast, the area is voxelised. Floating sections fall as real falling blocks. Spans longer than the material allows, and heavily cracked overhangs, break off too. Blocks with block entities (chests…) are treated as anchors and never collapse. Blasts that overlap, such as TNT chains, are merged into one analysis.
* **Protection-friendly.** The crater is written into the explosion event at HIGHEST priority, so land-claim and protection mods can still remove protected blocks afterwards.
* **Hard limits** on blocks per blast and block changes per tick keep enormous modded blasts from freezing the server.

### Craters and battle damage
* **Realistic crater profile:** wide, shallow bowls. The excavated material is redistributed as a **raised, uneven rim** that thins into an ejecta blanket, a patchy rubble floor, and clods and boulders scattered up to about four crater radii away. A few blocks are thrown ballistically as falling blocks. Ejecta is made of what was dug out: stone becomes cobblestone and gravel, soil becomes dirt and coarse dirt, sand stays sand.
* **Physically damaged blocks:** besides the crack overlay, battered blocks are chipped down to slabs or stairs, with the missing part facing the blast. Logs lose their bark, bricks crack, stone fractures to cobblestone, and grass is blasted to dirt. Any modded block with the usual `_slab`, `_stairs` or `stripped_` variants works.
* **Ground bursts vs air bursts:** a blast on or in the ground is dominated by earth, with a brief fire flash, a towering tan-grey dust column and streaky rooster-tail jets of soil fanning upward. Blasts in the air, and fire explosions, keep the full orange fireball.

### 2. Cinematic explosion visuals (client)
A dense fireball of lumpy billows whose crowns burn yellow-white while the folds between them glow deep red-brown (coloured per pixel by a fire shader). Pockets of black soot churn through it as it rolls upward and slowly cools. Incandescent fragments trace long arcs with glowing trails that cool to smoke, dark clods of earth are flung up in jets, and a beige dust skirt rolls out along the ground. A blinding flash that depends on whether you were looking at the blast, layered fireball puffs on a black-body colour ramp that cool into smoke, sparks as velocity-stretched streaks, rising embers, and a condensation shell. Blasts of power ≥ 5.5 add a rising fire/smoke column, and blasts of power ≥ 9 add a rolling mushroom cap. Fireballs light up nearby smoke and debris. **Real terrain lighting:** invisible light blocks fade from level 15 to 0 around the blast. They are tracked in saved data, so none are left behind.

The look changes with power and surroundings: open air, enclosed or underground (more dust, less rising smoke), underwater or next to water (spray column, steam, muted fireball), the Nether (reddish smoke), and burning fuel (darker smoke, more embers).

### 3. Smoke
A custom pooled particle engine renders everything in **one depth-sorted, premultiplied-alpha draw call** through its own shader, so glowing fire and occluding smoke mix correctly. Smoke puffs come from a procedurally generated texture atlas (gaussian lobes + fractal noise, self-shaded from above for a volumetric look), with eight variants. Smoke rises with decaying buoyancy and thins as it climbs. It drifts with a shared wind that is stronger higher up and in storms, rolls with 3D noise turbulence, flows around and along buildings instead of through them, is shoved by later blast fronts, and lingers over the crater. Colours range from black (burning) and dark grey (explosions) to dust tinted by the destroyed blocks' colours and white steam.

### 4. Debris physics
Fragments are textured boxes cut from the source block's texture: chunks, shards, splinters, grains, flakes and clumps. They run in one grouped struct-of-arrays rigid-body simulation (no entities) with gravity, mass-dependent launch speed and drag, spin, per-axis voxel collision, bouncing, friction and sleeping. Impacts kick up dust and play material sounds, and burning wood trails flame and smoke. All debris is drawn in one batched draw call. Fragments crumble away after `debrisLingerSeconds`. The collectible items are the normal server-side block drops.

### 5. Shockwaves and environment
* An expanding front displaces smoke and dust and shakes the camera **when it actually reaches you**. Screen shake is trauma-based and scales with distance and power, and there is also an FOV punch.
* A ground dust ring races outward, and plants and leaves are flattened and stripped.
* The shock front refracts the scene with a screen-space ring, and heat shimmer rises over the fireball.
* Entities get configurable bonus knockback on top of vanilla's, scaled by exposure.

### 6. Fire
* Explosions ignite their flammable surroundings ("burning remnants"), more so for fire-type blasts.
* These fires spread along flammable material at a configurable rate. They die down over time, faster in rain and in humid biomes.
* Every fire block near you gets layered flame tongues, a hot core glow, smoke and embers. Wood smokes grey and throws embers, leaves flare and smoke white, wool smoulders, soul fire burns blue.
* Configurable fire damage multiplier.

### 7. Aftermath
* Permanent scorching: grass turns to coarse dirt, stone bricks crack, rock fractures, snow burns away, and sand very occasionally fuses into glass.
* Soft scorch decals glow like cooling embers before fading to soot.
* The crater keeps smoking long after the blast, and dust settles.
* Rubble and debris lie scattered around, alongside cracked and collapsed structures and fires that are still burning.

### 8. Materials and the API
Built-in materials: `stone, glass, wood, dirt, sand, gravel, leaves, metal, cloth, snow, ice, plant, generic`. Each one sets durability, density, restitution, brittleness, fragment shape/size/count, dust, smoke darkness, flammability, scatter behaviour, unsupported span and impact sound.

Blocks are matched in this order:
1. `materialOverrides` in the config
2. block tags `cataclysmx:materials/<name>`
3. API assignments
4. API rules
5. inference from vanilla tags and the block's sound type

Because of step 5, most modded blocks work automatically.

```java
@SubscribeEvent // on MinecraftForge.EVENT_BUS
public static void onMaterials(RegisterMaterialsEvent e) {
    MaterialProfile reinforced = MaterialProfile.builder(new ResourceLocation("mymod", "reinforced"))
        .durability(4f).density(5f)
        .fragments(MaterialProfile.FragmentShape.CHUNK, 0.3f, 3)
        .collapseSpan(12).build();
    e.register(reinforced);
    e.assign(MyBlocks.REINFORCED_WALL.get(), reinforced.id);
}
```

### 9. Sound
The main blast sounds (small, big and huge, by power) and the incoming-shell whistle are **user-supplied recordings** in `assets/cataclysmx/sounds/user/`. Check that you are allowed to redistribute them before publishing builds. All other sounds are **original and procedurally synthesised** (`tools/gen_sounds.py`, MIT licensed with the mod). They cover close blasts (crack + boom + debris), muffled distant thumps with terrain echoes, long rolling rumbles, the shock whoosh, debris impacts per material, falling rubble, glass shattering, fire crackle, steam, and structures groaning. **Sound travels at the speed of sound** (about 17 blocks per tick), so distant blasts are seen before they are heard. Per-tick budgets stop TNT chains from flooding the sound engine.

### 10. Performance
* Particles are pooled with no per-particle allocation.
* Debris and particles render in batches, one draw call each.
* Detail drops with distance (spawn LOD, reduced far-field physics), and particle and debris budgets are configurable.
* Block changes are time-sliced, and destruction is server-authoritative with client-side visuals.
* Particle integration runs on worker threads when there are many particles. The effect atlas is generated in the background at startup.

## Configuration

Open it with **Mods → CATACLYSM → Config**, the optional *Open CATACLYSM settings* key binding, or `/cataclysmfx settings`.

* **Visuals** (your client): the presets **Low, Medium, High, Ultra, Cinematic**, plus every individual setting. These include explosion quality, particle limit, smoke density, lingering smoke, debris quantity and linger time, physics quality, simulation distance, shockwaves, heat distortion, screen shake, flash, camera effects, fire effects, scorch decals, wind, replacing vanilla blast visuals, sound and multithreading.
* **World** (single-player and worlds you host): destruction on/off, intensity, block resistance, crater irregularity, progressive destruction, crack damage, structural collapse, environmental damage, overpressure range, vegetation, scorching, light flash, ignition, fire spread, fire damage, burning remnants, bonus knockback and effect range.

The files are `config/cataclysm-client.toml` and `config/cataclysm-common.toml`. Each option is commented.

## Commands
| Command | Permission | Description |
|---|---|---|
| `/cataclysm detonate <pos> <power> [fire]` | op | Test explosion of any power (0.5–64) |
| `/cataclysm repair <radius>` | op | Clear crack damage around you |
| `/cataclysm stats` | op | Cracked blocks, queued block operations, tracked fires |
| `/cataclysmfx stats` / `clear` / `settings` | client | Effect statistics, clear effects, open settings |

## Compatibility
* **Sodium/Embeddium:** CATACLYSM never touches chunk rendering. Its effects are drawn in Forge render-stage events with their own buffers.
* **Oculus/Iris:** effects still render with a shader pack. Heat distortion switches itself off while a pack is active, because those pipelines own the framebuffers.
* **Protection and claim mods:** supported through the explosion event.
* **Modded blocks:** material inference by sound type and tags, and modded block code is respected (`onBlockExploded`, `canDropFromExplosion`, `getExplosionResistance`, custom explosion damage calculators).

## Building

Requirements: JDK 17. Everything else is downloaded by the Gradle wrapper.

```bash
git clone https://github.com/D4V1D-X/CATACLYSM.git
cd CATACLYSM
./gradlew build            # -> build/libs/cataclysm-<version>.jar
./gradlew runClient        # dev client
./gradlew runServer        # dev server
```

To regenerate the sounds: `python3 tools/gen_sounds.py` (needs numpy, scipy and ffmpeg with libvorbis).

### Automated testing
Every push to `main` runs [GitHub Actions](.github/workflows/build.yml):
1. **Compile** the mod.
2. **Dedicated-server self-test** (`-Pselftest=true`). The server builds a test site (a house with windows and a chest, a multi-floor tower, a bridge, a grove, a pond, a glass curtain wall), detonates five explosions, checks that craters, cracks, overpressure damage and material resolution all worked and the block queue drained, then shuts down. This also proves no client-only code loads on a dedicated server.
3. **Headless client self-test.** A real game client runs under Xvfb and software OpenGL, loads the world, films every blast at seven moments after impact, and exits. The screenshots are uploaded as an artifact.

## Known limitations
* Smoke is made of shaded billboard sprites, not ray-marched volumes. That keeps it fast enough for normal PCs.
* The fire spread multiplier applies to fires started by explosions. Vanilla fire keeps its own rules (`doFireTick`).
* Debris is simulated separately on each client, so players see similar but not identical fragments. The collectible drops are server-side and identical for everyone.
* Real terrain lighting uses vanilla light blocks, so it is block-granular and refreshes at vanilla's light-update speed.
* Heat distortion is unavailable while a shader pack is active.
* Multiplayer is tested by the dedicated-server self-test and the single-player client test. A separate remote client joining a dedicated server has not been tested automatically yet.

## License
MIT. See [LICENSE](LICENSE). All textures are generated procedurally at runtime and all sounds are synthesised by `tools/gen_sounds.py`, so the mod contains no third-party assets.

## Volumetric smoke & blast physics

- **Volumetric smoke** — every explosion releases a real, simulated 3D smoke volume (a voxel gas grid aligned to the
  blocks, ray-marched on the GPU against the scene depth). How much smoke there is depends on the blast size; where it
  goes depends on the space around it. Smoke respects blocks: inside a house it fills the room, rolls along the ceiling
  and only escapes through openings — a doorway, a blown-out wall, a smashed window. It never passes through solid
  walls, closed doors or glass. Hot gas rises and boils, cools and hangs, drifts with the wind outdoors, and is shoved
  around by later blasts; a blast inside an existing cloud feeds the same cloud.
- **Blast physics** — loose blocks the blast reaches but doesn't destroy are torn free and thrown as falling-block
  physics objects that land somewhere else; debris, knockback and crater shape are randomised per blast, so no two
  explosions look the same.
- Config: `volumetricSmoke` (client), `blastShove` / `blastShoveMax` (common).

## Missiles & nukes

- **Missile Launcher** (block): right click to open the launch console — load a missile in the slot, then pick the
  target by clicking the live terrain map (scroll to zoom out to kilometres, right-drag to pan) or type X/Z. Give the
  launcher a redstone signal to launch (rising edge). Range: `missileMaxRange` (default 1500 blocks).
- **Cruise Missile**: high-explosive warhead (`missilePower`, default 10).
- **Nuclear Missile**: flash, white-hot fireball, rising mushroom cloud with a glowing rolling cap, stem, condensation
  rings and a base surge; the sound and shock arrive late at the speed of sound. A huge central blast craters the
  ground (`nukePower`), and a blast wave (`nukeBlastRadius`, default 110) shatters glass (also windows of tall
  buildings), strips trees, flattens wooden structures, scorches ground, sets fires and burns/throws creatures.
  `nukesEnabled` / `nukeBlastWave` turn it off.
- Flight: ignition on the pad, vertical lift-off, ballistic arc, steep dive; the server keeps the chunks along the path
  loaded and loads the target area before impact. Missiles hitting terrain on the way detonate there.
- Recipes: launcher = iron ingots, redstone block, iron block, observers; missile = iron, TNT, fire charge;
  nuclear missile = TNT, nether star, end crystals and a missile.
