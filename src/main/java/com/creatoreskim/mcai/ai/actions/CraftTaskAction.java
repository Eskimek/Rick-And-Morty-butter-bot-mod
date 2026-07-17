/*
 *     ______     ______     __  __     __     __    __
 *    /\  ___\   /\  ___\   /\ \/ /    /\ \   /\ "-./  \
 *    \ \  __\   \ \___  \  \ \  _"-.  \ \ \  \ \ \-./\ \
 *     \ \_____\  \/\_____\  \ \_\ \_\  \ \_\  \ \_\ \ \_\
 *      \/_____/   \/_____/   \/_/\/_/   \/_/   \/_/  \/_/
 *
 */
package com.creatoreskim.mcai.ai.actions;

import com.creatoreskim.mcai.ai.WorkerAction;
import com.creatoreskim.mcai.entity.WorkerEntity;
import com.creatoreskim.mcai.entity.WorkerState;
import com.creatoreskim.mcai.entity.WorkerTaskType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CraftTaskAction implements WorkerAction {

    private static final int CONTAINER_SCAN_RADIUS = 100;
    private static final double CHEST_REACH_SQ = 2.5D * 2.5D;
    private static final int CHECK_PAUSE_TICKS = 15;
    private static final int MOVE_INTERVAL_TICKS = 10;
    private static final int MAX_STUCK_TICKS = 300;
    private static final int MAX_INGREDIENT_SLOTS = 8;

    private enum Phase {PLAN, CHECK, COLLECT, CRAFT}

    private record Withdrawal(BlockPos pos, Map<Item, Integer> items) {
    }

    private Phase phase = Phase.PLAN;

    private final List<CraftingRecipe> recipes = new ArrayList<>();
    private final List<BlockPos> toCheck = new ArrayList<>();
    private final Map<BlockPos, Map<Item, Integer>> checkedContents = new LinkedHashMap<>();
    private final Map<Item, Integer> knownStock = new HashMap<>();
    private final List<Withdrawal> withdrawals = new ArrayList<>();

    @Nullable
    private CraftingRecipe chosenRecipe;
    private Map<Item, Integer> requiredItems = new LinkedHashMap<>();
    private int crafts;
    private int resultPerCraft = 1;

    private int checkPause;
    private int stuckTicks;
    private int moveCooldown;
    @Nullable
    private Vec3 lastPosition;

    @Override
    public int getPriority(WorkerEntity worker) {
        return 55;
    }

    @Override
    public boolean canRun(WorkerEntity worker) {
        return worker.getTask() == WorkerTaskType.CRAFT
                && worker.getCraftItem() != null
                && !worker.isReturnRequested();
    }

    @Override
    public void start(WorkerEntity worker) {
        worker.setState(WorkerState.SEARCHING);
        phase = Phase.PLAN;
        recipes.clear();
        toCheck.clear();
        checkedContents.clear();
        knownStock.clear();
        withdrawals.clear();
        chosenRecipe = null;
        requiredItems = new LinkedHashMap<>();
        crafts = 0;
        checkPause = 0;
        stuckTicks = 0;
        moveCooldown = 0;
        lastPosition = worker.position();
    }

    @Override
    public void tick(WorkerEntity worker) {
        switch (phase) {
            case PLAN -> buildPlan(worker);
            case CHECK -> checkTick(worker);
            case COLLECT -> collectTick(worker);
            case CRAFT -> craftNow(worker);
        }
    }

    private void buildPlan(WorkerEntity worker) {
        ServerLevel level = (ServerLevel) worker.level();
        Item targetItem = worker.getCraftItem();

        if (targetItem == null) {
            return;
        }

        recipes.addAll(level.getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(recipe -> recipe.getResultItem(level.registryAccess()).is(targetItem))
                .toList());

        if (recipes.isEmpty()) {
            worker.tellOwner("I don't know a crafting recipe for "
                    + displayName(targetItem) + ".");
            worker.clearTask();
            return;
        }

        toCheck.addAll(findContainerPositions(level, worker));

        countContainer(worker.getInventory(), knownStock);

        if (trySatisfy(worker)) {
            return;
        }

        if (toCheck.isEmpty()) {
            reportMissing(worker);
            return;
        }

        worker.say("I'll go check " + toCheck.size()
                + " container(s) within " + CONTAINER_SCAN_RADIUS + " blocks.");
        worker.setState(WorkerState.MOVING_TO_TARGET);
        phase = Phase.CHECK;
    }

    private List<BlockPos> findContainerPositions(ServerLevel level, WorkerEntity worker) {
        List<BlockPos> positions = new ArrayList<>();
        BlockPos center = worker.blockPosition();
        ChunkPos centerChunk = new ChunkPos(center);
        int chunkRadius = (CONTAINER_SCAN_RADIUS >> 4) + 1;

        for (int cx = -chunkRadius; cx <= chunkRadius; cx++) {
            for (int cz = -chunkRadius; cz <= chunkRadius; cz++) {
                LevelChunk chunk = level.getChunkSource()
                        .getChunkNow(centerChunk.x + cx, centerChunk.z + cz);

                if (chunk == null) {
                    continue;
                }

                for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
                    if (entry.getValue() instanceof RandomizableContainerBlockEntity
                            && entry.getKey().distSqr(center)
                            <= (double) CONTAINER_SCAN_RADIUS * CONTAINER_SCAN_RADIUS) {
                        positions.add(entry.getKey().immutable());
                    }
                }
            }
        }

        positions.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
        return positions;
    }

    private void checkTick(WorkerEntity worker) {
        if (toCheck.isEmpty()) {
            reportMissing(worker);
            return;
        }

        BlockPos current = toCheck.get(0);
        ServerLevel level = (ServerLevel) worker.level();
        BlockEntity blockEntity = level.getBlockEntity(current);

        if (!(blockEntity instanceof Container container)) {
            toCheck.remove(0);
            return;
        }

        if (worker.distanceToSqr(Vec3.atCenterOf(current)) > CHEST_REACH_SQ) {
            if (!walkTowards(worker, current)) {
                toCheck.remove(0);
                stuckTicks = 0;
            }
            return;
        }

        worker.getNavigation().stop();
        worker.getLookControl().setLookAt(Vec3.atCenterOf(current));

        if (checkPause == 0) {
            checkPause = CHECK_PAUSE_TICKS;
            level.playSound(null, current, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
            return;
        }

        if (--checkPause > 0) {
            return;
        }

        Map<Item, Integer> contents = new LinkedHashMap<>();
        countContainer(container, contents);
        checkedContents.put(current, contents);
        contents.forEach((item, amount) -> knownStock.merge(item, amount, Integer::sum));

        level.playSound(null, current, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 1.0F);
        toCheck.remove(0);
        stuckTicks = 0;

        trySatisfy(worker);
    }

    private boolean trySatisfy(WorkerEntity worker) {
        ServerLevel level = (ServerLevel) worker.level();

        for (CraftingRecipe recipe : recipes) {
            if (!computeMissing(recipe, worker.getCraftCount(), level, knownStock).isEmpty()) {
                continue;
            }

            chosenRecipe = recipe;

            ItemStack result = recipe.getResultItem(level.registryAccess());
            resultPerCraft = Math.max(1, result.getCount());
            crafts = (worker.getCraftCount() + resultPerCraft - 1) / resultPerCraft;

            requiredItems = allocateIngredients(recipe, crafts, knownStock);

            while (crafts > 1 && stacksNeeded(requiredItems) > MAX_INGREDIENT_SLOTS) {
                crafts--;
                requiredItems = allocateIngredients(recipe, crafts, knownStock);
            }

            if (crafts * resultPerCraft < worker.getCraftCount()) {
                worker.say("My backpack only fits ingredients for "
                        + (crafts * resultPerCraft) + "x "
                        + displayName(worker.getCraftItem()) + " — doing that many.");
            }

            planWithdrawals(worker, requiredItems);

            worker.say("Found everything I need"
                    + (checkedContents.isEmpty() ? "" : " after checking " + checkedContents.size() + " container(s)")
                    + ". Collecting ingredients.");
            worker.setState(WorkerState.MOVING_TO_TARGET);
            phase = Phase.COLLECT;
            return true;
        }

        return false;
    }

    private void reportMissing(WorkerEntity worker) {
        ServerLevel level = (ServerLevel) worker.level();
        List<String> bestMissing = null;

        for (CraftingRecipe recipe : recipes) {
            List<String> missing = computeMissing(recipe, worker.getCraftCount(), level, knownStock);

            if (bestMissing == null || missing.size() < bestMissing.size()) {
                bestMissing = missing;
            }
        }

        worker.tellOwner("I checked " + checkedContents.size() + " container(s). Missing for "
                + worker.getCraftCount() + "x " + displayName(worker.getCraftItem()) + ": "
                + (bestMissing == null ? "?" : String.join(", ", bestMissing)));
        worker.clearTask();
    }

    private static void countContainer(Container container, Map<Item, Integer> stock) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
    }

    private List<String> computeMissing(CraftingRecipe recipe, int wantedCount,
                                        ServerLevel level, Map<Item, Integer> stock) {
        ItemStack result = recipe.getResultItem(level.registryAccess());
        int perCraft = Math.max(1, result.getCount());
        int neededCrafts = (wantedCount + perCraft - 1) / perCraft;

        Map<Item, Integer> remaining = new HashMap<>(stock);
        List<String> missing = new ArrayList<>();

        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }

            int need = neededCrafts;

            for (ItemStack option : ingredient.getItems()) {
                int available = remaining.getOrDefault(option.getItem(), 0);
                int take = Math.min(available, need);

                if (take > 0) {
                    remaining.merge(option.getItem(), -take, Integer::sum);
                    need -= take;
                }

                if (need == 0) {
                    break;
                }
            }

            if (need > 0) {
                ItemStack[] options = ingredient.getItems();
                String name = options.length > 0 ? displayName(options[0].getItem()) : "?";
                missing.add(need + "x " + name);
            }
        }

        return missing;
    }

    private Map<Item, Integer> allocateIngredients(CraftingRecipe recipe, int craftCount,
                                                   Map<Item, Integer> stock) {
        Map<Item, Integer> remaining = new HashMap<>(stock);
        Map<Item, Integer> required = new LinkedHashMap<>();

        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }

            int need = craftCount;

            for (ItemStack option : ingredient.getItems()) {
                int available = remaining.getOrDefault(option.getItem(), 0);
                int take = Math.min(available, need);

                if (take > 0) {
                    remaining.merge(option.getItem(), -take, Integer::sum);
                    required.merge(option.getItem(), take, Integer::sum);
                    need -= take;
                }

                if (need == 0) {
                    break;
                }
            }
        }

        return required;
    }

    private static int stacksNeeded(Map<Item, Integer> required) {
        int stacks = 0;
        for (Map.Entry<Item, Integer> entry : required.entrySet()) {
            int maxSize = new ItemStack(entry.getKey()).getMaxStackSize();
            stacks += (entry.getValue() + maxSize - 1) / maxSize;
        }
        return stacks;
    }

    private void planWithdrawals(WorkerEntity worker, Map<Item, Integer> required) {
        withdrawals.clear();
        Map<Item, Integer> toGather = new HashMap<>(required);

        SimpleContainer backpack = worker.getInventory();
        for (int i = 0; i < backpack.getContainerSize(); i++) {
            ItemStack stack = backpack.getItem(i);
            Integer needed = toGather.get(stack.getItem());

            if (needed != null && needed > 0) {
                toGather.put(stack.getItem(), Math.max(0, needed - stack.getCount()));
            }
        }

        for (Map.Entry<BlockPos, Map<Item, Integer>> checked : checkedContents.entrySet()) {
            Map<Item, Integer> take = new LinkedHashMap<>();

            for (Map.Entry<Item, Integer> entry : toGather.entrySet()) {
                if (entry.getValue() <= 0) {
                    continue;
                }

                int inThisChest = checked.getValue().getOrDefault(entry.getKey(), 0);
                int amount = Math.min(inThisChest, entry.getValue());

                if (amount > 0) {
                    take.put(entry.getKey(), amount);
                }
            }

            if (!take.isEmpty()) {
                withdrawals.add(new Withdrawal(checked.getKey(), take));
                take.forEach((item, amount) -> toGather.merge(item, -amount, Integer::sum));
            }
        }
    }

    private void collectTick(WorkerEntity worker) {
        if (withdrawals.isEmpty()) {
            phase = Phase.CRAFT;
            return;
        }

        Withdrawal current = withdrawals.get(0);
        ServerLevel level = (ServerLevel) worker.level();
        BlockEntity blockEntity = level.getBlockEntity(current.pos());

        if (!(blockEntity instanceof Container container)) {
            worker.say("A container at " + current.pos().toShortString()
                    + " disappeared — rechecking.");
            start(worker);
            return;
        }

        if (worker.distanceToSqr(Vec3.atCenterOf(current.pos())) > CHEST_REACH_SQ) {
            if (!walkTowards(worker, current.pos())) {
                worker.tellOwner("Can't reach the container at "
                        + current.pos().toShortString() + " — aborting the craft.");
                worker.clearTask();
            }
            return;
        }

        worker.getNavigation().stop();
        level.playSound(null, current.pos(), SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);

        for (Map.Entry<Item, Integer> entry : current.items().entrySet()) {
            int remaining = entry.getValue();

            for (int i = 0; i < container.getContainerSize() && remaining > 0; i++) {
                ItemStack slotStack = container.getItem(i);

                if (!slotStack.is(entry.getKey())) {
                    continue;
                }

                int take = Math.min(remaining, slotStack.getCount());
                ItemStack leftover = worker.getInventory().addItem(slotStack.copyWithCount(take));
                int actuallyTaken = take - leftover.getCount();

                slotStack.shrink(actuallyTaken);
                container.setItem(i, slotStack);
                remaining -= actuallyTaken;

                if (!leftover.isEmpty()) {
                    break;
                }
            }
        }

        container.setChanged();
        withdrawals.remove(0);
        stuckTicks = 0;
    }

    private void craftNow(WorkerEntity worker) {
        Item targetItem = worker.getCraftItem();

        if (targetItem == null) {
            return;
        }

        SimpleContainer backpack = worker.getInventory();

        for (Map.Entry<Item, Integer> entry : requiredItems.entrySet()) {
            int have = 0;
            for (int i = 0; i < backpack.getContainerSize(); i++) {
                ItemStack stack = backpack.getItem(i);
                if (stack.is(entry.getKey())) {
                    have += stack.getCount();
                }
            }

            if (have < entry.getValue()) {
                worker.tellOwner("I'm short on " + displayName(entry.getKey())
                        + " after collecting — aborting the craft.");
                worker.clearTask();
                return;
            }
        }

        for (Map.Entry<Item, Integer> entry : requiredItems.entrySet()) {
            int toRemove = entry.getValue();

            for (int i = 0; i < backpack.getContainerSize() && toRemove > 0; i++) {
                ItemStack stack = backpack.getItem(i);

                if (stack.is(entry.getKey())) {
                    int removed = Math.min(toRemove, stack.getCount());
                    stack.shrink(removed);
                    backpack.setItem(i, stack);
                    toRemove -= removed;
                }
            }
        }

        int total = crafts * resultPerCraft;
        int remaining = total;
        int maxSize = new ItemStack(targetItem).getMaxStackSize();

        while (remaining > 0) {
            int batch = Math.min(maxSize, remaining);
            ItemStack leftover = backpack.addItem(new ItemStack(targetItem, batch));

            if (!leftover.isEmpty()) {
                worker.spawnAtLocation(leftover);
            }
            remaining -= batch;
        }

        worker.say("Crafted " + total + "x " + displayName(targetItem)
                + " — bringing it to you.");
        worker.setReturnRequested(true);
    }

    private boolean walkTowards(WorkerEntity worker, BlockPos target) {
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

        return stuckTicks <= MAX_STUCK_TICKS;
    }

    private static String displayName(@Nullable Item item) {
        return item == null ? "?" : new ItemStack(item).getHoverName().getString();
    }

    @Override
    public boolean isFinished(WorkerEntity worker) {
        return worker.getTask() != WorkerTaskType.CRAFT || worker.isReturnRequested();
    }

    @Override
    public void stop(WorkerEntity worker) {
        worker.getNavigation().stop();
    }
}
