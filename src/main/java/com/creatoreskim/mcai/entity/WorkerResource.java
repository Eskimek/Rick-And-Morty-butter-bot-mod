package com.creatoreskim.mcai.entity;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.function.Predicate;

public enum WorkerResource {
    DIAMOND("diamond", -58,
            state -> state.is(Tags.Blocks.ORES_DIAMOND),
            stack -> stack.is(Items.DIAMOND)),
    IRON("iron", 15,
            state -> state.is(Tags.Blocks.ORES_IRON),
            stack -> stack.is(Items.RAW_IRON) || stack.is(Items.IRON_INGOT)),
    GOLD("gold", -16,
            state -> state.is(Tags.Blocks.ORES_GOLD),
            stack -> stack.is(Items.RAW_GOLD) || stack.is(Items.GOLD_INGOT)),
    COPPER("copper", 48,
            state -> state.is(Tags.Blocks.ORES_COPPER),
            stack -> stack.is(Items.RAW_COPPER)),
    COAL("coal", 45,
            state -> state.is(Tags.Blocks.ORES_COAL),
            stack -> stack.is(Items.COAL)),
    REDSTONE("redstone", -58,
            state -> state.is(Tags.Blocks.ORES_REDSTONE),
            stack -> stack.is(Items.REDSTONE)),
    LAPIS("lapis", 0,
            state -> state.is(Tags.Blocks.ORES_LAPIS),
            stack -> stack.is(Items.LAPIS_LAZULI)),
    EMERALD("emerald", 100,
            state -> state.is(Tags.Blocks.ORES_EMERALD),
            stack -> stack.is(Items.EMERALD)),
    WOOD("wood", null,
            state -> state.is(BlockTags.LOGS),
            stack -> stack.is(ItemTags.LOGS));

    private final String id;
    @Nullable
    private final Integer optimalY;
    private final Predicate<BlockState> blockPredicate;
    private final Predicate<ItemStack> itemPredicate;

    WorkerResource(String id, @Nullable Integer optimalY,
                   Predicate<BlockState> blockPredicate, Predicate<ItemStack> itemPredicate) {
        this.id = id;
        this.optimalY = optimalY;
        this.blockPredicate = blockPredicate;
        this.itemPredicate = itemPredicate;
    }

    public String getId() {
        return id;
    }

    public boolean isUnderground() {
        return optimalY != null;
    }

    public int getOptimalY() {
        return optimalY == null ? 0 : optimalY;
    }

    public boolean matchesBlock(BlockState state) {
        return blockPredicate.test(state);
    }

    public boolean matchesItem(ItemStack stack) {
        return itemPredicate.test(stack);
    }

    @Nullable
    public static WorkerResource byId(String id) {
        for (WorkerResource resource : values()) {
            if (resource.id.equalsIgnoreCase(id)) {
                return resource;
            }
        }
        return null;
    }
}
