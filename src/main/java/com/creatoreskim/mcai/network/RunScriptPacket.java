package com.creatoreskim.mcai.network;

import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.UUID;
import java.util.function.Supplier;

public class RunScriptPacket {

    public static final int MAX_SCRIPT_LENGTH = 8000;

    private final BlockPos basePos;
    @Nullable
    private final UUID workerId;
    private final String script;
    private final boolean run;

    public RunScriptPacket(BlockPos basePos, @Nullable UUID workerId, String script, boolean run) {
        this.basePos = basePos;
        this.workerId = workerId;
        this.script = script;
        this.run = run;
    }

    public static void encode(RunScriptPacket packet, FriendlyByteBuf buf) {
        buf.writeBlockPos(packet.basePos);
        buf.writeBoolean(packet.workerId != null);
        if (packet.workerId != null) {
            buf.writeUUID(packet.workerId);
        }
        buf.writeUtf(packet.script, MAX_SCRIPT_LENGTH);
        buf.writeBoolean(packet.run);
    }

    public static RunScriptPacket decode(FriendlyByteBuf buf) {
        BlockPos basePos = buf.readBlockPos();
        UUID workerId = buf.readBoolean() ? buf.readUUID() : null;
        String script = buf.readUtf(MAX_SCRIPT_LENGTH);
        boolean run = buf.readBoolean();
        return new RunScriptPacket(basePos, workerId, script, run);
    }

    public static void handle(RunScriptPacket packet, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> packet.handleOnServer(context.get().getSender()));
        context.get().setPacketHandled(true);
    }

    private void handleOnServer(@Nullable ServerPlayer player) {
        if (player == null) {
            return;
        }

        ServerLevel level = player.serverLevel();

        if (player.distanceToSqr(Vec3.atCenterOf(basePos)) > 64.0D
                || !level.getBlockState(basePos).is(ModBlocks.BOT_BASE.get())) {
            return;
        }

        WorkerEntity worker = null;

        if (workerId != null && level.getEntity(workerId) instanceof WorkerEntity targeted
                && targeted.isOwnedBy(player)) {
            worker = targeted;
        }

        if (worker == null) {
            worker = level.getEntitiesOfClass(WorkerEntity.class,
                            new AABB(basePos).inflate(128.0D),
                            candidate -> candidate.isOwnedBy(player)).stream()
                    .min(Comparator.comparingDouble(
                            candidate -> candidate.distanceToSqr(Vec3.atCenterOf(basePos))))
                    .orElse(null);
        }

        if (worker == null) {
            player.sendSystemMessage(Component.literal(
                    "§6[Butter Bot]§r No Butter Bot of yours within 128 blocks of the base."));
            return;
        }

        worker.setLuaScript(script);

        if (run && !script.isBlank()) {
            worker.assignLuaTask();
            player.sendSystemMessage(Component.literal(
                    "§6[Butter Bot]§r Program saved and started on " + worker.getName().getString() + "."));
        } else {
            player.sendSystemMessage(Component.literal(
                    "§6[Butter Bot]§r Program saved on " + worker.getName().getString() + "."));
        }

        WorkerListPacket.sendTo(player, level, basePos);
    }
}
