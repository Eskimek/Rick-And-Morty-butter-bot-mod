package com.creatoreskim.mcai.ai;

import com.creatoreskim.mcai.entity.WorkerEntity;

public interface WorkerAction {

    int getPriority(WorkerEntity worker);

    boolean canRun(WorkerEntity worker);

    void start(WorkerEntity worker);

    void tick(WorkerEntity worker);

    boolean isFinished(WorkerEntity worker);

    void stop(WorkerEntity worker);
}
