package com.creatoreskim.mcai.network;

import com.creatoreskim.mcai.McAiMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

public final class McAiNetwork {

    private static final String PROTOCOL_VERSION = "2";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(McAiMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, BaseCommandPacket.class,
                BaseCommandPacket::encode, BaseCommandPacket::decode, BaseCommandPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, RequestWorkerListPacket.class,
                RequestWorkerListPacket::encode, RequestWorkerListPacket::decode, RequestWorkerListPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, WorkerListPacket.class,
                WorkerListPacket::encode, WorkerListPacket::decode, WorkerListPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, RunScriptPacket.class,
                RunScriptPacket::encode, RunScriptPacket::decode, RunScriptPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    private McAiNetwork() {
    }
}
