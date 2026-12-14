package com.d4v1dx.cataclysm.registry;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.item.FuelRodItem;
import com.d4v1dx.cataclysm.item.GeigerCounterItem;
import com.d4v1dx.cataclysm.item.HazmatArmorItem;
import com.d4v1dx.cataclysm.item.RadMedicineItem;
import com.d4v1dx.cataclysm.item.RadioactiveItem;
import com.d4v1dx.cataclysm.machine.BatteryBlockEntity;
import com.d4v1dx.cataclysm.machine.CableBlock;
import com.d4v1dx.cataclysm.machine.CableBlockEntity;
import com.d4v1dx.cataclysm.machine.CentrifugeBlockEntity;
import com.d4v1dx.cataclysm.machine.GeneratorBlockEntity;
import com.d4v1dx.cataclysm.machine.MachineBlock;
import com.d4v1dx.cataclysm.machine.MachineKind;
import com.d4v1dx.cataclysm.machine.MachineMenu;
import com.d4v1dx.cataclysm.machine.ReactorBlockEntity;
import com.d4v1dx.cataclysm.machine.SolarPanelBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Ores, metals, the nuclear fuel cycle, power, machines, bomb parts and radiation gear. */
public final class NuclearRegistry {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, CataclysmMod.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, CataclysmMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, CataclysmMod.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, CataclysmMod.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CataclysmMod.MODID);

    /** creative tab order */
    private static final List<RegistryObject<Item>> ORDER = new ArrayList<>();

    // ------------------------------------------------------------------ ores and storage blocks

    public static final RegistryObject<Block> URANIUM_ORE = ore("uranium_ore", false, 3f, 2, 5, 0.4f);
    public static final RegistryObject<Block> DEEPSLATE_URANIUM_ORE = ore("deepslate_uranium_ore", true, 4.5f, 2, 5, 0.4f);
    public static final RegistryObject<Block> LEAD_ORE = ore("lead_ore", false, 3f, 0, 0, 0f);
    public static final RegistryObject<Block> DEEPSLATE_LEAD_ORE = ore("deepslate_lead_ore", true, 4.5f, 0, 0, 0f);
    public static final RegistryObject<Block> TITANIUM_ORE = ore("titanium_ore", false, 4f, 0, 0, 0f);
    public static final RegistryObject<Block> DEEPSLATE_TITANIUM_ORE = ore("deepslate_titanium_ore", true, 5f, 0, 0, 0f);
    public static final RegistryObject<Block> BERYLLIUM_ORE = ore("beryllium_ore", false, 3.5f, 1, 3, 0f);
    public static final RegistryObject<Block> DEEPSLATE_BERYLLIUM_ORE = ore("deepslate_beryllium_ore", true, 5f, 1, 3, 0f);
    public static final RegistryObject<Block> SULFUR_ORE = ore("sulfur_ore", false, 3f, 1, 3, 0f);
    public static final RegistryObject<Block> DEEPSLATE_SULFUR_ORE = ore("deepslate_sulfur_ore", true, 4.5f, 1, 3, 0f);

    public static final RegistryObject<Block> URANIUM_BLOCK = metal("uranium_block", MapColor.COLOR_GREEN, 4f);
    public static final RegistryObject<Block> LEAD_BLOCK = metal("lead_block", MapColor.COLOR_GRAY, 5f);
    public static final RegistryObject<Block> TITANIUM_BLOCK = metal("titanium_block", MapColor.METAL, 6f);
    public static final RegistryObject<Block> STEEL_BLOCK = metal("steel_block", MapColor.METAL, 6f);

    // ------------------------------------------------------------------ materials

    public static final RegistryObject<Item> RAW_URANIUM = rad("raw_uranium", 0.3f);
    public static final RegistryObject<Item> RAW_LEAD = item("raw_lead");
    public static final RegistryObject<Item> RAW_TITANIUM = item("raw_titanium");
    public static final RegistryObject<Item> RAW_BERYLLIUM = item("raw_beryllium");
    public static final RegistryObject<Item> SULFUR = item("sulfur");
    public static final RegistryObject<Item> URANIUM_INGOT = rad("uranium_ingot", 0.5f);
    public static final RegistryObject<Item> LEAD_INGOT = item("lead_ingot");
    public static final RegistryObject<Item> TITANIUM_INGOT = item("titanium_ingot");
    public static final RegistryObject<Item> BERYLLIUM_INGOT = item("beryllium_ingot");
    public static final RegistryObject<Item> STEEL_BLEND = item("steel_blend");
    public static final RegistryObject<Item> STEEL_INGOT = item("steel_ingot");
    public static final RegistryObject<Item> STEEL_SHEET = item("steel_sheet");
    public static final RegistryObject<Item> TITANIUM_SHEET = item("titanium_sheet");
    public static final RegistryObject<Item> LEAD_SHEET = item("lead_sheet");

    // ------------------------------------------------------------------ the fuel cycle

    public static final RegistryObject<Item> U235_NUGGET = rad("u235_nugget", 0.6f);
    public static final RegistryObject<Item> U238_NUGGET = rad("u238_nugget", 0.15f);
    public static final RegistryObject<Item> PLUTONIUM_NUGGET = rad("plutonium_nugget", 1.2f);
    public static final RegistryObject<Item> U235_INGOT = rad("u235_ingot", 5f);
    public static final RegistryObject<Item> U238_INGOT = rad("u238_ingot", 1.2f);
    public static final RegistryObject<Item> PLUTONIUM_INGOT = rad("plutonium_ingot", 10f);
    public static final RegistryObject<Item> EMPTY_FUEL_ROD = item("empty_fuel_rod");
    public static final RegistryObject<Item> URANIUM_FUEL_ROD = reg("uranium_fuel_rod", () -> new FuelRodItem(new Item.Properties().durability(FuelRodItem.BURN), 3f));
    public static final RegistryObject<Item> DEPLETED_FUEL_ROD = rad("depleted_fuel_rod", 18f);
    public static final RegistryObject<Item> NUCLEAR_WASTE = rad("nuclear_waste", 12f);

    // ------------------------------------------------------------------ weapon parts

    public static final RegistryObject<Item> SOLID_PROPELLANT = item("solid_propellant");
    public static final RegistryObject<Item> HE_CHARGE = item("he_charge");
    public static final RegistryObject<Item> EXPLOSIVE_LENS = item("explosive_lens");
    public static final RegistryObject<Item> DETONATOR = item("detonator");
    public static final RegistryObject<Item> CIRCUIT_BOARD = item("circuit_board");
    public static final RegistryObject<Item> GUIDANCE_COMPUTER = reg("guidance_computer", () -> new Item(new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> MISSILE_CASING = item("missile_casing");
    public static final RegistryObject<Item> ROCKET_MOTOR = item("rocket_motor");
    public static final RegistryObject<Item> HE_WARHEAD = item("he_warhead");
    public static final RegistryObject<Item> NEUTRON_REFLECTOR = reg("neutron_reflector", () -> new Item(new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> U235_CORE = reg("u235_core", () -> new RadioactiveItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE), 20f));
    public static final RegistryObject<Item> PLUTONIUM_CORE = reg("plutonium_core", () -> new RadioactiveItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC), 40f));
    public static final RegistryObject<Item> GUN_TYPE_ASSEMBLY = reg("gun_type_assembly", () -> new RadioactiveItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE), 12f));
    public static final RegistryObject<Item> IMPLOSION_ASSEMBLY = reg("implosion_assembly", () -> new RadioactiveItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC), 25f));

    // ------------------------------------------------------------------ radiation gear

    public static final RegistryObject<Item> GEIGER_COUNTER = reg("geiger_counter", () -> new GeigerCounterItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> HAZMAT_HELMET = reg("hazmat_helmet", () -> new HazmatArmorItem(ArmorItem.Type.HELMET, new Item.Properties()));
    public static final RegistryObject<Item> HAZMAT_SUIT = reg("hazmat_suit", () -> new HazmatArmorItem(ArmorItem.Type.CHESTPLATE, new Item.Properties()));
    public static final RegistryObject<Item> HAZMAT_LEGGINGS = reg("hazmat_leggings", () -> new HazmatArmorItem(ArmorItem.Type.LEGGINGS, new Item.Properties()));
    public static final RegistryObject<Item> HAZMAT_BOOTS = reg("hazmat_boots", () -> new HazmatArmorItem(ArmorItem.Type.BOOTS, new Item.Properties()));
    public static final RegistryObject<Item> RAD_X = reg("rad_x", () -> new RadMedicineItem(new Item.Properties().stacksTo(16), false));
    public static final RegistryObject<Item> RADAWAY = reg("radaway", () -> new RadMedicineItem(new Item.Properties().stacksTo(8), true));

    // ------------------------------------------------------------------ power and machines

    public static final RegistryObject<Block> COMBUSTION_GENERATOR = machine("combustion_generator", MachineKind.GENERATOR);
    public static final RegistryObject<Block> SOLAR_PANEL = machine("solar_panel", MachineKind.SOLAR);
    public static final RegistryObject<Block> BATTERY_BOX = machine("battery_box", MachineKind.BATTERY);
    public static final RegistryObject<Block> CENTRIFUGE = machine("centrifuge", MachineKind.CENTRIFUGE);
    public static final RegistryObject<Block> NUCLEAR_REACTOR = machine("nuclear_reactor", MachineKind.REACTOR);
    public static final RegistryObject<Block> LARGE_REACTOR = BLOCKS.register("large_reactor", () -> new MachineBlock(MachineKind.LARGE_REACTOR,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().strength(10f, 1200f).sound(SoundType.NETHERITE_BLOCK)));
    public static final RegistryObject<Block> REACTOR_CASING = BLOCKS.register("reactor_casing", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().strength(10f, 1200f).sound(SoundType.NETHERITE_BLOCK)));
    public static final RegistryObject<Block> REACTOR_GLASS = BLOCKS.register("reactor_glass", () -> new net.minecraft.world.level.block.GlassBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(6f, 600f).sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((s, l, p, e) -> false).isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
    public static final RegistryObject<Block> FUEL_ASSEMBLY = BLOCKS.register("fuel_assembly", () -> new com.d4v1dx.cataclysm.machine.FuelAssemblyBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(5f, 60f).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryObject<Block> POWER_CABLE = BLOCKS.register("power_cable",
            () -> new CableBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.6f).sound(SoundType.WOOL).noOcclusion()));

    static {
        blockItem("combustion_generator", COMBUSTION_GENERATOR, Rarity.COMMON);
        blockItem("solar_panel", SOLAR_PANEL, Rarity.COMMON);
        blockItem("battery_box", BATTERY_BOX, Rarity.COMMON);
        blockItem("power_cable", POWER_CABLE, Rarity.COMMON);
        blockItem("centrifuge", CENTRIFUGE, Rarity.UNCOMMON);
        blockItem("nuclear_reactor", NUCLEAR_REACTOR, Rarity.RARE);
        blockItem("large_reactor", LARGE_REACTOR, Rarity.EPIC);
        blockItem("reactor_casing", REACTOR_CASING, Rarity.COMMON);
        blockItem("reactor_glass", REACTOR_GLASS, Rarity.COMMON);
        blockItem("fuel_assembly", FUEL_ASSEMBLY, Rarity.UNCOMMON);
    }

    public static final RegistryObject<Item> FIELD_MANUAL = reg("field_manual",
            () -> new com.d4v1dx.cataclysm.item.FieldManualItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    // ------------------------------------------------------------------ animated doors

    public static final RegistryObject<Block> VAULT_DOOR = door("vault_door", com.d4v1dx.cataclysm.door.DoorType.VAULT);
    public static final RegistryObject<Block> SLIDING_BLAST_DOOR = door("sliding_blast_door", com.d4v1dx.cataclysm.door.DoorType.SLIDING);
    public static final RegistryObject<Block> BUNKER_HATCH = door("bunker_hatch", com.d4v1dx.cataclysm.door.DoorType.HATCH);
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<com.d4v1dx.cataclysm.door.AnimatedDoorBlockEntity>> DOOR_BE = BLOCK_ENTITIES.register("animated_door",
            () -> BlockEntityType.Builder.of(com.d4v1dx.cataclysm.door.AnimatedDoorBlockEntity::new, VAULT_DOOR.get(), SLIDING_BLAST_DOOR.get(), BUNKER_HATCH.get()).build(null));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<GeneratorBlockEntity>> GENERATOR_BE = BLOCK_ENTITIES.register("combustion_generator",
            () -> BlockEntityType.Builder.of(GeneratorBlockEntity::new, COMBUSTION_GENERATOR.get()).build(null));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<SolarPanelBlockEntity>> SOLAR_BE = BLOCK_ENTITIES.register("solar_panel",
            () -> BlockEntityType.Builder.of(SolarPanelBlockEntity::new, SOLAR_PANEL.get()).build(null));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<BatteryBlockEntity>> BATTERY_BE = BLOCK_ENTITIES.register("battery_box",
            () -> BlockEntityType.Builder.of(BatteryBlockEntity::new, BATTERY_BOX.get()).build(null));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<CableBlockEntity>> CABLE_BE = BLOCK_ENTITIES.register("power_cable",
            () -> BlockEntityType.Builder.of(CableBlockEntity::new, POWER_CABLE.get()).build(null));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<CentrifugeBlockEntity>> CENTRIFUGE_BE = BLOCK_ENTITIES.register("centrifuge",
            () -> BlockEntityType.Builder.of(CentrifugeBlockEntity::new, CENTRIFUGE.get()).build(null));
    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<ReactorBlockEntity>> REACTOR_BE = BLOCK_ENTITIES.register("nuclear_reactor",
            () -> BlockEntityType.Builder.of(ReactorBlockEntity::new, NUCLEAR_REACTOR.get()).build(null));

    @SuppressWarnings("ConstantConditions")
    public static final RegistryObject<BlockEntityType<com.d4v1dx.cataclysm.machine.LargeReactorBlockEntity>> LARGE_REACTOR_BE = BLOCK_ENTITIES.register("large_reactor",
            () -> BlockEntityType.Builder.of(com.d4v1dx.cataclysm.machine.LargeReactorBlockEntity::new, LARGE_REACTOR.get()).build(null));

    public static final RegistryObject<MenuType<MachineMenu>> GENERATOR_MENU = menu("combustion_generator", MachineKind.GENERATOR);
    public static final RegistryObject<MenuType<MachineMenu>> CENTRIFUGE_MENU = menu("centrifuge", MachineKind.CENTRIFUGE);
    public static final RegistryObject<MenuType<MachineMenu>> REACTOR_MENU = menu("nuclear_reactor", MachineKind.REACTOR);
    public static final RegistryObject<MenuType<MachineMenu>> LARGE_REACTOR_MENU = menu("large_reactor", MachineKind.LARGE_REACTOR);

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("cataclysmx_nuclear", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.cataclysmx_nuclear"))
            .icon(() -> new ItemStack(PLUTONIUM_CORE.get()))
            .displayItems((params, out) -> {
                for (RegistryObject<Item> i : ORDER) out.accept(i.get());
            }).build());

    private NuclearRegistry() {
    }

    public static MenuType<MachineMenu> menuFor(MachineKind kind) {
        return switch (kind) {
            case GENERATOR -> GENERATOR_MENU.get();
            case CENTRIFUGE -> CENTRIFUGE_MENU.get();
            case REACTOR -> REACTOR_MENU.get();
            case LARGE_REACTOR -> LARGE_REACTOR_MENU.get();
            default -> throw new IllegalArgumentException("no menu for " + kind);
        };
    }

    // ------------------------------------------------------------------ helpers

    private static RegistryObject<Item> reg(String id, Supplier<Item> s) {
        RegistryObject<Item> r = ITEMS.register(id, s);
        ORDER.add(r);
        return r;
    }

    private static RegistryObject<Item> item(String id) {
        return reg(id, () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<Item> rad(String id, float rads) {
        return reg(id, () -> new RadioactiveItem(new Item.Properties(), rads));
    }

    private static void blockItem(String id, RegistryObject<Block> b, Rarity rarity) {
        reg(id, () -> new BlockItem(b.get(), new Item.Properties().rarity(rarity)));
    }

    private static RegistryObject<Block> ore(String id, boolean deep, float hardness, int xpMin, int xpMax, float rads) {
        RegistryObject<Block> b = BLOCKS.register(id, () -> new DropExperienceBlock(BlockBehaviour.Properties.of()
                .mapColor(deep ? MapColor.DEEPSLATE : MapColor.STONE).requiresCorrectToolForDrops().strength(hardness, deep ? 6f : 3f)
                .sound(deep ? SoundType.DEEPSLATE : SoundType.STONE), UniformInt.of(xpMin, xpMax)));
        if (rads > 0) reg(id, () -> new RadioactiveItem.Block(b.get(), new Item.Properties(), rads));
        else blockItem(id, b, Rarity.COMMON);
        return b;
    }

    private static RegistryObject<Block> metal(String id, MapColor color, float hardness) {
        RegistryObject<Block> b = BLOCKS.register(id, () -> new Block(BlockBehaviour.Properties.of().mapColor(color)
                .requiresCorrectToolForDrops().strength(hardness, 8f).sound(SoundType.METAL)));
        if (id.equals("uranium_block")) reg(id, () -> new RadioactiveItem.Block(b.get(), new Item.Properties(), 4f));
        else blockItem(id, b, Rarity.COMMON);
        return b;
    }

    private static RegistryObject<Block> machine(String id, MachineKind kind) {
        return BLOCKS.register(id, () -> new MachineBlock(kind, BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                .requiresCorrectToolForDrops().strength(4f, 10f).sound(SoundType.METAL).noOcclusion()));
    }

    private static RegistryObject<Block> door(String id, com.d4v1dx.cataclysm.door.DoorType type) {
        RegistryObject<Block> b = BLOCKS.register(id, () -> new com.d4v1dx.cataclysm.door.AnimatedDoorBlock(type, BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(25f, 1200f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().noLootTable()));
        blockItem(id, b, Rarity.UNCOMMON);
        return b;
    }

    private static RegistryObject<MenuType<MachineMenu>> menu(String id, MachineKind kind) {
        return MENUS.register(id, () -> IForgeMenuType.create((wid, inv, buf) -> new MachineMenu(kind, wid, inv, buf)));
    }
}
