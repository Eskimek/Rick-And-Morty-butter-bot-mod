package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.MiningController;
import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

public class TunnelTaskAction implements WorkerAction {

    public static final int TORCH_INTERVAL = 6;

    private static final double START_REACH_SQ = 3.0D * 3.0D;
    private static final int MOVE_INTERVAL_TICKS = 10;
    private static final int MAX_STUCK_TICKS = 300;

    private int moveCooldown;
    private int stuckTicks;
    @Nullable
    private Vec3 lastPosition;

    @Override
    public int getPriority(WorkerEntity worker) {
        return 55;
    }

    @Override
    public boolean canRun(WorkerEntity worker) {
        return worker.getTask() == WorkerTaskType.TUNNEL
                && worker.getTunnelDirection() != null
                && worker.getTunnelOrigin() != null;
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.MOVING_TO_TARGET);
        moveCooldown = 0;
        stuckTicks = 0;
        lastPosition = worker.position();
    }

    @Override
    public void tick(WorkerEntity worker) {
        MiningController miner = worker.getMiner();

        if (miner.isDigging()) {
            miner.tickDig();
            stuckTicks = 0;
            return;
        }

        Direction direction = worker.getTunnelDirection();
        BlockPos origin = worker.getTunnelOrigin();

        if (direction == null || origin == null) {
            return;
        }

        int progress = worker.getTunnelProgress();

        if (progress >= worker.getTunnelLength()) {
            worker.tellOwner("Tunnel finished: " + worker.getTunnelLength() + " blocks.");
            worker.playTaskCompleteSound();
            worker.clearTask();
            return;
        }

        ServerLevel level = (ServerLevel) worker.level();

        if (progress == 0 && horizontalDistSqTo(worker, origin) > START_REACH_SQ) {
            worker.setState(WorkerState.MOVING_TO_TARGET);
            walkTowards(worker, origin,
                    "I can't reach the tunnel start at " + origin.toShortString() + " — aborting.");
            return;
        }

        worker.setState(WorkerState.MINING);

        BlockPos sliceBase = origin.relative(direction, progress);

        for (int w = 0; w < worker.getTunnelWidth(); w++) {
            BlockPos column = sliceBase.relative(direction.getClockWise(), w);

            for (int h = worker.getTunnelHeight() - 1; h >= 0; h--) {
                BlockPos cell = column.above(h);
                BlockState cellState = level.getBlockState(cell);

                if (cellState.isAir()) {
                    continue;
                }

                if (!worker.canDig(cell, cellState)) {
                    continue;
                }

                if (!worker.isDigSafe(cell)) {
                    worker.warnLava();
                    worker.tellOwner("Lava in the tunnel at " + cell.toShortString()
                            + " — stopping here for safety. Dug " + progress + "/"
                            + worker.getTunnelLength() + " blocks.");
                    worker.clearTask();
                    return;
                }

                miner.beginDig(cell);
                return;
            }
        }

        BlockPos walkTarget = sliceBase.relative(
                direction.getClockWise(), (worker.getTunnelWidth() - 1) / 2);

        if (horizontalDistSqTo(worker, walkTarget) <= 1.0D
                && Math.abs(worker.getY() - walkTarget.getY()) <= 1.5D) {
            if ((progress + 1) % TORCH_INTERVAL == 0) {
                placeTorch(level, sliceBase);
            }

            worker.setTunnelProgress(progress + 1);
            stuckTicks = 0;
            return;
        }

        walkTowards(worker, walkTarget,
                "I'm stuck in the tunnel — stopping. Dug " + progress
                        + "/" + worker.getTunnelLength() + " blocks.");
    }

    private void walkTowards(WorkerEntity worker, BlockPos target, String stuckMessage) {
        if (--moveCooldown <= 0) {
            moveCooldown = MOVE_INTERVAL_TICKS;
            worker.getNavigation().moveTo(
                    target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.0D);
        }

        if (lastPosition != null
                && worker.position().distanceToSqr(lastPosition) < 0.01D) {
            stuckTicks++;
        } else {
            stuckTicks = 0;
        }
        lastPosition = worker.position();

        if (stuckTicks > MAX_STUCK_TICKS) {
            worker.tellOwner(stuckMessage);
            worker.clearTask();
        }
    }

    private double horizontalDistSqTo(WorkerEntity worker, BlockPos pos) {
        double dx = worker.getX() - (pos.getX() + 0.5D);
        double dz = worker.getZ() - (pos.getZ() + 0.5D);
        return dx * dx + dz * dz;
    }

    private void placeTorch(ServerLevel level, BlockPos floorCell) {
        BlockPos below = floorCell.below();

        if (level.getBlockState(floorCell).isAir()
                && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
            level.setBlock(floorCell, Blocks.TORCH.defaultBlockState(), 3);
        }
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return worker.getTask() != WorkerTaskType.TUNNEL;
    }

    @Override
    public void stop(WorkerEntity worker) {
        worker.getNavigation().stop();
        worker.getMiner().cancel();
    }
}
