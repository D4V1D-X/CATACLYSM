package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/** A missile to load into a Missile Launcher. Each kind has its own warhead, paint scheme and size. */
public class MissileItem extends Item {
    public static final int HE = 0, NUCLEAR = 1, INCENDIARY = 2, CLUSTER = 3, BUNKER_BUSTER = 4, THERMOBARIC = 5, SMOKE = 6, TACTICAL_NUKE = 7;
    public static final int KINDS = 8;

    /** Look and description of each kind. Colours are 0xRRGGBB; band2 = -1 for none; hazard = yellow-black bands. */
    public record Spec(String name, float length, float radius, float nose, int body, int noseColor, int band, int band2,
                       boolean hazard, String line1, String line2) {
    }

    public static final Spec[] SPECS = {
            new Spec("Cruise Missile", 3.2f, 0.22f, 0.75f, 0xEFEFEB, 0xD02020, 0x262626, -1, false,
                    "High-explosive warhead.", "A big crater where it lands."),
            new Spec("Nuclear Missile", 7.6f, 0.52f, 1.7f, 0xEDEDEA, 0x1E1E20, 0xF0C818, 0x151515, true,
                    "Strategic nuclear warhead: a city-sized blast wave,", "a crater, firestorm and a mushroom cloud."),
            new Spec("Incendiary Missile", 3.2f, 0.22f, 0.75f, 0x7A2A1A, 0xF07010, 0xF0B020, 0x202020, false,
                    "Small blast that rains fire over", "a wide area."),
            new Spec("Cluster Missile", 3.6f, 0.25f, 0.8f, 0x4E5A34, 0x2A2F1C, 0xE8C21A, 0x1A1A1A, false,
                    "Bursts in the air above the target and", "carpets it with a dozen bomblets."),
            new Spec("Bunker Buster", 4.0f, 0.24f, 1.3f, 0x3C3F44, 0x6A6E74, 0xC8C8C8, -1, false,
                    "Hardened penetrator: bores deep into the", "ground before it detonates."),
            new Spec("Thermobaric Missile", 3.6f, 0.26f, 0.85f, 0x2A2A2A, 0xF08A10, 0xF08A10, 0x8A1A10, false,
                    "Fuel-air warhead: sprays a fuel cloud, then", "ignites it into a huge fireball and pressure wave."),
            new Spec("Smoke Missile", 2.8f, 0.21f, 0.7f, 0xE6E6E2, 0x3A8A3A, 0x3A8A3A, -1, false,
                    "No blast: releases a huge smoke screen", "that fills streets and buildings."),
            new Spec("Tactical Nuke", 4.6f, 0.34f, 1.1f, 0xE8E8E4, 0x1E1E20, 0xF0C818, 0x151515, true,
                    "Low-yield nuclear warhead: a smaller", "mushroom cloud and blast wave."),
    };

    public final int kind;

    public MissileItem(int kind, Properties props) {
        super(props);
        this.kind = kind;
    }

    public static Spec spec(int kind) {
        return SPECS[Math.max(0, Math.min(KINDS - 1, kind))];
    }

    /** The two nuclear missiles are too big for a Missile Launcher and stand on a Launch Pad. */
    public static boolean needsPad(int kind) {
        return kind == NUCLEAR || kind == TACTICAL_NUKE;
    }

    public static boolean nuclear(int kind) {
        return kind == NUCLEAR || kind == TACTICAL_NUKE;
    }

    /** Rough radius of the damage, for the launcher's map. */
    public static int blastRadius(int kind) {
        return switch (kind) {
            case NUCLEAR -> CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlastRadius);
            case TACTICAL_NUKE -> Math.max(40, CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlastRadius) * 2 / 5);
            case INCENDIARY -> 18;
            case CLUSTER -> 24;
            case THERMOBARIC -> 30;
            case SMOKE -> 36;
            case BUNKER_BUSTER -> 16;
            default -> (int) (CataclysmConfig.getD(CataclysmConfig.COMMON.missilePower) * 1.3);
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Spec s = spec(kind);
        ChatFormatting c = nuclear(kind) ? ChatFormatting.YELLOW : ChatFormatting.GRAY;
        tooltip.add(Component.literal(s.line1()).withStyle(c));
        tooltip.add(Component.literal(s.line2()).withStyle(c));
        tooltip.add(Component.literal(needsPad(kind) ? "Right-click a Launch Pad to load it (too big for a Missile Launcher)."
                : "Right-click a Missile Launcher or Launch Pad to load it.").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Link the launcher to a Strike Control to aim and fire it.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
