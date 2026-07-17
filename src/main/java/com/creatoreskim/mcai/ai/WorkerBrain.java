/*
 *     ______     ______     __  __     __     __    __
 *    /\  ___\   /\  ___\   /\ \/ /    /\ \   /\ "-./  \
 *    \ \  __\   \ \___  \  \ \  _"-.  \ \ \  \ \ \-./\ \
 *     \ \_____\  \/\_____\  \ \_\ \_\  \ \_\  \ \_\ \ \_\
 *      \/_____/   \/_____/   \/_/\/_/   \/_/   \/_/  \/_/
 *
 */
package com.creatoreskim.mcai.ai;

import com.creatoreskim.mcai.entity.WorkerEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class WorkerBrain {

    private final List<WorkerAction> actions = new ArrayList<>();
    private WorkerAction currentAction;

    public void register(WorkerAction action) {
        actions.add(action);
    }

    public void tick(WorkerEntity worker) {
        WorkerAction bestAction = actions.stream()
                .filter(action -> action.canRun(worker))
                .max(Comparator.comparingInt(action -> action.getPriority(worker)))
                .orElse(null);

        if (bestAction != currentAction) {
            if (currentAction != null) {
                currentAction.stop(worker);
            }

            currentAction = bestAction;

            if (currentAction != null) {
                currentAction.start(worker);
            }
        }

        if (currentAction != null) {
            currentAction.tick(worker);

            if (currentAction.isFinished(worker)) {
                currentAction.stop(worker);
                currentAction = null;
            }
        }
    }

    public void reset(WorkerEntity worker) {
        if (currentAction != null) {
            currentAction.stop(worker);
            currentAction = null;
        }
    }
}
