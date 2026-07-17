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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.jse.JsePlatform;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class LuaScriptRunner {

    private final WorkerEntity worker;
    private final String script;
    private final AtomicReference<Command> pending = new AtomicReference<>();

    @Nullable
    private Thread thread;
    private volatile boolean finished;
    @Nullable
    private volatile String errorMessage;
    private volatile boolean stopped;

    private static final class Command {
        final String type;
        final Object[] args;
        final CompletableFuture<Object[]> future = new CompletableFuture<>();

        boolean started;
        int ticks;
        int stuckTicks;
        @Nullable
        Vec3 lastPosition;

        Command(String type, Object... args) {
            this.type = type;
            this.args = args;
        }
    }

    public LuaScriptRunner(WorkerEntity worker, String script) {
        this.worker = worker;
        this.script = script;
    }

    public void start() {
        thread = new Thread(this::runScript, "ButterBot-Lua-" + worker.getId());
        thread.setDaemon(true);
        thread.start();
    }

    public void shutdown() {
        stopped = true;

        Command command = pending.getAndSet(null);
        if (command != null) {
            command.future.completeExceptionally(new InterruptedException("stopped"));
        }

        if (thread != null) {
            thread.interrupt();
        }

        worker.getNavigation().stop();
        worker.getMiner().cancel();
    }

    public boolean tick() {
        Command command = pending.get();

        if (command != null && !command.future.isDone()) {
            if (advance(command)) {
                pending.compareAndSet(command, null);
            }
            return false;
        }

        return finished;
    }

    @Nullable
    public String getError() {
        return errorMessage;
    }

    private void runScript() {
        try {
            Globals globals = createSandbox();
            LuaValue chunk = globals.load(script, "bot_program");
            chunk.call();
        } catch (LuaError error) {
            errorMessage = trim(error.getMessage());
        } catch (Throwable throwable) {
            if (!stopped) {
                errorMessage = trim(String.valueOf(throwable.getMessage()));
            }
        } finally {
            finished = true;
        }
    }

    private static String trim(String message) {
        return message.length() > 200 ? message.substring(0, 200) + "..." : message;
    }

    private Globals createSandbox() {
        Globals globals = JsePlatform.standardGlobals();

        globals.set("io", LuaValue.NIL);
        globals.set("os", LuaValue.NIL);
        globals.set("luajava", LuaValue.NIL);
        globals.set("require", LuaValue.NIL);
        globals.set("dofile", LuaValue.NIL);
        globals.set("loadfile", LuaValue.NIL);
        globals.set("package", LuaValue.NIL);

        globals.set("bot", createBotApi());
        globals.set("print", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                StringBuilder text = new StringBuilder();
                for (int i = 1; i <= args.narg(); i++) {
                    if (i > 1) {
                        text.append(" ");
                    }
                    text.append(args.arg(i).tojstring());
                }
                return submit("say", text.toString());
            }
        });

        return globals;
    }

    private LuaTable createBotApi() {
        LuaTable bot = new LuaTable();

        bot.set("say", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("say", args.arg(1).tojstring());
            }
        });
        bot.set("pos", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("pos");
            }
        });
        bot.set("sleep", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("sleep", args.checkdouble(1));
            }
        });
        bot.set("goTo", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("goto", args.checkint(1), args.checkint(2), args.checkint(3));
            }
        });
        bot.set("dig", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("dig", args.checkint(1), args.checkint(2), args.checkint(3));
            }
        });
        bot.set("scan", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("scan", args.checkjstring(1), args.optint(2, 16));
            }
        });
        bot.set("deliver", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("deliver");
            }
        });
        bot.set("inventoryCount", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return submit("inventory");
            }
        });

        return bot;
    }

    private Varargs submit(String type, Object... args) {
        if (stopped) {
            throw new LuaError("script stopped");
        }

        Command command = new Command(type, args);
        pending.set(command);

        try {
            Object[] result = command.future.get(10, TimeUnit.MINUTES);
            return toVarargs(result);
        } catch (Exception exception) {
            throw new LuaError("script stopped");
        }
    }

    private static Varargs toVarargs(Object[] values) {
        if (values.length == 0) {
            return LuaValue.NONE;
        }

        LuaValue[] converted = new LuaValue[values.length];

        for (int i = 0; i < values.length; i++) {
            Object value = values[i];

            if (value == null) {
                converted[i] = LuaValue.NIL;
            } else if (value instanceof Boolean flag) {
                converted[i] = LuaValue.valueOf(flag);
            } else if (value instanceof Integer number) {
                converted[i] = LuaValue.valueOf(number);
            } else if (value instanceof Double number) {
                converted[i] = LuaValue.valueOf(number);
            } else {
                converted[i] = LuaValue.valueOf(String.valueOf(value));
            }
        }

        return LuaValue.varargsOf(converted);
    }

    private boolean advance(Command command) {
        command.ticks++;

        switch (command.type) {
            case "say" -> {
                worker.say(String.valueOf(command.args[0]));
                return complete(command, true);
            }
            case "pos" -> {
                BlockPos pos = worker.blockPosition();
                return complete(command, pos.getX(), pos.getY(), pos.getZ());
            }
            case "sleep" -> {
                int needed = (int) (((Double) command.args[0]) * 20.0D);
                return command.ticks >= Math.max(1, needed) && complete(command, true);
            }
            case "goto" -> {
                return advanceGoTo(command,
                        new BlockPos((Integer) command.args[0], (Integer) command.args[1], (Integer) command.args[2]),
                        1.0D, 2400);
            }
            case "dig" -> {
                return advanceDig(command);
            }
            case "scan" -> {
                return advanceScan(command);
            }
            case "deliver" -> {
                return advanceDeliver(command);
            }
            case "inventory" -> {
                return complete(command, worker.countInventoryItems());
            }
            default -> {
                return complete(command, false);
            }
        }
    }

    private boolean advanceGoTo(Command command, BlockPos target, double speed, int maxTicks) {
        if (worker.position().distanceToSqr(Vec3.atCenterOf(target)) <= 2.6D) {
            worker.getNavigation().stop();
            return complete(command, true);
        }

        if (!command.started || command.ticks % 20 == 0) {
            command.started = true;
            worker.getNavigation().moveTo(
                    target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, speed);
        }

        if (command.ticks % 20 == 0) {
            if (command.lastPosition != null
                    && worker.position().distanceToSqr(command.lastPosition) < 0.04D) {
                command.stuckTicks += 20;
            } else {
                command.stuckTicks = 0;
            }
            command.lastPosition = worker.position();
        }

        if (command.stuckTicks > 200 || command.ticks > maxTicks) {
            worker.getNavigation().stop();
            return complete(command, false);
        }

        return false;
    }

    private boolean advanceDig(Command command) {
        BlockPos target = new BlockPos(
                (Integer) command.args[0], (Integer) command.args[1], (Integer) command.args[2]);
        ServerLevel level = (ServerLevel) worker.level();
        BlockState state = level.getBlockState(target);

        if (state.isAir()) {
            return complete(command, true);
        }

        if (worker.getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) > 6.5D * 6.5D) {
            return complete(command, false);
        }

        MiningController miner = worker.getMiner();

        if (!command.started) {
            command.started = true;
            worker.getNavigation().stop();

            if (!miner.beginDig(target)) {
                return complete(command, false);
            }
            return false;
        }

        if (miner.tickDig()) {
            return complete(command, true);
        }

        if (!miner.isDigging()) {
            return complete(command, level.getBlockState(target).isAir());
        }

        return false;
    }

    private boolean advanceScan(Command command) {
        String query = String.valueOf(command.args[0]).toLowerCase(Locale.ROOT);
        int radius = Mth.clamp((Integer) command.args[1], 1, 24);

        if (query.contains(":")) {
            query = query.substring(query.indexOf(':') + 1);
        }

        ServerLevel level = (ServerLevel) worker.level();
        BlockPos origin = worker.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        BlockPos closest = null;
        double closestDistance = Double.MAX_VALUE;

        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    cursor.setWithOffset(origin, x, y, z);

                    if (!level.isLoaded(cursor)) {
                        continue;
                    }

                    BlockState state = level.getBlockState(cursor);

                    if (state.isAir()) {
                        continue;
                    }

                    var key = ForgeRegistries.BLOCKS.getKey(state.getBlock());

                    if (key == null || !key.getPath().contains(query)) {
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

        if (closest == null) {
            return complete(command, (Object) null);
        }

        return complete(command, closest.getX(), closest.getY(), closest.getZ());
    }

    private boolean advanceDeliver(Command command) {
        Player owner = worker.getOwner();

        if (owner == null) {
            return complete(command, false);
        }

        if (worker.distanceToSqr(owner) > 6.25D) {
            if (!command.started || command.ticks % 20 == 0) {
                command.started = true;
                worker.getNavigation().moveTo(owner, 1.1D);
            }

            if (command.ticks > 1200) {
                worker.getNavigation().stop();
                return complete(command, false);
            }
            return false;
        }

        worker.getNavigation().stop();
        worker.deliverInventoryTo(owner);
        return complete(command, true);
    }

    private boolean complete(Command command, Object... result) {
        command.future.complete(result);
        return true;
    }
}
