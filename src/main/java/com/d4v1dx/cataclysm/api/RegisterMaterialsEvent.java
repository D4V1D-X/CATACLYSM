package com.d4v1dx.cataclysm.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.Event;

import java.util.function.Predicate;

/**
 * Fired once on {@code MinecraftForge.EVENT_BUS} during common setup (on the main thread) so other mods can register
 * their own material behaviours. Equivalent to calling {@link CataclysmAPI} directly.
 */
public class RegisterMaterialsEvent extends Event {
    public void register(MaterialProfile profile) {
        CataclysmAPI.registerMaterial(profile);
    }

    public void assign(Block block, ResourceLocation materialId) {
        CataclysmAPI.assign(block, materialId);
    }

    public void assign(TagKey<Block> tag, ResourceLocation materialId) {
        CataclysmAPI.assign(tag, materialId);
    }

    public void assign(Predicate<BlockState> predicate, ResourceLocation materialId, int priority) {
        CataclysmAPI.assign(predicate, materialId, priority);
    }
}
