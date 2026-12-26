package live.chaos;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Everything is lit, also caves and the night. Switched in the launcher or with a key in the game. */
public final class Fullbright {
    public static volatile boolean on;
    private static Boolean wanted;
    private static boolean drawn;
    private static KeyMapping key;

    private Fullbright() {}

    static void register() {
        key = KeyBindingHelper.registerKeyBinding(new KeyMapping("Fullbright (Chunk Vote)", InputConstants.Type.KEYSYM, InputConstants.KEY_B, KeyMapping.Category.MISC));
    }

    static void tick(Minecraft mc) {
        while (key.consumeClick()) {
            on = !on;
            if (mc.player != null) mc.player.displayClientMessage(Component.literal(on ? "Fullbright on" : "Fullbright off"), true);
        }
        if (mc.level == null) return;
        if (drawn != on) { // BadOptimizations only lets the light be drawn again when something changes that it knows of
            drawn = on;
            mc.gameRenderer.lightTexture().updateLightTexture = true;
        }
        if (on) mc.gui.vignetteBrightness = 0; // no dark edges
    }

    /** The launcher sends all settings every time one changes: only a new choice there beats the key. */
    static void config(boolean want) {
        if (wanted == null || wanted != want) on = want;
        wanted = want;
    }
}
