package com.d4v1dx.cataclysm.api;

import net.minecraft.resources.ResourceLocation;

/**
 * Physical behaviour of a class of blocks under blast loading. Immutable; create with {@link #builder(ResourceLocation)}.
 *
 * <ul>
 *     <li>{@code durability} multiplies the block's own blast resistance.</li>
 *     <li>{@code density} (~g/cm3) drives debris mass: heavier fragments fly slower, bounce less and feel less drag.</li>
 *     <li>{@code brittle} materials (glass, ice) shatter from the overpressure wave far outside the crater.</li>
 *     <li>{@code collapseSpan} is how many blocks the material can bridge horizontally without support.</li>
 * </ul>
 */
public final class MaterialProfile {
    public final ResourceLocation id;
    public final float durability;
    public final float density;
    public final float restitution;
    public final boolean brittle;
    public final FragmentShape shape;
    public final float fragmentSize;
    public final int fragmentsPerBlock;
    public final float dustAmount;
    public final float smokeDarkness;
    public final boolean burns;
    public final boolean scatters;
    public final float collapseSpan;
    public final ImpactSound sound;

    private MaterialProfile(Builder b) {
        this.id = b.id;
        this.durability = b.durability;
        this.density = b.density;
        this.restitution = b.restitution;
        this.brittle = b.brittle;
        this.shape = b.shape;
        this.fragmentSize = b.fragmentSize;
        this.fragmentsPerBlock = b.fragmentsPerBlock;
        this.dustAmount = b.dustAmount;
        this.smokeDarkness = b.smokeDarkness;
        this.burns = b.burns;
        this.scatters = b.scatters;
        this.collapseSpan = b.collapseSpan;
        this.sound = b.sound;
    }

    public static Builder builder(ResourceLocation id) {
        return new Builder(id);
    }

    public Builder toBuilder(ResourceLocation newId) {
        Builder b = new Builder(newId);
        b.durability = durability;
        b.density = density;
        b.restitution = restitution;
        b.brittle = brittle;
        b.shape = shape;
        b.fragmentSize = fragmentSize;
        b.fragmentsPerBlock = fragmentsPerBlock;
        b.dustAmount = dustAmount;
        b.smokeDarkness = smokeDarkness;
        b.burns = burns;
        b.scatters = scatters;
        b.collapseSpan = collapseSpan;
        b.sound = sound;
        return b;
    }

    @Override
    public String toString() {
        return "MaterialProfile[" + id + "]";
    }

    public enum FragmentShape {
        /** Irregular heavy cuboids (stone, concrete, metal). */
        CHUNK,
        /** Thin flat slivers (glass, ice). */
        SHARD,
        /** Long thin sticks (wood). */
        SPLINTER,
        /** Tiny grains (sand, snow). */
        GRAIN,
        /** Flat fluttering flakes (leaves, plants, cloth scraps). */
        LEAF,
        /** Soft lumps (dirt, wool, clay). */
        CLUMP
    }

    public enum ImpactSound {STONE, WOOD, GLASS, DIRT, METAL, SOFT}

    public static final class Builder {
        private final ResourceLocation id;
        private float durability = 1.0f;
        private float density = 2.0f;
        private float restitution = 0.3f;
        private boolean brittle = false;
        private FragmentShape shape = FragmentShape.CHUNK;
        private float fragmentSize = 0.28f;
        private int fragmentsPerBlock = 3;
        private float dustAmount = 1.0f;
        private float smokeDarkness = 0.35f;
        private boolean burns = false;
        private boolean scatters = false;
        private float collapseSpan = 4f;
        private ImpactSound sound = ImpactSound.STONE;

        private Builder(ResourceLocation id) {
            this.id = id;
        }

        public Builder durability(float v) { this.durability = v; return this; }
        public Builder density(float v) { this.density = v; return this; }
        public Builder restitution(float v) { this.restitution = v; return this; }
        public Builder brittle(boolean v) { this.brittle = v; return this; }
        public Builder fragments(FragmentShape shape, float size, int perBlock) { this.shape = shape; this.fragmentSize = size; this.fragmentsPerBlock = perBlock; return this; }
        public Builder dust(float v) { this.dustAmount = v; return this; }
        public Builder smokeDarkness(float v) { this.smokeDarkness = v; return this; }
        public Builder burns(boolean v) { this.burns = v; return this; }
        public Builder scatters(boolean v) { this.scatters = v; return this; }
        public Builder collapseSpan(float v) { this.collapseSpan = v; return this; }
        public Builder sound(ImpactSound v) { this.sound = v; return this; }

        public MaterialProfile build() {
            return new MaterialProfile(this);
        }
    }
}
