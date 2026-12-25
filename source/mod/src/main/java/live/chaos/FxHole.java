package live.chaos;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import static live.chaos.Fx.clamp;
import static live.chaos.Fx.random;
import static live.chaos.Fx.smooth;

/** What black holes look like. The server says how big they are, everything else follows from the time. */
final class FxHole {
    private static final class View { HudState.Hole now; double size, before, end, endBefore; float born; Vec3 side, front; }

    private static final Map<Integer, View> holes = new HashMap<>();

    private FxHole() {}

    static boolean active() { return !holes.isEmpty(); }

    static void clear() { holes.clear(); }

    static void tick(Minecraft mc) {
        for (Iterator<Map.Entry<Integer, View>> it = holes.entrySet().iterator(); it.hasNext(); ) if (!HudState.holes.containsKey(it.next().getKey())) it.remove();
        for (HudState.Hole h : HudState.holes.values()) {
            if (h.dimension() != mc.level.dimension()) { holes.remove(h.id()); continue; }
            View v = holes.get(h.id());
            if (v == null) {
                holes.put(h.id(), v = new View());
                v.born = Fx.time;
                v.side = h.axis().cross(new Vec3(1, 0, 0)).normalize();
                v.front = h.axis().cross(v.side);
            }
            v.now = h;
            v.before = v.size;
            v.size = h.size();
            v.endBefore = v.end;
            v.end = h.end();
        }
    }

    static float shake() {
        float s = 0;
        for (View v : holes.values()) s += (float) (.55 * clamp(1.15 - v.now.at().distanceTo(Fx.eye) / v.now.range()) * (1 + 1.6 * v.end) * (v.end >= 1 ? 0 : 1));
        return Math.min(1.2f, s);
    }

    static void draw(float partial) {
        // The nearest ones, the farther ones first. Each costs a pass over the whole picture.
        holes.values().stream().sorted(Comparator.comparingDouble(v -> v.now.at().distanceToSqr(Fx.eye))).limit(3).toList().reversed().forEach(v -> draw(v, partial));
    }

    private static void draw(View v, float partial) {
        Vec3 c = v.now.at(), n = v.now.axis();
        double t = Fx.time - v.born, size = v.before + (v.size - v.before) * partial, end = v.endBefore + (v.end - v.endBefore) * partial; // end: 0 to 1 while it falls into itself
        double pulse = 1 + .035 * Math.sin(t * 2.6) + .02 * Math.sin(t * 4.3), rs = size * .26 * pulse * (1 - end * end * (3 - 2 * end)), wake = smooth(0, 1.2, t), near = clamp(1.2 - c.distanceTo(Fx.eye) / (v.now.range() * 1.5));
        double light = (1 + 1.4 * end) * wake;
        float[] p = new float[16];
        set(p, 0, c.x - Fx.eye.x, c.y - Fx.eye.y, c.z - Fx.eye.z, rs);
        set(p, 4, n.x, n.y, n.z, t);
        set(p, 8, rs * 2.75, rs * (2.75 + 6.2 * wake * (1 - .55 * end)), light, 1 + end);
        set(p, 12, Math.max(rs * 13, size * 2.2 * end), 1.7 * smooth(1.5, 4, t) * (1 - smooth(.5, .9, end)), (.45 + .55 * near) * wake * (1 + .25 * end), .8 * light);
        Fx.screen(true, p);
        if (end >= .999) { Fx.glow(c.x, c.y, c.z, 1.4 + .3 * Math.sin(t * 8), 0xC8B8FF, 1); return; } // only a point is left

        Fx.keepOut(c, rs * 2.7);
        // Matter spiralling in: slow far out, a blur close by
        double far = size * .5 + v.now.radius() * 1.15;
        for (int i = 0; i < 190; i++) {
            double life = (random(i, 1) + t * (.16 + .14 * random(i, 2)) * (1 + end * 2)) % 1, r = far * Math.pow(1 - life, .75) * (.65 + .5 * random(i, 3)) * (1 - .6 * end) + rs * 1.6;
            double a = i * 2.39996 + 5.2 * Math.pow(life, 1.7) * (1 + random(i, 4)) + t * .5, lift = (random(i, 5) - .5) * r * .75 * (1 - life);
            double ca = Math.cos(a), sa = Math.sin(a), len = .25 + .055 * r + 1.1 * life, bright = Math.min(1, life * 6) * (1 - Math.pow(life, 9)) * wake;
            Vec3 out = v.side.scale(ca).add(v.front.scale(sa)), along = v.front.scale(ca).subtract(v.side.scale(sa)), q = c.add(out.scale(r)).add(n.scale(lift)), d = along.subtract(out.scale(.35 + .3 * life)).normalize().scale(len);
            Fx.streak(q.x, q.y, q.z, d.x, d.y, d.z, .07 + .008 * size + .05 * random(i, 6), i % 4 == 0 ? 0x9A5CFF : i % 4 == 1 ? 0xFFD9A0 : 0xFF8A30, .8 * bright);
        }
        for (int i = 0; i < 54; i++) { // dust drawn out of the ground
            double life = (random(i, 10) + t * (.13 + .1 * random(i, 11)) * (1 + end * 2)) % 1, r = far * 1.05 * Math.pow(1 - life, .8) * (1 - .6 * end) + rs * 2, a = i * 2.39996 + 4.4 * life * life + t * .35;
            Vec3 q = c.add(v.side.scale(Math.cos(a) * r)).add(v.front.scale(Math.sin(a) * r)).add(n.scale((random(i, 12) - .6) * r * .8 * (1 - life)));
            Fx.mist(q.x, q.y, q.z, (.8 + size * .22) * (1.25 - life) * (.6 + .7 * random(i, 13)), i + t, i % 3 == 0 ? 0x5B4A74 : 0x6E6055, .3 + .7 * Fx.day, .55 * wake * smooth(0, .25, life) * smooth(1, .7, life), i * 313);
        }
        Fx.keepOut(null, 0);
        if (end > 0) Fx.glow(c.x, c.y, c.z, size * (.5 + 1.6 * (1 - end)), 0xE8DCFF, .9 * end);
    }

    private static void set(float[] p, int i, double x, double y, double z, double w) { p[i] = (float) x; p[i + 1] = (float) y; p[i + 2] = (float) z; p[i + 3] = (float) w; }
}
