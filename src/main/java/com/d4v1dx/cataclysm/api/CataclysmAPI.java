package com.d4v1dx.cataclysm.api;

import com.d4v1dx.cataclysm.material.MaterialRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Public entry point for other mods.
 *
 * <p>Register during {@link RegisterMaterialsEvent} (fired on the Forge event bus during common setup), or call these
 * methods from your own common-setup {@code enqueueWork}. Modpack makers can also use block tags
 * ({@code cataclysmx:materials/<name>}) or the {@code materialOverrides} config option.</p>
 *
 * <pre>{@code
 * @SubscribeEvent
 * public static void onMaterials(RegisterMaterialsEvent e) {
 *     MaterialProfile reinforced = MaterialProfile.builder(new ResourceLocation("mymod", "reinforced"))
 *         .durability(4f).density(5f).fragments(MaterialProfile.FragmentShape.CHUNK, 0.3f, 3).collapseSpan(12).build();
 *     e.register(reinforced);
 *     e.assign(MyBlocks.REINFORCED_WALL.get(), reinforced.id);
 * }
 * }</pre>
 */
public final class CataclysmAPI {
    private CataclysmAPI() {
    }

    /** Registers (or replaces) a material profile. */
    public static void registerMaterial(MaterialProfile profile) {
        MaterialRegistry.register(profile);
    }

    /** Makes every state of {@code block} use the given material. Highest priority after config overrides. */
    public static void assign(Block block, ResourceLocation materialId) {
        MaterialRegistry.assign(block, materialId);
    }

    /** Makes every block in the tag use the given material. */
    public static void assign(TagKey<Block> tag, ResourceLocation materialId) {
        MaterialRegistry.assign(tag, materialId);
    }

    /** Arbitrary rule, checked in descending priority order after block and tag assignments. */
    public static void assign(Predicate<BlockState> predicate, ResourceLocation materialId, int priority) {
        MaterialRegistry.assign(predicate, materialId, priority);
    }

    /** Resolves the material a state behaves as. Never null. */
    public static MaterialProfile getMaterial(BlockState state) {
        return MaterialRegistry.get(state);
    }

    public static MaterialProfile getMaterial(ResourceLocation id) {
        return MaterialRegistry.byId(id);
    }
}
