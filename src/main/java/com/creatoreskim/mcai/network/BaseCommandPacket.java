/*
 *     ______     ______     __  __     __     __    __
 *    /\  ___\   /\  ___\   /\ \/ /    /\ \   /\ "-./  \
 *    \ \  __\   \ \___  \  \ \  _"-.  \ \ \  \ \ \-./\ \
 *     \ \_____\  \/\_____\  \ \_\ \_\  \ \_\  \ \_\ \ \_\
 *      \/_____/   \/_____/   \/_/\/_/   \/_/   \/_/  \/_/
 *
 */
package com.creatoreskim.mcai.network;

import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerResource;
import com.creatoreskim.mcai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public class BaseCommandPacket {

    public static final int ACTION_SUMMON = 0;
    public static final int ACTION_STOP = 1;
    public static final int ACTION_STATUS = 2;
    public static final int ACTION_MINE = 3;
    public static final int ACTION_CRAFT = 4;
    public static final int ACTION_TUNNEL = 5;
    public static final int ACTION_RELEASE = 6;
    public static final int ACTION_CHARGE = 7;

    private static final double CHARGE_DISTANCE_SQ = 5.0D * 5.0D;

    private static final double WORKER_SEARCH_RADIUS = 128.0D;
    private static final double MAX_USE_DISTANCE_SQ = 8.0D * 8.0D;

    private final BlockPos basePos;
    private final int action;
    private final String text;
    private final int count;
    private final int fromX;
    private final int fromZ;
    private final int toX;
    private final int toZ;
    private final int tunnelWidth;
    private final int tunnelHeight;
    @Nullable
    private UUID workerId;

    public BaseCommandPacket(BlockPos basePos, int action, String text, int count,
                             int fromX, int fromZ, int toX, int toZ,
                             int tunnelWidth, int tunnelHeight) {
        this.basePos = basePos;
        this.action = action;
        this.text = text;
        this.count = count;
        this.fromX = fromX;
        this.fromZ = fromZ;
        this.toX = toX;
        this.toZ = toZ;
        this.tunnelWidth = tunnelWidth;
        this.tunnelHeight = tunnelHeight;
    }

    public BaseCommandPacket withWorker(@Nullable UUID workerId) {
        this.workerId = workerId;
        return this;
    }

    public static BaseCommandPacket simple(BlockPos base, int action) {
        return new BaseCommandPacket(base, action, "", 0, 0, 0, 0, 0, 2, 2);
    }

    public static BaseCommandPacket mine(BlockPos base, String resourceId, int count) {
        return new BaseCommandPacket(base, ACTION_MINE, resourceId, count, 0, 0, 0, 0, 2, 2);
    }

    public static BaseCommandPacket craft(BlockPos base, String itemId, int count) {
        return new BaseCommandPacket(base, ACTION_CRAFT, itemId, count, 0, 0, 0, 0, 2, 2);
    }

    public static BaseCommandPacket tunnel(BlockPos base, int fromX, int fromZ, int toX, int toZ,
                                           int width, int height) {
        return new BaseCommandPacket(base, ACTION_TUNNEL, "", 0, fromX, fromZ, toX, toZ, width, height);
    }

    public static void encode(BaseCommandPacket packet, FriendlyByteBuf buf) {
        buf.writeBlockPos(packet.basePos);
        buf.writeVarInt(packet.action);
        buf.writeUtf(packet.text, 256);
        buf.writeVarInt(packet.count);
        buf.writeVarInt(packet.fromX);
        buf.writeVarInt(packet.fromZ);
        buf.writeVarInt(packet.toX);
        buf.writeVarInt(packet.toZ);
        buf.writeVarInt(packet.tunnelWidth);
        buf.writeVarInt(packet.tunnelHeight);
        buf.writeBoolean(packet.workerId != null);
        if (packet.workerId != null) {
            buf.writeUUID(packet.workerId);
        }
    }

    public static BaseCommandPacket decode(FriendlyByteBuf buf) {
        BaseCommandPacket packet = new BaseCommandPacket(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readUtf(256),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt());

        if (buf.readBoolean()) {
            packet.withWorker(buf.readUUID());
        }

        return packet;
    }

    public static void handle(BaseCommandPacket packet, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> packet.handleOnServer(context.get().getSender()));
        context.get().setPacketHandled(true);
    }

    private void handleOnServer(@Nullable ServerPlayer player) {
        if (player == null) {
            return;
        }

        ServerLevel level = player.serverLevel();

        if (player.distanceToSqr(Vec3.atCenterOf(basePos)) > MAX_USE_DISTANCE_SQ
                || !level.getBlockState(basePos).is(ModBlocks.BOT_BASE.get())) {
            return;
        }

        WorkerEntity worker = null;

        if (workerId != null && level.getEntity(workerId) instanceof WorkerEntity targeted
                && targeted.isOwnedBy(player)) {
            worker = targeted;
        }

        if (worker == null) {
            worker = findNearestOwnedWorker(level, player);
        }

        if (worker == null) {
            player.sendSystemMessage(Component.literal(
                    "§6[Butter Bot]§r No Butter Bot of yours within "
                            + (int) WORKER_SEARCH_RADIUS + " blocks of the base."));
            return;
        }

        switch (action) {
            case ACTION_SUMMON -> {
                worker.setBasePos(basePos);
                worker.assignGoToBaseTask();
            }
            case ACTION_STOP -> {
                worker.clearTask();
                worker.say("Stopping the task.");
            }
            case ACTION_STATUS -> player.sendSystemMessage(Component.literal(
                    "§6[Butter Bot]§r " + worker.describeStatus()));
            case ACTION_MINE -> {
                WorkerResource resource = WorkerResource.byId(text);

                if (resource == null) {
                    player.sendSystemMessage(Component.literal(
                            "§6[Butter Bot]§r Unknown resource: " + text));
                    return;
                }

                worker.assignTask(resource, Mth.clamp(count, 1, 576));
            }
            case ACTION_CRAFT -> {
                Item item = parseItem(text);

                if (item == null || item == Items.AIR) {
                    player.sendSystemMessage(Component.literal(
                            "§6[Butter Bot]§r Unknown item: " + text));
                    return;
                }

                worker.assignCraftTask(item, Mth.clamp(count, 1, 576));
            }
            case ACTION_TUNNEL -> assignTunnel(worker);
            case ACTION_RELEASE -> {
                String name = worker.getName().getString();
                worker.release();
                player.sendSystemMessage(Component.literal(
                        "§6[Butter Bot]§r " + name + " released — it is unowned now."));
            }
            case ACTION_CHARGE -> chargeWorker(player, worker);
            default -> {
            }
        }

        WorkerListPacket.sendTo(player, level, basePos);
    }

    private void chargeWorker(ServerPlayer player, WorkerEntity worker) {
        if (worker.distanceToSqr(Vec3.atCenterOf(basePos)) > CHARGE_DISTANCE_SQ) {
            player.sendSystemMessage(Component.literal(
                            worker.getName().getString() + " must be within 5 blocks of the base to charge it.")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }

        var inventory = player.getInventory();
        boolean consumed = false;

        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);

            if (stack.is(Items.REDSTONE_BLOCK)) {
                stack.shrink(1);
                inventory.setItem(i, stack);
                consumed = true;
                break;
            }
        }

        if (!consumed) {
            player.sendSystemMessage(Component.literal(
                            "You need a Redstone Block to charge " + worker.getName().getString() + ".")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }

        worker.addFuel(WorkerEntity.FUEL_PER_BATTERY);

        int fuel = worker.getFuelTicks();
        worker.say("Battery inserted — power: " + (fuel / 1200) + ":"
                + String.format("%02d", (fuel / 20) % 60) + ".");
    }

    private void assignTunnel(WorkerEntity worker) {
        int deltaX = toX - fromX;
        int deltaZ = toZ - fromZ;

        Direction direction;
        int length;

        if (Math.abs(deltaX) >= Math.abs(deltaZ)) {
            direction = deltaX >= 0 ? Direction.EAST : Direction.WEST;
            length = Math.abs(deltaX) + 1;
        } else {
            direction = deltaZ >= 0 ? Direction.SOUTH : Direction.NORTH;
            length = Math.abs(deltaZ) + 1;
        }

        if (length > 512) {
            worker.tellOwner("That tunnel is too long (max 512 blocks).");
            return;
        }

        BlockPos origin = new BlockPos(fromX, worker.blockPosition().getY(), fromZ);
        worker.assignTunnelTask(origin, direction, length,
                Mth.clamp(tunnelWidth, 1, 5), Mth.clamp(tunnelHeight, 2, 5));
    }

    @Nullable
    private static Item parseItem(String id) {
        ResourceLocation location = ResourceLocation.tryParse(
                id.contains(":") ? id : "minecraft:" + id);
        return location == null ? null : ForgeRegistries.ITEMS.getValue(location);
    }

    @Nullable
    private WorkerEntity findNearestOwnedWorker(ServerLevel level, ServerPlayer player) {
        List<WorkerEntity> workers = level.getEntitiesOfClass(
                WorkerEntity.class,
                new AABB(basePos).inflate(WORKER_SEARCH_RADIUS),
                worker -> worker.isOwnedBy(player));

        return workers.stream()
                .min(Comparator.comparingDouble(worker -> worker.distanceToSqr(Vec3.atCenterOf(basePos))))
                .orElse(null);
    }
}
