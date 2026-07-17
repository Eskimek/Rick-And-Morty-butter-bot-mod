package com.creatoreskim.mcai.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

public final class BotBaseScreenOpener {

    public static void open(BlockPos pos) {
        Minecraft.getInstance().setScreen(new BotBaseScreen(pos));
    }

    private BotBaseScreenOpener() {
    }
}
