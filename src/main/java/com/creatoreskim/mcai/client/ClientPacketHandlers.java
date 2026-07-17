package com.creatoreskim.mcai.client;

import com.creatoreskim.mcai.network.WorkerListPacket;
import net.minecraft.client.Minecraft;

public final class ClientPacketHandlers {

    public static void handleWorkerList(WorkerListPacket packet) {
        if (Minecraft.getInstance().screen instanceof BotBaseScreen screen) {
            screen.setWorkers(packet.entries());
        }
    }

    private ClientPacketHandlers() {
    }
}
