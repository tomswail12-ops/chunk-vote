package live.chaos;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.function.BiConsumer;

public final class WorldEdit {
    /** Tell clients, but no neighbour updates, no drops, no spilled chests: bulk edits stay fast. */
    public static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS | Block.UPDATE_SKIP_ON_PLACE;

    private WorldEdit() {}

    /** End portals and their frames survive everything, so the world can still be beaten. */
    public static boolean isPortal(BlockState s) {
        return s.is(Blocks.END_PORTAL_FRAME) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_GATEWAY);
    }

    public static boolean isProtected(BlockState s) { return s.is(Blocks.BEDROCK) || isPortal(s); }

    /** The fountain in the middle of the End, with the way home and the dragon egg. Nothing in these columns may change. */
    public static boolean isFountain(ServerLevel level, int x, int z) { return level.dimension() == Level.END && x * x + z * z <= 36; }

    public static boolean loaded(ServerLevel level, BlockPos p) {
        return !level.isOutsideBuildHeight(p) && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
    }

    /** Visits every block whose distance from the centre is in [inner, outer). */
    public static void shell(ServerLevel level, BlockPos c, double inner, double outer, BiConsumer<BlockPos, BlockState> visit) {
        int r = (int) Math.ceil(outer);
        double in2 = inner * inner, out2 = outer * outer;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                double h = x * x + z * z;
                if (h >= out2) continue;
                p.set(c.getX() + x, c.getY(), c.getZ() + z);
                if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
                int yMax = (int) Math.ceil(Math.sqrt(out2 - h));
                int yMin = h >= in2 ? 0 : (int) Math.floor(Math.sqrt(in2 - h));
                for (int y = yMin; y <= yMax; y++) {
                    double d = h + y * y;
                    if (d < in2 || d >= out2) continue;
                    at(level, p.set(c.getX() + x, c.getY() + y, c.getZ() + z), visit);
                    if (y != 0) at(level, p.set(c.getX() + x, c.getY() - y, c.getZ() + z), visit);
                }
            }
    }

    /**
     * One ring of a bowl with a flat middle. From one block to the next it never rises more than one, so you can jump out everywhere.
     * Outside the radius the slope goes on up into hills, instead of leaving a cliff.
     * @param covered deep underground: dig out a dome and leave the ground above alone
     * @return whether there was anything to dig in this ring
     */
    public static boolean bowl(ServerLevel level, BlockPos c, int radius, int ring, boolean covered) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
            double h = Math.sqrt(dx * dx + dz * dz);
            if (h < ring - 1 || h >= ring) continue;
            int x = c.getX() + dx, z = c.getZ() + dz;
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || isFountain(level, x, z)) continue;
            int floor = Math.max(level.getMinY() + 5, c.getY() - (int) Math.floor(Math.min(radius * .6, radius - h - 1e-6)));
            if (level.dimension() == Level.END) // slope up to the fountain as well, or it would end up on a pillar nobody can climb
                floor = Math.max(floor, level.getHeight(Heightmap.Types.WORLD_SURFACE, 5, 3) - (int) Math.floor(Math.max(0, Math.sqrt((double) x * x + (double) z * z) - 6)));
            int top = covered ? c.getY() + (int) Math.sqrt(Math.max(0, radius * radius - h * h)) : level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            boolean dug = false;
            for (int y = Math.min(top, level.getMaxY()); y >= floor; y--) {
                BlockState s = level.getBlockState(p.set(x, y, z));
                if (s.isAir() || isProtected(s)) continue;
                level.setBlock(p, air, FLAGS);
                dug = any = true;
            }
            // Close caves, water and lava under the new ground, so nobody drops through it.
            BlockState under = level.getBlockState(p.set(x, floor - 1, z));
            if (dug && !isProtected(under) && !under.isCollisionShapeFullBlock(level, p)) level.setBlock(p, ground(level, floor), FLAGS);
        }
        return any;
    }

    private static BlockState ground(ServerLevel level, int y) {
        return (level.dimension() == Level.END ? Blocks.END_STONE : level.dimension() == Level.NETHER ? Blocks.NETHERRACK : y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
    }

    private static void at(ServerLevel level, BlockPos p, BiConsumer<BlockPos, BlockState> visit) {
        if (level.isOutsideBuildHeight(p)) return;
        BlockState s = level.getBlockState(p);
        if (!s.isAir() && !isProtected(s) && !isFountain(level, p.getX(), p.getZ())) visit.accept(p, s);
    }
}
