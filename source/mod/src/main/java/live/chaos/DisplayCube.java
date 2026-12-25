package live.chaos;

import com.mojang.math.Transformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A block of any size and rotation, centred on a point. */
final class DisplayCube {
    /** Added after spawning. Anything that loads with it is a leftover from an unloaded area or a crash, and is removed. */
    static final String TAG = "tiktokchaos";
    private final Display.BlockDisplay e;

    DisplayCube(ServerLevel level, Vec3 at, BlockState state) {
        e = EntityType.BLOCK_DISPLAY.create(level, EntitySpawnReason.EVENT);
        e.setBlockState(state);
        e.setPos(at.x, at.y, at.z);
        e.setViewRange(8);
        e.getEntityData().set(Display.DATA_POS_ROT_INTERPOLATION_DURATION_ID, 1);
        level.addFreshEntity(e);
        e.addTag(TAG);
    }

    void move(Vec3 at) { e.setPos(at.x, at.y, at.z); }

    void shape(float size, float rx, float ry, float rz) {
        Quaternionf q = new Quaternionf().rotationXYZ(rx, ry, rz);
        Vector3f corner = q.transform(new Vector3f(-size / 2, -size / 2, -size / 2));
        e.setTransformationInterpolationDelay(0);
        e.setTransformationInterpolationDuration(2);
        e.setTransformation(new Transformation(corner, q, new Vector3f(size, size, size), new Quaternionf()));
    }

    void glow() { e.setBrightnessOverride(net.minecraft.util.Brightness.FULL_BRIGHT); }

    /** Drawn out along a direction, and turned around it. */
    void stretch(float width, float length, Vec3 along, float turn) {
        Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), along.toVector3f()).rotateY(turn);
        e.setTransformationInterpolationDelay(0);
        e.setTransformationInterpolationDuration(2);
        e.setTransformation(new Transformation(q.transform(new Vector3f(-width / 2, -length / 2, -width / 2)), q, new Vector3f(width, length, width), new Quaternionf()));
    }

    void remove() { e.discard(); }
}
