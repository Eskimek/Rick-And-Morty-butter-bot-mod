package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.MiningController;
import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerResource;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

public class ExpandSearchAction implements WorkerAction {

    private static final int UNDERGROUND_EFFORT_CAP = 400;
    private static final int SURFACE_EFFORT_CAP = 30;
    private static final int MOVE_INTERVAL_TICKS = 10;
    private static final int POSITION_CHECK_INTERVAL_TICKS = 30;
    private static final double STUCK_MOVEMENT_THRESHOLD_SQ = 0.16D;

    private Direction tunnelDirection = Direction.NORTH;
    private int effort;
    private boolean gaveUp;
    private int moveCooldown;
    private int positionCheckCooldown;
    @Nullable
    private Vec3 lastPosition;

    @Override
    public int getPriority(WorkerEntity worker) {
        return 20;
    }

    @Override
    public boolean canRun(WorkerEntity worker) {
        return worker.getTask() == WorkerTaskType.MINE
                && worker.getResource() != null
                && worker.getTargetBlock() == null
                && !worker.isReturnRequested()
                && !worker.isInventoryFull();
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.SEARCHING);
        tunnelDirection = worker.getDirection();
        effort = 0;
        gaveUp = false;
        moveCooldown = 0;
        positionCheckCooldown = POSITION_CHECK_INTERVAL_TICKS;
        lastPosition = worker.position();
    }

    @Override
    public void tick(WorkerEntity worker) {
        MiningController miner = worker.getMiner();

        if (miner.isDigging()) {
            if (miner.tickDig()) {
                effort++;
                checkEffortCap(worker);
            }
            return;
        }

        WorkerResource resource = worker.getResource();

        if (resource == null || gaveUp) {
            return;
        }

        ServerLevel level = (ServerLevel) worker.level();

        if (resource.isUnderground()) {
            if (worker.getBlockY() > resource.getOptimalY() + 2) {
                descendStep(worker, level);
            } else {
                tunnelStep(worker, level);
            }
        } else {
            roamStep(worker);
        }
    }

    private void descendStep(WorkerEntity worker, ServerLevel level) {
        BlockPos feet = worker.blockPosition();
        BlockPos forward = feet.relative(tunnelDirection);
        BlockPos[] cells = {forward.above(), forward, forward.below()};

        if (digFirstObstacle(worker, level, cells)) {
            return;
        }

        BlockPos landing = forward.below();

        if (level.getBlockState(landing.below()).isAir()
                && level.getBlockState(landing.below(2)).isAir()) {
            turn();
            return;
        }

        moveTo(worker, landing);
        trackStuck(worker);
    }

    private void tunnelStep(WorkerEntity worker, ServerLevel level) {
        BlockPos feet = worker.blockPosition();
        BlockPos forward = feet.relative(tunnelDirection);
        BlockPos[] cells = {forward.above(), forward};

        if (digFirstObstacle(worker, level, cells)) {
            return;
        }

        if (level.getBlockState(forward.below()).isAir()
                && level.getBlockState(forward.below(2)).isAir()) {
            turn();
            return;
        }

        moveTo(worker, forward);
        trackStuck(worker);
    }

    private void roamStep(WorkerEntity worker) {
        if (!worker.getNavigation().isDone()) {
            trackStuck(worker);
            return;
        }

        Vec3 destination = DefaultRandomPos.getPos(worker, 16, 6);

        if (destination != null) {
            worker.getNavigation().moveTo(destination.x, destination.y, destination.z, 1.0D);
        }

        effort++;
        checkEffortCap(worker);
    }

    private boolean digFirstObstacle(WorkerEntity worker, ServerLevel level, BlockPos[] cells) {
        for (BlockPos cell : cells) {
            BlockState cellState = level.getBlockState(cell);

            if (cellState.isAir()) {
                continue;
            }

            if (!worker.canDig(cell, cellState)) {
                turn();
                return true;
            }

            if (!worker.isDigSafe(cell)) {
                worker.warnLava();
                turn();
                return true;
            }

            worker.getMiner().beginDig(cell);
            return true;
        }

        return false;
    }

    private void moveTo(WorkerEntity worker, BlockPos pos) {
        if (--moveCooldown <= 0) {
            moveCooldown = MOVE_INTERVAL_TICKS;
            worker.getNavigation().moveTo(
                    pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 1.0D);
        }
    }

    private void trackStuck(WorkerEntity worker) {
        if (--positionCheckCooldown > 0) {
            return;
        }

        positionCheckCooldown = POSITION_CHECK_INTERVAL_TICKS;

        if (lastPosition != null
                && worker.position().distanceToSqr(lastPosition) < STUCK_MOVEMENT_THRESHOLD_SQ) {
            turn();
        }

        lastPosition = worker.position();
    }

    private void turn() {
        tunnelDirection = tunnelDirection.getClockWise();
        moveCooldown = 0;
    }

    private void checkEffortCap(WorkerEntity worker) {
        WorkerResource resource = worker.getResource();

        if (resource == null || gaveUp) {
            return;
        }

        int cap = resource.isUnderground() ? UNDERGROUND_EFFORT_CAP : SURFACE_EFFORT_CAP;

        if (effort < cap) {
            return;
        }

        gaveUp = true;

        if (worker.hasLoot()) {
            worker.setReturnRequested(true);
            worker.tellOwner("I can't find more " + resource.getId()
                    + " — bringing back what I have.");
        } else {
            worker.tellOwner("I searched and dug a long way but found no "
                    + resource.getId() + ". Giving up.");
            worker.clearTask();
        }
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return worker.getTargetBlock() != null
                || worker.getTask() != WorkerTaskType.MINE
                || worker.isReturnRequested();
    }

    @Override
    public void stop(WorkerEntity worker) {
        worker.getNavigation().stop();
        worker.getMiner().cancel();
    }
}
