package live.chaos;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

import java.util.Arrays;
import java.util.OptionalInt;

/**
 * Draws explosions and black holes on the graphics card, over the finished picture of the world. Nothing here exists in the world,
 * so nothing can be left behind in it. {@link FxNuke} and {@link FxHole} decide what is drawn.
 */
public final class Fx {
    static final int MAX = 1500; // sprites in one picture
    private static final int PARAMS = 16;
    private static final RenderPipeline BLAST = screen("blast"), HOLE = screen("hole");
    private static final RenderPipeline PUFF = RenderPipeline.builder().withLocation(id("pipeline/puff")).withVertexShader(id("fx/puff")).withFragmentShader(id("fx/puff"))
            .withUniform("Fx", UniformType.UNIFORM_BUFFER).withSampler("Depth").withSampler("Noise")
            .withVertexFormat(DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS).withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false).build();
    private static final Identifier NOISE = id("textures/fx/noise.png");
    /** Fixed random numbers, so every sprite looks the same in each picture. */
    private static final float[] RANDOM = new float[4096];
    static { var r = new java.util.Random(5); for (int i = 0; i < RANDOM.length; i++) RANDOM[i] = r.nextFloat(); }

    private static ClientLevel world;
    private static int ticks;
    private static boolean broken;
    // this picture
    static Vec3 eye = Vec3.ZERO;
    static float time; // seconds, stands still while the game is paused
    static float day; // 0 in the night
    static final Vector3f sun = new Vector3f(), right = new Vector3f(), up = new Vector3f(), ahead = new Vector3f();
    private static final Matrix4f viewProj = new Matrix4f(), inverse = new Matrix4f();
    private static final GpuBuffer[] uniforms = new GpuBuffer[8];
    private static int uniform;
    private static GpuTexture copy;
    private static GpuTextureView copyView, noise;
    private static ByteBufferBuilder bytes;
    private static final float[] data = new float[MAX * 16];
    private static final long[] order = new long[MAX];
    private static int count;
    private static Vec3 shadow; // sprites do not cross the black middle of this hole
    private static double shadowSize;

    static void keepOut(Vec3 middle, double size) { shadow = middle; shadowSize = size; }

    private Fx() {}

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("tiktokchaos", path); }

    private static RenderPipeline screen(String name) {
        return RenderPipeline.builder().withLocation(id("pipeline/" + name)).withVertexShader(id("fx/screen")).withFragmentShader(id("fx/" + name))
                .withUniform("Fx", UniformType.UNIFORM_BUFFER).withSampler("Scene").withSampler("Depth").withSampler("Noise")
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).withoutBlend()
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false).build();
    }

    static float random(int i, int k) { return RANDOM[(i * 37 + k * 811) & 4095]; }
    static float clamp(double v) { return (float) Math.max(0, Math.min(1, v)); }
    static float smooth(double from, double to, double v) { float t = clamp((v - from) / (to - from)); return t * t * (3 - 2 * t); }

    static void tick(Minecraft mc) {
        if (mc.level != world) { world = mc.level; FxNuke.clear(); FxHole.clear(); }
        if (world == null || mc.isPaused()) return;
        ticks++;
        time = ticks / 20f;
        FxNuke.tick(mc);
        FxHole.tick(mc);
    }

    /** Shakes the picture. Soft waves instead of jumps, and never more than a few degrees. */
    public static void shake(PoseStack pose, float partial) {
        if (world == null || broken) return;
        float s = Math.min(4, FxNuke.shake() + FxHole.shake()), t = (ticks + partial) / 20;
        if (s < .01f) return;
        pose.mulPose(Axis.XP.rotationDegrees(s * (float) (Math.sin(t * 41) * .6 + Math.sin(t * 67 + 1) * .4)));
        pose.mulPose(Axis.YP.rotationDegrees(s * (float) (Math.sin(t * 37 + 2) * .6 + Math.sin(t * 71) * .4)));
        pose.mulPose(Axis.ZP.rotationDegrees(s * .7f * (float) Math.sin(t * 29 + 4)));
    }

    public static void render(Camera camera, Matrix4f view, Matrix4f projection, float partial) {
        if (broken || world == null || !FxNuke.active() && !FxHole.active()) return;
        try {
            time = (ticks + partial) / 20;
            eye = camera.position();
            projection.mul(view, viewProj);
            viewProj.invert(inverse);
            ahead.set(camera.forwardVector());
            up.set(camera.upVector());
            right.set(camera.leftVector()).negate();
            light();
            noise = Minecraft.getInstance().getTextureManager().getTexture(NOISE).getTextureView(); // may load it, which is not possible later on
            count = 0;
            FxHole.draw(partial);
            FxNuke.draw(partial);
            sprites();
        } catch (RuntimeException e) { // a picture without effects is better than no game
            broken = true;
            Engine.LOG.error("Effects switched off", e);
        }
    }

    private static void light() {
        if (world.dimension() != Level.OVERWORLD) { sun.set(.2f, .95f, .25f).normalize(); day = world.dimension() == Level.END ? .45f : .35f; return; }
        double a = (world.getDayTime() % 24000 / 24000.0 - .25) * Math.PI * 2;
        day = smooth(-.15, .25, Math.cos(a));
        double side = Math.cos(a) < -.05 ? -1 : 1; // the moon is opposite the sun
        sun.set((float) (-Math.sin(a) * side), (float) (Math.cos(a) * side) + .15f, .3f).normalize();
    }

    /** Runs a shader over the whole picture. It reads a copy of what is there so far. */
    static void screen(boolean hole, float[] params) {
        RenderTarget target = Minecraft.getInstance().getMainRenderTarget();
        var device = RenderSystem.getDevice();
        if (copy == null || copy.getWidth(0) != target.width || copy.getHeight(0) != target.height) {
            if (copy != null) { copyView.close(); copy.close(); }
            copy = device.createTexture("Chunk Vote scene", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, target.getColorTexture().getFormat(), target.width, target.height, 1, 1);
            copyView = device.createTextureView(copy);
        }
        CommandEncoder encoder = device.createCommandEncoder();
        encoder.copyTextureToTexture(target.getColorTexture(), copy, 0, 0, 0, 0, 0, target.width, target.height);
        GpuBuffer u = params(encoder, params);
        try (RenderPass pass = encoder.createRenderPass(() -> "Chunk Vote effect", target.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(hole ? HOLE : BLAST);
            pass.bindTexture("Scene", copyView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            common(pass, target, u);
            pass.draw(0, 3);
        }
    }

    private static void common(RenderPass pass, RenderTarget target, GpuBuffer u) {
        pass.setUniform("Fx", u);
        pass.bindTexture("Depth", target.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.bindTexture("Noise", noise, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
    }

    private static GpuBuffer params(CommandEncoder encoder, float[] params) {
        int size = 128 + PARAMS * 16, i = uniform++ % uniforms.length;
        if (uniforms[i] == null) uniforms[i] = RenderSystem.getDevice().createBuffer(() -> "Chunk Vote parameters", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, size);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder b = Std140Builder.onStack(stack, size).putMat4f(viewProj).putMat4f(inverse);
            for (int k = 0; k < PARAMS * 4; k += 4) b.putVec4(at(params, k), at(params, k + 1), at(params, k + 2), at(params, k + 3));
            encoder.writeToBuffer(uniforms[i].slice(), b.get());
        }
        return uniforms[i];
    }

    private static float at(float[] a, int i) { return i < a.length ? a[i] : 0; }

    /** A ball of smoke. Above 0 heat it burns: 1 is yellow, more is white. */
    static void puff(double x, double y, double z, double radius, double roll, int rgb, double shade, double alpha, double heat, int seed) {
        float c = (float) Math.cos(roll), s = (float) Math.sin(roll), r = (float) radius;
        add(0, x, y, z, r, rgb, shade, alpha, heat, seed, (right.x * c + up.x * s) * r, (right.y * c + up.y * s) * r, (right.z * c + up.z * s) * r,
                (up.x * c - right.x * s) * r, (up.y * c - right.y * s) * r, (up.z * c - right.z * s) * r, c, s);
    }

    /** Like a puff, but thin and without an edge. */
    static void mist(double x, double y, double z, double radius, double roll, int rgb, double shade, double alpha, int seed) {
        float c = (float) Math.cos(roll), s = (float) Math.sin(roll), r = (float) radius;
        add(4, x, y, z, r, rgb, shade, alpha, 0, seed, (right.x * c + up.x * s) * r, (right.y * c + up.y * s) * r, (right.z * c + up.z * s) * r,
                (up.x * c - right.x * s) * r, (up.y * c - right.y * s) * r, (up.z * c - right.z * s) * r, c, s);
    }

    /** Light without a shape. */
    static void glow(double x, double y, double z, double radius, int rgb, double alpha) {
        float r = (float) radius;
        add(1, x, y, z, r, rgb, 1, alpha, 0, 0, right.x * r, right.y * r, right.z * r, up.x * r, up.y * r, up.z * r, 1, 0);
    }

    /** A spark drawn out along (dx, dy, dz). */
    static void streak(double x, double y, double z, double dx, double dy, double dz, double width, int rgb, double alpha) {
        // sideways: across both the streak and the line of sight
        double px = x - eye.x, py = y - eye.y, pz = z - eye.z, sx = dy * pz - dz * py, sy = dz * px - dx * pz, sz = dx * py - dy * px, l = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (l < 1e-6) return;
        l = width / l;
        add(2, x, y, z, (float) width, rgb, 1, alpha, 0, 0, (float) (sx * l), (float) (sy * l), (float) (sz * l), (float) dx, (float) dy, (float) dz, 1, 0);
    }

    static void flake(double x, double y, double z, double size, double roll, int rgb, double shade, double alpha) {
        float c = (float) Math.cos(roll), s = (float) Math.sin(roll), r = (float) size;
        add(3, x, y, z, r, rgb, shade, alpha, 0, 0, (right.x * c + up.x * s) * r, (right.y * c + up.y * s) * r, (right.z * c + up.z * s) * r,
                (up.x * c - right.x * s) * r, (up.y * c - right.y * s) * r, (up.z * c - right.z * s) * r, c, s);
    }

    private static void add(int kind, double x, double y, double z, float radius, int rgb, double shade, double alpha, double heat, int seed,
                            float ax, float ay, float az, float bx, float by, float bz, float c, float s) {
        if (count >= MAX || alpha < .005 || radius < .001) return;
        float px = (float) (x - eye.x), py = (float) (y - eye.y), pz = (float) (z - eye.z), front = px * ahead.x + py * ahead.y + pz * ahead.z;
        if (front < -radius || kind != 2 && front < .1f || kind == 0 && radius > 2 && px * px + py * py + pz * pz < radius * radius * .36f) return; // behind the camera, or around it
        float d = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (shadow != null) {
            double sx = shadow.x - eye.x, sy = shadow.y - eye.y, sz = shadow.z - eye.z, l = (sx * px + sy * py + sz * pz) / d;
            if (sx * sx + sy * sy + sz * sz - l * l < shadowSize * shadowSize) return;
        }
        int i = count * 16;
        data[i] = px; data[i + 1] = py; data[i + 2] = pz;
        data[i + 3] = ax; data[i + 4] = ay; data[i + 5] = az; data[i + 6] = bx; data[i + 7] = by; data[i + 8] = bz;
        data[i + 9] = radius; data[i + 10] = c; data[i + 11] = s; data[i + 12] = clamp(heat / 1.4) * 1400;
        float k = (float) shade;
        int color = (int) (clamp(alpha) * 255) << 24 | (int) (clamp((rgb >> 16 & 255) / 255f * k) * 255) << 16 | (int) (clamp((rgb >> 8 & 255) / 255f * k) * 255) << 8 | (int) (clamp((rgb & 255) / 255f * k) * 255);
        data[i + 13] = color >>> 16; data[i + 14] = color & 0xFFFF;
        data[i + 15] = kind << 16 | seed & 0x7FFF;
        order[count] = (long) (d * 1024) << 16 | count;
        count++;
    }

    private static void sprites() {
        if (count == 0) return;
        Arrays.sort(order, 0, count);
        if (bytes == null) bytes = new ByteBufferBuilder(MAX * 4 * DefaultVertexFormat.NEW_ENTITY.getVertexSize());
        BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        for (int n = count - 1; n >= 0; n--) { // the farthest first
            int i = (int) (order[n] & 0xFFFF) * 16, color = (int) data[i + 13] << 16 | (int) data[i + 14], meta = (int) data[i + 15];
            for (int k = 0; k < 4; k++) {
                int u = k == 0 || k == 3 ? -1 : 1, v = k < 2 ? -1 : 1;
                b.addVertex(data[i] + data[i + 3] * u + data[i + 6] * v, data[i + 1] + data[i + 4] * u + data[i + 7] * v, data[i + 2] + data[i + 5] * u + data[i + 8] * v)
                        .setColor(color).setUv(u, v).setUv1((int) Math.min(32000, data[i + 9] * 16), meta >> 16).setUv2((int) data[i + 12], meta & 0x7FFF).setNormal(data[i + 10], data[i + 11], 0);
            }
        }
        RenderTarget target = Minecraft.getInstance().getMainRenderTarget();
        try (MeshData mesh = b.buildOrThrow()) {
            GpuBuffer vertices = DefaultVertexFormat.NEW_ENTITY.uploadImmediateVertexBuffer(mesh.vertexBuffer());
            int indices = mesh.drawState().indexCount();
            var index = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            GpuBuffer indexBuffer = index.getBuffer(indices);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            GpuBuffer u = params(encoder, new float[]{right.x, right.y, right.z, time, up.x, up.y, up.z, 0, sun.x, sun.y, sun.z, 0, target.width, target.height, 0, 0, ahead.x, ahead.y, ahead.z, 0});
            try (RenderPass pass = encoder.createRenderPass(() -> "Chunk Vote sprites", target.getColorTextureView(), OptionalInt.empty())) {
                pass.setPipeline(PUFF);
                common(pass, target, u);
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(indexBuffer, index.type());
                pass.drawIndexed(0, 0, indices, 1);
            }
        }
    }
}
