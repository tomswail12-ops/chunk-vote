package live.chaos;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Grows from nothing to its full radius, eating blocks and dragging in everything around it. Then it falls into itself and bursts. {@link FxHole} draws it. */
final class BlackHole implements Engine.Task {
    private static final int MAX_DEBRIS = 90, COLLAPSE = 26, PAUSE = 12;
    private static int ids;

    /** A block on its way in, circling in the plane of the disc. */
    private static final class Chunk { DisplayCube cube; double r, angle, height; float size, twist; }

    private final ServerPlayer player;
    private final ServerLevel level;
    private final Vec3 c, axis, side, front;
    private final BlockPos centre;
    private final int radius, life, id = ids++;
    private final boolean kill;
    private final List<Chunk> debris = new ArrayList<>();
    private double eaten;
    private int age;

    BlackHole(ServerPlayer p, int radius, int seconds, boolean kill) {
        player = p;
        this.kill = kill;
        level = p.level();
        this.radius = radius;
        life = seconds * 20;
        Vec3 look = p.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        flat = flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
        c = p.position().add(flat.scale(radius + 4)).add(0, 5, 0);
        centre = BlockPos.containing(c);
        // The disc leans to one side, and enough towards the player to see it from above.
        axis = new Vec3(0, 1, 0).add(flat.scale(-.5)).add(new Vec3(-flat.z, 0, flat.x).scale(.34)).normalize();
        side = axis.cross(new Vec3(1, 0, 0)).normalize();
        front = axis.cross(side);
        HudState.banner("BLACK HOLE", 2.5);
        Actions.sound(p, SoundEvents.END_PORTAL_SPAWN, 1, .5f);
    }

    @Override public boolean tick() {
        age++;
        double grow = Math.min(1, age / (life * .8));
        double size = (1 + grow * radius * .45) * Math.min(1, age / 14.0);
        double end = Math.max(0, Math.min(1, (age - life) / (double) COLLAPSE));
        HudState.holes.put(id, new HudState.Hole(id, c, axis, radius * 2.2 + 8, size, radius, end, level.dimension()));
        double reach = grow * radius;
        if (reach - eaten >= 0.5) {
            double from = eaten;
            eaten = reach;
            WorldEdit.shell(level, centre, from, reach, (p, s) -> {
                if (Jail.owns(level, p, Blocks.AIR.defaultBlockState())) return; // or the old ground would hang in the hole afterwards
                if (debris.size() < MAX_DEBRIS && s.getFluidState().isEmpty() && level.getRandom().nextInt(5) == 0) tear(p, s);
                level.setBlock(p, Blocks.AIR.defaultBlockState(), WorldEdit.FLAGS);
            });
        }
        swirl(size * (1 - end), 1 + end * 2);
        if (age <= life) pull(size);
        if (age < life && age % 40 == 0) sound(SoundEvents.WARDEN_HEARTBEAT, 4, .5f);
        if (age == life) { sound(SoundEvents.WARDEN_SONIC_CHARGE, 5, .5f); sound(SoundEvents.PORTAL_TRIGGER, 1.5f, .5f); }
        if (age < life + COLLAPSE + PAUSE) return true; // the last moment is silent
        abort();
        HudState.blasts.add(new HudState.Blast(c, radius, false, level.dimension()));
        sound(SoundEvents.GENERIC_EXPLODE.value(), 6, .5f);
        sound(SoundEvents.WARDEN_SONIC_BOOM, 6, .6f);
        return false;
    }

    private void sound(SoundEvent s, float volume, float pitch) { if (Engine.gameSounds) level.playSound(null, c.x, c.y, c.z, s, SoundSource.AMBIENT, volume, pitch); }

    private void tear(BlockPos p, BlockState s) {
        Vec3 d = p.getCenter().subtract(c);
        Chunk k = new Chunk();
        double x = d.dot(side), z = d.dot(front);
        k.r = Math.sqrt(x * x + z * z);
        k.angle = Math.atan2(z, x);
        k.height = d.dot(axis);
        k.size = .75f + level.getRandom().nextFloat() * .5f;
        k.twist = level.getRandom().nextFloat() * 6;
        k.cube = new DisplayCube(level, p.getCenter(), s);
        k.cube.glow(); // lit by the disc
        debris.add(k);
    }

    /** Blocks circle faster and are drawn out longer the closer they get, until it swallows them. */
    private void swirl(double size, double haste) {
        double horizon = size * .62 + .2;
        debris.removeIf(k -> {
            double far = Math.sqrt(k.r * k.r + k.height * k.height), near = Math.min(1, horizon / Math.max(far, .01));
            if (far < horizon || end() >= 1) { k.cube.remove(); return true; }
            double turn = (.035 + .3 * Math.pow(near, 1.3)) * haste, in = (.045 + .2 * near) * haste;
            k.angle += turn;
            k.r = Math.max(0, k.r - in);
            k.height *= 1 - .035 * haste;
            Vec3 out = side.scale(Math.cos(k.angle)).add(front.scale(Math.sin(k.angle)));
            k.cube.move(c.add(out.scale(k.r)).add(axis.scale(k.height)));
            if (age % 2 == 0) {
                Vec3 along = front.scale(Math.cos(k.angle)).subtract(side.scale(Math.sin(k.angle))).scale(turn * k.r).subtract(out.scale(in * 2)).normalize();
                float thin = (float) (k.size * (1 - .55 * near)), length = (float) (k.size * (1 + 3.2 * near * near));
                k.cube.stretch(thin, length, along, k.twist + age * .12f);
            }
            return false;
        });
    }

    private double end() { return (age - life) / (double) COLLAPSE; }

    private void pull(double size) {
        double range = radius * 2.2 + 8, bite = size * .6 + .6;
        for (Entity e : level.getEntities((Entity) null, new AABB(centre).inflate(range), x -> !(x instanceof Display))) {
            if (e.isSpectator() || (e instanceof Player pl && pl.isCreative())) continue;
            Vec3 d = c.subtract(e.position().add(0, e.getBbHeight() / 2, 0));
            double dist = d.length();
            if (dist > range) continue;
            if (dist < bite) {
                if (kill && e instanceof Player pl && pl.isAlive()) { pl.kill(level); continue; } // like /kill, so totems do not help
                if (e instanceof LivingEntity l) {
                    if (age % 10 == 0) l.hurtServer(level, level.damageSources().magic(), e instanceof Player ? 2 : 20);
                } else { e.discard(); continue; }
            }
            if (e instanceof Player) continue; // pulled by the client, see ChaosClient
            double force = strength(dist, range);
            Vec3 dir = d.scale(1 / Math.max(dist, .01));
            Vec3 swirl = new Vec3(-dir.z, 0, dir.x).scale(force * .5);
            e.setDeltaMovement(e.getDeltaMovement().scale(.96).add(dir.scale(force)).add(swirl));
            e.hurtMarked = true;
        }
    }

    /** Weak enough at the edge that a sprinting player can escape, but not close in. */
    static double strength(double dist, double range) { return .03 + .14 * Math.pow(1 - Math.min(1, dist / range), 2); }

    @Override public void abort() {
        HudState.holes.remove(id);
        debris.forEach(k -> k.cube.remove());
        debris.clear();
    }
}
