package com.creatoreskim.mcai.registry;

import com.creatoreskim.mcai.McAiMod;
import com.creatoreskim.mcai.entity.WorkerEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, McAiMod.MOD_ID);

    public static final RegistryObject<EntityType<WorkerEntity>> WORKER =
            ENTITY_TYPES.register("butter_bot", () -> EntityType.Builder
                    .of(WorkerEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.9F)
                    .clientTrackingRange(10)
                    .build("butter_bot"));

    private ModEntities() {
    }
}
