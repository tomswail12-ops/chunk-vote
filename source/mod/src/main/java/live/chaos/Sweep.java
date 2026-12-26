package live.chaos;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Turns the player's chunk into one block. What is close to the player's height changes in a wave that starts at their feet, or, for a
 * deleted chunk, crumbles from the edges towards them. The rest, far above and below, goes one section per tick, so the work is spread out.
 */
final class Sweep implements Engine.Task {
    private static final int TICKS = 14, WAITING = 4;
    private static final int DELETED = 0xB06CFF;
    /** One at a time: two waves in the same chunk would leave a mix. */
    private static final Deque<Sweep> line = new ArrayDeque<>();

    private record Column(int x, int z, double far) {}
    private record Spot(int x, int y, int z, BlockState old) {}

    private ServerPlayer player;
    private final BlockState target;
    private final String by;
    private ServerLevel level;
    private List<Column> columns;
    private List<Integer> rest;
    private double far;
    private int cx, cz, low, high, feet, age, next;

    static void start(ServerPlayer p, Block block, String by) {
        if (line.size() >= WAITING) { // many gifts at once: only the latest ones matter
            Sweep running = line.removeFirst();
            line.removeFirst();
            line.addFirst(running);
        }
        line.addLast(new Sweep(p, block, by));
        if (line.size() == 1) Engine.add(line.getFirst());
    }

    static void reset() { line.clear(); }

    private Sweep(ServerPlayer p, Block block, String by) {
        player = p;
        BlockState s = block.defaultBlockState();
        target = s.hasProperty(LeavesBlock.PERSISTENT) ? s.setValue(LeavesBlock.PERSISTENT, true) : s; // or the leaves would rot away
        this.by = by;
    }

    private void begin() {
        level = player.level();
        cx = player.getBlockX() >> 4;
        cz = player.getBlockZ() >> 4;
        feet = Math.max(level.getMinY(), Math.min(level.getMaxY(), player.getBlockY()));
        int section = feet >> 4;
        low = Math.max(level.getMinY(), (section - 1) << 4);
        high = Math.min(level.getMaxY(), (section + 3 << 4) - 1);
        columns = new ArrayList<>(256);
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            double d = Math.hypot(x + .5 - player.getX(), z + .5 - player.getZ());
            far = Math.max(far, d);
            columns.add(new Column(x, z, d));
        }
        columns.sort(target.isAir() ? Comparator.comparingDouble(c -> -c.far) : Comparator.comparingDouble(Column::far));
        rest = new ArrayList<>();
        for (int s = level.getMinY() >> 4; s <= level.getMaxY() >> 4; s++) if (s < section - 1 || s > section + 2) rest.add(s);
        rest.sort(Comparator.comparingInt(s -> Math.abs(s - section)));

        BlockPos at = player.blockPosition();
        int rgb = target.isAir() ? DELETED : Glow.light(target.getMapColor(level, at).col, .2f);
        Glow.chunk(level, cx, cz, player.position(), far, target.isAir(), rgb, TICKS * 50);
        HudState.title(target.isAir() ? "CHUNK DELETED" : BlockNames.title(target.getBlock()), by, BlockNames.icon(target.getBlock()), rgb);
    }

    @Override public boolean tick() {
        ServerPlayer live = player.level().getServer().getPlayerList().getPlayer(player.getUUID()); // another one after respawning
        if (live != null) player = live;
        if (age++ == 0) begin();
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return finish();
        double reach = far * age / TICKS;
        List<Spot> spots = new ArrayList<>();
        while (next < 256 && (age >= TICKS || (target.isAir() ? columns.get(next).far >= far - reach : columns.get(next).far <= reach))) {
            Column c = columns.get(next++);
            if (level.getRandom().nextInt(3) == 0) { int y = ground(c); spots.add(new Spot(c.x, y, c.z, level.getBlockState(pos.set(c.x, y, c.z)))); }
            for (int y = high; y >= low; y--) change(c.x, y, c.z);
        }
        show(spots);
        for (int done = 0; !rest.isEmpty() && done < 1; ) {
            int s = rest.removeFirst();
            if (chunk.getSection(chunk.getSectionIndexFromSectionY(s)).hasOnlyAir()) continue;
            for (int y = (s << 4) + 15; y >= s << 4; y--) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) change((cx << 4) + x, y, (cz << 4) + z);
            done++;
        }
        return next < 256 || !rest.isEmpty() || finish();
    }

    private boolean finish() {
        line.removeFirst();
        if (!line.isEmpty()) Engine.add(line.getFirst());
        return false;
    }

    @Override public void abort() { if (!line.isEmpty() && line.getFirst() == this) finish(); }

    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private void change(int x, int y, int z) {
        BlockState old = level.getBlockState(pos.set(x, y, z));
        if (old.isAir() || old == target || WorldEdit.isFountain(level, x, z)) return;
        if (target.isAir() ? WorldEdit.isPortal(old) : WorldEdit.isProtected(old)) return; // air takes the bedrock too
        if (Jail.owns(level, pos, target)) return;
        boolean inPlayer = player.level() == level && player.isAlive() && player.getBoundingBox().intersects(new AABB(pos));
        level.setBlock(pos, inPlayer ? Blocks.AIR.defaultBlockState() : target, WorldEdit.FLAGS);
    }

    /** Bits of the block fly up along the wave. Where a chunk goes, some of its blocks drop into the depths. */
    private void show(List<Spot> spots) {
        for (int i = 0; i < spots.size(); i++) {
            Spot at = spots.get(i);
            BlockState s = target.isAir() ? at.old : target;
            if (s.isAir()) continue;
            if (i < 9) level.sendParticles(new BlockParticleOption(target.isAir() ? ParticleTypes.BLOCK : ParticleTypes.DUST_PILLAR, s), at.x + .5, at.y + 1.05, at.z + .5, 7, .3, .2, .3, .12);
            if (target.isAir() && s.getRenderShape() == RenderShape.MODEL && s.getFluidState().isEmpty() && !s.hasBlockEntity() && level.getBlockState(pos.set(at.x, at.y, at.z)).isAir()) {
                FallingBlockEntity f = FallingBlockEntity.fall(level, new BlockPos(at.x, at.y, at.z), s);
                f.dropItem = false;
                f.cancelDrop = true; // never becomes a block again
                f.setDeltaMovement(0, level.getRandom().nextDouble() * .25, 0);
            }
            if (i == 0 && age % 3 == 1) { // soft clicks that climb with the wave
                var type = s.getSoundType();
                if (Engine.gameSounds) level.playSound(null, at.x + .5, at.y + 1, at.z + .5, target.isAir() ? type.getBreakSound() : type.getPlaceSound(), SoundSource.BLOCKS, .55f, (target.isAir() ? 1.1f - age * .04f : .75f + age * .05f));
            }
        }
    }

    /** The floor closest to the player's height. */
    private int ground(Column c) {
        for (int d = 0; d < 24; d++) for (int y : new int[]{feet - 1 - d, feet - 1 + d}) {
            if (y < low || y >= high) continue;
            if (!level.getBlockState(pos.set(c.x, y, c.z)).isAir() && level.getBlockState(pos.set(c.x, y + 1, c.z)).isAir()) return y;
        }
        return feet - 1;
    }
}
