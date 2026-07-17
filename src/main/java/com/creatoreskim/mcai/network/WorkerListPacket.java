package com.creatoreskim.mcai.network;

import com.creatoreskim.mcai.entity.WorkerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public class WorkerListPacket {

    public record WorkerEntry(UUID id, String name, String status, String script, int fuelTicks) {
    }

    private static final double WORKER_SEARCH_RADIUS = 128.0D;

    private final List<WorkerEntry> entries;

    public WorkerListPacket(List<WorkerEntry> entries) {
        this.entries = entries;
    }

    public List<WorkerEntry> entries() {
        return entries;
    }

    public static void sendTo(ServerPlayer player, ServerLevel level, BlockPos basePos) {
        List<WorkerEntity> workers = level.getEntitiesOfClass(
                WorkerEntity.class,
                new AABB(basePos).inflate(WORKER_SEARCH_RADIUS),
                worker -> worker.isOwnedBy(player));

        workers.sort(Comparator.comparingDouble(
                worker -> worker.distanceToSqr(Vec3.atCenterOf(basePos))));

        List<WorkerEntry> entries = new ArrayList<>();
        for (WorkerEntity worker : workers) {
            entries.add(new WorkerEntry(
                    worker.getUUID(),
                    worker.getName().getString(),
                    worker.describeShortStatus(),
                    worker.getLuaScript(),
                    worker.getFuelTicks()));
        }

        McAiNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new WorkerListPacket(entries));
    }

    public static void encode(WorkerListPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.entries.size());

        for (WorkerEntry entry : packet.entries) {
            buf.writeUUID(entry.id());
            buf.writeUtf(entry.name(), 64);
            buf.writeUtf(entry.status(), 128);
            buf.writeUtf(entry.script(), RunScriptPacket.MAX_SCRIPT_LENGTH);
            buf.writeVarInt(entry.fuelTicks());
        }
    }

    public static WorkerListPacket decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<WorkerEntry> entries = new ArrayList<>(size);

        for (int i = 0; i < size; i++) {
            entries.add(new WorkerEntry(buf.readUUID(), buf.readUtf(64), buf.readUtf(128),
                    buf.readUtf(RunScriptPacket.MAX_SCRIPT_LENGTH), buf.readVarInt()));
        }

        return new WorkerListPacket(entries);
    }

    public static void handle(WorkerListPacket packet, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.creatoreskim.mcai.client.ClientPacketHandlers.handleWorkerList(packet)));
        context.get().setPacketHandled(true);
    }
}
