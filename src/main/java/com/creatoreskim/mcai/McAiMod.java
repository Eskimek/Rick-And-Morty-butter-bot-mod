/*
 *     ______     ______     __  __     __     __    __
 *    /\  ___\   /\  ___\   /\ \/ /    /\ \   /\ "-./  \
 *    \ \  __\   \ \___  \  \ \  _"-.  \ \ \  \ \ \-./\ \
 *     \ \_____\  \/\_____\  \ \_\ \_\  \ \_\  \ \_\ \ \_\
 *      \/_____/   \/_____/   \/_/\/_/   \/_/   \/_/  \/_/
 *
 */
package com.creatoreskim.mcai;

import com.creatoreskim.mcai.command.WorkerCommand;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.network.McAiNetwork;
import com.creatoreskim.mcai.registry.ModBlocks;
import com.creatoreskim.mcai.registry.ModEntities;
import com.creatoreskim.mcai.registry.ModItems;
import com.creatoreskim.mcai.registry.ModSounds;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(McAiMod.MOD_ID)
public class McAiMod {

    public static final String MOD_ID = "butterbot";

    public McAiMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModEntities.ENTITY_TYPES.register(modEventBus);
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);

        modEventBus.addListener(this::onEntityAttributeCreation);
        modEventBus.addListener(this::onBuildCreativeTabContents);

        McAiNetwork.register();

        MinecraftForge.EVENT_BUS.addListener(WorkerCommand::register);
    }

    private void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(ModEntities.WORKER.get(), WorkerEntity.createAttributes().build());
    }

    private void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(ModItems.WORKER_SPAWN_EGG);
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(ModItems.BOT_BASE);
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(ModItems.CPU);
        }
    }
}
