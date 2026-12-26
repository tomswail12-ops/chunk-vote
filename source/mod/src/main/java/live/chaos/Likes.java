package live.chaos;

import com.google.gson.JsonObject;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/** The mode where likes spawn mobs. The launcher counts the likes; every mob it asks for is spawned, a few at a time.
 * When there are more than the limit, the oldest disappear. */
final class Likes {
    private static final class Batch {
        final String user;
        int left;
        Batch(String user, int left) { this.user = user; this.left = left; }
    }

    private static final Deque<Batch> waiting = new ArrayDeque<>();
    /** On every mob from likes, and saved with it: so it still counts after a trip to the Nether, a restart, or turning into a drowned. */
    private static final String TAG = "tiktokchaos_like";
    private static final Set<Entity> alive = new LinkedHashSet<>();
    private static boolean on, peaceful;
    private static EntityType<?> type = EntityType.ZOMBIE;
    private static String name = "Zombie";
    private static ItemStack icon = ItemStack.EMPTY;
    private static int need = 10, max = 30, age, hold, soundAt = -100;

    private Likes() {}

    static void config(JsonObject c) {
        on = Engine.bool(c, "enabled", false);
        max = Math.max(1, Math.min(200, Engine.num(c, "max", 30)));
        String id = Engine.str(c, "mob", "zombie");
        type = EntityType.byString(id).filter(EntityType::canSummon).orElse(EntityType.ZOMBIE);
        if (!on) waiting.clear();
        JsonObject look = new JsonObject(), params = new JsonObject();
        params.addProperty("mob", EntityType.getKey(type).getPath());
        look.addProperty("action", "mob");
        look.add("params", params);
        need = Math.max(1, Engine.num(c, "need", 10));
        name = type.getDescription().getString();
        icon = Actions.icon(look);
    }

    static void receive(JsonObject m) {
        int add = Engine.num(m, "add", 0);
        if (!on || add <= 0) return;
        String user = Engine.str(m, "user", "someone");
        Batch last = waiting.peekLast();
        if (last != null && (last.user.equals(user) || waiting.size() >= 5000)) last.left += add;
        else waiting.add(new Batch(user, add));
        HudState.likeFeed(icon, user, (long) need * add + " likes: " + (add > 1 ? add + "x " : "") + name + (peaceful ? ", but the world is on Peaceful" : ""));
    }

    static void tick(ServerPlayer p) {
        if (!on || age++ % 2 == 1) return;
        if (hold > 0) hold--;
        alive.removeIf(Entity::isRemoved);
        peaceful = p.level().getDifficulty() == Difficulty.PEACEFUL && !type.isAllowedInPeaceful();
        if (!waiting.isEmpty() && !peaceful && hold == 0) {
            Batch b = waiting.peekFirst();
            Entity e = Actions.spawn(p, type, b.user, type.getCategory().isFriendly() ? Actions.GOOD : Actions.BAD, true, TAG);
            if (e != null) { // else it is tried again
                if (--b.left <= 0) waiting.removeFirst();
                if (age - soundAt > 10) { soundAt = age; Engine.playSound("like_mob", ""); } // not ten times a second
            }
        }
        trim();
    }

    /** Takes the oldest away, without drops, until no more than the limit are left. */
    private static void trim() {
        for (Iterator<Entity> it = alive.iterator(); alive.size() > max && it.hasNext(); ) {
            Entity old = it.next();
            it.remove();
            if (old.level() instanceof ServerLevel level)
                level.sendParticles(ParticleTypes.POOF, old.getX(), old.getY() + old.getBbHeight() / 2, old.getZ(), 10, .3, .5, .3, .02);
            old.discard();
        }
    }

    /** Every mob that enters the world comes by here, new or loaded. */
    static void loaded(Entity e) { if (e.getTags().contains(TAG)) alive.add(e); }

    /** Something went wrong: wait a little before the next try. */
    static void rest() { hold = 50; }

    /** The world closes. Mobs still waiting come in the next one, like gifts. */
    static void stop() { alive.clear(); }
}
