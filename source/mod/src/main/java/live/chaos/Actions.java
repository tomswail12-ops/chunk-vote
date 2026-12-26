package live.chaos;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import live.chaos.HudState.WheelSegment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPlatformFeature;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static live.chaos.Engine.bool;
import static live.chaos.Engine.dbl;
import static live.chaos.Engine.num;
import static live.chaos.Engine.str;

public final class Actions {
    private static final Set<String> STACKS = Set.of("mob", "jail", "flashbang", "give", "xp", "tnt_rain", "arrow_rain", "diamond_rain", "lightning");
    /** These wait for their turn, and play their sound when it comes. */
    private static final Set<String> WAITS = Set.of("nuke", "wheel");
    /** The big card in the middle already says who did what. */
    private static final Set<String> CARD = Set.of("air_chunk", "set_block");
    private static final Map<String, Long> boosts = new HashMap<>(); // name of a temporary change to the player -> tick it ends
    private static final Deque<Engine.Task> trips = new ArrayDeque<>(); // teleports on their way
    private static long wheelBusyUntil; // server tick

    private Actions() {}

    public static boolean stacks(String action) { return STACKS.contains(action); }
    public static void reset() { wheelBusyUntil = 0; boosts.clear(); trips.clear(); Nuke.running = false; Jail.current = null; Sweep.reset(); }

    public static void run(ServerPlayer p, Engine.Event e, boolean small) {
        String what = perform(p, e.action(), e.params(), e.user(), e.count(), e.sound());
        if (what == null) return;
        if (!WAITS.contains(e.action())) Engine.playSound(e.action(), e.sound());
        JsonObject seg = new JsonObject();
        seg.addProperty("action", e.action());
        seg.add("params", e.params());
        if (!CARD.contains(e.action()) || what.startsWith("unknown")) HudState.feed(icon(seg), e.user(), what + (e.count() > 1 && !e.gift().isEmpty() ? "  x" + e.count() : ""), small);
    }

