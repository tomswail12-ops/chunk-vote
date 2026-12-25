package live.chaos;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Turns what somebody typed in chat ("Diamond Block", "!block tnt", "gold") into a block. */
public final class BlockNames {
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("grass", "grass_block"), Map.entry("wood", "oak_planks"), Map.entry("planks", "oak_planks"),
            Map.entry("log", "oak_log"), Map.entry("leaves", "oak_leaves"), Map.entry("wool", "white_wool"),
            Map.entry("concrete", "white_concrete"), Map.entry("brick", "bricks"), Map.entry("web", "cobweb"),
            Map.entry("slime", "slime_block"), Map.entry("honey", "honey_block"), Map.entry("cobble", "cobblestone"),
            Map.entry("workbench", "crafting_table"), Map.entry("quartz", "quartz_block"), Map.entry("snow", "snow_block"),
            Map.entry("lapis", "lapis_block"), Map.entry("redstone", "redstone_block"), Map.entry("coal", "coal_block"),
            Map.entry("mud", "mud"), Map.entry("magma", "magma_block"), Map.entry("bookshelves", "bookshelf"),
            Map.entry("nether", "netherrack"), Map.entry("amethyst", "amethyst_block"), Map.entry("copper", "copper_block"));

    private BlockNames() {}

    public static Optional<Block> parse(String raw, boolean anywhere) {
        String s = raw.toLowerCase(Locale.ROOT).trim();
        if (s.startsWith("!block")) s = s.substring(6);
        else if (s.startsWith("!")) s = s.substring(1);
        s = s.replace("minecraft:", "").replaceAll("[^a-z0-9_ ]", " ").trim().replaceAll("\\s+", " ");
        if (s.isEmpty() || s.length() > 150) return Optional.empty();
        Optional<Block> whole = lookup(s.replace(' ', '_'));
        if (whole.isPresent() || !anywhere) return whole;
        String[] w = s.split(" ");
        for (int len = Math.min(4, w.length); len >= 1; len--)
            for (int i = 0; i + len <= w.length; i++) {
                Optional<Block> b = lookup(String.join("_", java.util.Arrays.copyOfRange(w, i, i + len)));
                if (b.isPresent()) return b;
            }
        return Optional.empty();
    }

    private static Optional<Block> lookup(String id) {
        String alias = ALIASES.get(id);
        if (alias != null) return exact(alias);
        String single = id.length() > 3 && id.endsWith("s") ? id.substring(0, id.length() - 1) : id;
        for (String c : new String[]{id, id + "_block", single, single + "_block", id + "_planks"}) {
            Optional<Block> b = exact(ALIASES.getOrDefault(c, c));
            if (b.isPresent()) return b;
        }
        return Optional.empty();
    }

    public static Optional<Block> exact(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(key);
    }

    public static String id(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    public static String pretty(Block b) {
        return id(b).replace('_', ' ');
    }

    /** "Diamond Block", for the screen. */
    public static String title(Block b) {
        StringBuilder t = new StringBuilder(pretty(b));
        for (int i = 0; i < t.length(); i++) if (i == 0 || t.charAt(i - 1) == ' ') t.setCharAt(i, Character.toUpperCase(t.charAt(i)));
        return t.toString();
    }

    /** Empty when there is nothing to show. */
    public static ItemStack icon(Block b) {
        return new ItemStack(b == Blocks.WATER ? Items.WATER_BUCKET : b == Blocks.LAVA ? Items.LAVA_BUCKET : b.asItem());
    }
}
