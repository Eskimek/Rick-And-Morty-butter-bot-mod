package com.creatoreskim.mcai.command;

import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerResource;
import com.creatoreskim.mcai.registry.ModBlocks;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.RegisterCommandsEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

public final class WorkerCommand {

    private static final double SEARCH_RADIUS = 32.0D;
    private static final int DEFAULT_COUNT = 64;
    private static final int MAX_COUNT = WorkerEntity.INVENTORY_SIZE * 64;

    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("butterbot")
                .requires(source -> source.hasPermission(2)
                        || (source.getEntity() instanceof ServerPlayer player && player.isCreative()));

        LiteralArgumentBuilder<CommandSourceStack> mine = Commands.literal("mine");

        for (WorkerResource resource : WorkerResource.values()) {
            mine.then(Commands.literal(resource.getId())
                    .executes(context ->
                            assignTask(context.getSource(), resource, DEFAULT_COUNT))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_COUNT))
                            .executes(context -> assignTask(context.getSource(), resource,
                                    IntegerArgumentType.getInteger(context, "count")))));
        }

        root.then(mine);

        root.then(Commands.literal("tunnel")
                .then(Commands.argument("fromX", IntegerArgumentType.integer())
                        .then(Commands.argument("fromZ", IntegerArgumentType.integer())
                                .then(Commands.argument("toX", IntegerArgumentType.integer())
                                        .then(Commands.argument("toZ", IntegerArgumentType.integer())
                                                .executes(context -> tunnel(context, 2, 2))
                                                .then(Commands.argument("width", IntegerArgumentType.integer(1, 5))
                                                        .then(Commands.argument("height", IntegerArgumentType.integer(2, 5))
                                                                .executes(context -> tunnel(context,
                                                                        IntegerArgumentType.getInteger(context, "width"),
                                                                        IntegerArgumentType.getInteger(context, "height"))))))))));

        root.then(Commands.literal("base")
                .executes(context -> goToBase(context.getSource())));

        root.then(Commands.literal("craft")
                .then(Commands.argument("item", ItemArgument.item(event.getBuildContext()))
                        .executes(context -> craft(context.getSource(),
                                ItemArgument.getItem(context, "item").getItem(), 1))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, MAX_COUNT))
                                .executes(context -> craft(context.getSource(),
                                        ItemArgument.getItem(context, "item").getItem(),
                                        IntegerArgumentType.getInteger(context, "count"))))));

        root.then(Commands.literal("stop")
                .executes(context -> stop(context.getSource())));
        root.then(Commands.literal("status")
                .executes(context -> status(context.getSource())));

        event.getDispatcher().register(root);
    }

    private static int tunnel(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context,
                              int width, int height) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        WorkerEntity worker = findNearestOwnedWorker(player);

        if (worker == null) {
            source.sendFailure(Component.literal(
                    "You have no Butter Bot within " + (int) SEARCH_RADIUS
                            + " blocks. Right-click a Butter Bot to claim it first."));
            return 0;
        }

        int fromX = IntegerArgumentType.getInteger(context, "fromX");
        int fromZ = IntegerArgumentType.getInteger(context, "fromZ");
        int toX = IntegerArgumentType.getInteger(context, "toX");
        int toZ = IntegerArgumentType.getInteger(context, "toZ");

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
            source.sendFailure(Component.literal("That tunnel is too long (max 512 blocks)."));
            return 0;
        }

        BlockPos origin = new BlockPos(fromX, worker.blockPosition().getY(), fromZ);
        worker.assignTunnelTask(origin, direction, length, width, height);
        return 1;
    }

    private static int goToBase(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        WorkerEntity worker = findNearestOwnedWorker(player);

        if (worker == null) {
            source.sendFailure(Component.literal("You have no Butter Bot nearby."));
            return 0;
        }

        if (worker.getBasePos() == null) {
            BlockPos found = findNearestBase(player);

            if (found == null) {
                source.sendFailure(Component.literal(
                        "No base found within 32 blocks. Place a Bot Base block first."));
                return 0;
            }

            worker.setBasePos(found);
        }

        worker.assignGoToBaseTask();
        return 1;
    }

    @Nullable
    private static BlockPos findNearestBase(ServerPlayer player) {
        BlockPos center = player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        BlockPos closest = null;
        double closestDistance = Double.MAX_VALUE;
        int radius = 32;

        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    cursor.setWithOffset(center, x, y, z);

                    if (!player.serverLevel().isLoaded(cursor)
                            || !player.serverLevel().getBlockState(cursor).is(ModBlocks.BOT_BASE.get())) {
                        continue;
                    }

                    double distance = center.distSqr(cursor);

                    if (distance < closestDistance) {
                        closestDistance = distance;
                        closest = cursor.immutable();
                    }
                }
            }
        }

        return closest;
    }

    private static int craft(CommandSourceStack source, Item item, int count)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        WorkerEntity worker = findNearestOwnedWorker(player);

        if (worker == null) {
            source.sendFailure(Component.literal(
                    "You have no Butter Bot within " + (int) SEARCH_RADIUS
                            + " blocks. Right-click a Butter Bot to claim it first."));
            return 0;
        }

        worker.assignCraftTask(item, count);
        return 1;
    }

    private static int assignTask(CommandSourceStack source, WorkerResource resource, int count)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        WorkerEntity worker = findNearestOwnedWorker(player);

        if (worker == null) {
            source.sendFailure(Component.literal(
                    "You have no Butter Bot within " + (int) SEARCH_RADIUS
                            + " blocks. Right-click a Butter Bot to claim it first."));
            return 0;
        }

        worker.assignTask(resource, count);
        return 1;
    }

    private static int stop(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        WorkerEntity worker = findNearestOwnedWorker(player);

        if (worker == null) {
            source.sendFailure(Component.literal("You have no Butter Bot nearby."));
            return 0;
        }

        worker.clearTask();
        worker.say("Stopping the task.");
        return 1;
    }

    private static int status(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        WorkerEntity worker = findNearestOwnedWorker(player);

        if (worker == null) {
            source.sendFailure(Component.literal("You have no Butter Bot nearby."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal(worker.describeStatus()), false);
        return 1;
    }

    @Nullable
    private static WorkerEntity findNearestOwnedWorker(ServerPlayer player) {
        List<WorkerEntity> workers = player.serverLevel().getEntitiesOfClass(
                WorkerEntity.class,
                player.getBoundingBox().inflate(SEARCH_RADIUS),
                worker -> worker.isOwnedBy(player));

        return workers.stream()
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .orElse(null);
    }

    private WorkerCommand() {
    }
}
