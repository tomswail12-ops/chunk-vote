package live.chaos;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static live.chaos.Fx.clamp;
import static live.chaos.Fx.random;
import static live.chaos.Fx.smooth;

/** What the falling nuke and explosions look like. The picture depends only on the time since the start, so it is smooth at any frame rate. */
final class FxNuke {
    private static final int SMOKE = 0x8A8078, DUST = 0xA8906C, WHITE = 0xF2F4F8, TRAIL = 0xC9C4BE;
    private static final double LIFE = 19, DEBRIS_TIME = 4.5;

    private record Trail(Vec3 at, float born, int seed) {}
    private static final class Blast {
        final HudState.Blast what; final double size; final float start; final float[] ground = new float[96 * 3];
        Blast(HudState.Blast what, float start) { this.what = what; this.start = start; size = what.nuke() ? Math.max(16, Math.min(60, what.radius())) : what.radius(); }
        float age() { return Fx.time - start; }
        double life() { return what.nuke() ? LIFE : 2.6; }
        double ring() { double t = age(); return what.nuke() ? size * (.25 + 3.6 * (1 - Math.exp(-t / 1.5))) : size * (.2 + 3.2 * (1 - Math.exp(-t / .95))); }
    }

    private static final List<Blast> blasts = new ArrayList<>();
    private static final Deque<Trail> trail = new ArrayDeque<>();
    private static HudState.Fall fall;
    private static float gone = -99; // when the last nuke hit
    private static int puffs;

    private FxNuke() {}

    static boolean active() { return fall != null || !blasts.isEmpty() || !trail.isEmpty(); }

    static void clear() { blasts.clear(); trail.clear(); fall = null; HudState.blasts.clear(); }

    static void tick(Minecraft mc) {
        fall = HudState.fall;
        for (HudState.Blast b; (b = HudState.blasts.poll()) != null; ) {
            if (b.dimension() != mc.level.dimension()) continue;
            if (blasts.size() >= 4) blasts.removeFirst();
            Blast n = new Blast(b, Fx.time);
            blasts.add(n);
            if (b.nuke()) gone = Fx.time;
        }
        blasts.removeIf(b -> b.age() > b.life());
        for (Blast b : blasts) if (b.what.nuke() && b.age() < 5 && (int) (b.age() * 20) % 4 == 0) survey(mc, b);
        while (!trail.isEmpty() && Fx.time - trail.peekFirst().born > 9) trail.removeFirst();
        if (fall == null) return;
        Vec3 at = rocket(mc, 1), tail = at.subtract(fall.nose().scale(10));
        int s = puffs++;
        trail.addLast(new Trail(tail.add((random(s, 1) - .5) * 3.2, random(s, 2) * 2, (random(s, 3) - .5) * 3.2), Fx.time, s));
        while (trail.size() > 190) trail.removeFirst();
    }

    /** How high the ground is around the explosion, for the dust that rolls over it. */
    private static void survey(Minecraft mc, Blast b) {
        double r = b.ring();
        for (int i = 0; i < 96; i++) for (int k = 0; k < 3; k++) {
            double a = i * Math.PI / 48, d = r * (.55 + k * .2);
            int x = Mth.floor(b.what.at().x + Math.cos(a) * d), z = Mth.floor(b.what.at().z + Math.sin(a) * d);
            double y = mc.level.hasChunk(x >> 4, z >> 4) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : b.what.at().y;
            b.ground[i * 3 + k] = (float) Mth.clamp(y, b.what.at().y - b.size * .7, b.what.at().y + b.size * .7);
        }
    }

    private static Vec3 rocket(Minecraft mc, float partial) {
        Entity e = mc.level.getEntity(fall.rocketId());
        return e == null ? fall.at() : e.getPosition(partial); // exactly where it is drawn
    }

