package live.chaos;

import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/** The mode where likes spawn mobs. The launcher counts the likes; every mob it asks for is spawned, or waits here until there is room. */
final class Likes {
    private static final class Batch {
        final String user;
        int left;
        Batch(String user, int left) { this.user = user; this.left = left; }
    }

    private static final Deque<Batch> waiting = new ArrayDeque<>();
    /** On every mob from likes, and saved with it: so it still counts after a trip to the Nether, a restart, or turning into a drowned. */
    private static final String TAG = "tiktokchaos_like";
    private static final Set<Entity> alive = new HashSet<>();
    private static boolean on;
    private static EntityType<?> type = EntityType.ZOMBIE;
    private static int max = 30, age, hold;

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
        ItemStack icon = Actions.icon(look);
        HudState.likeNeed = Math.max(1, Engine.num(c, "need", 10));
        HudState.likeMob = type.getDescription().getString();
        HudState.likeIcon = icon;
        HudState.likesPaused = Engine.bool(c, "paused", false);
        HudState.likesOn = on;
    }

    static void receive(JsonObject m) {
        HudState.likeHave = Engine.num(m, "have", 0);
        int add = Engine.num(m, "add", 0);
        if (!on || add <= 0) return;
        String user = Engine.str(m, "user", "someone");
        Batch last = waiting.peekLast();
        if (last != null && (last.user.equals(user) || waiting.size() >= 5000)) last.left += add;
        else waiting.add(new Batch(user, add));
        HudState.likeFeed(HudState.likeIcon, user, (long) HudState.likeNeed * add + " likes: " + (add > 1 ? add + "x " : "") + HudState.likeMob);
    }

    static void tick(ServerPlayer p) {
        if (!on || age++ % 2 == 1) return;
        if (hold > 0) hold--;
        alive.removeIf(Entity::isRemoved);
        boolean peaceful = p.level().getDifficulty() == Difficulty.PEACEFUL && !type.isAllowedInPeaceful();
        if (!waiting.isEmpty() && !peaceful && hold == 0 && room(p)) {
            Batch b = waiting.peekFirst();
            Entity e = Actions.spawn(p, type, b.user, type.getCategory().isFriendly() ? Actions.GOOD : Actions.BAD, true, TAG);
            if (e != null) { // else it is tried again
                if (--b.left <= 0) waiting.removeFirst();
            }
        }
        long left = 0;
        for (Batch b : waiting) left += b.left;
        HudState.likeWaiting = (int) Math.min(left, 99_999);
        HudState.likePeaceful = peaceful;
    }

    /** Those left far behind do not keep new ones away, up to a point. */
    private static boolean room(ServerPlayer p) {
        return alive.size() < max * 3 && alive.stream().filter(e -> e.level() == p.level() && e.distanceToSqr(p) < 96 * 96).count() < max;
    }

    /** Every mob that enters the world comes by here, new or loaded. */
    static void loaded(Entity e) { if (e.getTags().contains(TAG)) alive.add(e); }

    /** Something went wrong: wait a little before the next try. */
    static void rest() { hold = 50; }

    /** The world closes. Mobs still waiting come in the next one, like gifts. */
    static void stop() { alive.clear(); }
}
