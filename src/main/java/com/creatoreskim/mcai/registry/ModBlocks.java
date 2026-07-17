package com.creatoreskim.mcai.registry;

import com.creatoreskim.mcai.McAiMod;
import com.creatoreskim.mcai.block.BotBaseBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, McAiMod.MOD_ID);

    public static final RegistryObject<Block> BOT_BASE =
            BLOCKS.register("bot_base", () -> new BotBaseBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_MAGENTA)
                            .strength(2.0F)
                            .sound(SoundType.METAL)
                            .noOcclusion()));

    private ModBlocks() {
    }
}
