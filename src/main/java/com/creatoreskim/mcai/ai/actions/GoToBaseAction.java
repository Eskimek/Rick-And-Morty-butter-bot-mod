package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.TunnelHelper;
import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;
import com.creatoreskim.mcai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

public class GoToBaseAction implements WorkerAction {

    private static final double ARRIVE_DISTANCE_SQ = 2.5D * 2.5D;
    private static final int MOVE_INTERVAL_TICKS = 10;
    private static final int DIG_AFTER_STUCK_TICKS = 60;
    private static final int MAX_STUCK_TICKS = 900;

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
        return worker.getTask() == WorkerTaskType.GO_TO_BASE
                && worker.getBasePos() != null;
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.RETURNING);
        moveCooldown = 0;
        stuckTicks = 0;
        lastPosition = worker.position();
    }

    @Override
    public void tick(WorkerEntity worker) {
        if (worker.getMiner().isDigging()) {
            worker.getMiner().tickDig();
            stuckTicks = DIG_AFTER_STUCK_TICKS;
            return;
        }

        BlockPos base = worker.getBasePos();

        if (base == null) {
            worker.clearTask();
            return;
        }

        if (!worker.level().getBlockState(base).is(ModBlocks.BOT_BASE.get())) {
            worker.tellOwner("My base is gone — someone broke it.");
            worker.setBasePos(null);
            worker.clearTask();
            return;
        }

        if (worker.distanceToSqr(Vec3.atCenterOf(base)) <= ARRIVE_DISTANCE_SQ) {
            worker.getNavigation().stop();
            worker.say("I'm at the base.");
            worker.playTaskCompleteSound();
            worker.clearTask();
            return;
        }

        if (--moveCooldown <= 0) {
            moveCooldown = MOVE_INTERVAL_TICKS;
            worker.getNavigation().moveTo(
                    base.getX() + 0.5D, base.getY(), base.getZ() + 0.5D, 1.1D);
        }

        if (lastPosition != null
                && worker.position().distanceToSqr(lastPosition) < 0.01D) {
            stuckTicks++;
        } else {
            stuckTicks = 0;
        }
        lastPosition = worker.position();

        if (stuckTicks > 0 && stuckTicks % DIG_AFTER_STUCK_TICKS == 0) {
            TunnelHelper.digStepTowards(worker, base);
        }

        if (stuckTicks > MAX_STUCK_TICKS) {
            worker.tellOwner("I can't reach the base from here.");
            worker.clearTask();
        }
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return worker.getTask() != WorkerTaskType.GO_TO_BASE;
    }

    @Override
    public void stop(WorkerEntity worker) {
        worker.getNavigation().stop();
        worker.getMiner().cancel();
    }
}
