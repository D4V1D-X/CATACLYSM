package com.d4v1dx.cataclysm.registry;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.block.MissileLauncherBlock;
import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, CataclysmMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, CataclysmMod.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, CataclysmMod.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, CataclysmMod.MODID);

    public static final RegistryObject<Block> MISSILE_LAUNCHER = BLOCKS.register("missile_launcher",
            () -> new MissileLauncherBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(6f, 1200f)
                    .requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK).noOcclusion()));

    public static final RegistryObject<Block> SILO_HATCH = BLOCKS.register("silo_hatch",
            () -> new com.d4v1dx.cataclysm.block.SiloHatchBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(25f, 1200f)
                    .requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK).noOcclusion()));
    public static final RegistryObject<Block> CAUTION_TAPE = BLOCKS.register("caution_tape",
            () -> new net.minecraft.world.level.block.IronBarsBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .strength(0.2f).sound(SoundType.WOOL).noOcclusion()));
    public static final RegistryObject<Block> HAZARD_BLOCK = BLOCKS.register("hazard_block",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(3f, 9f).requiresCorrectToolForDrops().sound(SoundType.METAL)));
    public static final RegistryObject<Block> REINFORCED_CONCRETE = BLOCKS.register("reinforced_concrete",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(25f, 1200f).requiresCorrectToolForDrops().sound(SoundType.STONE)));

    public static final RegistryObject<Block> SILO_BLAST_DOOR = BLOCKS.register("silo_blast_door",
            () -> new com.d4v1dx.cataclysm.block.SiloBlastDoorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(30f, 2400f)
                    .requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK).noOcclusion().isViewBlocking((st, l, p) -> false)));
    public static final RegistryObject<Block> ELEVATOR_CALL_PANEL = BLOCKS.register("elevator_call_panel",
            () -> new com.d4v1dx.cataclysm.block.ElevatorCallPanelBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3f, 60f)
                    .sound(SoundType.METAL).noOcclusion().noCollission().lightLevel(st -> 4)));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity>> SILO_BLAST_DOOR_BE = BLOCK_ENTITIES.register("silo_blast_door",
            () -> BlockEntityType.Builder.of(com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity::new, SILO_BLAST_DOOR.get()).build(null));

    public static final RegistryObject<EntityType<com.d4v1dx.cataclysm.entity.CargoElevatorEntity>> CARGO_ELEVATOR = ENTITIES.register("cargo_elevator",
            () -> EntityType.Builder.<com.d4v1dx.cataclysm.entity.CargoElevatorEntity>of(com.d4v1dx.cataclysm.entity.CargoElevatorEntity::new, MobCategory.MISC)
                    .sized(3.0f, com.d4v1dx.cataclysm.entity.CargoElevatorEntity.HEIGHT).clientTrackingRange(10).updateInterval(5).fireImmune().build("cargo_elevator"));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<MissileLauncherBlockEntity>> MISSILE_LAUNCHER_BE = BLOCK_ENTITIES.register("missile_launcher",
            () -> BlockEntityType.Builder.of(MissileLauncherBlockEntity::new, MISSILE_LAUNCHER.get()).build(null));

    public static final RegistryObject<Block> LAUNCH_PAD = BLOCKS.register("launch_pad",
            () -> new com.d4v1dx.cataclysm.block.LaunchPadBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(20f, 2400f)
                    .requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<com.d4v1dx.cataclysm.block.LaunchPadBlock.LaunchPadBlockEntity>> LAUNCH_PAD_BE = BLOCK_ENTITIES.register("launch_pad",
            () -> BlockEntityType.Builder.of(com.d4v1dx.cataclysm.block.LaunchPadBlock.LaunchPadBlockEntity::new, LAUNCH_PAD.get()).build(null));

    public static final RegistryObject<Block> STRIKE_CONTROL = BLOCKS.register("strike_control",
            () -> new com.d4v1dx.cataclysm.block.StrikeControlBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 60f)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion().lightLevel(st -> 6)));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<com.d4v1dx.cataclysm.block.StrikeControlBlockEntity>> STRIKE_CONTROL_BE = BLOCK_ENTITIES.register("strike_control",
            () -> BlockEntityType.Builder.of(com.d4v1dx.cataclysm.block.StrikeControlBlockEntity::new, STRIKE_CONTROL.get()).build(null));
    public static final RegistryObject<MenuType<com.d4v1dx.cataclysm.menu.StrikeControlMenu>> STRIKE_CONTROL_MENU = MENUS.register("strike_control",
            () -> IForgeMenuType.create(com.d4v1dx.cataclysm.menu.StrikeControlMenu::new));

    public static final RegistryObject<EntityType<MissileEntity>> MISSILE = ENTITIES.register("missile",
            () -> EntityType.Builder.<MissileEntity>of(MissileEntity::new, MobCategory.MISC).sized(0.6f, 0.6f)
                    .clientTrackingRange(32).updateInterval(1).fireImmune().build("missile"));

    private ModBlocks() {
    }
}
