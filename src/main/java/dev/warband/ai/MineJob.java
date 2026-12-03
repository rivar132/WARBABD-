package dev.warband.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Work shared by a group of mining bots, so that no two take the same block. */
public final class MineJob {
    private static final int SEARCH_RADIUS = 16;
    private static final int SEARCH_HEIGHT = 6;
    private static int searches;

    private final ArrayDeque<BlockPos> area;
    private final String type;
    private final Set<BlockPos> taken = new HashSet<>();
    private int remaining;

    private MineJob(ArrayDeque<BlockPos> area, String type, int count) {
        this.area = area;
        this.type = type;
        this.remaining = count;
    }

    /** Every block in the box, top layer first. */
    public static MineJob area(BlockPos a, BlockPos b) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY()), maxY = Math.max(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());
        for (int y = maxY; y >= minY; y--) {
            for (int x = minX; x <= maxX; x++) {
                boolean forward = (x - minX) % 2 == 0;
                for (int i = 0; i <= maxZ - minZ; i++) queue.add(new BlockPos(x, y, forward ? minZ + i : maxZ - i));
            }
        }
        return new MineJob(queue, null, Integer.MAX_VALUE);
    }

    /** "logs" or a block id such as "iron_ore". */
    public static MineJob type(String type, int count) {
        String id = type.equals("logs") || type.contains(":") ? type : "minecraft:" + type;
        return new MineJob(null, id, count);
    }

    /** Called once per tick: only a few block searches are allowed, whatever the bot count. */
    public static void resetBudget() {
        searches = 2;
    }

    static boolean mineable(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (s.isAir() || !s.getFluidState().isEmpty() || s.hasBlockEntity() || s.getDestroySpeed(level, pos) < 0) return false;
        for (Direction d : Direction.values()) {
            if (level.getBlockState(pos.relative(d)).getFluidState().is(FluidTags.LAVA)) return false;
        }
        return true;
    }

    private boolean matches(BlockState s) {
        if (type.equals("logs")) return s.is(BlockTags.LOGS);
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals(type);
    }

    /** Next block for a bot. Null means nothing right now; check {@link #finished()}. */
    BlockPos claim(ServerLevel level, BlockPos from) {
        if (area != null) {
            while (!area.isEmpty()) {
                BlockPos p = area.poll();
                if (mineable(level, p)) return p;
            }
            return null;
        }
        if (remaining <= 0 || searches <= 0) return null;
        searches--;
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; x++) {
            for (int z = -SEARCH_RADIUS; z <= SEARCH_RADIUS; z++) {
                for (int y = -SEARCH_HEIGHT; y <= SEARCH_HEIGHT; y++) {
                    p.set(from.getX() + x, from.getY() + y, from.getZ() + z);
                    double d = p.distSqr(from);
                    if (d >= bestDistance || !level.hasChunkAt(p) || !matches(level.getBlockState(p))) continue;
                    BlockPos found = p.immutable();
                    if (taken.contains(found) || !mineable(level, found)) continue;
                    best = found;
                    bestDistance = d;
                }
            }
        }
        if (best != null) {
            taken.add(best);
            remaining--;
        }
        return best;
    }

    /** Put back a block that was claimed but not broken. */
    void release(BlockPos pos) {
        if (area != null) {
            area.addFirst(pos);
        } else {
            taken.remove(pos);
            remaining++;
        }
    }

    boolean finished() {
        return area != null ? area.isEmpty() : remaining <= 0;
    }
}
