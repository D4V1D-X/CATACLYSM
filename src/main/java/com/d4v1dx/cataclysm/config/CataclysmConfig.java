package com.d4v1dx.cataclysm.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.BooleanValue;
import net.minecraftforge.common.ForgeConfigSpec.ConfigValue;
import net.minecraftforge.common.ForgeConfigSpec.DoubleValue;
import net.minecraftforge.common.ForgeConfigSpec.EnumValue;
import net.minecraftforge.common.ForgeConfigSpec.IntValue;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import org.apache.commons.lang3.tuple.Pair;

import java.util.List;

/**
 * All CATACLYSM settings. {@link Common} holds gameplay/world settings used by the (integrated or dedicated) server,
 * {@link Client} holds per-player visual, audio and camera settings. Every major system can be switched off independently.
 */
public final class CataclysmConfig {
    public static final Common COMMON;
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Client CLIENT;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        Pair<Common, ForgeConfigSpec> common = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = common.getLeft();
        COMMON_SPEC = common.getRight();
        Pair<Client, ForgeConfigSpec> client = new ForgeConfigSpec.Builder().configure(Client::new);
        CLIENT = client.getLeft();
        CLIENT_SPEC = client.getRight();
    }

    private CataclysmConfig() {
    }

    public static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, COMMON_SPEC, "cataclysm-common.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC, "cataclysm-client.toml");
    }

    /** Safe read that falls back to the default when the config is not loaded yet (e.g. very early in startup). */
    public static <T> T get(ConfigValue<T> value) {
        try {
            return value.get();
        } catch (IllegalStateException e) {
            return value.getDefault();
        }
    }

    public static double getD(DoubleValue value) {
        return get(value);
    }

    public static int getI(IntValue value) {
        return get(value);
    }

    public static boolean getB(BooleanValue value) {
        return get(value);
    }

    public static final class Common {
        // destruction
        public final BooleanValue enableDestruction;
        public final DoubleValue destructionIntensity;
        public final DoubleValue blockResistanceMultiplier;
        public final DoubleValue craterIrregularity;
        public final IntValue progressiveDestructionTicks;
        public final IntValue maxBlocksPerExplosion;
        public final IntValue blockOpsPerTick;
        public final BooleanValue crackDamage;
        public final DoubleValue crackDamageMultiplier;
        public final BooleanValue persistentDamage;
        public final IntValue damageRepairMinutes;
        public final IntValue maxTrackedDamagedBlocks;
        public final BooleanValue structuralCollapse;
        public final IntValue maxCollapseBlocks;
        public final IntValue collapseRegionSize;
        public final ConfigValue<List<? extends String>> materialOverrides;
        public final BooleanValue craterEjecta;
        public final DoubleValue ejectaAmount;
        public final BooleanValue realisticDamage;
        // environment
        public final BooleanValue environmentalDamage;
        public final DoubleValue overpressureRange;
        public final BooleanValue vegetationDamage;
        public final BooleanValue scorchTerrain;
        public final BooleanValue evaporateWater;
        public final BooleanValue lightFlash;
        // fire
        public final DoubleValue explosionIgnition;
        public final DoubleValue fireSpreadMultiplier;
        public final DoubleValue fireDamageMultiplier;
        public final IntValue burningRemnantSeconds;
        public final BooleanValue rainExtinguishes;
        // entities
        public final DoubleValue bonusKnockback;
        public final BooleanValue blastShove;
        public final IntValue blastShoveMax;
        // network
        public final IntValue effectRange;
        // tnt clustering
        public final BooleanValue tntClustering;
        public final IntValue tntClusterRadius;
        public final DoubleValue tntClusterExponent;
        public final DoubleValue tntClusterMaxPower;
        // strike designator
        public final IntValue strikeCountdownSeconds;
        public final IntValue strikeMaxActive;
        public final IntValue strikeRange;
        public final IntValue missileMaxRange;
        public final DoubleValue missilePower;
        public final BooleanValue nukesEnabled;
        public final DoubleValue nukePower;
        public final IntValue nukeBlastRadius;
        public final BooleanValue nukeBlastWave;
        public final IntValue nukeBlockOpsPerTick;

        Common(ForgeConfigSpec.Builder b) {
            b.comment("World destruction. These settings are used by the server (or by your single-player world).").push("destruction");
            enableDestruction = b.comment("Replace vanilla explosion block destruction with the CATACLYSM simulation.").define("enableDestruction", true);
            destructionIntensity = b.comment("Overall destructive power multiplier (1.0 = roughly vanilla crater size, but irregular).").defineInRange("destructionIntensity", 1.0, 0.1, 5.0);
            blockResistanceMultiplier = b.comment("Multiplier applied to every block's blast resistance.").defineInRange("blockResistanceMultiplier", 1.0, 0.1, 10.0);
            craterIrregularity = b.comment("0 = perfectly round craters, 1 = very ragged, lobed craters.").defineInRange("craterIrregularity", 0.6, 0.0, 1.0);
            progressiveDestructionTicks = b.comment("Blocks break progressively as the blast front travels outward over this many ticks (0 = instant like vanilla).").defineInRange("progressiveDestructionTicks", 6, 0, 40);
            maxBlocksPerExplosion = b.comment("Hard cap of blocks one explosion may destroy (protects servers from enormous modded blasts).").defineInRange("maxBlocksPerExplosion", 16000, 64, 200000);
            blockOpsPerTick = b.comment("Maximum queued block changes (delayed breaks, collapses, shattering) processed per tick per dimension.").defineInRange("blockOpsPerTick", 1500, 50, 50000);
            crackDamage = b.comment("Blocks at the edge of a blast are cracked instead of destroyed. Cracks show the vanilla breaking overlay, weaken the block against later blasts and can make it collapse.").define("crackDamage", true);
            crackDamageMultiplier = b.defineInRange("crackDamageMultiplier", 1.0, 0.0, 5.0);
            persistentDamage = b.comment("Save cracked-block damage with the world.").define("persistentDamage", true);
            damageRepairMinutes = b.comment("Cracks heal completely after this many minutes (0 = cracks are permanent).").defineInRange("damageRepairMinutes", 0, 0, 100000);
            maxTrackedDamagedBlocks = b.defineInRange("maxTrackedDamagedBlocks", 40000, 1000, 500000);
            structuralCollapse = b.comment("Blocks left without support after a blast fall down as falling blocks; long unsupported spans and cracked overhangs collapse.").define("structuralCollapse", true);
            maxCollapseBlocks = b.comment("Maximum blocks that may collapse after a single explosion.").defineInRange("maxCollapseBlocks", 768, 0, 8192);
            collapseRegionSize = b.comment("Edge length (blocks) of the region analysed for structural support around a blast. Larger = more accurate, slower.").defineInRange("collapseRegionSize", 48, 16, 96);
            craterEjecta = b.comment("Excavated material is thrown out to build a raised crater rim, a rubble floor and scattered clods and boulders.").define("craterEjecta", true);
            ejectaAmount = b.comment("Fraction of the excavated volume that lands back as ejecta (the rest is pulverised into dust).").defineInRange("ejectaAmount", 0.35, 0.0, 1.0);
            realisticDamage = b.comment("Battered blocks are physically chipped (slabs/stairs), logs lose their bark, bricks crack and stone fractures.").define("realisticDamage", true);
            materialOverrides = b.comment("Assign blocks to CATACLYSM materials, e.g. \"minecraft:obsidian=cataclysmx:metal\" or \"#minecraft:logs=cataclysmx:wood\".",
                            "Built-in materials: stone, glass, wood, dirt, sand, gravel, leaves, metal, cloth, snow, ice, plant, generic")
                    .defineListAllowEmpty(List.of("materialOverrides"), List::of, o -> o instanceof String s && s.contains("="));
            b.pop();

            b.comment("Environmental effects of the blast wave.").push("environment");
            environmentalDamage = b.comment("Master switch for blast-wave damage beyond the crater (windows, plants, leaves) and terrain scorching.").define("environmentalDamage", true);
            overpressureRange = b.comment("How far the overpressure wave shatters glass and flattens plants, as a multiple of explosion power.").defineInRange("overpressureRange", 2.6, 0.0, 8.0);
            vegetationDamage = b.define("vegetationDamage", true);
            scorchTerrain = b.comment("Permanently scorch the crater (grass -> coarse dirt, bricks -> cracked bricks...).").define("scorchTerrain", true);
            evaporateWater = b.comment("Powerful explosions (power >= 5) boil away water source blocks right at the centre.").define("evaporateWater", true);
            lightFlash = b.comment("Briefly illuminate the surroundings with real light (invisible light blocks that fade out).").define("lightFlash", true);
            b.pop();

            b.comment("Fire and burning.").push("fire");
            explosionIgnition = b.comment("How strongly explosions ignite flammable surroundings (0 = never, 1 = very often). Fire-type explosions always ignite more.").defineInRange("explosionIgnition", 0.25, 0.0, 1.0);
            fireSpreadMultiplier = b.comment("Spread rate of fires started by explosions (0 disables CATACLYSM spreading; vanilla fire rules still apply).").defineInRange("fireSpreadMultiplier", 1.0, 0.0, 5.0);
            fireDamageMultiplier = b.comment("Multiplier for all fire/burning damage dealt to living entities.").defineInRange("fireDamageMultiplier", 1.0, 0.0, 10.0);
            burningRemnantSeconds = b.comment("Fires started by explosions die down after roughly this long.").defineInRange("burningRemnantSeconds", 45, 0, 3600);
            rainExtinguishes = b.comment("Rain puts out explosion fires much faster.").define("rainExtinguishes", true);
            b.pop();

            b.push("entities");
            missileMaxRange = b.comment("Furthest a Missile Launcher can send a missile (blocks).").defineInRange("missileMaxRange", 1500, 32, 30000);
            missilePower = b.comment("Explosion power of a conventional missile (TNT = 4).").defineInRange("missilePower", 10.0, 1.0, 60.0);
            nukesEnabled = b.comment("Allow nuclear missiles to detonate (if false they explode like a conventional missile).").define("nukesEnabled", true);
            nukePower = b.comment("Power of the nuclear fireball's central explosion (the crater).").defineInRange("nuclearPower", 48.0, 8.0, 120.0);
            nukeBlastRadius = b.comment("Radius of the nuclear blast wave that shatters glass, strips trees, flattens wood and sets fires (blocks).").defineInRange("nuclearBlastRadius", 260, 32, 800);
            nukeBlockOpsPerTick = b.comment("Block changes the nuclear blast wave may make per tick (higher = faster, heavier).").defineInRange("nukeBlockOpsPerTick", 14000, 1000, 200000);
            nukeBlastWave = b.comment("Run the nuclear blast wave over the surroundings (block changes + damage).").define("nukeBlastWave", true);
            blastShove = b.comment("Loose blocks around the crater that survive the blast are torn free and thrown by it as falling blocks (physics), landing somewhere else.").define("blastShove", true);
            blastShoveMax = b.comment("Most blocks one explosion can throw (scaled by power).").defineInRange("blastShoveMax", 40, 0, 400);
            bonusKnockback = b.comment("Extra knockback added on top of vanilla explosion knockback (0 = vanilla).").defineInRange("bonusKnockback", 0.6, 0.0, 5.0);
            b.pop();

            b.comment("Grouped TNT merges into one bigger explosion instead of many small ones.").push("tnt");
            tntClustering = b.define("tntClustering", true);
            tntClusterRadius = b.comment("TNT within this distance of a detonating TNT (or touching TNT connected to it) joins the blast.").defineInRange("tntClusterRadius", 4, 1, 12);
            tntClusterExponent = b.comment("Power = 4 x (number of TNT) ^ exponent. 0.33 is physically realistic (cube root of energy), higher is more dramatic.").defineInRange("tntClusterExponent", 0.42, 0.2, 1.0);
            tntClusterMaxPower = b.defineInRange("tntClusterMaxPower", 64.0, 4.0, 128.0);
            b.pop();

            b.comment("Strike Designator item.").push("strike");
            strikeCountdownSeconds = b.defineInRange("strikeCountdownSeconds", 5, 1, 60);
            strikeMaxActive = b.comment("Maximum strikes one player can have incoming at once.").defineInRange("strikeMaxActive", 4, 1, 32);
            strikeRange = b.comment("How far you can designate a target by right-clicking the air.").defineInRange("strikeRange", 256, 16, 512);
            b.pop();

            b.push("network");
            effectRange = b.comment("Players within this many blocks receive explosion visuals and audio.").defineInRange("effectRange", 224, 32, 1024);
            b.pop();
        }
    }

    public static final class Client {
        public final EnumValue<QualityPreset> preset;
        public final IntValue explosionQuality;
        public final IntValue particleLimit;
        public final DoubleValue smokeDensity;
        public final DoubleValue lingeringSmoke;
        public final BooleanValue volumetricSmoke;
        public final DoubleValue debrisQuantity;
        public final IntValue debrisLingerSeconds;
        public final IntValue physicsQuality;
        public final IntValue simulationDistance;
        public final BooleanValue shockwaveEffects;
        public final BooleanValue heatDistortion;
        public final DoubleValue screenShake;
        public final BooleanValue cameraEffects;
        public final DoubleValue flashIntensity;
        public final BooleanValue fireEffects;
        public final IntValue fireEffectRadius;
        public final BooleanValue scorchDecals;
        public final IntValue scorchDecalSeconds;
        public final DoubleValue windStrength;
        public final BooleanValue replaceVanillaExplosions;
        public final BooleanValue soundEffects;
        public final BooleanValue multithreading;
        public final BooleanValue bodycam;
        public final BooleanValue customFootsteps;

        Client(ForgeConfigSpec.Builder b) {
            b.comment("Visuals, audio and camera. Only affect your own game.").push("visuals");
            preset = b.comment("LOW, MEDIUM, HIGH, ULTRA, CINEMATIC or CUSTOM. Choosing a preset in the in-game settings screen overwrites the values below.").defineEnum("preset", QualityPreset.HIGH);
            explosionQuality = b.comment("0 = low ... 3 = ultra. Scales fireball, smoke and spark counts.").defineInRange("explosionQuality", 2, 0, 3);
            particleLimit = b.comment("Maximum simultaneous CATACLYSM particles (fire, smoke, dust, sparks).").defineInRange("particleLimit", 6500, 500, 40000);
            smokeDensity = b.defineInRange("smokeDensity", 1.0, 0.0, 3.0);
            volumetricSmoke = b.comment("Volumetric smoke: a simulated 3D smoke volume that fills rooms, rolls along ceilings and only escapes through openings (never through walls).").define("volumetricSmoke", true);
            lingeringSmoke = b.comment("How long smoke keeps rising from craters and debris after the blast.").defineInRange("lingeringSmoke", 1.0, 0.0, 4.0);
            debrisQuantity = b.defineInRange("debrisQuantity", 1.0, 0.0, 3.0);
            debrisLingerSeconds = b.comment("How long settled debris stays on the ground before crumbling away.").defineInRange("debrisLingerSeconds", 40, 2, 600);
            physicsQuality = b.comment("0 = cheap debris physics ... 3 = full collision every tick at any distance.").defineInRange("physicsQuality", 2, 0, 3);
            simulationDistance = b.comment("Distance (blocks) within which effects are simulated in full detail.").defineInRange("simulationDistance", 96, 16, 512);
            shockwaveEffects = b.define("shockwaveEffects", true);
            heatDistortion = b.comment("Screen-space shockwave refraction and heat shimmer. Automatically disabled while an Oculus/Iris shader pack is active.").define("heatDistortion", true);
            scorchDecals = b.comment("Scorch marks painted over the crater (visual only).").define("scorchDecals", true);
            scorchDecalSeconds = b.defineInRange("scorchDecalSeconds", 420, 10, 7200);
            fireEffects = b.comment("Layered flames, smoke and embers on burning blocks.").define("fireEffects", true);
            fireEffectRadius = b.defineInRange("fireEffectRadius", 28, 8, 96);
            windStrength = b.defineInRange("windStrength", 1.0, 0.0, 3.0);
            replaceVanillaExplosions = b.comment("Hide the vanilla explosion particles and sound where CATACLYSM renders its own.").define("replaceVanillaExplosions", true);
            multithreading = b.comment("Integrate particles on worker threads when there are many of them.").define("multithreading", true);
            b.pop();

            b.push("camera");
            screenShake = b.defineInRange("screenShake", 1.0, 0.0, 3.0);
            cameraEffects = b.comment("FOV punch, blinding flash and thick fog when standing inside smoke.").define("cameraEffects", true);
            flashIntensity = b.defineInRange("flashIntensity", 1.0, 0.0, 2.0);
            b.pop();

            bodycam = b.comment("Bodycam mode: chest-camera sway and step bounce, fisheye lens, REC overlay and recording beeps (toggle in game with B).").define("bodycam", true);
            b.push("audio");
            customFootsteps = b.comment("Replace player footsteps with recorded steps per surface (concrete, wood, gravel, sand, ground).").define("customFootsteps", true);
            soundEffects = b.comment("Layered explosion audio with speed-of-sound delay and distant rumbles.").define("soundEffects", true);
            b.pop();
        }

        public void applyPreset(QualityPreset p) {
            if (p == QualityPreset.CUSTOM) {
                preset.set(p);
                return;
            }
            preset.set(p);
            explosionQuality.set(p.quality);
            particleLimit.set(p.particleLimit);
            smokeDensity.set(p.smokeDensity);
            debrisQuantity.set(p.debrisQuantity);
            debrisLingerSeconds.set(p.debrisLingerSeconds);
            physicsQuality.set(p.physicsQuality);
            simulationDistance.set(p.simulationDistance);
            heatDistortion.set(p.heatDistortion);
            scorchDecals.set(p.scorchDecals);
            screenShake.set(p.screenShake);
            lingeringSmoke.set(p.lingeringSmoke);
        }
    }
}
