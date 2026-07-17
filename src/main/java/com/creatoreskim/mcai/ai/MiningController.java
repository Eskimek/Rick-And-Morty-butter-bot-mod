package com.creatoreskim.mcai.ai;

import com.creatoreskim.mcai.entity.WorkerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

public final class MiningController {

    private static final float TICKS_PER_HARDNESS = 12.0F;

    private final WorkerEntity worker;

    @Nullable
    private BlockPos digPos;
    private int miningTicks;
    private int requiredTicks;

    public MiningController(WorkerEntity worker) {
        this.worker = worker;
    }

    @Nullable
    public BlockPos getDigPos() {
        return digPos;
    }

    public boolean isDigging() {
        return digPos != null;
    }

    public boolean beginDig(BlockPos pos) {
        Level level = worker.level();
        BlockState state = level.getBlockState(pos);

        if (!worker.canDig(pos, state)) {
            return false;
        }

        cancel();
        digPos = pos.immutable();
        miningTicks = 0;

        float hardness = state.getDestroySpeed(level, pos);
        requiredTicks = Mth.clamp((int) (hardness * TICKS_PER_HARDNESS), 10, 240);
        return true;
    }

    public boolean tickDig() {
        if (digPos == null) {
            return false;
        }

        Level level = worker.level();
        BlockState state = level.getBlockState(digPos);

        if (!worker.canDig(digPos, state)) {
            cancel();
            return false;
        }

        worker.getLookControl().setLookAt(Vec3.atCenterOf(digPos));
        miningTicks++;

        if (miningTicks % 6 == 0) {
            worker.swing(InteractionHand.MAIN_HAND);
        }

        int stage = Math.min(9, miningTicks * 10 / requiredTicks);
        level.destroyBlockProgress(worker.getId(), digPos, stage);

        if (miningTicks < requiredTicks) {
            return false;
        }

        level.destroyBlockProgress(worker.getId(), digPos, -1);
        BlockPos broken = digPos;
        digPos = null;
        miningTicks = 0;

        level.destroyBlock(broken, true, worker);
        worker.collectNearbyDrops(broken);
        return true;
    }

    public void cancel() {
        if (digPos != null) {
            worker.level().destroyBlockProgress(worker.getId(), digPos, -1);
            digPos = null;
        }
        miningTicks = 0;
    }
}
