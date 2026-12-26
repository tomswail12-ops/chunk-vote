package live.chaos;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Fallable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Runs on the integrated server's thread. Everything arriving from the launcher goes through {@link #inbox}. */
public final class Engine {
    public static final Logger LOG = LoggerFactory.getLogger("TikTokChaos");

    public interface Task {
        /** @return false when finished */
        boolean tick();
        /** The world is closing: put back anything temporary. */
        default void abort() {}
    }

    public record Event(String action, JsonObject params, String user, String gift, int count, String sound) {}

    /** Whether effects also make Minecraft's own sounds. */
    static volatile boolean gameSounds;

    static volatile Consumer<JsonObject> toLauncher = o -> {};

    /** The launcher plays the sounds. It hears about an effect when it really starts, not when the gift arrived. */
    static void playSound(String action, String sound) { playSound(action, sound, ""); }
    /** @param say read out loud by the launcher's voice */
    static void playSound(String action, String sound, String say) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "played");
        o.addProperty("action", action);
        o.addProperty("sound", sound);
        o.addProperty("say", say);
        toLauncher.accept(o);
    }

    private static final ConcurrentLinkedQueue<JsonObject> inbox = new ConcurrentLinkedQueue<>();
    private static final List<Event> queue = new ArrayList<>();
    /** Items from chat commands skip the gift queue, so a busy chat never delays a gift. */
    private static final Deque<Event> chatItems = new ArrayDeque<>();
    private static final List<Task> tasks = new ArrayList<>();
    private static final List<Task> added = new ArrayList<>();
    private static int cooldown;

    // chunk changer
    private static boolean chunkOn, keepLast = true, votes, anywhere;
    private static int interval = 60 * 20, ticksLeft = interval;
    private static Set<String> blocked = Set.of();
    private static Block nextBlock;
    private static String nextBy = "";
    private static final Map<Block, Set<String>> ballot = new HashMap<>();
    private static JsonArray wheel = new JsonArray();

    // stronghold lookup
    private static BlockPos searchedFrom;
    private static int locateTimer;

    private Engine() {}

    public static void receive(JsonObject msg) { inbox.add(msg); }
    public static void add(Task t) { added.add(t); }
    public static JsonArray wheel() { return wheel; }

    public static void after(int ticks, Runnable r) {
        add(new Task() {
            int left = ticks;
            @Override public boolean tick() {
                if (left-- > 0) return true;
                r.run();
                return false;
            }
        });
    }

    public static void tick(MinecraftServer server, UUID host) {
        for (JsonObject m; (m = inbox.poll()) != null; ) {
            try { handle(m); } catch (RuntimeException e) { LOG.warn("Bad message from launcher: {}", m, e); }
        }
        ServerPlayer player = host == null ? null : server.getPlayerList().getPlayer(host);

        tasks.addAll(added);
        added.clear();
        for (Iterator<Task> it = tasks.iterator(); it.hasNext(); ) {
            Task t = it.next();
            boolean more;
            try { more = t.tick(); } catch (RuntimeException e) {
                LOG.error("Effect failed", e);
                try { t.abort(); } catch (RuntimeException again) { LOG.error("Cleanup failed", again); }
                more = false;
            }
            if (!more) it.remove();
        }

        // Gifts wait here while the streamer is dead or still loading in, so none are wasted.
        if (player == null || !player.isAlive() || HudState.loading) return;
        giveChatItems(player);
        if (cooldown > 0) cooldown--;
        else if (!queue.isEmpty()) {
            Event e = queue.removeFirst();
            cooldown = 5;
            try { Actions.run(player, e, false); } catch (RuntimeException ex) { LOG.error("Action {} failed", e.action(), ex); }
        }
        tickChunk(player);
        try { Likes.tick(player); } catch (RuntimeException e) { LOG.error("Spawning for likes failed", e); Likes.rest(); }
        tickStronghold(player);
    }

    /** Everybody who typed a word gets their item through. The same item asked for at the same moment is handed over in one go. */
    private static void giveChatItems(ServerPlayer player) {
        if (chatItems.isEmpty()) return;
        Map<JsonObject, List<Event>> same = new LinkedHashMap<>();
        for (Event e; (e = chatItems.poll()) != null; ) same.computeIfAbsent(e.params(), k -> new ArrayList<>()).add(e);
        for (List<Event> l : same.values()) {
            Event e = l.getLast();
            String who = l.size() == 1 ? e.user() : e.user() + " and " + (l.size() - 1) + " more";
            try { Actions.run(player, new Event(e.action(), e.params(), who, "", l.size(), e.sound()), true); }
            catch (RuntimeException ex) { LOG.error("Chat item failed", ex); }
        }
    }

    public static void stop() {
        tasks.addAll(added);
        for (Task t : tasks) try { t.abort(); } catch (RuntimeException e) { LOG.error("Cleanup failed", e); }
        tasks.clear();
        added.clear();
        // Gifts that did not get their turn yet stay for the next world.
        chatItems.clear();
        tickWithoutWorld();
        searchedFrom = null;
        locateTimer = 0;
        ticksLeft = interval;
        Actions.reset();
        Likes.stop();
        HudState.resetWorld();
    }

    /** Settings must apply even on the title screen, and mobs that likes earned wait for the next world; gifts sent there are dropped rather than stacked up. */
    public static void tickWithoutWorld() {
        for (JsonObject m; (m = inbox.poll()) != null; ) {
            String type = str(m, "type", "");
            try { if (type.equals("config") || type.equals("likes")) handle(m); } catch (RuntimeException e) { LOG.warn("Bad config", e); }
        }
    }

    private static void handle(JsonObject m) {
        switch (str(m, "type", "")) {
            case "action" -> {
                JsonObject params = m.has("params") ? m.getAsJsonObject("params") : new JsonObject();
                Event e = new Event(str(m, "action", ""), params, str(m, "user", "someone"), str(m, "gift", ""),
                        Math.max(1, Math.min(100, num(m, "count", 1))), str(m, "sound", ""));
                if (bool(m, "chatItem", false)) { if (chatItems.size() < 20_000) chatItems.add(e); return; }
                // Stackable actions use the count themselves; the rest are simply repeated.
                if (queue.size() > 2000) return;
                if (Actions.stacks(e.action())) { if (!merge(e)) queue.add(e); }
                else for (int i = 0; i < Math.min(e.count(), 20); i++)
                    queue.add(new Event(e.action(), e.params(), e.user(), e.gift(), 1, e.sound()));
            }
            case "chat" -> chat(str(m, "text", ""), str(m, "user", "someone"));
            case "likes" -> Likes.receive(m);
            case "config" -> config(m);
            case "info" -> HudState.feed(str(m, "text", ""));
            default -> {}
        }
    }

    /** A combo arrives as many single gifts. Those still waiting become one, so a pile of roses does not hold up the next big gift. */
    private static boolean merge(Event e) {
        for (int i = 0; i < queue.size(); i++) {
            Event q = queue.get(i);
            int count = q.count() + e.count();
            if (!q.action().equals(e.action()) || !q.user().equals(e.user()) || !q.gift().equals(e.gift()) || !q.sound().equals(e.sound()) || !q.params().equals(e.params())) continue;
            if (count > 100 || count * Math.max(1, num(e.params(), "amount", 1)) > 60) continue; // more than one turn may do
            queue.set(i, new Event(q.action(), q.params(), q.user(), q.gift(), count, q.sound()));
            return true;
        }
        return false;
    }

    private static void config(JsonObject m) {
        if (m.has("chunk")) {
            JsonObject c = m.getAsJsonObject("chunk");
            boolean was = chunkOn;
            int old = interval;
            chunkOn = bool(c, "enabled", false);
            interval = Math.max(3, num(c, "interval", 60)) * 20;
            keepLast = bool(c, "keepLast", true);
            votes = "votes".equals(str(c, "mode", "latest"));
            anywhere = bool(c, "anywhere", false);
            Set<String> b = new HashSet<>();
            if (c.has("blocked")) for (JsonElement e : c.getAsJsonArray("blocked"))
                b.add(e.getAsString().trim().replace("minecraft:", "").replace(' ', '_'));
            blocked = b;
            if (interval != old || !was) ticksLeft = interval;
            HudState.chunkEnabled = chunkOn;
        }
        if (m.has("hud")) {
            JsonObject h = m.getAsJsonObject("hud");
            HudState.showStronghold = bool(h, "stronghold", true);
            HudState.showTimer = bool(h, "timer", true);
            HudState.showFeed = bool(h, "feed", true);
            if (h.has("pos")) {
                JsonObject p = h.getAsJsonObject("pos");
                HudState.strongholdSpot = spot(p, "stronghold", HudState.strongholdSpot);
                HudState.timerSpot = spot(p, "timer", HudState.timerSpot);
                HudState.feedSpot = spot(p, "feed", HudState.feedSpot);
            }
        }
        Fullbright.config(bool(m, "fullbright", false));
        gameSounds = bool(m, "gameSounds", false);
        if (m.has("likes")) Likes.config(m.getAsJsonObject("likes"));
        if (m.has("wheel")) wheel = m.getAsJsonArray("wheel");
    }

    /** The launcher sends whole percentages. */
    private static HudState.Spot spot(JsonObject all, String key, HudState.Spot old) {
        if (!all.has(key)) return old;
        JsonObject o = all.getAsJsonObject(key);
        return new HudState.Spot(num(o, "x", 50) / 100f, num(o, "y", 50) / 100f, Math.max(30, Math.min(300, num(o, "size", 100))) / 100f);
    }

    /**
     * Sand, gravel, concrete powder, anvils and the like would only fall down; panes, candles and chains leave nothing to stand on.
     * Unbreakable blocks (End portal frames) would ruin the place for good, and a chunk full of chests or signs freezes the game.
     */
    private static boolean notForChat(Block b) {
        return b == Blocks.LAVA || b.defaultDestroyTime() < 0 || b instanceof EntityBlock || b instanceof Fallable || b instanceof AbstractCandleBlock || b instanceof ChainBlock || unwanted(b) || noFloor(b) || BlockNames.id(b).endsWith("glass_pane") || blocked.contains(BlockNames.id(b));
    }

    /** The streamer does not want these. "door" also covers every trapdoor. */
    private static boolean unwanted(Block b) {
        return b == Blocks.BAMBOO || b == Blocks.BAMBOO_SAPLING || b == Blocks.COBWEB || b == Blocks.END_ROD || BlockNames.id(b).endsWith("door");
    }

    /** Flowers, torches, fire, rails: a whole chunk of those is a hole into the void, like air. Water and powder snow at least slow the fall. */
    private static boolean noFloor(Block b) {
        return b != Blocks.WATER && b != Blocks.POWDER_SNOW
                && b.defaultBlockState().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    private static void chat(String text, String user) {
        if (!chunkOn) return;
        Block b = BlockNames.parse(text, anywhere).orElse(null);
        if (b == null || notForChat(b)) return;
        if (votes) {
            ballot.values().forEach(s -> s.remove(user)); // one vote each, changing your mind is allowed
            ballot.computeIfAbsent(b, k -> new HashSet<>()).add(user);
            // The current leader keeps the lead on a tie.
            int best = ballot.getOrDefault(nextBlock, Set.of()).size();
            for (var e : ballot.entrySet()) if (e.getValue().size() > best) { best = e.getValue().size(); nextBlock = e.getKey(); }
            nextBy = best + (best == 1 ? " vote" : " votes");
        } else {
            nextBlock = b;
            nextBy = user;
        }
        HudState.chunkBlock = BlockNames.title(nextBlock);
        HudState.chunkIcon = BlockNames.icon(nextBlock);
        HudState.chunkBy = nextBy;
    }

    private static void tickChunk(ServerPlayer player) {
        if (!chunkOn) return;
        HudState.chunkSecondsLeft = (ticksLeft + 19) / 20;
        HudState.chunkPart = ticksLeft / (float) interval;
        if (--ticksLeft > 0) return;
        ticksLeft = interval;
        if (nextBlock == null) return;
        Sweep.start(player, nextBlock, nextBy.endsWith("vote") || nextBy.endsWith("votes") ? nextBy : "by " + nextBy);
        playSound("chunk_change", "", BlockNames.pretty(nextBlock));
        ballot.clear();
        if (!keepLast) {
            nextBlock = null;
            HudState.chunkBlock = "";
            HudState.chunkBy = "";
            HudState.chunkIcon = ItemStack.EMPTY;
        }
    }

    private static void tickStronghold(ServerPlayer player) {
        ServerLevel level = player.level();
        boolean overworld = level.dimension() == Level.OVERWORLD;
        HudState.inOverworld = overworld;
        if (!overworld || locateTimer-- > 0) return;
        locateTimer = 100;
        if (searchedFrom != null && searchedFrom.distSqr(player.blockPosition()) < 256 * 256) return;
        BlockPos from = searchedFrom = player.blockPosition();
        List<ChunkPos> starts = new ArrayList<>();
        var state = level.getChunkSource().getGeneratorState();
        for (var h : level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getTagOrEmpty(StructureTags.EYE_OF_ENDER_LOCATED))
            for (StructurePlacement p : state.getPlacementsForStructure(h))
                if (p instanceof ConcentricRingsStructurePlacement rings) {
                    List<ChunkPos> all = state.getRingPositionsFor(rings);
                    if (all != null) starts.addAll(all);
                }
        if (starts.isEmpty()) { // a world with its own rules
            BlockPos found = level.findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED, from, 100, false);
            show(found == null ? null : portalRoom(level.getChunk(found.getX() >> 4, found.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS)));
            return;
        }
        starts.sort(Comparator.comparingDouble(c -> Math.hypot(c.getMiddleBlockX() - from.getX(), c.getMiddleBlockZ() - from.getZ())));
        // Working out a stronghold takes a while, so the game does not wait for it. The tickets keep the work going until then.
        List<ChunkPos> near = List.copyOf(starts.subList(0, Math.min(3, starts.size())));
        for (ChunkPos c : near) level.getChunkSource().addTicket(new Ticket(TicketType.PORTAL, ChunkLevel.byStatus(ChunkStatus.STRUCTURE_STARTS)), c);
        Util.ioPool().execute(() -> {
            try {
                for (ChunkPos c : near) {
                    var got = level.getChunkSource().getChunkFuture(c.x, c.z, ChunkStatus.STRUCTURE_STARTS, true).get(30, TimeUnit.SECONDS).orElse(null);
                    BlockPos room = got == null ? null : portalRoom(got);
                    if (room == null) continue;
                    level.getServer().execute(() -> { if (from == searchedFrom) show(room); }); // not after leaving the world, nor when a newer search is running
                    return;
                }
                LOG.warn("No portal room near {}", from.toShortString());
            } catch (Exception e) { LOG.warn("No portal room near {}", from.toShortString(), e); }
            level.getServer().execute(() -> { if (from == searchedFrom) searchedFrom = null; }); // try again later
        });
    }

    private static void show(BlockPos room) {
        if (room != null) {
            if (!HudState.hasStronghold || HudState.strongholdX != room.getX() || HudState.strongholdZ != room.getZ()) LOG.info("Portal room at {}", room.toShortString());
            HudState.strongholdX = room.getX(); HudState.strongholdY = room.getY(); HudState.strongholdZ = room.getZ();
        }
        HudState.hasStronghold = room != null;
    }

    /** The game only knows the start of a stronghold; the End portal can be more than 100 blocks away from there. */
    private static BlockPos portalRoom(ChunkAccess chunk) {
        for (var s : chunk.getAllStarts().values())
            for (var piece : s.getPieces())
                if (piece instanceof StrongholdPieces.PortalRoom && piece.getOrientation() != null)
                    return piece.getBoundingBox().getCenter().relative(piece.getOrientation(), 2); // the portal is a little behind the middle of its room
        return null;
    }

    // tolerant JSON helpers
    public static String str(JsonObject o, String k, String d) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : d; }
    public static boolean bool(JsonObject o, String k, boolean d) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsBoolean() : d; }
    public static double dbl(JsonObject o, String k, double d) {
        try { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : d; } catch (NumberFormatException e) { return d; }
    }
    public static int num(JsonObject o, String k, int d) {
        try { return o.has(k) && o.get(k).isJsonPrimitive() ? (int) o.get(k).getAsDouble() : d; } catch (NumberFormatException e) { return d; }
    }
}
