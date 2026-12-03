package dev.warband.ai;

import dev.warband.Warband;
import dev.warband.bot.BotPlayer;
import dev.warband.data.Config;
import dev.warband.data.Rules;
import dev.warband.data.Team;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Decides what a bot is doing. Expensive decisions are staggered across ticks. */
public class Brain {
    public enum Order {IDLE, GUARD, FOLLOW, MARCH, PATROL, GOTO, RETREAT, MINE, COLLECT, WANDER, PROTECT, DEPOSIT}

    private static long spentNanos;
    private static double lastTickMs;
    private static double averageMs;
    private static int thinkInterval = 5;

    private final BotPlayer bot;
    private final Movement movement;
    private final Combat combat;
    private final Work work;

    private LivingEntity target;
    private boolean forcedTarget;
    private Order order = Order.IDLE;
    private Vec3 anchor;
    private double radius = 16;
    private BlockPos chest;
    private UUID followId;
    private final List<Vec3> patrol = new ArrayList<>();
    private int patrolIndex;
    private int lastHurtSeen;
    private int ticks;
    private Rules rules;

    public Brain(BotPlayer bot) {
        this.bot = bot;
        this.movement = new Movement(bot);
        this.combat = new Combat(bot, movement);
        this.work = new Work(bot, movement);
        this.ticks = bot.getId() % 100;
    }

    /** Called once per server tick: resets budgets and refreshes the shared player index. */
    public static void endOfTick(MinecraftServer server, int bots) {
        lastTickMs = spentNanos / 1_000_000.0;
        averageMs = averageMs * 0.98 + lastTickMs * 0.02;
        spentNanos = 0;
        PathFinder.resetBudget(Warband.config().pathNodesPerTick);
        MineJob.resetBudget();
        // With many bots each one looks for targets less often.
        thinkInterval = Math.max(Warband.config().thinkInterval, bots / 10);
        if (bots > 0) Frame.rebuild(server);
        else Frame.clear();
    }

    public static double averageMs() {
        return averageMs;
    }

    public static double lastTickMs() {
        return lastTickMs;
    }

    public LivingEntity target() {
        return target;
    }

    public Order order() {
        return order;
    }

    /** Effective combat settings of this bot (own override, then team, then global). */
    public Rules rules() {
        if (rules == null) rules = Rules.of(bot.data);
        return rules;
    }

    public void refreshRules() {
        rules = null;
    }

    /** True when skipping a few ticks would not be noticed. */
    public boolean isResting() {
        return target == null && (order == Order.IDLE || order == Order.GUARD && anchor != null
                && bot.position().distanceToSqr(anchor) < 4);
    }

    /** True when the bot has somewhere to be, even with no player watching. */
    public boolean mustStayAwake() {
        return order == Order.MARCH || order == Order.FOLLOW || order == Order.PROTECT;
    }

    public void attack(LivingEntity who) {
        if (who == bot) return;
        if (who == null) {
            clearTarget();
            return;
        }
        work.interrupt();
        target = who;
        forcedTarget = true;
    }

    private void begin(Order next) {
        clearTarget();
        work.stop();
        movement.stop();
        order = next;
    }

    public void idle() {
        begin(Order.IDLE);
    }

    public void guard(Vec3 at) {
        begin(Order.GUARD);
        anchor = at;
    }

    public void follow(Entity leader) {
        begin(Order.FOLLOW);
        followId = leader.getUUID();
    }

    public void protect(Entity leader) {
        begin(Order.PROTECT);
        followId = leader.getUUID();
    }

    public void march() {
        begin(Order.MARCH);
    }

    public void patrol(List<Vec3> points) {
        begin(Order.PATROL);
        patrol.clear();
        patrol.addAll(points);
        patrolIndex = 0;
        if (patrol.isEmpty()) order = Order.IDLE;
    }

    public void goTo(Vec3 point) {
        begin(Order.GOTO);
        anchor = point;
    }

    /** Walk home and stay there, ignoring fights on the way. */
    public void retreat() {
        begin(Order.RETREAT);
        anchor = new Vec3(bot.data.homeX, bot.data.homeY, bot.data.homeZ);
    }

    public void mine(MineJob job) {
        begin(Order.MINE);
        work.start(job);
    }

    public void collect(double range) {
        begin(Order.COLLECT);
        anchor = bot.position();
        radius = range;
    }

