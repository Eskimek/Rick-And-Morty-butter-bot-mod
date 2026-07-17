package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.MiningController;
import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

public class MineTargetAction implements WorkerAction {

    private static final double REACH_DISTANCE_SQ = 4.0D * 4.0D;
    private static final int REPATH_INTERVAL_TICKS = 20;
    private static final int POSITION_CHECK_INTERVAL_TICKS = 20;
    private static final double STUCK_MOVEMENT_THRESHOLD_SQ = 0.16D;
    private static final int MAX_TICKS_PER_TARGET = 20 * 90;

    private int repathCooldown;
    private int positionCheckCooldown;
    private int targetTicks;
    @Nullable
    private Vec3 lastPosition;

    @Override
    public int getPriority(WorkerEntity worker) {
        return 60;
    }

    @Override
    public boolean canRun(WorkerEntity worker) {
        return worker.getTask() == WorkerTaskType.MINE
                && worker.getTargetBlock() != null;
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.MOVING_TO_TARGET);
        repathCooldown = 0;
        positionCheckCooldown = POSITION_CHECK_INTERVAL_TICKS;
        targetTicks = 0;
        lastPosition = worker.position();
    }

    @Override
    public void tick(WorkerEntity worker) {
        BlockPos target = worker.getTargetBlock();

        if (target == null) {
            return;
        }

        ServerLevel level = (ServerLevel) worker.level();
        BlockState targetState = level.getBlockState(target);

        if (!worker.isTargetBlock(targetState)) {
            worker.getMiner().cancel();
            worker.setTargetBlock(null);
            worker.requestRescan();
            return;
        }

        if (++targetTicks > MAX_TICKS_PER_TARGET) {
            giveUpOnTarget(worker, target);
            return;
        }

        MiningController miner = worker.getMiner();
        double distanceSq = worker.getEyePosition().distanceToSqr(Vec3.atCenterOf(target));

        if (distanceSq <= REACH_DISTANCE_SQ && worker.hasLineOfSight(target)) {
            worker.getNavigation().stop();
            worker.setState(WorkerState.MINING);

            if (!target.equals(miner.getDigPos()) && !miner.beginDig(target)) {
                giveUpOnTarget(worker, target);
                return;
            }

            if (miner.tickDig()) {
                worker.setTargetBlock(null);
                worker.requestRescan();
            }
            return;
        }

        worker.setState(WorkerState.MOVING_TO_TARGET);

        if (miner.isDigging()) {
            miner.tickDig();
            return;
        }

        if (--repathCooldown <= 0) {
            repathCooldown = REPATH_INTERVAL_TICKS;
            worker.getNavigation().moveTo(
                    target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.0D);
        }

        if (--positionCheckCooldown <= 0) {
            positionCheckCooldown = POSITION_CHECK_INTERVAL_TICKS;

            boolean stuck = lastPosition != null
                    && worker.position().distanceToSqr(lastPosition) < STUCK_MOVEMENT_THRESHOLD_SQ;
            lastPosition = worker.position();

            if (stuck) {
                digTowards(worker, level, target);
            }
        }
    }

    private void digTowards(WorkerEntity worker, ServerLevel level, BlockPos target) {
        BlockPos feet = worker.blockPosition();
        int dx = target.getX() - feet.getX();
        int dy = target.getY() - feet.getY();
        int dz = target.getZ() - feet.getZ();

        if (dy < 0 && Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
            BlockPos below = feet.below();
            BlockState belowState = level.getBlockState(below);

            boolean shallowDrop = !level.getBlockState(feet.below(2)).isAir()
                    || !level.getBlockState(feet.below(3)).isAir();

            if (!belowState.isAir() && worker.canDig(below, belowState) && shallowDrop) {
                if (!worker.isDigSafe(below)) {
                    worker.warnLava();
                    giveUpOnTarget(worker, target);
                    return;
                }
                worker.getMiner().beginDig(below);
                return;
            }
        }

        Direction direction = (dx == 0 && dz == 0)
                ? worker.getDirection()
                : Direction.getNearest((float) dx, 0.0F, (float) dz);
        BlockPos forward = feet.relative(direction);

        BlockPos[] cells = dy <= -2
                ? new BlockPos[]{forward.above(), forward, forward.below()}
                : new BlockPos[]{forward.above(), forward};

        for (BlockPos cell : cells) {
            BlockState cellState = level.getBlockState(cell);

            if (cellState.isAir()) {
                continue;
            }

            if (!worker.canDig(cell, cellState)) {
                giveUpOnTarget(worker, target);
                return;
            }

            if (!worker.isDigSafe(cell)) {
                worker.warnLava();
                giveUpOnTarget(worker, target);
                return;
            }

            worker.getMiner().beginDig(cell);
            return;
        }

        worker.getNavigation().moveTo(
                forward.getX() + 0.5D, forward.getY(), forward.getZ() + 0.5D, 1.0D);
    }

    private void giveUpOnTarget(WorkerEntity worker, BlockPos target) {
        worker.getMiner().cancel();
        worker.blacklistTarget(target);
        worker.setTargetBlock(null);
        worker.requestRescan();
        targetTicks = 0;
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return worker.getTargetBlock() == null;
    }

    @Override
    public void stop(WorkerEntity worker) {
        worker.getNavigation().stop();
        worker.getMiner().cancel();
    }
}
