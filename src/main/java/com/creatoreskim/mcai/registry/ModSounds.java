package com.creatoreskim.mcai.registry;

import com.creatoreskim.mcai.McAiMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, McAiMod.MOD_ID);

    public static final RegistryObject<SoundEvent> WORKER_SPAWN =
            SOUND_EVENTS.register("butter_bot_spawn", () -> SoundEvent.createVariableRangeEvent(
                    new ResourceLocation(McAiMod.MOD_ID, "butter_bot_spawn")));

    public static final RegistryObject<SoundEvent> WORKER_AMBIENT =
            SOUND_EVENTS.register("butter_bot_ambient", () -> SoundEvent.createVariableRangeEvent(
                    new ResourceLocation(McAiMod.MOD_ID, "butter_bot_ambient")));

    private ModSounds() {
    }
}
