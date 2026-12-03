package dev.warband.bot;

import com.mojang.authlib.GameProfile;
import dev.warband.Warband;
import dev.warband.ai.Brain;
import dev.warband.ai.Frame;
import dev.warband.data.BotData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/** Server-side player driven by a {@link Brain}. Based on the approach used by Carpet mod (MIT, gnembon). */
public class BotPlayer extends ServerPlayer {
    public final BotData data;
    public final Brain brain;
    private Vec3 spawnPos;
    private float spawnYaw;
    private boolean dormant;
    private boolean errorLogged;
    boolean removalQueued;

    BotPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, BotData data, Vec3 pos, float yaw) {
        super(server, level, profile, ClientInformation.createDefault());
        this.data = data;
        this.spawnPos = pos;
        this.spawnYaw = yaw;
        this.brain = new Brain(this);
    }

    public String botName() {
        return data.name;
    }

    public void applySpawnPosition() {
        if (spawnPos != null) snapTo(spawnPos.x, spawnPos.y, spawnPos.z, spawnYaw, 0F);
    }

    void markPresent() {
        unsetRemoved();
    }

    void showSkinLayers() {
        entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7f);
    }

    @Override
    public void tick() {
        MinecraftServer server = level().getServer();
        if (removalQueued || !server.tickRateManager().runsNormally()) return;
        int age = server.getTickCount() + getId();
        if (age % 20 == 0) dormant = shouldSleep();
        if (age % 10 == 0) {
            connection.resetPosition();
            level().getChunkSource().move(this);
        }
        // Dormant bots skip both AI and physics: the cheapest possible state.
        boolean calm = hurtTime == 0 && onGround() && !isOnFire() && !isUsingItem();
        if (dormant && calm && !brain.mustStayAwake()) return;
        // Idle bots that nobody is close to only need an occasional tick.
        int idleRate = Warband.config().idleTickRate;
        if (idleRate > 1 && calm && age % idleRate != 0 && brain.isResting()
                && !Frame.realPlayerWithin((ServerLevel) level(), getX(), getY(), getZ(), 32)) return;
        try {
            brain.tick();
            super.tick();
            doTick();
        } catch (Exception e) {
            if (!errorLogged) {
                errorLogged = true;
                Warband.LOG.error("Error while ticking bot {}", data.name, e);
            }
        }
    }

    private boolean shouldSleep() {
        double range = Warband.config().sleepRange;
        if (range <= 0) return false;
        return !Frame.realPlayerWithin((ServerLevel) level(), getX(), getY(), getZ(), range);
    }

    /** Bots do not collect statistics or trigger stat based scoreboards. */
    @Override
    public void awardStat(Stat<?> stat, int amount) {
    }

    public boolean isDormant() {
        return dormant;
    }

    @Override
    public void onEquipItem(EquipmentSlot slot, net.minecraft.world.item.ItemStack previous, net.minecraft.world.item.ItemStack stack) {
        if (!isUsingItem()) super.onEquipItem(slot, previous, stack);
    }

    @Override
    public void die(DamageSource cause) {
        if (!data.dropItems) {
            getInventory().clearContent();
            for (EquipmentSlot slot : EquipmentSlot.values()) setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
        }
        stopRiding();
        // Hands an unfinished mining block back to the other workers.
        brain.idle();
        String script = data.deathScript;
        if (script != null) Warband.scripts().run(script, (ServerLevel) level(), position());
        super.die(cause);
        setHealth(20F);
        Warband.bots().queueRemoval(this, true);
    }

    @Override
    public String getIpAddress() {
        return "127.0.0.1";
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
        doCheckFallDamage(0.0, y, 0.0, onGround);
    }

    @Override
    public ServerPlayer teleport(TeleportTransition transition) {
        super.teleport(transition);
        if (wonGame) {
            connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        }
        if (connection.player.isChangingDimension()) connection.player.hasChangedDimension();
        return connection.player;
    }
}
