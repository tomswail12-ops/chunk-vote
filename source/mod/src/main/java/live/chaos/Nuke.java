package live.chaos;

import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A rocket drops out of the sky towards the player, then a crater opens outwards one block per tick. {@link FxNuke} draws the fire and the cloud. */
final class Nuke implements Engine.Task {
    static boolean running; // one at a time, or their cameras and deaths would get in each other's way
    private static final double FAR = 90, UP = 48, HIGH = 190;
    private static final float SCALE = 7; // the model is 3 blocks tall
    private static final double TOUCH = SCALE * 1.5 + 2.2; // its middle is this high when the nose reaches the player's head
    private static final int HUSH = 10, FILM = 150; // ticks
    private final ServerPlayer player;
    private final ServerLevel level;
    private Vec3 ahead;
    private final double reach, high;
    private final int radius, countdown;
    private final boolean kill, camera, roof;
    private final Display.ItemDisplay rocket;
    private Vec3 target, impact; // the player, and the ground above if they are in a cave
    private boolean doomed, covered, digging;
    private BlockPos centre;
    private int age;

    /** Starts as soon as any earlier nuke is over and the player is alive. */
    static void launch(ServerPlayer p, int radius, int seconds, boolean kill, boolean camera, String sound) {
        MinecraftServer server = p.level().getServer();
        Engine.add(() -> {
            ServerPlayer live = server.getPlayerList().getPlayer(p.getUUID());
            if (running || live == null || !live.isAlive()) return true;
            Engine.add(new Nuke(live, radius, seconds, kill, camera));
            Engine.playSound("nuke", sound);
            return false;
        });
    }

