package com.d4v1dx.cataclysm.material;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.api.MaterialProfile.FragmentShape;
import com.d4v1dx.cataclysm.api.MaterialProfile.ImpactSound;
import com.d4v1dx.cataclysm.api.RegisterMaterialsEvent;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Resolves the {@link MaterialProfile} of a block state. Resolution order:
 * <ol>
 *     <li>{@code materialOverrides} config entries</li>
 *     <li>block tags {@code cataclysmx:materials/<material>} (datapack / modpack friendly)</li>
 *     <li>explicit API assignments (block, then tag)</li>
 *     <li>API predicate rules by priority</li>
 *     <li>inference from vanilla tags and the block's {@link SoundType} - this is what makes most modded blocks work
 *     automatically, because they reuse vanilla sound types</li>
 * </ol>
 * Results are cached per state; the cache is cleared when tags or configs reload.
 */
public final class MaterialRegistry {
    private static final Map<ResourceLocation, MaterialProfile> PROFILES = new LinkedHashMap<>();
    private static final Map<Block, ResourceLocation> BLOCK_ASSIGN = new IdentityHashMap<>();
    private static final List<Map.Entry<TagKey<Block>, ResourceLocation>> TAG_ASSIGN = new ArrayList<>();
    private static final List<Rule> RULES = new ArrayList<>();
    private static final Map<BlockState, MaterialProfile> CACHE = new ConcurrentHashMap<>();
    private static volatile Map<Block, ResourceLocation> configBlocks = Map.of();
    private static volatile List<Map.Entry<TagKey<Block>, ResourceLocation>> configTags = List.of();
    private static volatile List<Map.Entry<TagKey<Block>, ResourceLocation>> materialTags = List.of();
    private static boolean bootstrapped;

    public static MaterialProfile STONE, GLASS, WOOD, DIRT, SAND, GRAVEL, LEAVES, METAL, CLOTH, SNOW, ICE, PLANT, GENERIC;

    private record Rule(Predicate<BlockState> predicate, ResourceLocation id, int priority) {
    }

    private MaterialRegistry() {
    }

    static {
        registerDefaults();
    }

    private static ResourceLocation rl(String p) {
        return CataclysmMod.id(p);
    }

    private static void registerDefaults() {
        STONE = reg(MaterialProfile.builder(rl("stone")).durability(1.0f).density(2.6f).restitution(0.22f)
                .fragments(FragmentShape.CHUNK, 0.30f, 4).dust(1.0f).smokeDarkness(0.25f).collapseSpan(5f).sound(ImpactSound.STONE).build());
        GLASS = reg(MaterialProfile.builder(rl("glass")).durability(0.55f).density(2.5f).restitution(0.3f).brittle(true)
                .fragments(FragmentShape.SHARD, 0.13f, 8).dust(0.08f).smokeDarkness(0.1f).collapseSpan(1f).sound(ImpactSound.GLASS).build());
        WOOD = reg(MaterialProfile.builder(rl("wood")).durability(1.0f).density(0.7f).restitution(0.4f)
                .fragments(FragmentShape.SPLINTER, 0.36f, 4).dust(0.35f).smokeDarkness(0.8f).burns(true).collapseSpan(7f).sound(ImpactSound.WOOD).build());
        DIRT = reg(MaterialProfile.builder(rl("dirt")).durability(1.0f).density(1.5f).restitution(0.08f)
                .fragments(FragmentShape.CLUMP, 0.22f, 3).dust(2.2f).smokeDarkness(0.2f).collapseSpan(1.5f).sound(ImpactSound.DIRT).build());
        SAND = reg(MaterialProfile.builder(rl("sand")).durability(1.0f).density(1.6f).restitution(0.05f).scatters(true)
                .fragments(FragmentShape.GRAIN, 0.08f, 7).dust(1.8f).smokeDarkness(0.1f).collapseSpan(0.5f).sound(ImpactSound.DIRT).build());
        GRAVEL = reg(MaterialProfile.builder(rl("gravel")).durability(1.0f).density(1.8f).restitution(0.15f).scatters(true)
                .fragments(FragmentShape.CHUNK, 0.13f, 6).dust(1.3f).smokeDarkness(0.2f).collapseSpan(0.5f).sound(ImpactSound.STONE).build());
        LEAVES = reg(MaterialProfile.builder(rl("leaves")).durability(1.0f).density(0.2f).restitution(0.05f).scatters(true)
                .fragments(FragmentShape.LEAF, 0.17f, 6).dust(0.1f).smokeDarkness(0.55f).burns(true).collapseSpan(3f).sound(ImpactSound.SOFT).build());
        METAL = reg(MaterialProfile.builder(rl("metal")).durability(1.35f).density(7.8f).restitution(0.18f)
                .fragments(FragmentShape.CHUNK, 0.22f, 2).dust(0.2f).smokeDarkness(0.3f).collapseSpan(12f).sound(ImpactSound.METAL).build());
        CLOTH = reg(MaterialProfile.builder(rl("cloth")).durability(1.0f).density(0.3f).restitution(0.05f)
                .fragments(FragmentShape.LEAF, 0.2f, 4).dust(0.3f).smokeDarkness(0.75f).burns(true).collapseSpan(2f).sound(ImpactSound.SOFT).build());
        SNOW = reg(MaterialProfile.builder(rl("snow")).durability(1.0f).density(0.3f).restitution(0.02f).scatters(true)
                .fragments(FragmentShape.GRAIN, 0.1f, 6).dust(2.4f).smokeDarkness(0.0f).collapseSpan(1f).sound(ImpactSound.SOFT).build());
        ICE = reg(MaterialProfile.builder(rl("ice")).durability(0.8f).density(0.92f).restitution(0.25f).brittle(true)
                .fragments(FragmentShape.SHARD, 0.16f, 6).dust(0.4f).smokeDarkness(0.0f).collapseSpan(3f).sound(ImpactSound.GLASS).build());
        PLANT = reg(MaterialProfile.builder(rl("plant")).durability(1.0f).density(0.25f).restitution(0.05f).scatters(true)
                .fragments(FragmentShape.LEAF, 0.13f, 3).dust(0.1f).smokeDarkness(0.5f).burns(true).collapseSpan(1f).sound(ImpactSound.SOFT).build());
        GENERIC = reg(MaterialProfile.builder(rl("generic")).durability(1.0f).density(2.0f).restitution(0.25f)
                .fragments(FragmentShape.CHUNK, 0.24f, 3).dust(0.8f).smokeDarkness(0.35f).collapseSpan(4f).sound(ImpactSound.STONE).build());
    }

