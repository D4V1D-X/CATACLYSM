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
    public static final RegistryObject<Item> PISTOL_AMMO = ITEMS.register("pistol_ammo", () -> new Item(new Item.Properties()));

    /** The mod's own creative inventory tab (like TaCZ): weapons, ammunition and explosives in one place. */
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("cataclysmx", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.cataclysmx"))
            .icon(() -> new ItemStack(PISTOL.get()))
            .displayItems((params, out) -> {
                ItemStack gun = new ItemStack(PISTOL.get());
                PistolItem.setAmmo(gun, PistolItem.MAG + 1);
                out.accept(gun);
                out.accept(new ItemStack(PISTOL_AMMO.get(), 64));
                out.accept(STRIKE_DESIGNATOR.get());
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