    static float shake() {
        float s = 0;
        if (fall != null) s = .12f + (float) fall.progress() * .5f * (fall.left() < 10 ? 0 : 1);
        for (Blast b : blasts) {
            double t = b.age(), power = b.what.nuke() ? 1 : .55, late = b.what.at().distanceTo(Fx.eye) / (b.size * 2.4); // when the wave arrives here
            s += (float) (power * (2.6 * Math.exp(-t / .5) + (t > late ? 3.2 * Math.exp(-(t - late) / .45) : 0) + .7 * Math.exp(-t / 2.4)));
        }
        return s;
    }

    static void draw(float partial) {
        Minecraft mc = Minecraft.getInstance();
        for (Blast b : blasts) if (b.what.nuke()) scene(b); else burst(b);
        if (fall != null) falling(mc, partial);
        float blown = Fx.time - gone;
        for (Trail p : trail) {
            float t = Fx.time - p.born;
            if (blown >= 0 && p.born <= gone && blown > 1.6) continue; // the blast sweeps the trail away
            double sweep = blown >= 0 && p.born <= gone ? 1 - blown / 1.6 : 1, r = 1.9 + 1.6 * Math.sqrt(t) + t * .2;
            Fx.puff(p.at.x + (random(p.seed, 4) - .5) * t * .9, p.at.y + t * .25, p.at.z + (random(p.seed, 5) - .5) * t * .9, r * (.8 + random(p.seed, 6) * .5), p.seed + t * .15,
                    TRAIL, .3 + .7 * Fx.day, .62 * sweep * smooth(9, 3, t) * clamp(t * 5), 1.05 * Math.exp(-t / .22), p.seed * 131);
        }
    }

    // ---- the way down ----