    public void wander(double range) {
        begin(Order.WANDER);
        anchor = bot.position();
        radius = range;
        patrol.clear();
    }

    public void deposit(BlockPos container) {
        begin(Order.DEPOSIT);
        chest = container;
    }

    private void clearTarget() {
        target = null;
        forcedTarget = false;
        combat.reset();
    }

    public void tick() {
        long start = System.nanoTime();
        try {
            run();
        } finally {
            spentNanos += System.nanoTime() - start;
        }
    }

    private void run() {
        Config c = Warband.config();
        ticks++;
        if (ticks % 40 == 0) rules = null;
        // Over budget: skip new decisions this tick, but keep executing the current ones.
        boolean mayThink = spentNanos < c.aiBudgetMs * 1_000_000.0;
        retaliate();
        if (mayThink && ticks % thinkInterval == 0) think(c);
        combat.upkeep(ticks);
        if (target != null && !valid(target, c)) clearTarget();
        if (target != null) {
            combat.fight(target);
            return;
        }
        if (combat.busy()) {
            movement.stop();
            return;
        }
        switch (order) {
            case IDLE -> movement.stop();
            case GUARD -> {
                if (anchor != null) movement.moveTo(anchor, 1.0, bot.position().distanceToSqr(anchor) > 36, true);
            }
            case FOLLOW, PROTECT -> followLeader(c);
            case MARCH -> Warband.marches().drive(this);
            case PATROL -> {
                if (movement.moveTo(patrol.get(patrolIndex), 1.5, false, true)) {
                    patrolIndex = (patrolIndex + 1) % patrol.size();
                }
            }
            case GOTO -> {
                if (movement.moveTo(anchor, 1.0, bot.position().distanceToSqr(anchor) > 36, true)) order = Order.GUARD;
            }
            case RETREAT -> {
                if (movement.moveTo(anchor, 1.5, true, true)) order = Order.GUARD;
            }
            case MINE -> {
                if (!work.mine()) idle();
            }
            case COLLECT -> work.collect(anchor, radius);
            case WANDER -> wanderStep();
            case DEPOSIT -> {
                if (work.deposit(chest)) idle();
            }
        }
    }

    private void wanderStep() {
        if (patrol.isEmpty()) {
            movement.stop();
            if (bot.getRandom().nextInt(80) != 0) return;
            double x = anchor.x + (bot.getRandom().nextDouble() * 2 - 1) * radius;
            double z = anchor.z + (bot.getRandom().nextDouble() * 2 - 1) * radius;
            patrol.add(new Vec3(x, bot.getY(), z));
            patrolIndex = 0;
        } else if (movement.moveTo(patrol.get(0), 1.5, false, true) || bot.getRandom().nextInt(200) == 0) {
            patrol.clear();
        }
    }

    private void followLeader(Config c) {
        Entity leader = ((ServerLevel) bot.level()).getEntity(followId);
        if (leader == null) {
            movement.stop();
            teleportToLeaderAcrossDimensions();
            return;
        }
        if (order == Order.PROTECT && leader instanceof LivingEntity living && ticks % 5 == 0
                && !"passive".equals(bot.data.behavior)) {
            LivingEntity threat = living.getLastHurtByMob();
            if (threat == null || !threat.isAlive()) threat = living.getLastHurtMob();
            if (threat != null && threat.isAlive() && threat != bot && !Warband.teams().allied(bot, threat)
                    && bot.distanceToSqr(threat) < c.aggroRange * c.aggroRange) {
                target = threat;
                return;
            }
        }
        double distance = bot.distanceToSqr(leader);
        if (c.marchTeleportDistance > 0 && distance > c.marchTeleportDistance * c.marchTeleportDistance) {
            bot.teleportTo(leader.getX(), leader.getY(), leader.getZ());
        } else {
            movement.moveTo(leader.position(), 3.0, distance > 36, true);
        }
    }

    private void teleportToLeaderAcrossDimensions() {
        if (bot.tickCount % 40 != 0) return;
        ServerPlayer leader = bot.level().getServer().getPlayerList().getPlayer(followId);
        if (leader != null && leader.level() != bot.level()) {
            bot.teleportTo(leader.level(), leader.getX(), leader.getY(), leader.getZ(), java.util.Set.of(),
                    leader.getYRot(), 0F, true);
        }
    }

