package com.d4v1dx.cataclysm.registry;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.d4v1dx.cataclysm.item.StrikeDesignatorItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, CataclysmMod.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CataclysmMod.MODID);

    public static final RegistryObject<Item> STRIKE_DESIGNATOR = ITEMS.register("strike_designator",
            () -> new StrikeDesignatorItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> PISTOL = ITEMS.register("pistol",
            () -> new PistolItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> MISSILE = ITEMS.register("missile",
            () -> new com.d4v1dx.cataclysm.item.MissileItem(com.d4v1dx.cataclysm.item.MissileItem.HE, new Item.Properties().stacksTo(4)));
    public static final RegistryObject<Item> NUCLEAR_MISSILE = ITEMS.register("nuclear_missile",
            () -> new com.d4v1dx.cataclysm.item.MissileItem(com.d4v1dx.cataclysm.item.MissileItem.NUCLEAR, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<Item> INCENDIARY_MISSILE = missile("incendiary_missile", com.d4v1dx.cataclysm.item.MissileItem.INCENDIARY, 4, Rarity.UNCOMMON);
    public static final RegistryObject<Item> CLUSTER_MISSILE = missile("cluster_missile", com.d4v1dx.cataclysm.item.MissileItem.CLUSTER, 4, Rarity.UNCOMMON);
    public static final RegistryObject<Item> BUNKER_BUSTER = missile("bunker_buster", com.d4v1dx.cataclysm.item.MissileItem.BUNKER_BUSTER, 4, Rarity.UNCOMMON);
    public static final RegistryObject<Item> THERMOBARIC_MISSILE = missile("thermobaric_missile", com.d4v1dx.cataclysm.item.MissileItem.THERMOBARIC, 4, Rarity.RARE);
    public static final RegistryObject<Item> SMOKE_MISSILE = missile("smoke_missile", com.d4v1dx.cataclysm.item.MissileItem.SMOKE, 4, Rarity.COMMON);
    public static final RegistryObject<Item> TACTICAL_NUKE = missile("tactical_nuke", com.d4v1dx.cataclysm.item.MissileItem.TACTICAL_NUKE, 1, Rarity.EPIC);

    private static RegistryObject<Item> missile(String id, int kind, int stack, Rarity rarity) {
        return ITEMS.register(id, () -> new com.d4v1dx.cataclysm.item.MissileItem(kind, new Item.Properties().stacksTo(stack).rarity(rarity)));
    }

    public static final RegistryObject<Item> SILO_HATCH = block("silo_hatch", ModBlocks.SILO_HATCH);
    public static final RegistryObject<Item> CAUTION_TAPE = block("caution_tape", ModBlocks.CAUTION_TAPE);
    public static final RegistryObject<Item> HAZARD_BLOCK = block("hazard_block", ModBlocks.HAZARD_BLOCK);
    public static final RegistryObject<Item> REINFORCED_CONCRETE = block("reinforced_concrete", ModBlocks.REINFORCED_CONCRETE);

    public static final RegistryObject<Item> SILO_BLAST_DOOR = ITEMS.register("silo_blast_door",
            () -> new net.minecraft.world.item.BlockItem(ModBlocks.SILO_BLAST_DOOR.get(), new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> ELEVATOR_CALL_PANEL = block("elevator_call_panel", ModBlocks.ELEVATOR_CALL_PANEL);
    public static final RegistryObject<Item> CARGO_ELEVATOR = ITEMS.register("cargo_elevator",
            () -> new com.d4v1dx.cataclysm.item.CargoElevatorItem(new Item.Properties().stacksTo(16)));

    /** Bunker building: the silo doors, the elevator and the whole bunker block set. */
    public static final RegistryObject<CreativeModeTab> BUNKER_TAB = TABS.register("cataclysmx_bunker", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.cataclysmx_bunker"))
            .icon(() -> new ItemStack(SILO_BLAST_DOOR.get()))
            .displayItems((params, out) -> {
                out.accept(SILO_BLAST_DOOR.get());
                out.accept(SILO_HATCH.get());
                out.accept(CARGO_ELEVATOR.get());
                out.accept(ELEVATOR_CALL_PANEL.get());
                out.accept(REINFORCED_CONCRETE.get());
                out.accept(HAZARD_BLOCK.get());
                out.accept(CAUTION_TAPE.get());
                for (RegistryObject<Item> i : BunkerBlocks.ITEMS) out.accept(i.get());
            }).build());

    private static RegistryObject<Item> block(String id, RegistryObject<net.minecraft.world.level.block.Block> b) {
        return ITEMS.register(id, () -> new net.minecraft.world.item.BlockItem(b.get(), new Item.Properties()));
    }

    public static final RegistryObject<Item> MISSILE_LAUNCHER = ITEMS.register("missile_launcher",
            () -> new net.minecraft.world.item.BlockItem(ModBlocks.MISSILE_LAUNCHER.get(), new Item.Properties().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> LAUNCH_PAD = ITEMS.register("launch_pad",
            () -> new net.minecraft.world.item.BlockItem(ModBlocks.LAUNCH_PAD.get(), new Item.Properties().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> STRIKE_CONTROL = ITEMS.register("strike_control",
            () -> new net.minecraft.world.item.BlockItem(ModBlocks.STRIKE_CONTROL.get(), new Item.Properties().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> LINK = ITEMS.register("link",
            () -> new com.d4v1dx.cataclysm.item.LinkItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> PISTOL_AMMO = ITEMS.register("pistol_ammo", () -> new Item(new Item.Properties()));

    /** The mod's own creative inventory tab (like TaCZ): weapons, ammunition and explosives in one place. */
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("cataclysmx", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.cataclysmx"))
            .icon(() -> new ItemStack(PISTOL.get()))
            .displayItems((params, out) -> {
                ItemStack gun = new ItemStack(PISTOL.get());
                PistolItem.setAmmo(gun, PistolItem.MAG + 1);
                out.accept(gun);
                out.accept(PISTOL_AMMO.get());
                out.accept(STRIKE_DESIGNATOR.get());
                out.accept(STRIKE_CONTROL.get());
                out.accept(LINK.get());
                out.accept(MISSILE_LAUNCHER.get());
                out.accept(LAUNCH_PAD.get());
                out.accept(SILO_HATCH.get());
                out.accept(REINFORCED_CONCRETE.get());
                out.accept(HAZARD_BLOCK.get());
                out.accept(CAUTION_TAPE.get());
                out.accept(MISSILE.get());
                out.accept(INCENDIARY_MISSILE.get());
                out.accept(CLUSTER_MISSILE.get());
                out.accept(BUNKER_BUSTER.get());
                out.accept(THERMOBARIC_MISSILE.get());
                out.accept(SMOKE_MISSILE.get());
                out.accept(TACTICAL_NUKE.get());
                out.accept(NUCLEAR_MISSILE.get());
                out.accept(Items.TNT);
                out.accept(Items.TNT_MINECART);
                out.accept(Items.FLINT_AND_STEEL);
                out.accept(Items.FIRE_CHARGE);
                out.accept(Items.END_CRYSTAL);
                out.accept(Items.RESPAWN_ANCHOR);
            })
            .build());

    private ModItems() {
    }
}