    private static MaterialProfile reg(MaterialProfile p) {
        PROFILES.put(p.id, p);
        return p;
    }

    /** Called during common setup. Lets other mods register their materials. */
    public static synchronized void bootstrap() {
        if (bootstrapped) return;
        bootstrapped = true;
        try {
            MinecraftForge.EVENT_BUS.post(new RegisterMaterialsEvent());
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("A mod failed while registering CATACLYSM materials", t);
        }
        rebuildTagKeys();
        CataclysmMod.LOGGER.info("CATACLYSM material registry ready: {} materials, {} block assignments, {} rules",
                PROFILES.size(), BLOCK_ASSIGN.size(), RULES.size());
    }

    public static synchronized void register(MaterialProfile profile) {
        PROFILES.put(profile.id, profile);
        rebuildTagKeys();
        invalidate();
    }

    public static synchronized void assign(Block block, ResourceLocation id) {
        BLOCK_ASSIGN.put(block, id);
        invalidate();
    }

    public static synchronized void assign(TagKey<Block> tag, ResourceLocation id) {
        TAG_ASSIGN.add(Map.entry(tag, id));
        invalidate();
    }

    public static synchronized void assign(Predicate<BlockState> predicate, ResourceLocation id, int priority) {
        RULES.add(new Rule(predicate, id, priority));
        RULES.sort(Comparator.comparingInt(Rule::priority).reversed());
        invalidate();
    }

    public static MaterialProfile byId(ResourceLocation id) {
        MaterialProfile p = PROFILES.get(id);
        return p != null ? p : GENERIC;
    }

    public static void invalidate() {
        CACHE.clear();
    }

    private static void rebuildTagKeys() {
        List<Map.Entry<TagKey<Block>, ResourceLocation>> list = new ArrayList<>();
        for (ResourceLocation id : PROFILES.keySet()) {
            list.add(Map.entry(TagKey.create(Registries.BLOCK, new ResourceLocation(CataclysmMod.MODID, "materials/" + id.getPath())), id));
        }
        materialTags = list;
    }

    /** Re-reads {@code materialOverrides} from the common config. */
    public static void reloadConfig() {
        Map<Block, ResourceLocation> blocks = new IdentityHashMap<>();
        List<Map.Entry<TagKey<Block>, ResourceLocation>> tags = new ArrayList<>();
        List<? extends String> entries;
        try {
            entries = CataclysmConfig.COMMON.materialOverrides.get();
        } catch (IllegalStateException e) {
            return;
        }
        for (String raw : entries) {
            String[] parts = raw.split("=", 2);
            if (parts.length != 2) continue;
            String key = parts[0].trim();
            String val = parts[1].trim();
            ResourceLocation matId = val.contains(":") ? ResourceLocation.tryParse(val) : rl(val);
            if (matId == null || !PROFILES.containsKey(matId)) {
                CataclysmMod.LOGGER.warn("Unknown CATACLYSM material in override '{}'", raw);
                continue;
            }
            if (key.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(key.substring(1));
                if (tagId != null) tags.add(Map.entry(TagKey.create(Registries.BLOCK, tagId), matId));
            } else {
                ResourceLocation blockId = ResourceLocation.tryParse(key);
                if (blockId != null && BuiltInRegistries.BLOCK.containsKey(blockId)) {
                    blocks.put(BuiltInRegistries.BLOCK.get(blockId), matId);
                } else {
                    CataclysmMod.LOGGER.warn("Unknown block in CATACLYSM override '{}'", raw);
                }
            }
        }
        configBlocks = blocks;
        configTags = tags;
        invalidate();
    }

