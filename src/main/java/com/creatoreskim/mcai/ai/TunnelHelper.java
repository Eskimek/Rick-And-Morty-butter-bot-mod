package com.creatoreskim.mcai.ai;

import com.creatoreskim.mcai.entity.WorkerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class TunnelHelper {

    public enum StepResult {
        DIGGING,
        MOVING,
        BLOCKED
    }

    public static StepResult digStepTowards(WorkerEntity worker, BlockPos target) {
        ServerLevel level = (ServerLevel) worker.level();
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
                    return StepResult.BLOCKED;
                }

                worker.getMiner().beginDig(below);
                return StepResult.DIGGING;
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
                return StepResult.BLOCKED;
            }

            if (!worker.isDigSafe(cell)) {
                worker.warnLava();
                return StepResult.BLOCKED;
            }

            worker.getMiner().beginDig(cell);
            return StepResult.DIGGING;
        }

        worker.getNavigation().moveTo(
                forward.getX() + 0.5D, forward.getY(), forward.getZ() + 0.5D, 1.0D);
        return StepResult.MOVING;
    }

    private TunnelHelper() {
    }
}