    private static void falling(Minecraft mc, float partial) {
        Vec3 at = rocket(mc, partial), nose = fall.nose();
        double f = fall.progress(), t = Fx.time, hush = fall.left() < 10 ? 1 : 0; // everything holds its breath
        double red = .35 + .6 * f;
        double size = Math.max(16, Math.min(60, fall.radius()));
        double beat = .5 + .5 * Math.sin(t * Math.PI * 2 * .8); // slower than one a second
        float[] p = new float[32];
        put(p, 0, fall.impact().subtract(Fx.eye), size);
        // A red ring closing in on the place where it will land
        double close = 1 - (t * .7) % 1;
        set(p, 4, 1 + size * .9 * close * close, 1.2 + size * .05 * close, .55 * clamp((1 - close) * 6) * smooth(.12, .3, f) * (1 - hush), t);
        put(p, 8, at.subtract(nose.scale(6)).subtract(Fx.eye), 22 / size * 22 / size * (.5 + f * .4)); // its flame lights the ground
        set(p, 12, 1, .42f, .12f, .55 * red + .2 * hush);
        set(p, 16, .62 * (.35 + .65 * Math.max(.25, Fx.day)), .06, .04, .30 * red + .14 * hush);
        set(p, 24, 1, .12f, .08f, .22 + .28 * f + .05 * beat * f + .35 * hush);
        set(p, 28, 0, .5 * hush, 0, .12 * red);
        Fx.screen(false, p);

        Vec3 side = nose.cross(Math.abs(nose.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), other = nose.cross(side);
        double burn = 1 - .75 * hush;
        // Flame behind it
        for (int i = 0; i < 34; i++) {
            double j = (i / 34.0 + t * 1.9) % 1, spread = (.5 + j * 1.6), a = i * 2.4;
            Vec3 q = at.subtract(nose.scale(9 + j * 13 * burn)).add(side.scale(Math.cos(a) * spread * random(i, 3))).add(other.scale(Math.sin(a) * spread * random(i, 3)));
            Fx.puff(q.x, q.y, q.z, 1.1 + j * 1.9, i + t * 2, SMOKE, .4, .85 * (1 - j) * burn, 1.35 * (1 - j * .75), i * 517 + (int) (t * 1.9 + i / 34.0) * 77);
        }
        Vec3 tail = at.subtract(nose.scale(9.5)), tip = at.add(nose.scale(10.5));
        Fx.glow(tail.x, tail.y, tail.z, 11 * burn, 0xFF7A20, .75 * burn);
        Fx.glow(tail.x, tail.y, tail.z, 4.5 * burn, 0xFFE0A0, .9 * burn);
        // The air in front of it starts to glow.
        double hot = smooth(.12, .75, f) * (1 - hush);
        Fx.glow(tip.x, tip.y, tip.z, 5 + 5 * hot, 0xFF5018, .85 * hot);
        Fx.glow(tip.x, tip.y, tip.z, 2.5 + 2 * hot, 0xFFD090, hot);
        for (int i = 0; i < 46; i++) { // and is torn along its sides
            double j = (random(i, 7) + t * (1.5 + random(i, 8))) % 1, a = i * 2.4 + t * .8, out = .5 + 3.6 * Math.sqrt(j) + j * 1.5;
            Vec3 q = tip.subtract(nose.scale(j * 22)).add(side.scale(Math.cos(a) * out)).add(other.scale(Math.sin(a) * out)), d = nose.scale(-1.3 - 1.8 * f);
            Fx.streak(q.x, q.y, q.z, d.x, d.y, d.z, .16 + .16 * random(i, 9), i % 3 == 0 ? 0xFFC060 : 0xFF5A1A, .95 * hot * Math.sin(j * Math.PI));
        }
        for (int i = 0; i < 26; i++) { // sparks that stay behind
            double j = (random(i, 11) + t * .9) % 1, a = i * 2.4;
            Vec3 q = tail.subtract(nose.scale(j * 26)).add(side.scale(Math.cos(a) * (1 + j * 5))).add(other.scale(Math.sin(a) * (1 + j * 5)));
            Fx.streak(q.x, q.y, q.z, 0, .5, 0, .13, 0xFFA040, (1 - j) * burn);
        }
        if (hush > 0) { // the last moment: only a point of light, getting brighter
            double n = clamp((9 - fall.left() + partial) / 9.0);
            Fx.glow(tip.x, tip.y, tip.z, 2 + 9 * n * n, 0xFFFFFF, n);
        }
    }

    // ---- the explosion ----

    private static double height(Blast b, double t) { return b.size * (.2 + 1.68 * (1 - Math.exp(-t / 2.1))) + b.size * .025 * t; }
    private static double wide(Blast b, double t) { return b.size * (.18 + .54 * (1 - Math.exp(-t / 1.8))) + b.size * .02 * t; }

    /** The picture itself: sky, firelight, shock wave, crater. */
    private static void scene(Blast b) {
        double t = b.age(), s = b.size, out = smooth(LIFE, LIFE - 7, t);
        float[] p = new float[32];
        put(p, 0, b.what.at().subtract(Fx.eye), s);
        set(p, 4, b.ring(), Math.max(2.5, s * .16 * (1 + t)), 1.15 * smooth(3.4, .4, t), t);
        double flicker = 1 + .06 * Math.sin(t * 13) + .04 * Math.sin(t * 21 + 1), light = (3.2 * Math.exp(-t / .5) + 1.7 * Math.exp(-t / 2.3)) * flicker;
        put(p, 8, b.what.at().add(0, height(b, t) * .55 + s * .1, 0).subtract(Fx.eye), light);
        double warm = Math.exp(-t / 2.6);
        set(p, 12, 1, .5 + .35 * Math.exp(-t / .6), .16 + .5 * Math.exp(-t / .4), .74 * out * smooth(0, .5, t));
        double lit = .3 + .7 * Fx.day;
        set(p, 16, .30 * lit + .72 * warm, .22 * lit + .24 * warm, .17 * lit + .05 * warm, (.12 + .22 * Fx.day) * out * smooth(.2, 1.5, t));
        set(p, 20, s * .3 + s * 2.7 * t, 1.5 * Math.exp(-t / .55), .55 * Math.exp(-t / .5) * smooth(0, .15, t), 1.05 * Math.exp(-t / 7) * smooth(.3, 1.2, t));
        set(p, 24, 1, .84, .62, (.16 + .14 * Fx.day) * out);
        set(p, 28, b.what.radius(), 0, 0, .3 * out * smooth(.5, 2.5, t));
        Fx.screen(false, p);
        cloud(b);
    }

    private static void cloud(Blast b) {
        Vec3 c = b.what.at();
        double t = b.age(), s = b.size, h = height(b, t), w = wide(b, t), thin = smooth(LIFE, 11, t);
        double lit = .42 + .58 * Fx.day, inner = Math.exp(-t / 2.2), shade = lit * (1 - .25 * inner) + .4 * inner;
        int glowing = 0xFFB070;

        // The light of the fireball
        double flash = Math.exp(-t / .55);
        Fx.glow(c.x, c.y + h * .55, c.z, s * (1.4 + 1.6 * flash), 0xFF8A3C, .62 * flash + .38 * inner);
        Fx.glow(c.x, c.y + h * .5, c.z, s * (.5 + 1.1 * flash), 0xFFF0D0, flash);

        // Fireball: rises and is swallowed by the cap
        for (int i = 0; i < 64; i++) {
            double v = i / 32.0 - 1 + 1 / 64.0, flat = Math.sqrt(1 - v * v), a = i * 2.39996, grow = 1 - Math.exp(-t / .22), out = s * .34 * grow * (.55 + .5 * random(i, 1));
            double fade = smooth(3.6, 1.6, t);
            Fx.puff(c.x + Math.cos(a) * flat * out, c.y + h * .82 - s * .05 + v * out * .9, c.z + Math.sin(a) * flat * out, s * (.13 + .07 * random(i, 2)) * (.35 + .65 * grow), i + t * .5,
                    SMOKE, shade * .8, fade, 1.4 - t * (.34 + .2 * random(i, 3)), i * 331);
        }
        // Cap: a rolling ring. Up in the middle, out over the top, down on the outside.
        double tubeR = s * (.11 + .185 * (1 - Math.exp(-t / 1.5))) + s * .005 * t;
        for (int i = 0; i < 230; i++) {
            double a = i * 2.39996, turn = random(i, 4) * Math.PI * 2 - (1.9 * Math.log(1 + t * 1.6) + t * .12), deep = .55 + .5 * Math.sqrt(random(i, 5));
            double around = w + Math.cos(turn) * tubeR * deep * 1.15, y = h + Math.sin(turn) * tubeR * deep;
            double under = clamp(.5 - Math.sin(turn) * .6 - Math.cos(turn) * .25); // hot underneath and inside
            double heat = 1.55 * Math.exp(-t / 1.7) + (1.05 * under - .1) * Math.exp(-t / 4.6) * smooth(0, 1, t) - .18 * random(i, 6);
            Fx.puff(c.x + Math.cos(a) * around, c.y + y, c.z + Math.sin(a) * around, s * (.13 + .085 * random(i, 7)) * (.3 + .7 * smooth(0, 1.6, t)) * (1 + t * .012), i * 1.7 - turn * .5,
                    SMOKE, shade * (.86 + .28 * random(i, 8)), thin * smooth(0, .3, t), heat, i * 211);
        }
        // The dome that closes it on top
        for (int i = 0; i < 74; i++) {
            double a = i * 2.39996, d = Math.sqrt(i / 74.0), out = w * d * .98, y = h + tubeR * (.35 + .95 * Math.sqrt(1 - d * d * .9)) * smooth(0, 1.5, t);
            Fx.puff(c.x + Math.cos(a) * out, c.y + y, c.z + Math.sin(a) * out, s * (.13 + .07 * random(i, 9)) * (.3 + .7 * smooth(0, 1.6, t)), i + t * .06,
                    SMOKE, shade * (.95 + .25 * random(i, 10)), thin * smooth(0, .4, t), 1.5 * Math.exp(-t / 1.5) - .15 * random(i, 11), i * 401);
        }
        // Stem: smoke sucked up from the crater all the time
        double foot = -Math.min(b.what.radius() * .55, s * .5);
        for (int i = 0; i < 130; i++) {
            double u = (i / 130.0 + (1 - Math.exp(-t / 3)) * .9 + t * .025) % 1, y = foot + (h - tubeR * .3 - foot) * u, a = i * 2.39996 + t * .35 + u * 2;
            double out = s * (.065 + .24 * Math.pow(1 - u, 4) + .06 * u * u) * (.6 + .5 * random(i, 12)) * (.6 + .4 * smooth(0, 3, t));
            double heat = 1.35 * Math.exp(-t / 1.9) + .6 * Math.exp(-t / 6) * (1 - u) + .42 * Math.exp(-t / 5) * u - .2 * random(i, 13);
            Fx.puff(c.x + Math.cos(a) * out, c.y + y, c.z + Math.sin(a) * out, s * (.075 + .05 * random(i, 14) + .055 * Math.pow(1 - u, 3)) * smooth(0, .9, t), i + t * .3,
                    SMOKE, shade * (.8 + .25 * random(i, 15)), thin * smooth(0, .06, u) * smooth(1, .93, u), heat, i * 173);
        }
        // Dust rolling outwards over the ground
        if (t < 7.5) for (int i = 0; i < 220; i++) {
            int k = i % 3, spot = (int) (random(i, 16) * 96) % 96;
            double a = spot * Math.PI / 48, r = b.ring() * (.45 + (k + random(i, 17)) * .2), up = random(i, 18);
            Fx.mist(c.x + Math.cos(a) * r, b.ground[spot * 3 + k] + s * (.04 + .07 * up * (1 + t * .3)), c.z + Math.sin(a) * r, s * (.15 + .1 * random(i, 19)) * (.7 + .4 * t), i + t * (k - 1) * .3,
                    DUST, lit * (1 + .2 * random(i, 20)) + .3 * inner, .7 * smooth(0, .25, t) * smooth(7.5, 1.2, t), i * 97);
        }
        // Rings of cloud where the wave squeezes the damp air
        for (int ring = 0; ring < 2; ring++) {
            double at = t - .35 - ring * .55;
            if (at < 0 || at > 3.4) continue;
            double r = s * (.35 + (1.05 - ring * .25) * (1 - Math.exp(-at / .9))), y = s * (.62 + ring * .5) + at * s * .03, fade = .5 * smooth(0, .3, at) * smooth(3.4, .8, at);
            for (int i = 0; i < 44; i++) {
                double a = i * Math.PI / 22 + ring * .07;
                Fx.mist(c.x + Math.cos(a) * r, c.y + y + (random(i, 22 + ring) - .5) * s * .03, c.z + Math.sin(a) * r, s * (.12 + .06 * random(i, 24)) * (.7 + at * .3), i, WHITE, lit + .35 * inner, fade * 1.5, i * 619 + ring);
            }
        }
        debris(b, t, lit);
        // Fires in the crater, each with its own smoke
        double fires = smooth(1.6, 3, t) * smooth(LIFE, LIFE - 5, t);
        if (fires > 0) for (int i = 0; i < 14; i++) {
            double a = i * 2.39996, d = b.what.radius() * Math.sqrt((i + .5) / 14) * .92, x = c.x + Math.cos(a) * d, z = c.z + Math.sin(a) * d, y = c.y - Math.min(b.what.radius() * .6, b.what.radius() - d) - .3, big = .7 + 1.1 * random(i, 30);
            Fx.glow(x, y + 1, z, 5 * big, 0xFF6A20, .5 * fires);
            for (int k = 0; k < 7; k++) {
                double j = (k / 7.0 + t * (k < 4 ? .8 : .22) + random(i, 31)) % 1;
                if (k < 4) Fx.puff(x + (random(i, 32 + k) - .5) * big, y + j * 3.2 * big, z + (random(i, 36 + k) - .5) * big, big * (1.05 - .6 * j), k + t, SMOKE, lit, fires * smooth(1, .5, j), 1.15 - .8 * j, i * 91 + k * 1013);
                else Fx.puff(x + j * 2.5, y + (2 + j * 13) * big, z + j * 1.5, big * (.8 + 2.4 * j), k + t * .3, 0x5A5450, lit, .55 * fires * smooth(1, .4, j) * smooth(0, .15, j), 0, i * 71 + k * 877);
            }
        }
        // Sparks in the rising air
        double sparks = smooth(.3, 1, t) * smooth(13, 6, t);
        if (sparks > 0) for (int i = 0; i < 80; i++) {
            double j = (random(i, 40) + t * (.08 + .1 * random(i, 41))) % 1, a = i * 2.4 + t * .4 + j * 3, d = s * (.12 + .75 * random(i, 42)) * (1 - .3 * j);
            Fx.streak(c.x + Math.cos(a) * d, c.y + foot * .5 + j * h * 1.1, c.z + Math.sin(a) * d, -Math.sin(a) * .25, .45, Math.cos(a) * .25, .1 + s * .003, 0xFF9A40, sparks * Math.sin(j * Math.PI) * (.6 + .4 * Math.sin(t * 5 + i)));
        }
        // Ash comes down around the viewer
        double ash = smooth(3.5, 7, t) * smooth(LIFE, LIFE - 4, t);
        if (ash > 0 && Fx.eye.distanceTo(c) < s * 5) for (int i = 0; i < 90; i++) {
            double box = 26, y = wrap(random(i, 50) * box - t * (1.1 + random(i, 51)), Fx.eye.y, box), x = wrap(random(i, 52) * box + Math.sin(t * .7 + i) * .8 + t * .5, Fx.eye.x, box), z = wrap(random(i, 53) * box, Fx.eye.z, box);
            Fx.flake(x, y, z, .05 + .05 * random(i, 54), i + t * (random(i, 55) - .5) * 4, i % 9 == 0 ? 0xFF8030 : 0x777069, i % 9 == 0 ? 1 : lit, ash * .85);
        }
    }

    /** Repeats a value every {@code box} blocks, around the viewer. */
    private static double wrap(double v, double middle, double box) { return middle + Mth.positiveModulo(v - middle + box / 2, box) - box / 2; }

    /** Burning lumps on their way out, each pulling a trail of smoke. */
    private static void debris(Blast b, double t, double lit) {
        if (t > DEBRIS_TIME) return;
        Vec3 c = b.what.at();
        double s = b.size, g = s * .55, fade = smooth(DEBRIS_TIME, DEBRIS_TIME - 1.3, t);
        for (int i = 0; i < 24; i++) {
            double a = i * 2.39996 + random(i, 60), rise = s * (.55 + .75 * random(i, 61)), out = s * (.35 + .75 * random(i, 62));
            for (int k = 0; k < 7; k++) {
                double u = t - k * .11;
                if (u < .05) break;
                double y = s * .1 + rise * u - g * u * u / 2, x = out * u * Math.exp(-u * .12);
                if (y < -s * .3) continue;
                double near = 1 - k / 7.0;
                Fx.puff(c.x + Math.cos(a) * x, c.y + y, c.z + Math.sin(a) * x, s * (.018 + .016 * random(i, 63)) * (1 + k * .33), i + k, 0x6A625C, lit, fade * (k == 0 ? 1 : .6 * near), 1.35 * near * near - t * .12, i * 57 + k * 301);
                if (k == 0) Fx.glow(c.x + Math.cos(a) * x, c.y + y, c.z + Math.sin(a) * x, s * .09, 0xFF7A28, .7 * fade);
            }
        }
    }

    /** The end of a black hole: a cold wave of light. */
    private static void burst(Blast b) {
        Vec3 c = b.what.at();
        double t = b.age(), s = b.size, flash = Math.exp(-t / .22);
        float[] p = new float[32];
        put(p, 0, c.subtract(Fx.eye), s);
        set(p, 4, b.ring(), Math.max(2, s * .22 * (1 + t)), 1.2 * smooth(2.4, .5, t), t);
        put(p, 8, c.subtract(Fx.eye), 2.6 * flash + 1.5 * Math.exp(-t / .9));
        set(p, 12, .62, .55, 1, .5 * Math.exp(-t / .6));
        set(p, 16, .10, .05, .22, .25 * Math.exp(-t / .5));
        set(p, 20, s * .2 + s * 1.7 * t, 2.2 * Math.exp(-t / .8), .6 * Math.exp(-t / .7), 0);
        set(p, 24, .74, .66, 1, .35 * Math.exp(-t / .8));
        set(p, 28, 0, 0, 0, 0);
        Fx.screen(false, p);
        Fx.glow(c.x, c.y, c.z, s * (1 + 2.6 * flash), 0x9A7CFF, .75 * Math.exp(-t / .9) + .5 * flash);
        Fx.glow(c.x, c.y, c.z, s * (.4 + 1.6 * flash), 0xFFFFFF, flash);
        double wave = s * (.2 + 2.1 * (1 - Math.exp(-t / .8))); // the disc flies apart as a ring
        for (int i = 0; i < 90; i++) {
            double a = i * Math.PI / 45, dx = Math.cos(a), dz = Math.sin(a), tilt = dx * .3 + dz * .22, long_ = wave * .06;
            Fx.streak(c.x + dx * wave, c.y + tilt * wave, c.z + dz * wave, -dz * long_, (dx * .22 - dz * .3) * long_, dx * long_, .5 + .5 * random(i, 76) + t * .5, i % 2 == 0 ? 0xFFA24A : 0xB07CFF, 1.1 * smooth(2.3, .3, t));
        }
        for (int i = 0; i < 200; i++) { // everything it had swallowed comes out as light
            double v = random(i, 70) * 2 - 1, flat = Math.sqrt(1 - v * v), a = i * 2.39996, speed = s * (.7 + 1.9 * random(i, 71)), r = speed * (1 - Math.exp(-t * 1.5)) / 1.2, len = speed * Math.exp(-t * 1.5) * .15 + .18;
            double dx = Math.cos(a) * flat, dz = Math.sin(a) * flat;
            Fx.streak(c.x + dx * r, c.y + v * r - t * t * .9, c.z + dz * r, dx * len, v * len, dz * len, .13 + .16 * random(i, 72), i % 3 == 0 ? 0xFFB060 : i % 3 == 1 ? 0x8C6CFF : 0x7FC8FF, smooth(2.5, .8, t));
        }
        for (int i = 0; i < 60; i++) {
            double v = random(i, 73) * 2 - 1, flat = Math.sqrt(1 - v * v), a = i * 2.39996, r = s * (.2 + .6 * (1 - Math.exp(-t / .5))) * (.6 + .4 * random(i, 74));
            Fx.mist(c.x + Math.cos(a) * flat * r, c.y + v * r * .6, c.z + Math.sin(a) * flat * r, s * (.2 + .12 * random(i, 75)) * (.6 + t * .5), i + t, 0x7E68B4, .35 + .6 * Fx.day + Math.exp(-t / .7), .4 * smooth(2.6, .4, t) * smooth(0, .1, t), i * 271);
        }
    }

    private static void put(float[] p, int i, Vec3 v, double w) { set(p, i, v.x, v.y, v.z, w); }
    private static void set(float[] p, int i, double x, double y, double z, double w) { p[i] = (float) x; p[i + 1] = (float) y; p[i + 2] = (float) z; p[i + 3] = (float) w; }
}
