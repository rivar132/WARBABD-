package dev.warband.ai;

import dev.warband.bot.BotPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Player index rebuilt once per tick and shared by all bots, so that finding neighbours does not
 * mean every bot looping over every other bot.
 */
public final class Frame {
    private static final int CELL = 24;
    private static final Map<ServerLevel, Map<Long, List<ServerPlayer>>> GRID = new HashMap<>();
    private static final Map<ServerLevel, List<ServerPlayer>> REAL = new HashMap<>();

    private Frame() {
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static int cell(double v) {
        return (int) Math.floor(v / CELL);
    }

    public static void rebuild(MinecraftServer server) {
        clear();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ServerLevel level = (ServerLevel) p.level();
            GRID.computeIfAbsent(level, l -> new HashMap<>())
                    .computeIfAbsent(key(cell(p.getX()), cell(p.getZ())), k -> new ArrayList<>()).add(p);
            if (!(p instanceof BotPlayer)) REAL.computeIfAbsent(level, l -> new ArrayList<>()).add(p);
        }
    }

    public static void clear() {
        GRID.clear();
        REAL.clear();
    }

    public static boolean realPlayerWithin(ServerLevel level, double x, double y, double z, double range) {
        for (ServerPlayer p : REAL.getOrDefault(level, List.of())) {
            if (p.distanceToSqr(x, y, z) < range * range) return true;
        }
        return false;
    }

    /** Players (bots included) in the cells that overlap the given radius. */
    static void near(ServerLevel level, double x, double z, double range, Consumer<ServerPlayer> action) {
        Map<Long, List<ServerPlayer>> cells = GRID.get(level);
        if (cells == null) return;
        for (int cx = cell(x - range); cx <= cell(x + range); cx++) {
            for (int cz = cell(z - range); cz <= cell(z + range); cz++) {
                List<ServerPlayer> list = cells.get(key(cx, cz));
                if (list != null) list.forEach(action);
            }
        }
    }
}
