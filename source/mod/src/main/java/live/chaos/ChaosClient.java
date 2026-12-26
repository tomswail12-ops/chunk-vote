package live.chaos;

import com.google.gson.JsonObject;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class ChaosClient implements ClientModInitializer {
    private final NukeCam nukeCam = new NukeCam();
    private static final int MOST_TNT = 200;
    private int ticks;

    @Override public void onInitializeClient() {
        Bridge bridge = new Bridge(FabricLoader.getInstance().getConfigDir().resolve("tiktokchaos.json"));
        Fullbright.register();
        bridge.start();
        Engine.toLauncher = bridge::send;

        ServerTickEvents.END_SERVER_TICK.register(server -> Engine.tick(server, Minecraft.getInstance().getUser().getProfileId()));
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> { if (e.getTags().contains(DisplayCube.TAG)) Engine.add(() -> { e.discard(); return false; }); });
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> Likes.loaded(e));
        // A chunk of TNT that goes off would light tens of thousands at once and freeze the game for minutes. The rest just disappears.
        List<PrimedTnt> lit = new ArrayList<>();
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (!(e instanceof PrimedTnt tnt)) return;
            lit.removeIf(Entity::isRemoved);
            if (lit.size() < MOST_TNT) lit.add(tnt);
            else Engine.add(() -> { e.discard(); return false; });
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Engine.stop());
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(Glow::render);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("tiktokchaos", "hud"), Hud::render);
        for (Identifier id : List.of(VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.STATUS_EFFECTS))
            HudElementRegistry.replaceElement(id, normal -> (g, time) -> { if (HudState.cam == null) normal.render(g, time); });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean single = mc.getSingleplayerServer() != null;
            HudState.loading = mc.screen instanceof LevelLoadingScreen;
            Fullbright.tick(mc);
            nukeCam.tick(mc);
            Fx.tick(mc);
            if (!single) Engine.tickWithoutWorld();
            LocalPlayer p = mc.player;
            if (single && p != null && p.isAlive() && !p.isCreative() && !p.isSpectator() && !mc.isPaused()) for (HudState.Hole hole : HudState.holes.values()) {
                if (hole.dimension() != p.level().dimension() || hole.end() > 0) continue;
                Vec3 d = hole.at().subtract(p.position().add(0, .9, 0));
                double dist = d.length();
                if (dist > .5 && dist < hole.range()) p.setDeltaMovement(p.getDeltaMovement().add(d.scale(BlackHole.strength(dist, hole.range()) / dist)));
            }
            if (ticks++ % 20 != 0) return;
            JsonObject o = new JsonObject();
            o.addProperty("type", "status");
            o.addProperty("inWorld", mc.level != null && single);
            o.addProperty("multiplayer", mc.level != null && !single);
            o.addProperty("paused", mc.isPaused());
            bridge.send(o);
        });
    }
}