    private Nuke(ServerPlayer p, int radius, int seconds, boolean kill, boolean camera) {
        player = p;
        level = p.level();
        target = p.position();
        roof = level.dimensionType().hasCeiling();
        // The Nether has a roof: fall from there, and only film it if there is enough room.
        double room = roof ? level.clip(new ClipContext(p.getEyePosition(), p.getEyePosition().add(0, HIGH, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getLocation().y - p.getY() : HIGH + 99;
        high = Math.min(HIGH, room - 2 * TOUCH);
        this.camera = camera && high > 20;
        impact = surface();
        this.radius = radius;
        this.kill = kill;
        countdown = seconds * 20;
        ahead = inView(new Vec3(1, 0, 0));

        // Closer if hills would hide the way down, or if the game does not move things that far out.
        double free = Math.min(1, (level.getServer().getPlayerList().getSimulationDistance() - 1) * 16 / FAR);
        for (double f : new double[]{.4, .6, .75}) free = Math.min(free, sight(path(f, 1)));
        reach = Math.max(.35, free);

        ItemStack model = new ItemStack(Items.TNT);
        model.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("tiktokchaos", "nuke"));
        rocket = EntityType.ITEM_DISPLAY.create(level, EntitySpawnReason.EVENT);
        rocket.setItemStack(model);
        Vec3 at = path(0, reach);
        rocket.setPos(at.x, at.y, at.z);
        rocket.setViewRange(16);
        rocket.setGlowColorOverride(0xFF3030);
        rocket.setGlowingTag(!this.camera); // an outline that shows through hills and walls
        rocket.setBrightnessOverride(net.minecraft.util.Brightness.FULL_BRIGHT);
        rocket.getEntityData().set(Display.DATA_POS_ROT_INTERPOLATION_DURATION_ID, 2);
        aim(0);
        level.addFreshEntity(rocket);
        rocket.addTag(DisplayCube.TAG);
        running = true; // last: if anything above fails, later nukes must not wait for ever
    }

    /** Where the player looks, a little to the right of the boxes at the top of the screen. */
    private Vec3 inView(Vec3 otherwise) {
        Vec3 look = player.getLookAngle().multiply(1, 0, 1);
        return look.lengthSqr() < 1e-3 ? otherwise : look.normalize().yRot(-.3f);
    }

    /** How much of the way to this point is free of blocks. */
    private double sight(Vec3 to) {
        Vec3 eye = player.getEyePosition();
        var hit = level.clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? 1 : (hit.getLocation().distanceTo(eye) - 4) / to.distanceTo(eye);
    }

    private Vec3 surface() {
        if (!camera || roof) return target;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(target.x), (int) Math.floor(target.z));
        return y > target.y ? new Vec3(target.x, y, target.z) : target;
    }

    /** With the camera: straight down from the clouds, faster and faster. Without: in front of the player, then over their head. */
    private Vec3 path(double f, double size) {
        if (camera) return impact.add(0, high * (1 - Math.pow(f, 1.6)) + TOUCH, 0);
        double out = FAR * (1 - f * f), up = UP * (.92 * Math.pow(1 - f, 1.5) + .08 * (1 - f * f * f * f));
        return target.add(ahead.scale(out * size)).add(0, up * size + (TOUCH + 5) * f * f, 0);
    }

    /** Mostly upside down, leaning the way it flies. */
    private Vec3 nose(double f) { double a = camera ? 0 : .5 * (1 - f); return ahead.scale(-Math.sin(a)).add(0, -Math.cos(a), 0); }

    /** Heard from wherever the camera is, not only near the player. */
    private void sound(SoundEvent s, Vec3 at, float volume, float pitch) {
        if (!Engine.gameSounds) return;
        player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(s), SoundSource.PLAYERS, at.x, at.y, at.z, volume, pitch, level.getRandom().nextLong()));
    }

    private void film(Vec3 rocketAt, double f, int left, int boomAge) {
        if (!camera) return;
        boolean here = player.isAlive() && !player.isRemoved() && player.level() == level;
        HudState.cam = here ? new HudState.Cam(rocket.getId(), rocketAt, impact, ahead, f, left, radius, boomAge) : null;
        // Nobody can fight back while watching a film.
        if (here && age % 10 == 1) player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 60, 4, true, false, false));
    }

    /** The nose leads, and the whole rocket rolls, faster and faster. */
    private void aim(double f) {
        Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, -1, 0), nose(f).toVector3f()).rotateY((float) (f * 4 + f * f * 8));
        rocket.setTransformationInterpolationDelay(0);
        rocket.setTransformationInterpolationDuration(2);
        rocket.setTransformation(new Transformation(new Vector3f(), q, new Vector3f(SCALE, SCALE, SCALE), new Quaternionf()));
    }

    @Override public boolean tick() {
        age++;
        if (age <= countdown) {
            int left = countdown - age;
            double f = Math.min(1, age / (countdown - 8.0)); // there a moment before the boom, so everybody sees where it lands
            // It follows the player all the way, and without the camera it also stays in front of their eyes.
            if (player.isAlive() && player.level() == level) {
                target = target.lerp(player.position(), left < 10 ? .6 : .3);
                Vec3 turned = ahead.lerp(inView(ahead), .2);
                if (!camera && f < .7 && turned.lengthSqr() > .01) ahead = turned.normalize();
                impact = surface();
            }
            if (age % 20 == 1) HudState.banner("NUKE INCOMING  " + (left / 20 + 1), 1.1);
            int beep = left > 100 ? 20 : left > 40 ? 10 : 4;
            if (left >= HUSH && left % beep == 0) sound(SoundEvents.NOTE_BLOCK_PLING.value(), path(f, reach), 3, (float) (.6 + f));
            if (left >= HUSH && left % 16 == 0) sound(SoundEvents.WARDEN_SONIC_CHARGE, path(f, reach), (float) (2 + 3 * f), .5f);
            if (left == HUSH) player.connection.send(new ClientboundStopSoundPacket(null, null)); // silence before the bang
            film(path(f, reach), f, left, 0);
            HudState.overhead = !camera && f >= .7 && player.isAlive() && player.level() == level ? path(f, reach) : null;
            Vec3 at = path(f, reach);
            rocket.setPos(at.x, at.y, at.z);
            aim(f);
            HudState.fall = player.level() == level ? new HudState.Fall(rocket.getId(), at, nose(f), impact, f, left, radius) : null;
            return true;
        }
        int r = age - countdown;
        if (r == 1) detonate();
        film(impact, 1, 0, r);
        if (r <= radius || digging) digging = WorldEdit.bowl(level, centre, radius, r, covered) && !covered && r < radius + 80; // up into the hills until the slope reaches the surface
        if (r == 14 || r == 34) sound(SoundEvents.GENERIC_EXPLODE.value(), impact, 14, .4f);
        // With the camera on, death waits until the explosion has been shown.
        int end = camera ? Math.max(FILM, radius) : radius;
        if (r < end || digging) return true;
        finish();
        if (doomed && player.isAlive() && player.level() == level) player.kill(level); // the same as /kill: totems and armour do not help
        return false;
    }

    private void finish() {
        running = false;
        HudState.cam = null;
        HudState.fall = null;
        HudState.overhead = null;
    }

    private void detonate() {
        HudState.fall = null;
        HudState.overhead = null;
        rocket.discard();
        Jail.release(); // or the cage would put a piece of the old ground back into the crater
        centre = BlockPos.containing(target.add(0, .5, 0));
        covered = roof || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre.getX(), centre.getZ()) - centre.getY() > radius;
        HudState.flash(camera ? .12 : .35);
        HudState.blasts.add(new HudState.Blast(impact, radius, true, level.dimension()));
        Engine.add(new Boom(level, impact, radius));
        Engine.playSound("nuke_hit", "");
        Vec3 c = centre.getCenter();
        sound(SoundEvents.GENERIC_EXPLODE.value(), impact, 16, .5f);
        sound(SoundEvents.LIGHTNING_BOLT_THUNDER, impact, 16, .5f);
        sound(SoundEvents.WARDEN_SONIC_BOOM, impact, 14, .5f);
        for (Entity e : level.getEntities((Entity) null, new AABB(centre).inflate(radius), x -> x.distanceToSqr(c) < radius * (double) radius)) {
            if (e instanceof Player) continue;
            if (e instanceof LivingEntity living) living.hurtServer(level, level.damageSources().explosion(null, null), 1000f);
            else if (!(e instanceof Display)) e.discard();
        }
        if (!player.isAlive() || player.level() != level || player.distanceToSqr(c) > radius * (double) radius) return;
        if (kill && camera) doomed = true;
        else if (kill) player.kill(level);
        else {
            player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 200, 4));
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400));
            player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400));
            if (camera) return;
            player.setDeltaMovement(0, 1.6, 0);
            player.hurtMarked = true;
        }
    }

    @Override public void abort() { rocket.discard(); finish(); }
}
