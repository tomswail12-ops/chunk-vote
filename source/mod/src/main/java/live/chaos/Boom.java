package live.chaos;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Pieces of the ground flying out of the crater. Only for show, they never become blocks again. The cloud itself is drawn by {@link FxNuke}. */
final class Boom implements Engine.Task {
    private static final int PIECES = 36, LENGTH = 74;
    private static final class Piece { DisplayCube cube; Vec3 at, speed; float size, rx, ry; }

    private final List<Piece> pieces = new ArrayList<>();
    private int age;

    Boom(ServerLevel level, Vec3 c, int radius) {
        RandomSource rnd = level.getRandom();
        double s = Math.max(16, Math.min(60, radius));
        for (int i = 0; i < PIECES; i++) {
            double a = i * 2.39996, d = radius * Math.sqrt((i + .5) / PIECES) * .8;
            int x = (int) Math.floor(c.x + Math.cos(a) * d), z = (int) Math.floor(c.z + Math.sin(a) * d);
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1 - rnd.nextInt(3), z);
            BlockState state = level.getBlockState(p);
            if (!state.isCollisionShapeFullBlock(level, p) || WorldEdit.isProtected(state)) continue;
            Piece e = new Piece();
            e.at = p.getCenter().add(0, 1, 0);
            double out = s * (.018 + .03 * rnd.nextDouble());
            e.speed = new Vec3(Math.cos(a) * out, s * (.035 + .045 * rnd.nextDouble()), Math.sin(a) * out);
            e.size = (float) (s * (.035 + .04 * rnd.nextDouble()));
            e.rx = rnd.nextFloat() * .5f - .25f;
            e.ry = rnd.nextFloat() * .4f - .2f;
            e.cube = new DisplayCube(level, e.at, state);
            pieces.add(e);
        }
    }

    @Override public boolean tick() {
        age++;
        for (Piece p : pieces) {
            p.at = p.at.add(p.speed);
            p.speed = p.speed.scale(.985).add(0, -.055, 0);
            p.cube.move(p.at);
            if (age % 2 == 0) p.cube.shape(p.size * Math.min(1, (LENGTH - age) / 16f), p.rx * age, p.ry * age, 0);
        }
        if (age < LENGTH) return true;
        abort();
        return false;
    }

    @Override public void abort() { pieces.forEach(p -> p.cube.remove()); }
}
