package live.chaos;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Values the server thread writes and the renderer reads. Singleplayer only, so both live in one JVM. */
public final class HudState {
    /** @param small for chunk changes, which happen often and should not shout; @param user who did it, or empty */
    public record Feed(ItemStack icon, String user, String text, long at, boolean small) {}
    /** The big card that pops up when the chunk changes. */
    public record Title(String text, String by, ItemStack icon, int rgb, long at) {}
    public record Wheel(List<WheelSegment> segments, int winner, String user, long startedAt) {}
    public record WheelSegment(String label, String detail, ItemStack icon, boolean good) {}
    /** Centre of a HUD box in fractions of the screen, and its size. Set in the launcher. */
    public record Spot(float x, float y, float scale) {}

    /** A black hole near the player. The client adds its pull to the player's own movement, so running away works. */
    record Hole(int id, Vec3 at, Vec3 axis, double range, double size, int radius, double end, ResourceKey<Level> dimension) {}
    static final Map<Integer, Hole> holes = new ConcurrentHashMap<>();

    /** An explosion to draw: a nuke, or a black hole that burst. */
    record Blast(Vec3 at, int radius, boolean nuke, ResourceKey<Level> dimension) {}
    static final Queue<Blast> blasts = new ConcurrentLinkedQueue<>();

    /** The nuke on its way down. */
    record Fall(int rocketId, Vec3 at, Vec3 nose, Vec3 impact, double progress, int left, int radius) {}
    static volatile Fall fall;

    /** What the nuke camera films. boomAge is 0 until it explodes. */
    public record Cam(int rocketId, Vec3 rocket, Vec3 impact, Vec3 ahead, double progress, int ticksLeft, int radius, int boomAge) {}

    public static volatile Cam cam;
    /** Without the film: where the nuke is while it comes down over the player, so their view tilts up to it. */
    static volatile Vec3 overhead;
    public static final long WHEEL_SPIN_MS = 5000, WHEEL_HOLD_MS = 1800;

    /** The streamer looks at "Loading terrain" and could not see an effect. */
    static volatile boolean loading;
    public static volatile boolean connected;
    public static volatile boolean showStronghold = true, showTimer = true, showFeed = true;
    public static volatile Spot strongholdSpot = new Spot(.5f, .07f, 1), timerSpot = new Spot(.5f, .17f, .8f), feedSpot = new Spot(.5f, .62f, 1);

    // the portal room of the nearest stronghold; valid only while hasStronghold is true
    public static volatile boolean hasStronghold, inOverworld;
    public static volatile int strongholdX, strongholdY, strongholdZ;

    // chunk changer
    public static volatile boolean chunkEnabled;
    public static volatile int chunkSecondsLeft;
    public static volatile float chunkPart; // how much of the wait is left, 1 to 0
    public static volatile String chunkBlock = "", chunkBy = "";
    public static volatile ItemStack chunkIcon = ItemStack.EMPTY;

    // likes spawn mobs
    static volatile boolean likesOn, likesPaused, likePeaceful;
    static volatile int likeHave, likeNeed = 10, likeWaiting;
    static volatile String likeMob = "Zombie";
    static volatile ItemStack likeIcon = ItemStack.EMPTY;

    public static final long TITLE_MS = 2600;
    public static volatile Title title;

    public static volatile long flashEnd;
    public static volatile Wheel wheel;
    public static volatile String banner = "";
    public static volatile long bannerUntil;

    private static final Deque<Feed> FEED = new ArrayDeque<>();

    private HudState() {}

    public static void feed(String text) { feed(text, false); }

    public static void feed(String text, boolean small) { feed(ItemStack.EMPTY, "", text, small); }

    public static void title(String text, String by, ItemStack icon, int rgb) { title = new Title(text, by, icon, rgb, System.currentTimeMillis()); }

    public static void feed(ItemStack icon, String user, String text, boolean small) {
        synchronized (FEED) {
            FEED.addLast(new Feed(icon, user, text, System.currentTimeMillis(), small));
            while (FEED.size() > 4) FEED.removeFirst();
        }
    }

    private static Feed lastLikes;

    /** Only the newest line about likes stays, so that they never push the gifts away. */
    static void likeFeed(ItemStack icon, String user, String text) {
        synchronized (FEED) {
            FEED.removeIf(f -> f == lastLikes);
            feed(icon, user, text, true);
            lastLikes = FEED.peekLast();
        }
    }

    public static List<Feed> feedSnapshot() {
        long now = System.currentTimeMillis();
        synchronized (FEED) {
            FEED.removeIf(f -> now - f.at() > 5000);
            return List.copyOf(FEED);
        }
    }

    public static void flash(double seconds) {
        long now = System.currentTimeMillis();
        long ms = (long) (seconds * 1000);
        flashEnd = Math.min(now + 30_000, Math.max(now, flashEnd) + ms); // a big combo must not blind the streamer for minutes
    }

    public static void banner(String text, double seconds) {
        banner = text;
        bannerUntil = System.currentTimeMillis() + (long) (seconds * 1000);
    }

    public static void resetWorld() {
        hasStronghold = false;
        inOverworld = false;
        holes.clear();
        blasts.clear();
        fall = null;
        cam = null;
        overhead = null;
        wheel = null;
        title = null;
        Glow.clear();
        flashEnd = 0;
        bannerUntil = 0;
        chunkSecondsLeft = 0;
    }
}
