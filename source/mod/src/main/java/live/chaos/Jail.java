package live.chaos;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/** A cage round the player that rises out of the ground. The blocks it replaced, chests included, come back afterwards. */
final class Jail implements Engine.Task {
    private static final int RED = 0xFF4A3D, ROOF = 3, STEP = 3; // ticks per layer
    static Jail current;

    private record Saved(BlockState state, CompoundTag data) {}

    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos feet;
    private final Map<BlockPos, Saved> before = new LinkedHashMap<>();
    private final Map<BlockPos, BlockState> cage = new LinkedHashMap<>();
    private int left, layer = -2, age;
    private boolean done;

    static void lock(ServerPlayer p, int seconds) {
        if (current != null && !current.done && current.player == p) { current.left = Math.min(600 * 20, current.left + seconds * 20); return; }
        current = new Jail(p, seconds * 20);
        Engine.add(current);
    }

    static void release() { if (current != null) current.abort(); }

    /** The chunk changes while somebody sits in jail: the cage stays, and the new block is what comes back. */
    static boolean owns(Level level, BlockPos p, BlockState now) {
        Jail j = current;
        if (j == null || j.done || j.level != level || !j.before.containsKey(p)) return false;
        if (!WorldEdit.isProtected(j.before.get(p).state) && !j.before.get(p).state.isAir()) j.before.put(p.immutable(), new Saved(now, null));
        return true;
    }

    private Jail(ServerPlayer p, int ticks) {
        player = p;
        level = p.level();
        left = ticks;
        feet = new BlockPos(p.getBlockX(), Actions.clamp(p.getBlockY(), level.getMinY() + 1, level.getMaxY() - 4), p.getBlockZ());
        for (int x = -2; x <= 2; x++) for (int y = -1; y <= ROOF; y++) for (int z = -2; z <= 2; z++) {
            BlockPos b = feet.offset(x, y, z);
            BlockEntity be = level.getBlockEntity(b);
            before.put(b, new Saved(level.getBlockState(b), be == null ? null : be.saveWithFullMetadata(level.registryAccess())));
        }
        player.stopRiding();
        build(-1); // the floor and the inside at once, the walls follow
        layer = -1;
        centrePlayer();
        Glow.ring(level, Vec3.atBottomCenterOf(feet), 5, RED, 900);
        Actions.sound(p, SoundEvents.IRON_DOOR_CLOSE, 1.5f, .6f);
    }

    /** What stands at this place in the cage. */
    private static BlockState part(int x, int y, int z) {
        int ax = Math.abs(x), az = Math.abs(z);
        boolean corner = ax == 2 && az == 2, side = ax == 2 || az == 2;
        if (y == -1) return (side ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_DEEPSLATE).defaultBlockState();
        if (corner) return y == ROOF ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState() : Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        if (y == ROOF) return side ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                : x == 0 && z == 0 ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState()
                : Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.BOTTOM);
        if (side) return bars(ax == 2);
        return x == 0 && z == 0 && y == ROOF - 1 ? Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : Blocks.AIR.defaultBlockState();
    }

    private void build(int y) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            put(feet.offset(x, y, z), part(x, y, z));
            if (y == -1) for (int in = 0; in < ROOF; in++) if (Math.abs(x) < 2 && Math.abs(z) < 2) put(feet.offset(x, in, z), Blocks.AIR.defaultBlockState());
        }
    }

    private void put(BlockPos b, BlockState s) {
        cage.put(b, s);
        level.setBlock(b, s, WorldEdit.FLAGS);
    }

    private static BlockState bars(boolean alongZ) {
        BlockState b = Blocks.IRON_BARS.defaultBlockState();
        return alongZ ? b.setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true)
                : b.setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true);
    }

    private void centrePlayer() {
        Vec3 c = Vec3.atBottomCenterOf(feet);
        player.teleportTo(c.x, c.y, c.z);
        player.resetFallDistance();
    }

    @Override public boolean tick() {
        if (done) return false;
        if (left-- <= 0 || !player.isAlive() || player.isRemoved() || player.level() != level) { abort(); return false; }
        if (layer < ROOF && ++age % STEP == 0) {
            build(++layer);
            for (int x : new int[]{-2, 2}) for (int z : new int[]{-2, 2})
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.POLISHED_BASALT.defaultBlockState()), feet.getX() + x + .5, feet.getY() + layer + .5, feet.getZ() + z + .5, 6, .4, .3, .4, .05);
            Actions.sound(player, layer == ROOF ? SoundEvents.ANVIL_LAND : SoundEvents.CHAIN_PLACE, layer == ROOF ? .5f : 1.2f, layer == ROOF ? .6f : .7f + layer * .12f);
        }
        if (left % 20 == 0) HudState.banner("JAIL  " + left / 20 + "s", 1.1);
        // No digging out: walls grow back, and an escapee is put back inside.
        cage.forEach((b, s) -> {
            BlockState now = level.getBlockState(b);
            if (!s.isAir() && !now.is(s.getBlock())) level.setBlock(b, s, Block.UPDATE_ALL);
        });
        if (!new AABB(feet).inflate(1.6, 2.2, 1.6).contains(player.position())) centrePlayer();
        return true;
    }

    @Override public void abort() {
        if (done) return;
        done = true;
        HudState.bannerUntil = 0;
        if (layer > 0) for (BlockPos b : cage.keySet()) if (b.getY() >= feet.getY() && b.getY() < feet.getY() + 3 && !cage.get(b).isAir() && (b.getX() + b.getZ() & 1) == 0)
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, cage.get(b)), b.getX() + .5, b.getY() + .5, b.getZ() + .5, 5, .25, .25, .25, .08);
        if (Engine.gameSounds) level.playSound(null, feet, SoundEvents.IRON_DOOR_OPEN, SoundSource.PLAYERS, 1.2f, .8f);
        before.forEach((b, s) -> {
            level.setBlock(b, s.state(), WorldEdit.FLAGS);
            if (s.data() == null) return;
            BlockEntity be = BlockEntity.loadStatic(b, s.state(), s.data(), level.registryAccess());
            if (be != null) level.setBlockEntity(be);
        });
    }
}
