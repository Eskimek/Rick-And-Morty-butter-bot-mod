package com.creatoreskim.mcai.registry;

import com.creatoreskim.mcai.McAiMod;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, McAiMod.MOD_ID);

    public static final RegistryObject<Item> WORKER_SPAWN_EGG =
            ITEMS.register("butter_bot_spawn_egg", () -> new ForgeSpawnEggItem(
                    ModEntities.WORKER, 0x4A6EA9, 0xD9C38F, new Item.Properties()));

    public static final RegistryObject<Item> BOT_BASE =
            ITEMS.register("bot_base", () -> new BlockItem(
                    ModBlocks.BOT_BASE.get(), new Item.Properties()));

    public static final RegistryObject<Item> CPU =
            ITEMS.register("cpu", () -> new Item(new Item.Properties()));

    private ModItems() {
    }
}
