package com.d4v1dx.cataclysm.client.gui;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.config.QualityPreset;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * In-game settings: open from Mods > CATACLYSM > Config, the optional key binding, or /cataclysmfx settings.
 * "Visuals" edits your client config (with Low/Medium/High/Ultra/Cinematic presets); "World" edits gameplay settings,
 * which apply to single-player worlds and to servers you host from this game.
 */
public class CataclysmConfigScreen extends Screen {
    private final Screen parent;
    private boolean worldTab;
    private int page;

    private interface Opt {
        AbstractWidget create(int x, int y, int w);
    }

    public CataclysmConfigScreen(Screen parent) {
        super(Component.literal("CATACLYSM Settings"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ option factories

    private Opt slider(String label, ForgeConfigSpec.DoubleValue v, double min, double max, boolean client) {
        return (x, y, w) -> new Slider(x, y, w, label, min, max, CataclysmConfig.get(v), false, d -> {
            v.set(d);
            if (client) markCustom();
        });
    }

    private Opt islider(String label, ForgeConfigSpec.IntValue v, int min, int max, boolean client) {
        return (x, y, w) -> new Slider(x, y, w, label, min, max, CataclysmConfig.get(v), true, d -> {
            v.set((int) Math.round(d));
            if (client) markCustom();
        });
    }

    private Opt toggle(String label, ForgeConfigSpec.BooleanValue v, boolean client) {
        return (x, y, w) -> CycleButton.onOffBuilder(CataclysmConfig.get(v)).create(x, y, w, 20, Component.literal(label), (b, val) -> {
            v.set(val);
            if (client) markCustom();
        });
    }

    private void markCustom() {
        CataclysmConfig.CLIENT.preset.set(QualityPreset.CUSTOM);
    }

    private List<Opt> visualOptions() {
        CataclysmConfig.Client c = CataclysmConfig.CLIENT;
        List<Opt> l = new ArrayList<>();
        l.add((x, y, w) -> Button.builder(Component.literal("Preset: " + CataclysmConfig.get(c.preset)), b -> {
            c.applyPreset(CataclysmConfig.get(c.preset).next());
            rebuild();
        }).bounds(x, y, w, 20).build());
        l.add(islider("Explosion quality", c.explosionQuality, 0, 3, true));
        l.add(islider("Particle limit", c.particleLimit, 500, 40000, true));
        l.add(slider("Smoke density", c.smokeDensity, 0, 3, true));
        l.add(slider("Lingering smoke", c.lingeringSmoke, 0, 4, true));
        l.add(slider("Debris quantity", c.debrisQuantity, 0, 3, true));
        l.add(islider("Debris linger (s)", c.debrisLingerSeconds, 2, 600, true));
        l.add(islider("Physics quality", c.physicsQuality, 0, 3, true));
        l.add(islider("Simulation distance", c.simulationDistance, 16, 512, true));
        l.add(slider("Screen shake", c.screenShake, 0, 3, true));
        l.add(slider("Flash intensity", c.flashIntensity, 0, 2, true));
        l.add(slider("Wind strength", c.windStrength, 0, 3, true));
        l.add(toggle("Shockwaves", c.shockwaveEffects, true));
        l.add(toggle("Heat distortion", c.heatDistortion, true));
        l.add(toggle("Camera effects", c.cameraEffects, true));
        l.add(toggle("Fire effects", c.fireEffects, true));
        l.add(islider("Fire effect radius", c.fireEffectRadius, 8, 96, true));
        l.add(toggle("Scorch decals", c.scorchDecals, true));
        l.add(toggle("Hide vanilla blast", c.replaceVanillaExplosions, true));
        l.add(toggle("Sound effects", c.soundEffects, true));
        l.add(toggle("Multithreading", c.multithreading, true));
        return l;
    }

    private List<Opt> worldOptions() {
        CataclysmConfig.Common c = CataclysmConfig.COMMON;
        List<Opt> l = new ArrayList<>();
        l.add(toggle("Destruction", c.enableDestruction, false));
        l.add(slider("Destruction intensity", c.destructionIntensity, 0.1, 5, false));
        l.add(slider("Block resistance", c.blockResistanceMultiplier, 0.1, 10, false));
        l.add(slider("Crater irregularity", c.craterIrregularity, 0, 1, false));
        l.add(islider("Progressive ticks", c.progressiveDestructionTicks, 0, 40, false));
        l.add(toggle("Crack damage", c.crackDamage, false));
        l.add(toggle("Structural collapse", c.structuralCollapse, false));
        l.add(islider("Max collapse blocks", c.maxCollapseBlocks, 0, 8192, false));
        l.add(toggle("Environmental damage", c.environmentalDamage, false));
        l.add(slider("Overpressure range", c.overpressureRange, 0, 8, false));
        l.add(toggle("Vegetation damage", c.vegetationDamage, false));
        l.add(toggle("Scorch terrain", c.scorchTerrain, false));
        l.add(toggle("Light flash", c.lightFlash, false));
        l.add(slider("Explosion ignition", c.explosionIgnition, 0, 1, false));
        l.add(slider("Fire spread", c.fireSpreadMultiplier, 0, 5, false));
        l.add(slider("Fire damage", c.fireDamageMultiplier, 0, 10, false));
        l.add(islider("Burning remnants (s)", c.burningRemnantSeconds, 0, 3600, false));
        l.add(slider("Bonus knockback", c.bonusKnockback, 0, 5, false));
        l.add(islider("Effect range", c.effectRange, 32, 1024, false));
        return l;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        int colW = Math.min(180, (width - 30) / 2);
        int left = width / 2 - colW - 5, right = width / 2 + 5;
        addRenderableWidget(Button.builder(Component.literal(worldTab ? "Visuals" : "[ Visuals ]"), b -> {
            worldTab = false;
            page = 0;
            rebuild();
        }).bounds(width / 2 - 105, 22, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal(worldTab ? "[ World ]" : "World"), b -> {
            worldTab = true;
            page = 0;
            rebuild();
        }).bounds(width / 2 + 5, 22, 100, 20).build());

        List<Opt> opts = worldTab ? worldOptions() : visualOptions();
        int top = 50, step = 22;
        int rows = Math.max(2, (height - top - 34) / step);
        int perPage = rows * 2;
        int pages = (opts.size() + perPage - 1) / perPage;
        page = Math.max(0, Math.min(page, pages - 1));
        for (int i = page * perPage, k = 0; i < opts.size() && k < perPage; i++, k++) {
            int col = k / rows, row = k % rows;
            addRenderableWidget(opts.get(i).create(col == 0 ? left : right, top + row * step, colW));
        }
        int by = height - 26;
        if (pages > 1) {
            final int total = pages;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> {
                page = (page - 1 + total) % total;
                rebuild();
            }).bounds(width / 2 - 160, by, 40, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> {
                page = (page + 1) % total;
                rebuild();
            }).bounds(width / 2 + 120, by, 40, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(width / 2 - 75, by, 150, 20).build());
    }

    private void rebuild() {
        clearWidgets();
        init();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        if (worldTab) {
            g.drawCenteredString(font, Component.literal("Gameplay settings: apply to single-player and worlds you host"), width / 2, height - 38, 0xA0A0A0);
        }
    }

    @Override
    public void onClose() {
        try {
            CataclysmConfig.CLIENT_SPEC.save();
            CataclysmConfig.COMMON_SPEC.save();
        } catch (Exception ignored) {
        }
        FxSettings.refresh();
        MaterialRegistry.reloadConfig();
        Minecraft.getInstance().setScreen(parent);
    }

    private static final class Slider extends AbstractSliderButton {
        private final String label;
        private final double min, max;
        private final boolean integer;
        private final Consumer<Double> setter;

        Slider(int x, int y, int w, String label, double min, double max, double current, boolean integer, Consumer<Double> setter) {
            super(x, y, w, 20, Component.empty(), (current - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.integer = integer;
            this.setter = setter;
            updateMessage();
        }

        private double current() {
            double v = min + (max - min) * value;
            return integer ? Math.round(v) : Math.round(v * 100.0) / 100.0;
        }

        @Override
        protected void updateMessage() {
            double v = current();
            setMessage(Component.literal(label + ": " + (integer ? String.valueOf((long) v) : String.format("%.2f", v))));
        }

        @Override
        protected void applyValue() {
            setter.accept(current());
        }
    }
}
