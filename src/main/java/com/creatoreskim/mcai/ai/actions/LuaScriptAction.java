package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.LuaScriptRunner;
import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;

import javax.annotation.Nullable;

public class LuaScriptAction implements WorkerAction {

    @Nullable
    private LuaScriptRunner runner;

    @Override
    public int getPriority(WorkerEntity worker) {
        return 95;
    }

    @Override
    public boolean canRun(WorkerEntity worker) {
        return worker.getTask() == WorkerTaskType.LUA
                && !worker.getLuaScript().isBlank();
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.SEARCHING);

        try {
            runner = new LuaScriptRunner(worker, worker.getLuaScript());
            runner.start();
        } catch (Throwable throwable) {
            runner = null;
            worker.tellOwner("Lua engine error: " + throwable);
            worker.clearTask();
        }
    }

    @Override
    public void tick(WorkerEntity worker) {
        if (runner == null) {
            return;
        }

        boolean done;

        try {
            done = runner.tick();
        } catch (Throwable throwable) {
            runner.shutdown();
            runner = null;
            worker.tellOwner("Lua engine error: " + throwable);
            worker.clearTask();
            return;
        }

        if (done) {
            String error = runner.getError();

            if (error != null) {
                worker.tellOwner("Lua error: " + error);
            } else {
                worker.say("Program finished.");
                worker.playTaskCompleteSound();
            }

            runner = null;
            worker.clearTask();
        }
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return worker.getTask() != WorkerTaskType.LUA;
    }

    @Override
    public void stop(WorkerEntity worker) {
        if (runner != null) {
            runner.shutdown();
            runner = null;
        }

        worker.getNavigation().stop();
        worker.getMiner().cancel();
    }
}
