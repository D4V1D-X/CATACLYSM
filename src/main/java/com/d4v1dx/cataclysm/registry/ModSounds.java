package com.d4v1dx.cataclysm.registry;

import com.d4v1dx.cataclysm.CataclysmMod;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Main blast and incoming-shell sounds are user supplied (assets/cataclysmx/sounds/user); all others are synthesised by tools/gen_sounds.py. */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, CataclysmMod.MODID);

    public static final RegistryObject<SoundEvent> EXPLOSION_NEAR = reg("explosion.near");
    public static final RegistryObject<SoundEvent> EXPLOSION_BIG = reg("explosion.big");
    public static final RegistryObject<SoundEvent> EXPLOSION_HUGE = reg("explosion.huge");
    public static final RegistryObject<SoundEvent> EXPLOSION_FAR = reg("explosion.far");
    public static final RegistryObject<SoundEvent> EXPLOSION_TAIL = reg("explosion.tail");
    public static final RegistryObject<SoundEvent> SHOCKWAVE = reg("explosion.shockwave");
    public static final RegistryObject<SoundEvent> DEBRIS_STONE = reg("debris.stone");
    public static final RegistryObject<SoundEvent> DEBRIS_WOOD = reg("debris.wood");
    public static final RegistryObject<SoundEvent> DEBRIS_GLASS = reg("debris.glass");
    public static final RegistryObject<SoundEvent> DEBRIS_DIRT = reg("debris.dirt");
    public static final RegistryObject<SoundEvent> DEBRIS_METAL = reg("debris.metal");
    public static final RegistryObject<SoundEvent> RUBBLE = reg("debris.rubble");
    public static final RegistryObject<SoundEvent> GLASS_SHATTER = reg("glass.shatter");
    public static final RegistryObject<SoundEvent> FIRE_CRACKLE = reg("fire.crackle");
    public static final RegistryObject<SoundEvent> STEAM_HISS = reg("steam.hiss");
    public static final RegistryObject<SoundEvent> STRUCTURE_CREAK = reg("structure.creak");
    public static final RegistryObject<SoundEvent> STRIKE_INCOMING = reg("strike.incoming");
    public static final RegistryObject<SoundEvent> STRIKE_BEEP = reg("strike.beep");
    public static final RegistryObject<SoundEvent> GUN_FIRE = reg("gun.pistol_fire");
    public static final RegistryObject<SoundEvent> GUN_DRY = reg("gun.dry_fire");
    public static final RegistryObject<SoundEvent> GUN_MAG_OUT = reg("gun.mag_out");
    public static final RegistryObject<SoundEvent> GUN_MAG_IN = reg("gun.mag_in");
    public static final RegistryObject<SoundEvent> GUN_SLIDE = reg("gun.slide");
    public static final RegistryObject<SoundEvent> BULLET_IMPACT = reg("gun.bullet_impact");
    public static final RegistryObject<SoundEvent> GUN_RELOAD = reg("gun.reload");
    public static final RegistryObject<SoundEvent> GUN_SELECT = reg("gun.select");
    public static final RegistryObject<SoundEvent> GUN_DRAW = reg("gun.draw");
    public static final RegistryObject<SoundEvent> GUN_AIM = reg("gun.aim");
    public static final RegistryObject<SoundEvent> GUN_INSPECT = reg("gun.inspect");
    public static final RegistryObject<SoundEvent> GUN_MELEE = reg("gun.melee");
    public static final RegistryObject<SoundEvent> MISSILE_LAUNCH = reg("missile.launch");
    public static final RegistryObject<SoundEvent> MISSILE_FLIGHT = reg("missile.flight");
    public static final RegistryObject<SoundEvent> MISSILE_INCOMING = reg("missile.incoming");
    public static final RegistryObject<SoundEvent> NUKE_BLAST = reg("nuke.blast");
    public static final RegistryObject<SoundEvent> NUKE_RUMBLE = reg("nuke.rumble");
    /** A detonation picks one recording and hears its close or its distant (muffled, echoing) version, or both. */
    @SuppressWarnings("unchecked")
    public static final RegistryObject<SoundEvent>[] NUKE_NEAR = new RegistryObject[]{reg("nuke.near1"), reg("nuke.near2"), reg("nuke.near3")};
    @SuppressWarnings("unchecked")
    public static final RegistryObject<SoundEvent>[] NUKE_FAR = new RegistryObject[]{reg("nuke.far1"), reg("nuke.far2"), reg("nuke.far3")};
    public static final RegistryObject<SoundEvent> BODYCAM_BEEP = reg("bodycam.beep");
    public static final RegistryObject<SoundEvent> STEP_CONCRETE = reg("footstep.concrete");
    public static final RegistryObject<SoundEvent> STEP_GENERIC = reg("footstep.generic");
    public static final RegistryObject<SoundEvent> STEP_WOOD = reg("footstep.wood");
    public static final RegistryObject<SoundEvent> STEP_GRAVEL = reg("footstep.gravel");
    public static final RegistryObject<SoundEvent> STEP_SAND = reg("footstep.sand");
    public static final RegistryObject<SoundEvent> GEIGER = reg("geiger.click");
    public static final RegistryObject<SoundEvent> REACTOR_ALARM = reg("reactor.alarm");
    public static final RegistryObject<SoundEvent> DOOR_VAULT = reg("door.vault");
    public static final RegistryObject<SoundEvent> DOOR_SLIDE = reg("door.slide");
    public static final RegistryObject<SoundEvent> DOOR_HATCH = reg("door.hatch");

    private ModSounds() {
    }

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(CataclysmMod.id(name)));
    }
}
