/*
 *     ______     ______     __  __     __     __    __
 *    /\  ___\   /\  ___\   /\ \/ /    /\ \   /\ "-./  \
 *    \ \  __\   \ \___  \  \ \  _"-.  \ \ \  \ \ \-./\ \
 *     \ \_____\  \/\_____\  \ \_\ \_\  \ \_\  \ \_\ \ \_\
 *      \/_____/   \/_____/   \/_/\/_/   \/_/   \/_/  \/_/
 *
 */
package com.creatoreskim.mcai.entity;

import com.creatoreskim.mcai.ai.MiningController;
import com.creatoreskim.mcai.ai.WorkerBrain;
import com.creatoreskim.mcai.ai.actions.CraftTaskAction;
import com.creatoreskim.mcai.ai.actions.ExpandSearchAction;
import com.creatoreskim.mcai.ai.actions.GoToBaseAction;
import com.creatoreskim.mcai.ai.actions.LuaScriptAction;
import com.creatoreskim.mcai.ai.actions.MineTargetAction;
import com.creatoreskim.mcai.ai.actions.ReturnToOwnerAction;
import com.creatoreskim.mcai.ai.actions.TunnelTaskAction;
import com.creatoreskim.mcai.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Containers;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class WorkerEntity extends PathfinderMob {

    private static final EntityDataAccessor<String> DATA_SPEECH =
            SynchedEntityData.defineId(WorkerEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_FUEL =
            SynchedEntityData.defineId(WorkerEntity.class, EntityDataSerializers.INT);

    public static final int INVENTORY_SIZE = 9;
    public static final int FUEL_PER_BATTERY = 20 * 60;
    private static final long BLACKLIST_DURATION_TICKS = 20L * 60L;
    private static final int SCAN_INTERVAL_TICKS = 40;
    private static final int SCAN_HORIZONTAL_RADIUS = 20;
    private static final int SCAN_VERTICAL_RADIUS = 12;
    private static final float MAX_DIGGABLE_HARDNESS = 10.0F;

    private final WorkerBrain workerBrain = new WorkerBrain();
    private final MiningController miner = new MiningController(this);
    private final SimpleContainer inventory = new SimpleContainer(INVENTORY_SIZE);
    private final Map<Long, Long> blacklistedTargets = new HashMap<>();

    @Nullable
    private UUID ownerUuid;
    @Nullable
    private BlockPos targetBlock;
    private WorkerState state = WorkerState.IDLE;
    private WorkerTaskType task = WorkerTaskType.NONE;
    @Nullable
    private WorkerResource resource;
    private int targetCount;
    private int collectedCount;
    private boolean returnRequested;

    @Nullable
    private Direction tunnelDirection;
    @Nullable
    private BlockPos tunnelOrigin;
    private int tunnelLength;
    private int tunnelProgress;
    private int tunnelWidth;
    private int tunnelHeight;

    @Nullable
    private Item craftItem;
    private int craftCount;

    @Nullable
    private BlockPos basePos;
    private String luaScript = "";

    private int scanCooldown;
    private long lastLavaWarning;
    private int ambientSoundTimer = 200;
    private int speechTicks;

    public WorkerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);

        workerBrain.register(new MineTargetAction());
        workerBrain.register(new ExpandSearchAction());
        workerBrain.register(new TunnelTaskAction());
        workerBrain.register(new CraftTaskAction());
        workerBrain.register(new GoToBaseAction());
        workerBrain.register(new ReturnToOwnerAction());
        workerBrain.register(new LuaScriptAction());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 24.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.3D)
                .add(Attributes.FOLLOW_RANGE, 48.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_SPEECH, "");
        this.entityData.define(DATA_FUEL, 0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override
    @Nullable
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        MobSpawnType spawnType, @Nullable SpawnGroupData spawnData,
                                        @Nullable CompoundTag dataTag) {
        this.playSound(ModSounds.WORKER_SPAWN.get(), 1.5F, 1.0F);
        addFuel(FUEL_PER_BATTERY);
        return super.finalizeSpawn(level, difficulty, spawnType, spawnData, dataTag);
    }

    @Override
    public void tick() {
        super.tick();

        if (!this.level().isClientSide && this.isAlive()) {
            handlePassiveScan();
            workerBrain.tick(this);

            if (--ambientSoundTimer <= 0) {
                ambientSoundTimer = 200 + this.random.nextInt(101);
                this.playSound(ModSounds.WORKER_AMBIENT.get(), 1.0F, 1.0F);
            }

            if (speechTicks > 0 && --speechTicks == 0) {
                this.entityData.set(DATA_SPEECH, "");
            }

            if (task != WorkerTaskType.NONE) {
                int fuel = getFuelTicks();

                if (fuel > 0) {
                    this.entityData.set(DATA_FUEL, fuel - 1);

                    if (fuel - 1 == 0) {
                        tellOwner(this.getName().getString() + " ran out of power!");
                        this.kill();
                    }
                }
            }
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return super.mobInteract(player, hand);
        }

        if (!this.level().isClientSide) {
            if (ownerUuid == null) {
                ownerUuid = player.getUUID();

                if (!this.hasCustomName()) {
                    this.setCustomName(Component.literal(
                            "Butter Bot-" + this.getUUID().toString().substring(0, 4).toUpperCase()));
                }

                player.sendSystemMessage(Component.literal(
                        "§6[Butter Bot]§r " + this.getName().getString()
                                + " is yours now. Manage it from a Bot Base."));
            } else if (isOwnedBy(player)) {
                player.sendSystemMessage(Component.literal(
                        "§6[Butter Bot]§r " + describeStatus()));
            } else {
                player.sendSystemMessage(Component.literal(
                        "This Butter Bot belongs to another player.").withStyle(ChatFormatting.RED));
            }
        }

        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    public String describeStatus() {
        String taskText = switch (task) {
            case MINE -> resource == null ? "none"
                    : "mine " + resource.getId() + " (" + collectedCount + "/" + targetCount + ")";
            case TUNNEL -> "tunnel (" + tunnelProgress + "/" + tunnelLength + " blocks)";
            case CRAFT -> craftItem == null ? "none"
                    : "craft " + craftCount + "x " + new ItemStack(craftItem).getHoverName().getString();
            case GO_TO_BASE -> "going to base";
            case LUA -> "lua program";
            case NONE -> "none";
        };

        return "State: " + state
                + ", task: " + taskText
                + ", carrying: " + countInventoryItems() + " items";
    }

    public String describeShortStatus() {
        return switch (task) {
            case NONE -> "idle";
            case MINE -> resource == null ? "mining" : "mining " + resource.getId();
            case TUNNEL -> "tunnel " + tunnelProgress + "/" + tunnelLength;
            case CRAFT -> "crafting";
            case GO_TO_BASE -> "returning to base";
            case LUA -> "running program";
        };
    }

    public int getFuelTicks() {
        return this.entityData.get(DATA_FUEL);
    }

    public void addFuel(int ticks) {
        this.entityData.set(DATA_FUEL, Math.max(0, getFuelTicks() + ticks));
    }

    private boolean requireFuel() {
        if (getFuelTicks() > 0) {
            return true;
        }

        tellOwner("No power — insert a Redstone Block battery at the base.");
        return false;
    }

    public void release() {
        this.ownerUuid = null;
        this.basePos = null;
        this.setCustomName(null);
        clearTask();
        say("I'm free!");
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public boolean isOwnedBy(Player player) {
        return player.getUUID().equals(ownerUuid);
    }

    @Nullable
    public Player getOwner() {
        return ownerUuid == null ? null : this.level().getPlayerByUUID(ownerUuid);
    }

    public void say(String message) {
        this.entityData.set(DATA_SPEECH, message);
        this.speechTicks = Math.min(240, 70 + message.length() * 2);
    }

    public String getSpeech() {
        return this.entityData.get(DATA_SPEECH);
    }

    public void tellOwner(String message) {
        say(message);

        if (getOwner() instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendSystemMessage(Component.literal("§6[Butter Bot]§r " + message));
        }
    }

    public void warnLava() {
        long now = this.level().getGameTime();

        if (now - lastLavaWarning > 200L) {
            lastLavaWarning = now;
            say("Lava ahead — I'm going around it.");
        }
    }

    public WorkerTaskType getTask() {
        return task;
    }

    public WorkerState getState() {
        return state;
    }

    public void setState(WorkerState state) {
        this.state = state;
    }

    @Nullable
    public WorkerResource getResource() {
        return resource;
    }

    public int getTargetCount() {
        return targetCount;
    }

    public int getCollectedCount() {
        return collectedCount;
    }

    public void assignTask(WorkerResource resource, int count) {
        if (!requireFuel()) {
            return;
        }

        clearTask();
        this.task = WorkerTaskType.MINE;
        this.resource = resource;
        this.targetCount = count;
        this.state = WorkerState.SEARCHING;
        requestRescan();

        say("On it — gathering " + count + " " + resource.getId() + ".");
    }

    public void assignTunnelTask(BlockPos origin, Direction direction, int length, int width, int height) {
        if (!requireFuel()) {
            return;
        }

        clearTask();
        this.task = WorkerTaskType.TUNNEL;
        this.tunnelDirection = direction;
        this.tunnelOrigin = origin;
        this.tunnelLength = length;
        this.tunnelProgress = 0;
        this.tunnelWidth = width;
        this.tunnelHeight = height;
        this.state = WorkerState.MOVING_TO_TARGET;

        say("Digging a " + width + "x" + height + " tunnel from "
                + origin.toShortString() + ", " + length + " blocks " + direction.getName() + ".");
    }

    public void assignGoToBaseTask() {
        if (!requireFuel()) {
            return;
        }

        clearTask();
        this.task = WorkerTaskType.GO_TO_BASE;
        this.state = WorkerState.RETURNING;
        say("Heading to my base.");
    }

    public void assignLuaTask() {
        if (!requireFuel()) {
            return;
        }

        clearTask();
        this.task = WorkerTaskType.LUA;
        say("Running my program.");
    }

    public String getLuaScript() {
        return luaScript;
    }

    public void setLuaScript(String luaScript) {
        this.luaScript = luaScript;
    }

    public void assignCraftTask(Item item, int count) {
        if (!requireFuel()) {
            return;
        }

        clearTask();
        this.task = WorkerTaskType.CRAFT;
        this.craftItem = item;
        this.craftCount = count;
        this.state = WorkerState.SEARCHING;

        say("Checking the recipe and nearby containers for ingredients...");
    }

    public void clearTask() {
        this.task = WorkerTaskType.NONE;
        this.resource = null;
        this.targetCount = 0;
        this.collectedCount = 0;
        this.targetBlock = null;
        this.returnRequested = false;
        this.tunnelDirection = null;
        this.tunnelOrigin = null;
        this.tunnelLength = 0;
        this.tunnelProgress = 0;
        this.tunnelWidth = 0;
        this.tunnelHeight = 0;
        this.craftItem = null;
        this.craftCount = 0;
        this.state = WorkerState.IDLE;
        this.miner.cancel();
        this.getNavigation().stop();
    }

    @Nullable
    public Direction getTunnelDirection() {
        return tunnelDirection;
    }

    @Nullable
    public BlockPos getTunnelOrigin() {
        return tunnelOrigin;
    }

    public int getTunnelLength() {
        return tunnelLength;
    }

    public int getTunnelProgress() {
        return tunnelProgress;
    }

    public void setTunnelProgress(int tunnelProgress) {
        this.tunnelProgress = tunnelProgress;
    }

    public int getTunnelWidth() {
        return tunnelWidth;
    }

    public int getTunnelHeight() {
        return tunnelHeight;
    }

    @Nullable
    public Item getCraftItem() {
        return craftItem;
    }

    public int getCraftCount() {
        return craftCount;
    }

    @Nullable
    public BlockPos getBasePos() {
        return basePos;
    }

    public void setBasePos(@Nullable BlockPos basePos) {
        this.basePos = basePos;
    }

    public void playTaskCompleteSound() {
        this.playSound(ModSounds.WORKER_SPAWN.get(), 0.45F, 1.0F);
    }

    public boolean isReturnRequested() {
        return returnRequested;
    }

    public void setReturnRequested(boolean returnRequested) {
        this.returnRequested = returnRequested;
    }

    @Nullable
    public BlockPos getTargetBlock() {
        return targetBlock;
    }

    public void setTargetBlock(@Nullable BlockPos targetBlock) {
        this.targetBlock = targetBlock;
    }

    public boolean isTargetBlock(BlockState blockState) {
        return resource != null && resource.matchesBlock(blockState);
    }

    public void requestRescan() {
        scanCooldown = 0;
    }

    private void handlePassiveScan() {
        if (task != WorkerTaskType.MINE || resource == null || targetBlock != null
                || returnRequested || isInventoryFull()) {
            return;
        }

        if (scanCooldown-- > 0) {
            return;
        }

        scanCooldown = SCAN_INTERVAL_TICKS;
        targetBlock = scanForTargetBlock();
    }

    @Nullable
    private BlockPos scanForTargetBlock() {
        BlockPos origin = this.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        BlockPos closest = null;
        double closestDistance = Double.MAX_VALUE;

        for (int x = -SCAN_HORIZONTAL_RADIUS; x <= SCAN_HORIZONTAL_RADIUS; x++) {
            for (int y = -SCAN_VERTICAL_RADIUS; y <= SCAN_VERTICAL_RADIUS; y++) {
                for (int z = -SCAN_HORIZONTAL_RADIUS; z <= SCAN_HORIZONTAL_RADIUS; z++) {
                    cursor.setWithOffset(origin, x, y, z);

                    if (!this.level().isLoaded(cursor)) {
                        continue;
                    }

                    BlockState blockState = this.level().getBlockState(cursor);

                    if (!isTargetBlock(blockState) || isBlacklisted(cursor)) {
                        continue;
                    }

                    double distance = origin.distSqr(cursor);

                    if (distance < closestDistance) {
                        closestDistance = distance;
                        closest = cursor.immutable();
                    }
                }
            }
        }

        return closest;
    }

    public void blacklistTarget(BlockPos pos) {
        blacklistedTargets.put(pos.asLong(), this.level().getGameTime() + BLACKLIST_DURATION_TICKS);
    }

    public boolean isBlacklisted(BlockPos pos) {
        Long expiry = blacklistedTargets.get(pos.asLong());

        if (expiry == null) {
            return false;
        }

        if (this.level().getGameTime() > expiry) {
            blacklistedTargets.remove(pos.asLong());
            return false;
        }

        return true;
    }

    public MiningController getMiner() {
        return miner;
    }

    public boolean canDig(BlockPos pos, BlockState blockState) {
        if (blockState.isAir() || blockState.hasBlockEntity()
                || !blockState.getFluidState().isEmpty()) {
            return false;
        }

        float hardness = blockState.getDestroySpeed(this.level(), pos);
        return hardness >= 0.0F && hardness <= MAX_DIGGABLE_HARDNESS;
    }

    public boolean isDigSafe(BlockPos pos) {
        for (Direction direction : Direction.values()) {
            if (this.level().getFluidState(pos.relative(direction)).is(FluidTags.LAVA)) {
                return false;
            }
        }
        return true;
    }

    public boolean hasLineOfSight(BlockPos pos) {
        Vec3 eye = this.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);

        BlockHitResult hit = this.level().clip(new ClipContext(
                eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this));

        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    public SimpleContainer getInventory() {
        return inventory;
    }

    public boolean hasLoot() {
        return !inventory.isEmpty();
    }

    public boolean isInventoryFull() {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public int countInventoryItems() {
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            count += inventory.getItem(i).getCount();
        }
        return count;
    }

    public void collectNearbyDrops(BlockPos center) {
        if (resource == null) {
            return;
        }

        List<ItemEntity> drops = this.level().getEntitiesOfClass(
                ItemEntity.class, new AABB(center).inflate(3.0D));

        int gained = 0;

        for (ItemEntity drop : drops) {
            ItemStack stack = drop.getItem();

            if (!resource.matchesItem(stack)) {
                continue;
            }

            int before = stack.getCount();
            ItemStack leftover = inventory.addItem(stack.copy());
            gained += before - leftover.getCount();

            if (leftover.isEmpty()) {
                drop.discard();
            } else {
                drop.setItem(leftover);
            }
        }

        if (gained > 0) {
            collectedCount += gained;

            if (targetCount > 0 && collectedCount >= targetCount && !returnRequested) {
                returnRequested = true;
                say("Collected " + collectedCount + " " + resource.getId()
                        + " — bringing it to you.");
            }
        }
    }

    public void deliverInventoryTo(Player player) {
        int matching = 0;
        int other = 0;
        String resourceName = resource == null ? "items" : resource.getId();

        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.removeItemNoUpdate(i);

            if (stack.isEmpty()) {
                continue;
            }

            if (resource != null && resource.matchesItem(stack)) {
                matching += stack.getCount();
            } else {
                other += stack.getCount();
            }

            BehaviorUtils.throwItem(this, stack, player.position().add(0.0D, 0.5D, 0.0D));
        }

        if (matching > 0) {
            tellOwner("Here you go: " + matching + " " + resourceName
                    + (other > 0 ? " (+" + other + " other items)" : "") + ".");
        } else if (other > 0) {
            tellOwner("Here you go: " + other + " items.");
        }

        if (returnRequested) {
            clearTask();
            tellOwner("Task complete.");
            playTaskCompleteSound();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);

        tag.putString("WorkerState", state.name());
        tag.putString("WorkerTask", task.name());
        tag.putString("WorkerResource", resource == null ? "" : resource.name());
        tag.putInt("TargetCount", targetCount);
        tag.putInt("CollectedCount", collectedCount);
        tag.putBoolean("ReturnRequested", returnRequested);
        tag.put("WorkerInventory", inventory.createTag());

        if (tunnelDirection != null && tunnelOrigin != null) {
            tag.putString("TunnelDir", tunnelDirection.getName());
            tag.putLong("TunnelOrigin", tunnelOrigin.asLong());
            tag.putInt("TunnelLength", tunnelLength);
            tag.putInt("TunnelProgress", tunnelProgress);
            tag.putInt("TunnelWidth", tunnelWidth);
            tag.putInt("TunnelHeight", tunnelHeight);
        }

        if (craftItem != null) {
            tag.putString("CraftItem", String.valueOf(ForgeRegistries.ITEMS.getKey(craftItem)));
            tag.putInt("CraftCount", craftCount);
        }

        if (basePos != null) {
            tag.putLong("BasePos", basePos.asLong());
        }

        tag.putString("LuaScript", luaScript);
        tag.putInt("FuelTicks", getFuelTicks());

        if (ownerUuid != null) {
            tag.putUUID("Owner", ownerUuid);
        }

        if (targetBlock != null) {
            tag.putLong("TargetBlock", targetBlock.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);

        state = readEnum(tag.getString("WorkerState"), WorkerState.class, WorkerState.IDLE);
        task = readEnum(tag.getString("WorkerTask"), WorkerTaskType.class, WorkerTaskType.NONE);
        resource = tag.getString("WorkerResource").isEmpty()
                ? null
                : readEnum(tag.getString("WorkerResource"), WorkerResource.class, null);
        targetCount = tag.getInt("TargetCount");
        collectedCount = tag.getInt("CollectedCount");
        returnRequested = tag.getBoolean("ReturnRequested");

        if (tag.contains("WorkerInventory", Tag.TAG_LIST)) {
            inventory.fromTag(tag.getList("WorkerInventory", Tag.TAG_COMPOUND));
        }

        if (tag.hasUUID("Owner")) {
            ownerUuid = tag.getUUID("Owner");
        }

        if (tag.contains("TargetBlock", Tag.TAG_LONG)) {
            targetBlock = BlockPos.of(tag.getLong("TargetBlock"));
        }

        if (tag.contains("TunnelDir", Tag.TAG_STRING)) {
            tunnelDirection = Direction.byName(tag.getString("TunnelDir"));
            tunnelOrigin = BlockPos.of(tag.getLong("TunnelOrigin"));
            tunnelLength = tag.getInt("TunnelLength");
            tunnelProgress = tag.getInt("TunnelProgress");
            tunnelWidth = tag.getInt("TunnelWidth");
            tunnelHeight = tag.getInt("TunnelHeight");
        }

        if (tag.contains("CraftItem", Tag.TAG_STRING)) {
            craftItem = ForgeRegistries.ITEMS.getValue(
                    new net.minecraft.resources.ResourceLocation(tag.getString("CraftItem")));
            craftCount = tag.getInt("CraftCount");
        }

        if (tag.contains("BasePos", Tag.TAG_LONG)) {
            basePos = BlockPos.of(tag.getLong("BasePos"));
        }

        luaScript = tag.getString("LuaScript");
        this.entityData.set(DATA_FUEL, Math.max(0, tag.getInt("FuelTicks")));

        if (task == WorkerTaskType.LUA) {
            task = WorkerTaskType.NONE;
        }

        if (task == WorkerTaskType.MINE && resource == null) {
            task = WorkerTaskType.NONE;
        }
        if (task == WorkerTaskType.TUNNEL && tunnelDirection == null) {
            task = WorkerTaskType.NONE;
        }
        if (task == WorkerTaskType.CRAFT && craftItem == null) {
            task = WorkerTaskType.NONE;
        }
    }

    @Nullable
    private static <T extends Enum<T>> T readEnum(String name, Class<T> type, @Nullable T fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException exception) {
            return fallback;
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        super.die(source);

        if (!this.level().isClientSide) {
            workerBrain.reset(this);
        }
    }

    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        Containers.dropContents(this.level(), this.blockPosition(), inventory);
    }
}
