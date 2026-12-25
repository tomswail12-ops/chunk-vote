package live.chaos;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Light drawn straight into the world: pillars, rings on the ground and the curtain round a changing chunk. Costs nothing while there is none. */
final class Glow {
    private enum Kind { PILLAR, RING, CHUNK }

    private static final class Light {
        final Kind kind; final ResourceKey<Level> where; final Vec3 at; final float size, height; final int rgb; final long start, ms;
        final int cx, cz; final boolean inward;
        float[] ground; // under the chunk, read once: a deleted chunk has none any more

        Light(Kind kind, Level level, Vec3 at, double size, double height, int rgb, long ms, int cx, int cz, boolean inward) {
            this.kind = kind; where = level.dimension(); this.at = at; this.size = (float) size; this.height = (float) height; this.rgb = rgb; this.ms = ms;
            this.cx = cx; this.cz = cz; this.inward = inward;
            start = System.currentTimeMillis();
        }
    }

    private static final int MOST = 60, SIDES = 28;
    private static final long FADE = 700;
    private static final List<Light> lights = new CopyOnWriteArrayList<>();

    private Glow() {}

    /** A column of light that gets thinner and goes out. */
    static void pillar(Level level, Vec3 at, double radius, double height, int rgb, int ms) { add(new Light(Kind.PILLAR, level, at, radius, height, rgb, ms, 0, 0, false)); }
    /** A ring that spreads over the ground. */
    static void ring(Level level, Vec3 at, double radius, int rgb, int ms) { add(new Light(Kind.RING, level, at, radius, 0, rgb, ms, 0, 0, false)); }
    /** @param ms how long the wave takes from {@code from} to the farthest corner, or back when inward */
    static void chunk(Level level, int cx, int cz, Vec3 from, double far, boolean inward, int rgb, int ms) { add(new Light(Kind.CHUNK, level, from, far, 0, rgb, ms + FADE, cx, cz, inward)); }
    static void clear() { lights.clear(); }

    private static void add(Light l) {
        if (lights.size() >= MOST) lights.removeFirst();
        lights.add(l);
    }

