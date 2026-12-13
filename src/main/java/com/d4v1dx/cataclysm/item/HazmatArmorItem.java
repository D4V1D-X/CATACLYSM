package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Lead-lined hazmat gear: each piece keeps out a quarter of the radiation; the full suit keeps out nearly all of it. */
public class HazmatArmorItem extends ArmorItem {
    public static final ArmorMaterial MATERIAL = new ArmorMaterial() {
        @Override
        public int getDurabilityForType(Type t) {
            return new int[]{11, 16, 15, 13}[t.ordinal()] * 12;
        }

        @Override
        public int getDefenseForType(Type t) {
            return switch (t) {
                case HELMET, BOOTS -> 1;
                case LEGGINGS -> 2;
                case CHESTPLATE -> 3;
            };
        }

        @Override
        public int getEnchantmentValue() {
            return 10;
        }

        @Override
        public SoundEvent getEquipSound() {
            return SoundEvents.ARMOR_EQUIP_LEATHER;
        }

        @Override
        public Ingredient getRepairIngredient() {
            return Ingredient.of(NuclearRegistry.LEAD_SHEET.get());
        }

        @Override
        public String getName() {
            return CataclysmMod.MODID + ":hazmat";
        }

        @Override
        public float getToughness() {
            return 0f;
        }

        @Override
        public float getKnockbackResistance() {
            return 0f;
        }
    };

    public HazmatArmorItem(Type type, Properties props) {
        super(MATERIAL, type, props);
    }

    /** Fraction of radiation kept out by what the player wears (0..0.97). */
    public static float protection(Player p) {
        int n = 0;
        for (ItemStack s : p.getArmorSlots()) if (s.getItem() instanceof HazmatArmorItem) n++;
        return n == 4 ? 0.97f : n * 0.24f;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.cataclysmx.hazmat").withStyle(ChatFormatting.YELLOW));
    }
}