    /** Used by the march controller. */
    public void walk(Vec3 slot, double speed, float heading) {
        double distSqr = bot.position().distanceToSqr(slot);
        Config c = Warband.config();
        if (c.marchTeleportDistance > 0 && distSqr > c.marchTeleportDistance * c.marchTeleportDistance) {
            bot.teleportTo(slot.x, slot.y, slot.z);
            return;
        }
        if (movement.moveTo(slot, 0.35, distSqr > 9 || speed > 0.22, distSqr > 1.0)) {
            bot.setYRot(heading);
            bot.setYHeadRot(heading);
            bot.setXRot(0F);
        } else if (distSqr < 1.0) {
            bot.setYRot(heading);
            bot.setYHeadRot(heading);
            movement.input(slot.x - bot.getX(), slot.z - bot.getZ(), (float) Math.min(1.0, Math.sqrt(distSqr)));
        }
    }

    public BotPlayer bot() {
        return bot;
    }

    private void retaliate() {
        LivingEntity attacker = bot.getLastHurtByMob();
        if (attacker == null || bot.getLastHurtByMobTimestamp() == lastHurtSeen) return;
        lastHurtSeen = bot.getLastHurtByMobTimestamp();
        if ("passive".equals(bot.data.behavior) || attacker == bot || forcedTarget || order == Order.RETREAT) return;
        if (order == Order.MARCH && !Warband.config().marchDefends) return;
        if (!Warband.teams().allied(bot, attacker)) {
            work.interrupt();
            target = attacker;
        }
    }

    private boolean valid(LivingEntity e, Config c) {
        if (!e.isAlive() || e.isRemoved() || e.level() != bot.level()) return false;
        if (e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) return false;
        // Team changes can turn a target into a friend mid-fight.
        if (!forcedTarget && Warband.teams().allied(bot, e)) return false;
        double leash = forcedTarget ? c.leashRange * 2 : c.leashRange;
        if (bot.distanceToSqr(e) > leash * leash) return false;
        return order != Order.GUARD || forcedTarget || anchor == null || anchor.distanceToSqr(e.position()) <= leash * leash;
    }

    private void think(Config c) {
        if (forcedTarget || !"aggressive".equals(bot.data.behavior)) return;
        if (order == Order.MARCH || order == Order.RETREAT) return;
        Rules r = rules();
        Team team = Warband.teams().get(bot.data.team);
        double range = r.aggroRange * r.aggroRange;
        // Keep only the three closest candidates, then raycast as few of them as possible.
        LivingEntity[] best = new LivingEntity[3];
        double[] dist = {range, range, range};
        Frame.near((ServerLevel) bot.level(), bot.getX(), bot.getZ(), r.aggroRange, p -> {
            if (p == bot) return;
            double d = bot.distanceToSqr(p);
            if (d >= dist[2] || !p.isAlive() || p.isRemoved() || p.isCreative() || p.isSpectator() || !wants(team, p, r)) return;
            insert(best, dist, p, d);
        });
        if (r.targetMobs && best[0] == null && ticks % (thinkInterval * 4) == 0) {
            for (LivingEntity mob : ((ServerLevel) bot.level()).getEntitiesOfClass(LivingEntity.class,
                    bot.getBoundingBox().inflate(r.aggroRange, 6, r.aggroRange), e -> e instanceof Enemy && e.isAlive())) {
                double d = bot.distanceToSqr(mob);
                if (d < dist[2]) insert(best, dist, mob, d);
            }
        }
        for (LivingEntity candidate : best) {
            if (candidate != null && bot.hasLineOfSight(candidate)) {
                work.interrupt();
                target = candidate;
                return;
            }
        }
    }

    private static void insert(LivingEntity[] best, double[] dist, LivingEntity e, double d) {
        int i = 2;
        while (i > 0 && d < dist[i - 1]) {
            best[i] = best[i - 1];
            dist[i] = dist[i - 1];
            i--;
        }
        best[i] = e;
        dist[i] = d;
    }

    private boolean wants(Team team, ServerPlayer other, Rules r) {
        if (Warband.teams().allied(bot, other)) return false;
        // A team with enemies (or hostile to all) picks only along those lines.
        if (team != null && (team.hostileToAll || !team.enemies.isEmpty())) return Warband.teams().hostile(bot, other);
        if (!(other instanceof BotPlayer)) {
            return r.targetPlayers && !other.getGameProfile().name().equalsIgnoreCase(bot.data.owner);
        }
        return r.targetBots;
    }
}
