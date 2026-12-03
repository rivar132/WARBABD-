package dev.warband.ai;

import dev.warband.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Non-combat jobs: mining, collecting items, emptying inventory into a chest. */
final class Work {
    private final BotPlayer bot;
    private final Movement movement;

    private MineJob job;
    private BlockPos block;
    private float progress;
    private int blockTicks;
    private int idleTicks;
    private ItemEntity item;
    private int ticks;

    Work(BotPlayer bot, Movement movement) {
        this.bot = bot;
        this.movement = movement;
    }

    void start(MineJob newJob) {
        stop();
        job = newJob;
    }

    /** Pause: give the current block back but remember the job. */
    void interrupt() {
        if (block == null) return;
        ((ServerLevel) bot.level()).destroyBlockProgress(bot.getId(), block, -1);
        if (job != null) job.release(block);
        block = null;
    }

    void stop() {
        interrupt();
        job = null;
        item = null;
        idleTicks = 0;
    }

    /** Returns false once there is nothing left to do. */
    boolean mine() {
        if (job == null) return false;
        ServerLevel level = (ServerLevel) bot.level();
        if (block == null) {
            block = job.claim(level, bot.blockPosition());
            progress = 0;
            blockTicks = 0;
            if (block == null) {
                movement.stop();
                return !job.finished() && ++idleTicks < 600;
            }
            idleTicks = 0;
            holdBestTool(level.getBlockState(block));
        }
        BlockState state = level.getBlockState(block);
        if (!MineJob.mineable(level, block)) {
            block = null;
            return true;
        }
        Vec3 center = Vec3.atCenterOf(block);
        if (bot.getEyePosition().distanceToSqr(center) > 20) {
            // Out of reach: walk closer, and give up on blocks that cannot be reached.
            movement.moveTo(new Vec3(center.x, bot.getY(), center.z), 1.5, false, true);
            if (++blockTicks > 200) {
                level.destroyBlockProgress(bot.getId(), block, -1);
                block = null;
            }
            return true;
        }
        movement.stop();
        lookAt(center);
        progress += state.getDestroyProgress(bot, level, block);
        if (ticks++ % 5 == 0) bot.swing(InteractionHand.MAIN_HAND);
        if (progress >= 1F) {
            level.destroyBlockProgress(bot.getId(), block, -1);
            bot.gameMode.destroyBlock(block);
            block = null;
        } else {
            level.destroyBlockProgress(bot.getId(), block, (int) (progress * 10));
        }
        return true;
    }

    private void holdBestTool(BlockState state) {
        float best = 1F;
        ItemStack chosen = null;
        for (int i = 0; i < 36; i++) {
            ItemStack s = bot.getInventory().getItem(i);
            if (!s.isEmpty() && s.getDestroySpeed(state) > best) {
                best = s.getDestroySpeed(state);
                chosen = s;
            }
        }
        if (chosen != null) {
            ItemStack wanted = chosen;
            Inv.hold(bot, s -> s == wanted);
        }
    }

    void lookAt(Vec3 point) {
        Vec3 eye = bot.getEyePosition();
        double dx = point.x - eye.x;
        double dy = point.y - eye.y;
        double dz = point.z - eye.z;
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        bot.setYRot(yaw);
        bot.setYHeadRot(yaw);
        bot.setXRot(pitch);
    }

    /** Walks to dropped items around a centre point; they are picked up by touching them. */
    void collect(Vec3 center, double radius) {
        if (item != null && (!item.isAlive() || item.level() != bot.level())) item = null;
        if (item == null && ticks++ % 20 == 0) {
            double best = Double.MAX_VALUE;
            List<ItemEntity> found = ((ServerLevel) bot.level()).getEntitiesOfClass(ItemEntity.class,
                    bot.getBoundingBox().inflate(radius, 6, radius), e -> e.isAlive() && e.position().distanceToSqr(center) <= radius * radius);
            for (ItemEntity e : found) {
                if (bot.distanceToSqr(e) < best) {
                    best = bot.distanceToSqr(e);
                    item = e;
                }
            }
        }
        if (item != null) movement.moveTo(item.position(), 0.5, false, true);
        else movement.moveTo(center, 3, false, true);
    }

    /** Moves everything except weapons, tools and food into the container. Returns true when done. */
    boolean deposit(BlockPos chest) {
        Vec3 center = Vec3.atCenterOf(chest);
        if (bot.getEyePosition().distanceToSqr(center) > 16) {
            movement.moveTo(new Vec3(center.x, bot.getY(), center.z), 1.5, false, true);
            return false;
        }
        movement.stop();
        lookAt(center);
        BlockEntity be = ((ServerLevel) bot.level()).getBlockEntity(chest);
        if (!(be instanceof Container container)) return true;
        for (int i = 0; i < 36; i++) {
            ItemStack s = bot.getInventory().getItem(i);
            if (s.isEmpty() || keep(s)) continue;
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                if (container.getItem(slot).isEmpty() && container.canPlaceItem(slot, s)) {
                    container.setItem(slot, s.copy());
                    bot.getInventory().setItem(i, ItemStack.EMPTY);
                    break;
                }
            }
        }
        container.setChanged();
        bot.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean keep(ItemStack s) {
        return s.isDamageableItem() || s.has(DataComponents.FOOD) || s.has(DataComponents.POTION_CONTENTS)
                || s.is(ItemTags.ARROWS);
    }
}
