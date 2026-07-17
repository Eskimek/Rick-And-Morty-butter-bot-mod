package com.creatoreskim.mcai.network;

import com.creatoreskim.mcai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RequestWorkerListPacket {

    private final BlockPos basePos;

    public RequestWorkerListPacket(BlockPos basePos) {
        this.basePos = basePos;
    }

    public static void encode(RequestWorkerListPacket packet, FriendlyByteBuf buf) {
        buf.writeBlockPos(packet.basePos);
    }

    public static RequestWorkerListPacket decode(FriendlyByteBuf buf) {
        return new RequestWorkerListPacket(buf.readBlockPos());
    }

    public static void handle(RequestWorkerListPacket packet, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer player = context.get().getSender();

            if (player == null) {
                return;
            }

            if (player.distanceToSqr(Vec3.atCenterOf(packet.basePos)) > 64.0D
                    || !player.serverLevel().getBlockState(packet.basePos).is(ModBlocks.BOT_BASE.get())) {
                return;
            }

            WorkerListPacket.sendTo(player, player.serverLevel(), packet.basePos);
        });
        context.get().setPacketHandled(true);
    }
}
