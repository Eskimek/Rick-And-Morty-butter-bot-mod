package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.TunnelHelper;
import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

public class ReturnToOwnerAction implements WorkerAction {

    private static final double DELIVER_DISTANCE_SQ = 2.5D * 2.5D;
    private static final int REPATH_INTERVAL_TICKS = 20;
    private static final int DIG_AFTER_STUCK_TICKS = 60;

    private int repathCooldown;
    private int stuckTicks;
    private boolean delivered;
    @Nullable
    private Vec3 lastPosition;

    @Override
    public int getPriority(WorkerEntity worker) {
        return worker.isInventoryFull() ? 90 : 80;
    }

    @Override
    public boolean canRun(WorkerEntity worker) {
        return worker.getOwner() != null
                && worker.hasLoot()
                && (worker.isReturnRequested()
                        || worker.getTask() == WorkerTaskType.NONE
                        || (worker.isInventoryFull() && worker.getTask() == WorkerTaskType.MINE));
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.RETURNING);
        repathCooldown = 0;
        stuckTicks = 0;
        delivered = false;
        lastPosition = worker.position();
    }

    @Override
    public void tick(WorkerEntity worker) {
        if (worker.getMiner().isDigging()) {
            worker.getMiner().tickDig();
            stuckTicks = DIG_AFTER_STUCK_TICKS;
            return;
        }

        Player owner = worker.getOwner();

        if (owner == null) {
            return;
        }

        if (worker.distanceToSqr(owner) > DELIVER_DISTANCE_SQ) {
            if (--repathCooldown <= 0) {
                repathCooldown = REPATH_INTERVAL_TICKS;
                worker.getNavigation().moveTo(owner, 1.1D);
            }

            if (lastPosition != null
                    && worker.position().distanceToSqr(lastPosition) < 0.0005D) {
                stuckTicks++;
            } else {
                stuckTicks = 0;
            }
            lastPosition = worker.position();

            if (stuckTicks > 0 && stuckTicks % DIG_AFTER_STUCK_TICKS == 0) {
                TunnelHelper.digStepTowards(worker, owner.blockPosition());
            }
            return;
        }

        worker.getNavigation().stop();
        worker.deliverInventoryTo(owner);
        delivered = true;
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return delivered || worker.getOwner() == null || !worker.hasLoot();
    }

    @Override
    public void stop(WorkerEntity worker) {
        worker.getNavigation().stop();
        worker.getMiner().cancel();

        if (worker.getTask() == WorkerTaskType.NONE) {
            worker.setState(WorkerState.IDLE);
        }
    }
}