    public static MaterialProfile get(BlockState state) {
        MaterialProfile cached = CACHE.get(state);
        if (cached != null) return cached;
        MaterialProfile resolved;
        try {
            resolved = resolve(state);
        } catch (Throwable t) {
            resolved = GENERIC;
        }
        CACHE.put(state, resolved);
        return resolved;
    }

    private static MaterialProfile resolve(BlockState state) {
        Block block = state.getBlock();
        ResourceLocation id = configBlocks.get(block);
        if (id != null) return byId(id);
        for (var e : configTags) if (state.is(e.getKey())) return byId(e.getValue());
        for (var e : materialTags) if (state.is(e.getKey())) return byId(e.getValue());
        synchronized (MaterialRegistry.class) {
            id = BLOCK_ASSIGN.get(block);
            if (id != null) return byId(id);
            for (var e : TAG_ASSIGN) if (state.is(e.getKey())) return byId(e.getValue());
            for (Rule r : RULES) if (r.predicate.test(state)) return byId(r.id);
        }
        return infer(state);
    }

    @SuppressWarnings("deprecation")
    private static MaterialProfile infer(BlockState state) {
        if (state.is(BlockTags.LEAVES)) return LEAVES;
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_FENCES) || state.is(BlockTags.WOODEN_DOORS)) return WOOD;
        if (state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.BEDS)) return CLOTH;
        if (state.is(BlockTags.SAND)) return SAND;
        if (state.is(BlockTags.ICE)) return ICE;
        if (state.is(BlockTags.SNOW)) return SNOW;
        if (state.is(BlockTags.IMPERMEABLE)) return GLASS; // all glass blocks in vanilla (and most mods)
        if (state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS) || state.is(BlockTags.CROPS)
                || state.is(BlockTags.REPLACEABLE_BY_TREES)) return PLANT;

        SoundType s = state.getSoundType();
        if (s == SoundType.GLASS) return GLASS;
        if (s == SoundType.WOOD || s == SoundType.NETHER_WOOD || s == SoundType.BAMBOO_WOOD || s == SoundType.CHERRY_WOOD
                || s == SoundType.LADDER || s == SoundType.SCAFFOLDING || s == SoundType.BAMBOO) return WOOD;
        if (s == SoundType.METAL || s == SoundType.ANVIL || s == SoundType.COPPER || s == SoundType.NETHERITE_BLOCK
                || s == SoundType.CHAIN || s == SoundType.LANTERN) return METAL;
        if (s == SoundType.SAND) return SAND;
        if (s == SoundType.GRAVEL) return GRAVEL;
        if (s == SoundType.GRASS || s == SoundType.ROOTED_DIRT || s == SoundType.MUD || s == SoundType.MOSS
                || s == SoundType.WET_GRASS) {
            return isPassable(state) ? PLANT : DIRT;
        }
        if (s == SoundType.AZALEA_LEAVES || s == SoundType.CHERRY_LEAVES) return LEAVES;
        if (s == SoundType.CROP || s == SoundType.VINE || s == SoundType.SWEET_BERRY_BUSH || s == SoundType.LILY_PAD) return PLANT;
        if (s == SoundType.WOOL) return CLOTH;
        if (s == SoundType.SNOW || s == SoundType.POWDER_SNOW) return SNOW;
        if (s == SoundType.AMETHYST || s == SoundType.AMETHYST_CLUSTER) return GLASS;
        if (s == SoundType.STONE || s == SoundType.DEEPSLATE || s == SoundType.BASALT || s == SoundType.NETHERRACK
                || s == SoundType.NETHER_BRICKS || s == SoundType.TUFF || s == SoundType.CALCITE || s == SoundType.POLISHED_DEEPSLATE
                || s == SoundType.DEEPSLATE_BRICKS || s == SoundType.DEEPSLATE_TILES || s == SoundType.BONE_BLOCK
                || s == SoundType.MUD_BRICKS || s == SoundType.PACKED_MUD) return STONE;
        if (isPassable(state)) return PLANT;
        return GENERIC;
    }

    private static boolean isPassable(BlockState state) {
        try {
            return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isVegetation(BlockState state) {
        MaterialProfile p = get(state);
        return (p == PLANT || p == LEAVES) && isPassable(state);
    }
}