    static void render(WorldRenderContext ctx) {
        if (lights.isEmpty()) return;
        long now = System.currentTimeMillis();
        lights.removeIf(l -> now - l.start > l.ms);
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || ctx.consumers() == null) return;
        Vec3 eye = ctx.gameRenderer().getMainCamera().position();
        PoseStack.Pose pose = ctx.matrices().last();
        VertexConsumer out = ctx.consumers().getBuffer(RenderTypes.debugQuads());
        for (Light l : lights) {
            if (l.where != level.dimension()) continue;
            float t = Math.max(0, (now - l.start) / (float) l.ms);
            float x = (float) (l.at.x - eye.x), y = (float) (l.at.y - eye.y), z = (float) (l.at.z - eye.z);
            switch (l.kind) {
                case PILLAR -> {
                    float a = Math.min(1, t * 8) * (1 - t) * (1 - t), r = l.size * (1.15f - .75f * t);
                    if (x * x + z * z < r * r * 1.3f) a *= .3f; // the player stands in it and must still see something
                    tube(out, pose, x, y, z, r, r, l.height, l.rgb, a * .75f);
                    tube(out, pose, x, y, z, r * .55f, r * .55f, l.height * .8f, light(l.rgb, .6f), a * .6f);
                }
                case RING -> {
                    float open = 1 - (1 - t) * (1 - t) * (1 - t), r = l.size * open, a = (1 - t) * .9f;
                    disc(out, pose, x, y + .06f, z, r * .72f, r, l.rgb, 0, a);
                    tube(out, pose, x, y, z, r, r * 1.05f, .7f * (1 - t), light(l.rgb, .4f), a * .7f);
                }
                case CHUNK -> chunk(out, pose, level, l, eye, now - l.start);
            }
        }
    }

    private static void chunk(VertexConsumer out, PoseStack.Pose pose, ClientLevel level, Light l, Vec3 eye, long age) {
        int x0 = l.cx << 4, z0 = l.cz << 4;
        if (l.ground == null) {
            float[] g = new float[17 * 17];
            boolean cave = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(l.at.x), (int) Math.floor(l.at.z)) > l.at.y + 8;
            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) {
                int bx = x0 + Math.min(x, 15), bz = z0 + Math.min(z, 15);
                float h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), leaves = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                if (h < l.at.y - 3 && leaves < l.at.y + 2) h = leaves; // the player stands on leaves, not below a tree
                g[x * 17 + z] = cave ? (float) l.at.y : (float) Math.max(l.at.y - 30, Math.min(l.at.y + 30, h));
            }
            l.ground = g;
        }
        long wave = l.ms - FADE;
        float t = Math.min(1, age / (float) wave), end = Math.max(0, (age - wave) / (float) FADE);
        float ex = (float) eye.x, ey = (float) eye.y, ez = (float) eye.z;
        int bright = light(l.rgb, .55f);

        // The curtain on the four edges.
        float a = Math.min(1, age / 120f) * (1 - end) * (1 - end), high = 3 + 6 * t;
        for (int side = 0; side < 4; side++) for (int i = 0; i < 16; i++) {
            float xa = side < 2 ? i : side == 2 ? 0 : 16, xb = side < 2 ? i + 1 : xa, za = side >= 2 ? i : side == 0 ? 0 : 16, zb = side >= 2 ? i + 1 : za;
            float ya = l.ground[(int) xa * 17 + (int) za], yb = l.ground[(int) xb * 17 + (int) zb], low = Math.min(ya, yb) - .5f - ey, top = Math.max(ya, yb) - ey;
            xa += x0 - ex; xb += x0 - ex; za += z0 - ez; zb += z0 - ez;
            wall(out, pose, xa, za, xb, zb, low, top + high, l.rgb, a * .6f);
            wall(out, pose, xa, za, xb, zb, top - .5f, top + .35f, bright, a); // a hot line on the ground
        }

        // The front of the wave.
        if (t >= 1) return;
        float r = Math.max(.3f, l.size * (l.inward ? 1 - t : t));
        int n = 96;
        for (int i = 0; i < n; i++) {
            double p = i * 2 * Math.PI / n, q = (i + 1) * 2 * Math.PI / n;
            float xa = (float) (l.at.x + Math.cos(p) * r) - x0, za = (float) (l.at.z + Math.sin(p) * r) - z0, xb = (float) (l.at.x + Math.cos(q) * r) - x0, zb = (float) (l.at.z + Math.sin(q) * r) - z0;
            if (xa < 0 || xa > 16 || za < 0 || za > 16 || xb < 0 || xb > 16 || zb < 0 || zb > 16) continue;
            float y = l.ground[(int) ((xa + xb) / 2) * 17 + (int) ((za + zb) / 2)] - ey;
            xa += x0 - ex; xb += x0 - ex; za += z0 - ez; zb += z0 - ez;
            wall(out, pose, xa, za, xb, zb, y - .5f, y + Math.min(2.6f, .6f + r * .25f), l.rgb, .8f); // low at first, or it would hide the view
            wall(out, pose, xa, za, xb, zb, y - .5f, y + .5f, bright, .9f);
        }
    }

    /** Bright at the bottom, nothing at the top. */
    private static void wall(VertexConsumer out, PoseStack.Pose pose, float xa, float za, float xb, float zb, float low, float top, int rgb, float a) {
        int c = colour(rgb, a), none = rgb & 0xFFFFFF;
        out.addVertex(pose, xa, low, za).setColor(c);
        out.addVertex(pose, xb, low, zb).setColor(c);
        out.addVertex(pose, xb, top, zb).setColor(none);
        out.addVertex(pose, xa, top, za).setColor(none);
    }

    private static void tube(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float r, float wide, float high, int rgb, float a) {
        int c = colour(rgb, a), none = rgb & 0xFFFFFF;
        for (int i = 0; i < SIDES; i++) {
            double p = i * 2 * Math.PI / SIDES, q = (i + 1) * 2 * Math.PI / SIDES;
            float pc = (float) Math.cos(p), ps = (float) Math.sin(p), qc = (float) Math.cos(q), qs = (float) Math.sin(q);
            out.addVertex(pose, x + pc * r, y, z + ps * r).setColor(c);
            out.addVertex(pose, x + qc * r, y, z + qs * r).setColor(c);
            out.addVertex(pose, x + qc * wide, y + high, z + qs * wide).setColor(none);
            out.addVertex(pose, x + pc * wide, y + high, z + ps * wide).setColor(none);
        }
    }

    private static void disc(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float in, float r, int rgb, float aIn, float aOut) {
        int c = colour(rgb, aOut), i0 = colour(rgb, aIn);
        for (int i = 0; i < SIDES; i++) {
            double p = i * 2 * Math.PI / SIDES, q = (i + 1) * 2 * Math.PI / SIDES;
            float pc = (float) Math.cos(p), ps = (float) Math.sin(p), qc = (float) Math.cos(q), qs = (float) Math.sin(q);
            out.addVertex(pose, x + pc * in, y, z + ps * in).setColor(i0);
            out.addVertex(pose, x + qc * in, y, z + qs * in).setColor(i0);
            out.addVertex(pose, x + qc * r, y, z + qs * r).setColor(c);
            out.addVertex(pose, x + pc * r, y, z + ps * r).setColor(c);
        }
    }

    private static int colour(int rgb, float a) { return (int) (Math.max(0, Math.min(1, a)) * 255) << 24 | rgb & 0xFFFFFF; }

    /** Mixes in white, so that dark blocks glow as well. */
    static int light(int rgb, float white) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return (int) (r + (255 - r) * white) << 16 | (int) (g + (255 - g) * white) << 8 | (int) (b + (255 - b) * white);
    }
}
