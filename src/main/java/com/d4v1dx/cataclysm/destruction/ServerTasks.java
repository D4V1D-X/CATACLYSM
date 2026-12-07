package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

/** Small delayed-task queue for post-blast work (crater shaping) that must wait for the destruction front. */
public final class ServerTasks {
    private record Task(ResourceKey<Level> dim, long due, Consumer<ServerLevel> run) {
    }

    private static final List<Task> TASKS = new ArrayList<>();

    private ServerTasks() {
    }

    public static void schedule(ServerLevel level, int delay, Consumer<ServerLevel> run) {
        TASKS.add(new Task(level.dimension(), level.getGameTime() + delay, run));
    }

    public static void tick(ServerLevel level) {
        if (TASKS.isEmpty()) return;
        long now = level.getGameTime();
        List<Task> due = new ArrayList<>();
        Iterator<Task> it = TASKS.iterator();
        while (it.hasNext()) {
            Task t = it.next();
            if (t.dim == level.dimension() && t.due <= now) {
                it.remove();
                due.add(t);
            }
        }
        for (Task t : due) {
            try {
                t.run.accept(level);
            } catch (Throwable e) {
                CataclysmMod.LOGGER.error("CATACLYSM delayed task failed", e);
            }
        }
    }

    public static void clear() {
        TASKS.clear();
    }
}