    /** @return what to show in the feed, or null if the action is unknown */
    static String perform(ServerPlayer p, String action, JsonObject a, String user, int count, String sound) {
        ServerLevel level = p.level();
        RandomSource rnd = level.getRandom();
        int seconds = num(a, "seconds", 15);
        switch (action) {
            case "nuke" -> { Nuke.launch(p, clamp(num(a, "radius", 35), 8, 120), clamp(num(a, "seconds", 10), 5, 30), bool(a, "kill", true), bool(a, "camera", true), sound); return "NUKE"; }
            case "blackhole" -> { Engine.add(new BlackHole(p, clamp(num(a, "radius", 14), 4, 30), clamp(seconds, 5, 60), bool(a, "kill", true))); return "BLACK HOLE"; }
            case "mob" -> { return mobs(p, str(a, "mob", "creeper"), clamp(num(a, "amount", 1) * count, 1, 100), user); }
            case "end" -> { toEnd(p); return "sent to the End"; }
            case "home" -> { toSpawn(p); return "sent back to spawn"; }
            case "wheel" -> { return spin(p, user, sound); }
            case "godkit" -> { godKit(p); return "GOD KIT"; }
            case "clear_inventory" -> {
                p.getInventory().clearContent();
                p.containerMenu.setCarried(ItemStack.EMPTY); // also what the mouse holds
                level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 1, p.getZ(), 30, .4, .5, .4, .03);
                mark(p, BAD);
                p.containerMenu.broadcastChanges();
                sound(p, SoundEvents.ITEM_BREAK.value(), 1, 0.6f);
                return "inventory cleared";
            }
            case "air_chunk" -> {
                Sweep.start(p, Blocks.AIR, "by " + user);
                return "chunk deleted";
            }
            case "jail" -> { Jail.lock(p, clamp(seconds * count, 3, 600)); return "JAIL"; }
            case "flashbang" -> {
                double s = Math.max(0.5, Math.min(30, num(a, "seconds", 3) * (double) count));
                sound(p, SoundEvents.GENERIC_EXPLODE.value(), 1, 1.8f);
                HudState.flash(s);
                return "FLASHBANG";
            }
            case "lightning" -> {
                Engine.add(new Engine.Task() {
                    int left = Math.min(60, num(a, "amount", 5) * count), wait;
                    Vec3 next;
                    @Override public boolean tick() {
                        if (!p.isAlive() || p.isRemoved()) return false;
                        if (next == null) { // a glowing mark first, so everybody sees where it will hit
                            next = floor(p, around(p, 5));
                            Glow.ring(p.level(), next, 1.6, 0x9FD8FF, 450);
                            wait = 7;
                        }
                        if (wait-- > 0) return true;
                        spawn(p.level(), EntityType.LIGHTNING_BOLT, next);
                        p.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, next.x, next.y + .3, next.z, 25, .4, .3, .4, .5);
                        Glow.ring(p.level(), next, 4, 0xCFEBFF, 500);
                        Glow.pillar(p.level(), next, .4, 24, 0x9FD8FF, 450);
                        next = null;
                        return --left > 0;
                    }
                });
                return "lightning storm";
            }
            case "tnt_rain" -> {
                Engine.add(rain(p, clamp(num(a, "amount", 15) * count, 1, 150), ParticleTypes.FLAME, 0xFF5A2A, (lvl, at) -> {
                    PrimedTnt t = new PrimedTnt(lvl, at.x, at.y, at.z, null);
                    t.setFuse(50 + rnd.nextInt(30));
                    lvl.addFreshEntity(t);
                    return t;
                }));
                return "TNT rain";
            }
            case "arrow_rain" -> {
                Engine.add(rain(p, clamp(num(a, "amount", 60) * count, 1, 300), ParticleTypes.CRIT, 0, (lvl, at) -> {
                    Arrow arrow = new Arrow(lvl, at.x, at.y, at.z, new ItemStack(Items.ARROW), null);
                    arrow.setDeltaMovement(0, -1.2, 0);
                    arrow.setXRot(90);
                    lvl.addFreshEntity(arrow);
                    return arrow;
                }));
                return "arrow rain";
            }
            case "tiny" -> { burst(p, PURPLE, ParticleTypes.WITCH); sound(p, SoundEvents.PUFFER_FISH_BLOW_OUT, 1, 1.4f); boost(p, "size", Attributes.SCALE, -.7, Operation.ADD_MULTIPLIED_TOTAL, clamp(seconds, 5, 600)); return "shrunk to tiny"; }
            case "giant" -> { burst(p, 0x7CE05A, ParticleTypes.POOF); sound(p, SoundEvents.PUFFER_FISH_BLOW_UP, 1, .5f); boost(p, "size", Attributes.SCALE, 1.5, Operation.ADD_MULTIPLIED_TOTAL, clamp(seconds, 5, 600)); return "turned into a giant"; }
            case "extra_hearts" -> {
                boost(p, "hearts", Attributes.MAX_HEALTH, 20, Operation.ADD_VALUE, clamp(seconds, 5, 3600));
                p.setHealth(p.getMaxHealth());
                burst(p, PINK, ParticleTypes.HEART);
                return "10 extra hearts";
            }
            case "anvil_rain" -> {
                Engine.add(rain(p, clamp(num(a, "amount", 20) * count, 1, 150), ParticleTypes.SMOKE, 0xB8BCC8, (lvl, at) -> {
                    BlockPos b = BlockPos.containing(at);
                    if (!lvl.getBlockState(b).isAir()) return null;
                    FallingBlockEntity f = FallingBlockEntity.fall(lvl, b, Blocks.ANVIL.defaultBlockState());
                    f.setHurtsEntities(2f, 40);
                    f.dropItem = false;
                    return f;
                }));
                return "anvil rain";
            }
            case "diamond_rain" -> {
                Engine.add(rain(p, clamp(num(a, "amount", 20) * count, 1, 200), ParticleTypes.END_ROD, 0x5CF2EE, (lvl, at) -> {
                    ItemEntity d = new ItemEntity(lvl, at.x, at.y, at.z, new ItemStack(Items.DIAMOND), 0, 0, 0);
                    lvl.addFreshEntity(d);
                    return d;
                }));
                return "diamond rain";
            }
            case "launch" -> {
                p.stopRiding();
                level.sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + .2, p.getZ(), 40, .3, .1, .3, .25);
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.getX(), p.getY() + .1, p.getZ(), 12, .5, .1, .5, .03);
                Glow.ring(level, p.position(), 5, 0xFFC24A, 700);
                Glow.pillar(level, p.position(), .7, 40, 0xFFC24A, 1100);
                p.setDeltaMovement(0, clamp(num(a, "power", 4), 1, 10), 0);
                p.hurtMarked = true;
                sound(p, SoundEvents.FIREWORK_ROCKET_LAUNCH, 1, 1);
                return "launched into the sky";
            }
            case "random_tp" -> {
                int r = clamp(num(a, "radius", 500), 10, 5000);
                BlockPos to = level.getWorldBorder().clampToBounds(p.getX() + rnd.nextInt(2 * r + 1) - r, 0, p.getZ() + rnd.nextInt(2 * r + 1) - r);
                toSurface(p, level, to.getX(), to.getZ());
                return "randomly teleported";
            }
            case "bad_effect" -> {
                List<Holder<MobEffect>> bad = List.of(MobEffects.BLINDNESS, MobEffects.NAUSEA, MobEffects.SLOWNESS, MobEffects.POISON,
                        MobEffects.HUNGER, MobEffects.LEVITATION, MobEffects.WEAKNESS, MobEffects.MINING_FATIGUE, MobEffects.DARKNESS);
                Holder<MobEffect> fx = bad.get(rnd.nextInt(bad.size()));
                p.addEffect(new MobEffectInstance(fx, clamp(seconds, 2, 300) * 20, 1));
                burst(p, PURPLE, ParticleTypes.WITCH);
                return "cursed with " + fx.value().getDisplayName().getString();
            }
            case "good_effect" -> {
                List<Holder<MobEffect>> good = List.of(MobEffects.SPEED, MobEffects.STRENGTH, MobEffects.REGENERATION, MobEffects.RESISTANCE,
                        MobEffects.HASTE, MobEffects.JUMP_BOOST, MobEffects.ABSORPTION, MobEffects.FIRE_RESISTANCE);
                Holder<MobEffect> fx = good.get(rnd.nextInt(good.size()));
                p.addEffect(new MobEffectInstance(fx, clamp(seconds, 2, 600) * 20, 1));
                burst(p, GOOD, ParticleTypes.HAPPY_VILLAGER);
                return "blessed with " + fx.value().getDisplayName().getString();
            }
            case "half_heart" -> { p.setHealth(1f); burst(p, BAD, ParticleTypes.DAMAGE_INDICATOR); sound(p, SoundEvents.PLAYER_HURT, 1, 0.6f); return "half a heart left"; }
            case "heal" -> {
                p.setHealth(p.getMaxHealth());
                p.getFoodData().eat(20, 1f);
                p.clearFire();
                burst(p, GOOD, ParticleTypes.HEART);
                return "fully healed";
            }
            case "shuffle_inventory" -> {
                Inventory inv = p.getInventory();
                List<ItemStack> all = new ArrayList<>();
                for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) all.add(inv.getItem(i));
                Collections.shuffle(all);
                for (int i = 0; i < all.size(); i++) inv.setItem(i, all.get(i));
                mark(p, PURPLE);
                p.containerMenu.broadcastChanges();
                return "inventory shuffled";
            }
            case "drop_inventory" -> { mark(p, BAD); p.getInventory().dropAll(); p.containerMenu.broadcastChanges(); return "dropped everything"; }
            case "cobweb" -> {
                BlockPos feet = p.blockPosition();
                for (BlockPos b : BlockPos.betweenClosed(feet.offset(-2, 0, -2), feet.offset(2, 2, 2)))
                    if (level.getBlockState(b).isAir()) level.setBlockAndUpdate(b, Blocks.COBWEB.defaultBlockState());
                level.sendParticles(ParticleTypes.ITEM_COBWEB, p.getX(), p.getY() + 1, p.getZ(), 40, 1.2, .8, 1.2, .05);
                return "stuck in cobwebs";
            }
            case "night" -> {
                ServerLevel ow = level.getServer().overworld();
                ow.setDayTime(ow.getDayTime() - Math.floorMod(ow.getDayTime(), 24000L) + 24000L + 14000L);
                return "it is night now";
            }
            case "give" -> {
                Identifier id = Identifier.tryParse(str(a, "item", "diamond").trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_'));
                Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
                if (item == null || item == Items.AIR) return "unknown item: " + str(a, "item", "");
                int left = clamp(num(a, "amount", 1) * count, 1, 6400);
                int total = left;
                ItemStack shown = new ItemStack(item);
                while (left > 0) {
                    int n = Math.min(left, shown.getMaxStackSize());
                    p.getInventory().placeItemBackInInventory(new ItemStack(item, n));
                    left -= n;
                }
                return "gave " + (total > 1 ? total + "x " : "") + shown.getHoverName().getString();
            }
            case "xp" -> {
                int levels = clamp(num(a, "amount", 10) * count, -1000, 1000);
                p.giveExperienceLevels(levels);
                burst(p, 0xB6FF4A, ParticleTypes.HAPPY_VILLAGER);
                return (levels > 0 ? "+" : "") + levels + " XP levels";
            }
            case "set_block" -> {
                var b = BlockNames.parse(str(a, "block", "stone"), false);
                if (b.isEmpty()) return "unknown block: " + str(a, "block", "");
                Sweep.start(p, b.get(), "by " + user);
                Engine.playSound("", "", BlockNames.pretty(b.get())); // only the voice
                return "chunk turned into " + BlockNames.pretty(b.get());
            }
            default -> { Engine.LOG.warn("Unknown action {}", action); return null; }
        }
    }

    // ---- individual effects ----

    /** Changes an attribute for a while. Doing it again starts the time again. Never written to the save file. */
    private static void boost(ServerPlayer p, String name, Holder<Attribute> what, double by, Operation how, int seconds) {
        Identifier id = Identifier.fromNamespaceAndPath("tiktokchaos", name);
        var at = p.getAttribute(what);
        at.addOrUpdateTransientModifier(new AttributeModifier(id, by, how));
        long end = p.level().getServer().getTickCount() + seconds * 20L;
        boosts.put(name, end);
        Engine.after(seconds * 20, () -> { if (boosts.getOrDefault(name, 0L) == end) { at.removeModifier(id); p.setHealth(Math.min(p.getHealth(), p.getMaxHealth())); } });
    }

    private static String mobs(ServerPlayer p, String id, int n, String user) {
        EntityType<?> type = EntityType.byString(id.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_')).orElse(null);
        if (type == null || !type.canSummon()) return "unknown mob: " + id;
        String name = type.getDescription().getString();
        if (p.level().getDifficulty() == Difficulty.PEACEFUL && !type.isAllowedInPeaceful()) return "no " + name + ", the world is on Peaceful";
        int rgb = type.getCategory().isFriendly() ? GOOD : BAD;
        Engine.add(new Engine.Task() { // a few at a time: a big combo must not freeze the game
            int left = n, age;
            @Override public boolean tick() {
                if (!p.isAlive() || p.isRemoved()) return false;
                if (age++ % 2 == 1) return true;
                for (int i = 0; i < Math.max(1, Math.min(4, n / 12)) && left > 0; i++, left--) {
                    spawn(p, type, user, rgb, age < 60, null);
                }
                return left > 0;
            }
        });
        return n == 1 ? name : n + "x " + name;
    }

    /** One mob with a viewer's name on it, in front of the player. @param tag saved with the mob, or null @return null if it could not be added to the world */
    static Entity spawn(ServerPlayer p, EntityType<?> type, String user, int rgb, boolean loud, String tag) {
        BlockPos at = freeSpot(p, type);
        Entity e = type.create(p.level(), at0 -> {}, at, EntitySpawnReason.EVENT, false, false);
        if (e == null) return null;
        e.setCustomName(Component.literal(user));
        e.setCustomNameVisible(true);
        if (e instanceof Mob m && type.is(EntityTypeTags.BURN_IN_DAYLIGHT) && m.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.STONE_BUTTON)); // hardly visible, but a zombie somebody paid for does not burn up in the sun
            m.setDropChance(EquipmentSlot.HEAD, 0);
        }
        if (tag != null) e.addTag(tag);
        if (!p.level().addFreshEntity(e)) return null;
        try { show(p, e, at, rgb, loud); } catch (RuntimeException ex) { Engine.LOG.error("Spawn effect failed", ex); } // the mob is there all the same
        return e;
    }

    private static void show(ServerPlayer p, Entity e, BlockPos at, int rgb, boolean loud) {
        Vec3 c = Vec3.atBottomCenterOf(at);
        float wide = Math.max(.8f, e.getBbWidth());
        p.level().sendParticles(ParticleTypes.POOF, c.x, c.y + e.getBbHeight() / 2, c.z, 14, wide / 2, e.getBbHeight() / 3, wide / 2, .03);
        p.level().sendParticles(ParticleTypes.TRIAL_SPAWNER_DETECTED_PLAYER, c.x, c.y + .1, c.z, 12, wide / 2, .1, wide / 2, .02);
        Glow.ring(p.level(), c, wide * 1.8, rgb, 800);
        Glow.pillar(p.level(), c, wide * .7, e.getBbHeight() + 4, rgb, 900);
        if (loud) sound(p, SoundEvents.TRIAL_SPAWNER_SPAWN_MOB, .8f, .9f + p.getRandom().nextFloat() * .3f);
    }

    /** Close to the player, somewhere the mob will not suffocate. Falls back to the player's own spot. */
    private static BlockPos freeSpot(ServerPlayer p, EntityType<?> type) {
        RandomSource r = p.level().getRandom();
        for (int i = 0; i < 60; i++) {
            BlockPos b;
            if (i < 40) { // in front of the player, where the stream sees it appear
                double a = Math.toRadians(p.getYRot() + (r.nextDouble() - .5) * 110), far = 3 + r.nextDouble() * 4.5;
                b = BlockPos.containing(p.getX() - Math.sin(a) * far, p.getY() + r.nextInt(5) - 1, p.getZ() + Math.cos(a) * far);
            } else b = p.blockPosition().offset(r.nextInt(13) - 6, r.nextInt(5) - 1, r.nextInt(13) - 6);
            if (p.level().noCollision(type.getSpawnAABB(b.getX() + .5, b.getY(), b.getZ() + .5))
                    && !p.level().getBlockState(b.below()).isAir()) return b;
        }
        return p.blockPosition();
    }

    private static void toEnd(ServerPlayer p) {
        ServerLevel end = p.level().getServer().getLevel(Level.END);
        if (end == null) return;
        BlockPos at = ServerLevel.END_SPAWN_POINT;
        load(p, end, at.getX(), at.getZ(), () -> {
            EndPlatformFeature.createEndPlatform(end, at.below(), true);
            go(p, end, Vec3.atBottomCenterOf(at));
        });
    }

    private static void toSpawn(ServerPlayer p) {
        ServerLevel ow = p.level().getServer().overworld();
        BlockPos s = ow.getRespawnData().pos();
        toSurface(p, ow, s.getX(), s.getZ());
    }

    /** Gets the chunks there ready in the background first, so that the game does not hang while new land is made. */
    private static void load(ServerPlayer p, ServerLevel level, int x, int z, Runnable then) {
        ChunkPos c = new ChunkPos(x >> 4, z >> 4);
        Engine.Task trip = new Engine.Task() {
            int waited;
            @Override public boolean tick() {
                if (trips.peekFirst() != this) return true; // several teleports happen in the order they came
                if (!p.isAlive() || p.isRemoved()) { trips.remove(this); return false; }
                if (waited == 0) {
                    level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, c, 2);
                    p.level().sendParticles(ParticleTypes.PORTAL, p.getX(), p.getY() + 1, p.getZ(), 60, .4, .8, .4, .6);
                }
                if (waited++ < 200 && (waited < 6 || level.getChunkSource().getChunkNow(c.x, c.z) == null)) return true;
                trips.remove(this);
                then.run();
                return false;
            }
            @Override public void abort() { trips.remove(this); }
        };
        trips.add(trip);
        Engine.add(trip);
    }

    private static void toSurface(ServerPlayer p, ServerLevel level, int x, int z) { load(p, level, x, z, () -> land(p, level, x, z)); }

    private static void land(ServerPlayer p, ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4); // make sure the height is known
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (level.dimensionType().hasCeiling()) {
            // Nether: the "surface" is the bedrock roof, so look for a two-high gap underneath instead.
            y = 0;
            for (int c = 100; c > 32; c--) {
                BlockPos b = new BlockPos(x, c, z);
                if (level.getBlockState(b).isAir() && level.getBlockState(b.above()).isAir() && level.getBlockState(b.below()).isSolid()) { y = c; break; }
            }
        }
        if (level.dimensionType().hasCeiling() && y == 0) { // only rock or lava here: make a safe spot
            y = 32;
            level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.OBSIDIAN.defaultBlockState());
            for (int up = 0; up < 2; up++) level.setBlockAndUpdate(new BlockPos(x, y + up, z), Blocks.AIR.defaultBlockState());
        } else if (y <= level.getMinY()) { // nothing here (the void between End islands)
            y = 64;
            level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.OBSIDIAN.defaultBlockState());
        } else if (level.getFluidState(new BlockPos(x, y - 1, z)).is(FluidTags.LAVA)) level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.OBSIDIAN.defaultBlockState());
        go(p, level, new Vec3(x + .5, y, z + .5));
    }

    private static void go(ServerPlayer p, ServerLevel level, Vec3 to) {
        Jail.release();
        Glow.pillar(p.level(), p.position(), 1, 12, PURPLE, 1000);
        p.stopRiding();
        p.teleportTo(level, to.x, to.y, to.z, Set.of(), p.getYRot(), p.getXRot(), true);
        p.resetFallDistance();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + 1, to.z, 80, .3, .7, .3, .12);
        Glow.pillar(level, to, 1.6, 16, PURPLE, 1300);
        Glow.ring(level, to, 6, PURPLE, 1000);
        sound(p, SoundEvents.ENDERMAN_TELEPORT, 1, 1);
    }

    private static void godKit(ServerPlayer p) {
        wear(p, EquipmentSlot.HEAD, kit(p, Items.NETHERITE_HELMET, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.RESPIRATION, 3, Enchantments.AQUA_AFFINITY, 1));
        wear(p, EquipmentSlot.CHEST, kit(p, Items.NETHERITE_CHESTPLATE, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1));
        wear(p, EquipmentSlot.LEGS, kit(p, Items.NETHERITE_LEGGINGS, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.SWIFT_SNEAK, 3));
        wear(p, EquipmentSlot.FEET, kit(p, Items.NETHERITE_BOOTS, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.FEATHER_FALLING, 4, Enchantments.DEPTH_STRIDER, 3));
        List<ItemStack> items = List.of(
                kit(p, Items.NETHERITE_SWORD, Enchantments.SHARPNESS, 5, Enchantments.LOOTING, 3, Enchantments.FIRE_ASPECT, 2, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1),
                kit(p, Items.NETHERITE_PICKAXE, Enchantments.EFFICIENCY, 5, Enchantments.FORTUNE, 3, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1),
                kit(p, Items.NETHERITE_AXE, Enchantments.EFFICIENCY, 5, Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1),
                kit(p, Items.BOW, Enchantments.POWER, 5, Enchantments.FLAME, 1, Enchantments.INFINITY, 1, Enchantments.UNBREAKING, 3),
                kit(p, Items.NETHERITE_SPEAR, Enchantments.LUNGE, 3, Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1),
                new ItemStack(Items.GOLDEN_APPLE, 64), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 8), new ItemStack(Items.TOTEM_OF_UNDYING),
                new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.ENDER_EYE, 32), new ItemStack(Items.GOLDEN_CARROT, 64), new ItemStack(Items.ARROW, 1));
        for (ItemStack s : items) p.getInventory().placeItemBackInInventory(s);
        p.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 150, .6, 1, .6, .4);
        burst(p, 0xFFD24A, ParticleTypes.END_ROD);
        sound(p, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
    }

    private static void wear(ServerPlayer p, EquipmentSlot slot, ItemStack s) {
        ItemStack old = p.getItemBySlot(slot).copy();
        p.setItemSlot(slot, s);
        if (!old.isEmpty()) p.getInventory().placeItemBackInInventory(old);
    }

    @SuppressWarnings("unchecked")
    private static ItemStack kit(ServerPlayer p, Item item, Object... ench) {
        ItemStack s = new ItemStack(item);
        var reg = p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (int i = 0; i < ench.length; i += 2) s.enchant(reg.getOrThrow((ResourceKey<Enchantment>) ench[i]), (Integer) ench[i + 1]);
        return s;
    }

    private static String spin(ServerPlayer p, String user, String sound) {
        long now = p.level().getServer().getTickCount();
        int spinTicks = (int) (HudState.WHEEL_SPIN_MS / 50), total = spinTicks + (int) (HudState.WHEEL_HOLD_MS / 50);
        int wait = (int) Math.max(0, wheelBusyUntil - now); // several spins queue up one after another
        wheelBusyUntil = now + wait + total;
        Engine.after(wait, () -> {
            List<JsonObject> segs = new ArrayList<>();
            double sum = 0;
            for (JsonElement el : Engine.wheel()) {
                JsonObject o = el.getAsJsonObject();
                if (dbl(o, "chance", 1) > 0 && !"wheel".equals(str(o, "action", ""))) { segs.add(o); sum += dbl(o, "chance", 1); }
            }
            if (segs.isEmpty()) { HudState.feed("The wheel has no segments switched on"); return; }
            double roll = p.level().getRandom().nextDouble() * sum;
            int win = 0;
            while (win < segs.size() - 1 && (roll -= dbl(segs.get(win), "chance", 1)) >= 0) win++;
            List<WheelSegment> view = new ArrayList<>();
            for (JsonObject o : segs) {
                boolean good = bool(o, "good", false);
                double share = dbl(o, "chance", 1) / sum, fair = 1.0 / segs.size();
                String rarity = share >= fair * .75 ? "COMMON" : share >= fair * .35 ? "RARE" : "EPIC";
                String detail = (good ? "GOOD" : "BAD") + " \u00b7 " + rarity + " \u00b7 " + percent(share * 100);
                view.add(new WheelSegment(str(o, "label", "?"), detail, icon(o), good));
            }
            JsonObject won = segs.get(win);
            HudState.wheel = new HudState.Wheel(view, win, user, System.currentTimeMillis());
            Engine.playSound("wheel", sound);
            sound(p, SoundEvents.NOTE_BLOCK_BELL.value(), 1, 1);
            Engine.after(spinTicks, () -> {
                ServerPlayer live = p.level().getServer().getPlayerList().getPlayer(p.getUUID()); // may have respawned meanwhile
                if (live == null) return;
                boolean good = bool(won, "good", false);
                sound(live, good ? SoundEvents.PLAYER_LEVELUP : SoundEvents.WITHER_SPAWN, .8f, 1);
                burst(live, good ? GOOD : BAD, good ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.LARGE_SMOKE);
                HudState.feed(icon(won), user, "won " + str(won, "label", "?"), false);
                JsonObject params = won.has("params") ? won.getAsJsonObject("params") : new JsonObject();
                Engine.after((int) (HudState.WHEEL_HOLD_MS / 50) + 4, () -> Engine.add(() -> { // once the strip has gone, and not while the player is dead
                    ServerPlayer t = live.level().getServer().getPlayerList().getPlayer(live.getUUID());
                    if (t == null || !t.isAlive()) return true;
                    String action = str(won, "action", "");
                    if (perform(t, action, params, user, 1, "") != null && !WAITS.contains(action)) Engine.playSound(action, "");
                    return false;
                }));
            });
        });
        return "LUCKY WHEEL";
    }

    private static String percent(double p) { return (p < 10 ? String.format(java.util.Locale.ROOT, "%.1f", p).replace(".0", "") : Math.round(p)) + "%"; }

    static ItemStack icon(JsonObject seg) {
        JsonObject a = seg.has("params") ? seg.getAsJsonObject("params") : new JsonObject();
        String id = switch (str(seg, "action", "")) {
            case "mob" -> str(a, "mob", "creeper") + "_spawn_egg";
            case "give" -> str(a, "item", "chest").trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
            case "set_block" -> str(a, "block", "stone").trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
            case "nuke", "tnt_rain" -> "tnt";
            case "blackhole" -> "black_concrete";
            case "end" -> "end_stone";
            case "godkit" -> "netherite_chestplate";
            case "clear_inventory" -> "bucket";
            case "air_chunk" -> "feather";
            case "jail" -> "iron_bars";
            case "flashbang" -> "glowstone_dust";
            case "anvil_rain" -> "anvil";
            case "lightning" -> "lightning_rod";
            case "cobweb" -> "cobweb";
            case "half_heart" -> "redstone";
            case "heal" -> "golden_apple";
            case "bad_effect" -> "poisonous_potato";
            case "good_effect" -> "glistering_melon_slice";
            case "diamond_rain" -> "diamond";
            case "xp" -> "experience_bottle";
            case "random_tp" -> "ender_pearl";
            case "home" -> "red_bed";
            case "launch" -> "firework_rocket";
            case "night" -> "clock";
            case "tiny" -> "rabbit_foot";
            case "giant" -> "slime_block";
            case "extra_hearts" -> "enchanted_golden_apple";
            case "arrow_rain" -> "arrow";
            case "shuffle_inventory" -> "hopper";
            case "drop_inventory" -> "dropper";
            default -> "chest";
        };
        Identifier key = Identifier.tryParse(id);
        Item item = key == null ? Items.CHEST : BuiltInRegistries.ITEM.getOptional(key).orElse(Items.CHEST);
        return new ItemStack(item);
    }

    // ---- helpers ----

    static final int GOOD = 0x55FF88, BAD = 0xFF4A3D, PURPLE = 0xB06CFF, PINK = 0xFF7BAA;

    private interface Drop { Entity at(ServerLevel level, Vec3 pos); }

    /** @param mark colour of the rings that show where things will land, 0 for none */
    private static Engine.Task rain(ServerPlayer p, int amount, ParticleOptions trail, int mark, Drop drop) {
        return new Engine.Task() {
            final List<Entity> falling = new ArrayList<>();
            int left = amount, over;
            @Override public boolean tick() {
                if (!p.isAlive() || p.isRemoved()) return false;
                Vec3 ahead = Vec3.directionFromRotation(0, p.getYRot());
                for (int i = 0; i < 1 + amount / 60 && left > 0; i++, left--) {
                    Vec3 at = sky(p, around(p, 7).add(ahead.scale(2.5))); // a little more of it where the stream looks
                    Entity e = drop.at(p.level(), at);
                    if (e != null && falling.size() < 40) falling.add(e);
                    if (mark != 0 && i == 0) Glow.ring(p.level(), floor(p, at), 1.3, mark, 800);
                }
                falling.removeIf(e -> e.isRemoved() || e.onGround() || e.tickCount > 5 && e.getDeltaMovement().lengthSqr() < .01);
                for (Entity e : falling) p.level().sendParticles(trail, e.getX(), e.getY() + e.getBbHeight() + .1, e.getZ(), 1, .1, .1, .1, .01);
                return left > 0 || !falling.isEmpty() && over++ < 60;
            }
        };
    }

    /** Where something can start falling: high above the player, or right under the ceiling of a cave. */
    private static Vec3 sky(ServerPlayer p, Vec3 at) {
        ServerLevel level = p.level();
        if (level.canSeeSky(BlockPos.containing(p.getEyePosition()))) {
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(at.x), (int) Math.floor(at.z));
            return new Vec3(at.x, Math.max(at.y + 14, top + 3), at.z);
        }
        int free = free(level, at);
        if (free < 1) { at = p.position(); free = Math.max(1, free(level, at)); }
        return at.add(0, free, 0);
    }

    private static int free(ServerLevel level, Vec3 at) {
        BlockPos b = BlockPos.containing(at);
        int n = 0;
        while (n < 14 && level.getBlockState(b.above(n)).getCollisionShape(level, b.above(n)).isEmpty()) n++;
        return n - 1;
    }

    /** The ground at this place: down from there, or up when it is inside a hill. */
    private static Vec3 floor(ServerPlayer p, Vec3 at) {
        ServerLevel level = p.level();
        BlockPos.MutableBlockPos b = BlockPos.containing(at.x, Math.min(at.y, p.getY() + 14), at.z).mutable();
        for (int i = 0; i < 30 && level.getBlockState(b).getCollisionShape(level, b).isEmpty(); i++) b.move(0, -1, 0);
        for (int i = 0; i < 30 && !level.getBlockState(b).getCollisionShape(level, b).isEmpty(); i++) b.move(0, 1, 0);
        return new Vec3(at.x, b.getY(), at.z);
    }

    /** The same burst for everything that happens to the player: a column of light, a ring and a few particles. */
    private static void burst(ServerPlayer p, int rgb, ParticleOptions bits) {
        p.level().sendParticles(bits, p.getX(), p.getY() + 1, p.getZ(), 24, .6, .7, .6, .08);
        Glow.pillar(p.level(), p.position(), 1.5, 9, rgb, 1100);
        mark(p, rgb);
    }

    private static void mark(ServerPlayer p, int rgb) { Glow.ring(p.level(), p.position(), 5, rgb, 900); }

    static Vec3 around(ServerPlayer p, double r) {
        RandomSource rnd = p.level().getRandom();
        return p.position().add((rnd.nextDouble() * 2 - 1) * r, 0, (rnd.nextDouble() * 2 - 1) * r);
    }

    static void spawn(ServerLevel level, EntityType<?> type, Vec3 at) {
        Entity e = type.create(level, EntitySpawnReason.EVENT);
        if (e == null) return;
        e.snapTo(at.x, at.y, at.z);
        level.addFreshEntity(e);
    }

    static void sound(ServerPlayer p, SoundEvent s, float volume, float pitch) {
        if (Engine.gameSounds) p.level().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, volume, pitch);
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
