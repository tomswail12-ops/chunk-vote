package live.chaos;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Films the nuke: circles the rocket on its way down, then cuts to a wide view for the explosion. */
final class NukeCam {
    private Entity eye; // exists only on the client, never added to the world
    private Vec3 stand;
    private double lift;
    private float before = Float.NaN; // how the player looked up or down before the nuke took over

    void tick(Minecraft mc) {
        tilt(mc);
        HudState.Cam cam = mc.getSingleplayerServer() == null ? null : HudState.cam;
        if (cam == null || mc.player == null || !mc.player.isAlive()) { stop(mc); return; }
        if (mc.isPaused()) return;
        boolean cut = eye == null || eye.level() != mc.level;
        if (cut) { eye = EntityType.MARKER.create(mc.level, EntitySpawnReason.EVENT); stand = null; lift = 0; }
        if (mc.getCameraEntity() != eye) mc.setCameraEntity(eye);

        Entity rocket = mc.level.getEntity(cam.rocketId()); // as drawn on screen, so both move together
        Vec3 at = rocket != null ? rocket.position() : cam.rocket(), from, look;
        if (cam.boomAge() == 0) {
            double f = cam.progress(), turn = 1.2 + f * 2.6, dive = Mth.clamp((f - .72) / .2, 0, 1), up = Mth.lerp(Math.min(1, f * 1.7), -9, 17) - 22 * dive * dive * (3 - 2 * dive); // ends beside the player
            double far = 30 + 3 * dive;
            from = at.add(Math.cos(turn) * far, up, Math.sin(turn) * far);
            // Climb until nothing is between the camera and the rocket, and near the end also the player below it.
            double need = 0;
            while (need < 45 && !(clear(mc, from.add(0, need, 0), at) && (f < .6 || clear(mc, from.add(0, need, 0), cam.impact().add(0, 2.5, 0))))) need += 5;
            lift += (need - lift) * (need > lift ? .4 : .05);
            from = from.add(0, lift, 0);
            look = at.add(0, -1 - 3 * f - 1.5 * dive, 0);
        } else {
            if (stand == null) { stand = wide(mc, cam); cut = true; }
            double size = Math.max(16, Math.min(60, cam.radius()));
            Vec3 out = stand.subtract(cam.impact()).normalize();
            from = stand.add(out.scale(cam.boomAge() * .2));
            look = cam.impact().add(0, size * .98 * (1 - Math.exp(-cam.boomAge() / 32.0)), 0);
        }
        Vec3 d = look.subtract(from);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
        if (stand != null && !cut) { // the wide shot swings softly instead of snapping to the cloud
            yaw = eye.getYRot() + Mth.wrapDegrees(yaw - eye.getYRot()) * .35f;
            pitch = eye.getXRot() + (pitch - eye.getXRot()) * .35f;
        }
        pitch = Mth.clamp(pitch, -89, 89);

        eye.setOldPosAndRot();
        eye.setPos(from);
        eye.setYRot(eye.yRotO + Mth.wrapDegrees(yaw - eye.yRotO));
        eye.setXRot(pitch);
        if (cut) eye.setOldPosAndRot();
    }

    /** Tilts the player's own view up to the nuke, and back afterwards. */
    private void tilt(Minecraft mc) {
        Vec3 up = mc.getSingleplayerServer() == null ? null : HudState.overhead;
        if (mc.player == null || !mc.player.isAlive()) { before = Float.NaN; return; }
        if (mc.isPaused() || up == null && Float.isNaN(before)) return;
        if (Float.isNaN(before)) before = mc.player.getXRot();
        Vec3 d = up == null ? null : up.subtract(mc.player.getEyePosition());
        float now = mc.player.getXRot(), want = d == null ? before : (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
        mc.player.setXRot(now + (Math.max(-88, want) - now) * .3f);
        if (up == null && Math.abs(want - now) < 1) before = Float.NaN;
    }

    private static boolean clear(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    /** A spot with a free view of the impact, far enough away to see the whole cloud. */
    private static Vec3 wide(Minecraft mc, HudState.Cam cam) {
        double far = Math.min(mc.options.getEffectiveRenderDistance() * 16 - 24, Math.max(55, cam.radius() * 1.6 + 35));
        Vec3 best = null;
        for (int lift = 0; lift <= 60; lift += 20) for (int i = 0; i < 8; i++) {
            Vec3 dir = cam.ahead().yRot((float) (Math.PI + (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * Math.PI / 4));
            Vec3 p = cam.impact().add(dir.scale(far));
            double ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(p.x), Mth.floor(p.z)) + 6;
            p = new Vec3(p.x, Math.max(cam.impact().y + far * .28, ground) + lift, p.z);
            if (best == null) best = p.add(0, 60, 0);
            if (clear(mc, p, cam.impact().add(0, 5, 0)) && clear(mc, p, cam.impact().add(0, cam.radius(), 0))) return p;
        }
        return best;
    }

    private void stop(Minecraft mc) {
        if (eye == null) return;
        if (mc.getCameraEntity() == eye && mc.player != null) mc.setCameraEntity(mc.player);
        eye = null;
        stand = null;
    }
}
