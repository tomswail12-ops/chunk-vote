package live.chaos;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;

import java.util.List;
import java.util.Locale;

public final class Hud {
    private static final int PANEL = 0xD0141218, GREEN = 0xFF55FF88, PURPLE = 0xFFB58CFF, LABEL = 0xFF9A7BC8, TEXT = 0xFFFFFFFF, DIM = 0xFFB8B8C8;
    private static final int GOLD = 0xFFE8B23A, GOLD_DARK = 0xFF8A5F14;
    private static final int CARD_W = 136, CARD_H = 38;
    private static int lastCard, lastSecond;
    private static long secondAt;

    private Hud() {}

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        long now = System.currentTimeMillis();
        int w = g.guiWidth(), h = g.guiHeight();
        flash(g, w, h, now); // under the boxes, so the stream still sees who threw it
        // There is no stronghold to point at outside the Overworld, and boss bars use that space.
        boolean film = HudState.cam != null; // only the countdown and the gifts
        if (!film && HudState.showStronghold && HudState.inOverworld) stronghold(g, mc.font, mc.player, delta.getGameTimeDeltaPartialTick(false), now);
        if (!film && HudState.showTimer && HudState.chunkEnabled) timer(g, mc.font, now);
        if (!film && HudState.showTimer && HudState.likesOn) likes(g, mc.font, now);
        if (HudState.showFeed) feed(g, mc.font, now);
        HudState.Wheel wheel = HudState.wheel;
        HudState.Title title = HudState.title;
        if (!film && wheel == null && title != null) title(g, mc.font, title, w, h, now);
        if (now < HudState.bannerUntil) banner(g, mc.font, w, h);
        if (wheel != null) wheel(g, mc, wheel, w, h, now);
    }

    /** Moves the origin to the top left corner of a bw x bh box, placed as set in the launcher and kept on screen. */
    private static void begin(GuiGraphics g, HudState.Spot s, int bw, int bh) {
        float sw = bw * s.scale(), sh = bh * s.scale(), w = g.guiWidth(), h = g.guiHeight();
        float x = Math.max(2, Math.min(w - sw - 2, w * s.x() - sw / 2)), y = Math.max(2, Math.min(h - sh - 2, h * s.y() - sh / 2));
        g.pose().pushMatrix();
        g.pose().translate(Math.round(x), Math.round(y));
        g.pose().scale(s.scale(), s.scale());
    }

    private static void text(GuiGraphics g, Font font, String s, float x, float y, float scale, int color) {
        Matrix3x2fStack m = g.pose();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(scale, scale);
        g.drawString(font, s, 0, 0, color);
        m.popMatrix();
    }

    private static void centred(GuiGraphics g, Font font, String s, float cx, float y, float scale, int color) {
        text(g, font, s, cx - font.width(s) * scale / 2, y, scale, color);
    }

    /** The look all boxes share: dark, with the corners taken off. */
    private static void panel(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + 1, color);
        g.fill(x, y + 1, x + w, y + h - 1, color);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
    }

    private static void icon(GuiGraphics g, ItemStack s, float x, float y, float scale) {
        if (s.isEmpty()) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.renderItem(s, 0, 0);
        g.pose().popMatrix();
    }

    private static int alpha(int rgb, float a) { return (int) (Math.max(0, Math.min(1, a)) * 255) << 24 | rgb & 0xFFFFFF; }

    /** Keeps the start of a text that is too long. */
    private static String fit(Font font, String s, int width) {
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, width - font.width("...")).stripTrailing() + "...";
    }

    private static void stronghold(GuiGraphics g, Font font, Player p, float partial, long now) {
        String metres = "Searching";
        float angle = 0;
        boolean known = HudState.hasStronghold;
        int color = PURPLE, vertical = 0;
        if (known) {
            var at = p.getPosition(partial);
            double dx = HudState.strongholdX + .5 - at.x, dz = HudState.strongholdZ + .5 - at.z;
            int down = (int) Math.round(at.y - HudState.strongholdY);
            int m = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
            boolean level = Math.abs(down) < 4;
            metres = String.format(Locale.ROOT, "%,d m", m) + (m > 64 || level ? "" : down > 0 ? "  " + down + " down" : "  " + -down + " up");
            angle = (float) Math.toDegrees(Math.atan2(-dx, dz)) - p.getViewYRot(partial); // Minecraft yaw: 0 = +Z, clockwise
            if (m < 12) color = GREEN;
            if (m < 6) { // right above, below or in it: a compass would only spin
                vertical = level ? 0 : down > 0 ? -1 : 1;
                metres = level ? "You are here!" : Math.abs(down) + (down > 0 ? " m down" : " m up");
                if (level) known = false;
            }
        }
        int bw = Math.max(104, 41 + (int) (font.width(metres) * 1.25f)), bh = 30;
        begin(g, HudState.strongholdSpot, bw, bh);
        panel(g, 0, 0, bw, bh, PANEL);
        panel(g, 4, 4, 22, 22, 0xFF2A2338);
        if (vertical != 0) {
            float bob = (float) Math.sin(now / 160.0) * 1.2f;
            arrow(g, 15, 14 + bob, vertical < 0 ? 180 : 0, color);
            g.fill(9, vertical < 0 ? 23 : 6, 21, vertical < 0 ? 24 : 7, color);
        } else if (known) arrow(g, 15, 15, angle, color);
        else centred(g, font, HudState.hasStronghold ? "\u2714" : "?", 15.5f, 9, 1.5f, color);
        text(g, font, "PORTAL ROOM", 32, 5, .75f, color == GREEN ? GREEN : LABEL);
        text(g, font, metres, 32, 14, 1.25f, TEXT);
        g.pose().popMatrix();
    }

    /** Points up at 0 degrees, i.e. straight ahead. */
    private static void arrow(GuiGraphics g, float cx, float cy, float degrees, int color) {
        Matrix3x2fStack m = g.pose();
        m.pushMatrix();
        m.translate(cx, cy);
        m.rotate((float) Math.toRadians(degrees));
        m.scale(.25f, .25f); // drawn four times larger, so the slanted edges are smooth
        for (int i = 0; i < 28; i++) g.fill(-i, -34 + i, i + 1, -33 + i, color);
        g.fill(-10, -6, 11, 32, color);
        for (int i = 0; i < 28; i++) g.fill(0, -34 + i, i + 1, -33 + i, 0x30000000); // the right half is a little darker, like a compass needle
        g.fill(0, -6, 11, 32, 0x30000000);
        m.popMatrix();
    }

    private static void timer(GuiGraphics g, Font font, long now) {
        boolean any = !HudState.chunkBlock.isEmpty(), off = !HudState.connected;
        String name = any ? fit(font, HudState.chunkBlock, 130) : "Type a block!";
        String by = off ? "Chunk Vote app is not connected" : any ? fit(font, "by " + HudState.chunkBy, 150) : "in the chat";
        int left = HudState.chunkSecondsLeft, x = any && !HudState.chunkIcon.isEmpty() ? 25 : 7;
        String secs = left + "s";
        int side = (int) (font.width(left >= 100 ? "000s" : "00s") * 1.5f) + 12;
        int bw = Math.max(96, x + Math.max((int) (font.width(name) * 1.1f), (int) (font.width(by) * .85f)) + side), bh = 27;
        // The last seconds are easy to see: warmer, and a small jump every second.
        boolean soon = any && left <= 5;
        int accent = soon ? 0xFFFF7A45 : PURPLE;
        begin(g, HudState.timerSpot, bw, bh);
        panel(g, 0, 0, bw, bh, PANEL);
        if (x > 7) icon(g, HudState.chunkIcon, 5, 4.5f, 1);
        text(g, font, name, x, 4, 1.1f, TEXT);
        text(g, font, by, x, 15, .85f, off ? 0xFFFF8A7A : DIM);
        if (left != lastSecond) { lastSecond = left; secondAt = now; }
        float scale = 1.5f + (soon ? .4f * Math.max(0, 1 - (now - secondAt) / 220f) : 0);
        centred(g, font, secs, bw - side / 2f, 11 - 4 * scale + 1, scale, soon ? accent : TEXT);
        g.fill(1, bh - 3, bw - 1, bh - 1, 0xFF2A2338);
        g.fill(1, bh - 3, 1 + Math.round((bw - 2) * Math.max(0, Math.min(1, HudState.chunkPart))), bh - 1, accent);
        g.pose().popMatrix();
    }

    private static int lastLikes;
    private static long likedAt;

    private static void likes(GuiGraphics g, Font font, long now) {
        int have = HudState.likeHave, need = HudState.likeNeed;
        boolean off = !HudState.connected, peaceful = HudState.likePeaceful;
        String name = "Next " + fit(font, HudState.likeMob, 110), count = have + "/" + need;
        String by = off ? "Chunk Vote app is not connected" : peaceful ? "The world is on Peaceful" : HudState.likeWaiting > 0 ? HudState.likeWaiting + " more on the way" : HudState.likesPaused ? "Likes are paused" : "Tap to like!";
        int x = HudState.likeIcon.isEmpty() ? 7 : 25, side = (int) (font.width(need + "/" + need) * 1.4f) + 12, bh = 27;
        int bw = Math.max(96, x + Math.max((int) (font.width(name) * 1.1f), (int) (font.width(by) * .85f)) + side);
        begin(g, HudState.timerSpot, bw, bh);
        panel(g, 0, 0, bw, bh, PANEL);
        if (x > 7) icon(g, HudState.likeIcon, 5, 4.5f, 1);
        text(g, font, name, x, 4, 1.1f, TEXT);
        text(g, font, by, x, 15, .85f, off || peaceful ? 0xFFFF8A7A : DIM);
        if (have != lastLikes) { lastLikes = have; likedAt = now; }
        float scale = 1.4f + .3f * Math.max(0, 1 - (now - likedAt) / 220f);
        centred(g, font, count, bw - side / 2f, 11 - 4 * scale + 1, scale, TEXT);
        g.fill(1, bh - 3, bw - 1, bh - 1, 0xFF2A2338);
        g.fill(1, bh - 3, 1 + Math.round((bw - 2) * Math.max(0, Math.min(1, have / (float) need))), bh - 1, 0xFFFF5C8A);
        g.pose().popMatrix();
    }

    private static void feed(GuiGraphics g, Font font, long now) {
        List<HudState.Feed> all = HudState.feedSnapshot();
        int bw = 300, bh = 4 * 16;
        begin(g, HudState.feedSpot, bw, bh);
        int y = bh - 15;
        for (int i = all.size() - 1; i >= 0; i--) { // newest at the bottom
            HudState.Feed f = all.get(i);
            long age = now - f.at();
            float a = Math.min(1, Math.min(age / 150f, (5000 - age) / 400f));
            if (a < .05f) continue;
            float scale = f.small() ? .8f : 1.1f, slide = (1 - Math.min(1, age / 180f)) * 8;
            int high = f.small() ? 11 : 15, pic = f.icon().isEmpty() ? 0 : f.small() ? 11 : 15;
            String user = f.user().isEmpty() ? "" : fit(font, f.user(), 90) + "  ";
            String what = fit(font, f.text(), (int) ((bw - pic - 12) / scale) - font.width(user));
            float wide = (font.width(user) + font.width(what)) * scale + pic + 10, x = (bw - wide) / 2, ty = y + (high - 8 * scale) / 2 + .5f;
            g.pose().pushMatrix();
            g.pose().translate(x, slide);
            panel(g, 0, y, Math.round(wide), high, alpha(0x141218, a * .78f));
            if (pic > 0 && a > .5f) icon(g, f.icon(), 3, y + (high - 16 * (pic - 3) / 16f) / 2, (pic - 3) / 16f);
            text(g, font, user, 4 + pic, ty, scale, alpha(0xFFD27A, a));
            text(g, font, what, 4 + pic + font.width(user) * scale, ty, scale, alpha(f.small() ? DIM : TEXT, a));
            g.pose().popMatrix();
            y -= high + 1;
        }
        g.pose().popMatrix();
    }

    /** What the chunk just became, big enough to read on a phone. */
    private static void title(GuiGraphics g, Font font, HudState.Title t, int w, int h, long now) {
        long age = now - t.at();
        if (age > HudState.TITLE_MS) { HudState.title = null; return; }
        float in = Math.min(1, age / 260f), back = in - 1, pop = 1 + 2.7f * back * back * back + 1.7f * back * back; // shoots a little past its size
        float a = Math.min(1, (HudState.TITLE_MS - age) / 300f);
        if (a < .05f || pop < .05f) return;
        int pic = t.icon().isEmpty() ? 0 : 38;
        float big = Math.min(2.2f, (w * .62f - pic - 16) / font.width(t.text()));
        float wide = Math.max(font.width(t.text()) * big, font.width(t.by()) * 1.1f) + pic + 18;
        int bh = 40, half = Math.round(wide / 2);
        Matrix3x2fStack m = g.pose();
        m.pushMatrix();
        m.translate(w / 2f, h * .345f - (1 - a) * 6);
        m.scale(pop, pop);
        panel(g, -half, -bh / 2, half * 2, bh, alpha(0x141218, a * .85f));
        float line = Math.min(1, age / 700f);
        g.fill(-half + 1, bh / 2 - 3, -half + 1 + Math.round((half * 2 - 2) * line), bh / 2 - 1, alpha(t.rgb(), a));
        if (pic > 0 && a > .5f) icon(g, t.icon(), -half + 6, -17, 2);
        float cx = pic / 2f;
        centred(g, font, t.text(), cx, -8 * big / 2 - 4, big, alpha(TEXT, a));
        centred(g, font, t.by(), cx, 7, 1.1f, alpha(Glow.light(t.rgb(), .45f), a));
        m.popMatrix();
    }

    private static void banner(GuiGraphics g, Font font, int w, int h) {
        String s = HudState.banner;
        float scale = 1.75f, half = font.width(s) * scale / 2 + 9;
        int y = Math.round(h * (HudState.cam == null ? .53f : .84f));
        panel(g, Math.round(w / 2f - half), y - 5, Math.round(half * 2), 24, 0xB8180A0C);
        g.fill(Math.round(w / 2f - half) + 1, y + 17, Math.round(w / 2f + half) - 1, y + 18, 0xFFFF4A3D);
        centred(g, font, s, w / 2f, y, scale, 0xFFFF6A5C);
    }

    /** A strip of cards sliding past a gold frame, slowing down until the winner sits in it. */
    private static void wheel(GuiGraphics g, Minecraft mc, HudState.Wheel wh, int w, int h, long now) {
        long age = now - wh.startedAt();
        if (age > HudState.WHEEL_SPIN_MS + HudState.WHEEL_HOLD_MS) { HudState.wheel = null; return; }
        List<HudState.WheelSegment> seg = wh.segments();
        Font font = mc.font;
        int n = seg.size(), stop = n * (int) Math.ceil(36.0 / n) + wh.winner();
        double t = Math.min(1, age / (double) HudState.WHEEL_SPIN_MS), pos = stop * (1 - Math.pow(1 - t, 3.4));
        boolean done = t >= 1;
        int cx = w / 2, y = (int) (h * .42f) - CARD_H / 2;

        // Opens and closes like a shutter.
        float open = Math.min(1, Math.min(age / 220f, (HudState.WHEEL_SPIN_MS + HudState.WHEEL_HOLD_MS - age) / 220f));
        open = Math.max(.02f, 1 - (1 - open) * (1 - open));
        g.pose().pushMatrix();
        g.pose().translate(0, h * .42f);
        g.pose().scale(1, open);
        g.pose().translate(0, -h * .42f);
        HudState.WheelSegment won = seg.get(wh.winner());
        int prize = won.good() ? 0x55FF88 : 0xFF5A4A;
        if (done) { // light behind the winner
            float glow = .5f + .5f * (float) Math.sin((age - HudState.WHEEL_SPIN_MS) / 1000.0 * Math.PI * 2);
            g.fillGradient(0, y - 40, w, y, prize, alpha(prize, .25f + .2f * glow));
            g.fillGradient(0, y + CARD_H, w, y + CARD_H + 40, alpha(prize, .25f + .2f * glow), prize);
        }
        g.fill(0, y - 1, w, y + CARD_H + 1, 0xFF17181B);
        g.fill(0, y, w, y + CARD_H, 0xF0303237);
        g.fill(0, y, w, y + 1, 0xFF5A5D64);
        g.fill(0, y + CARD_H - 1, w, y + CARD_H, 0xFF1E1F23);
        int around = w / 2 / CARD_W + 2, first = (int) Math.floor(pos);
        for (int i = first - around; i <= first + around; i++) {
            int x = (int) Math.round(cx + (i - pos) * CARD_W);
            g.fill(x - CARD_W / 2, y, x - CARD_W / 2 + 1, y + CARD_H, 0xFF1E1F23);
            card(g, font, seg.get(Math.floorMod(i, n)), x, y, false);
        }
        for (int i = 0; i < 16; i++) { // the sides fade into the dark
            int dark = (15 - i) * 13 << 24;
            g.fill(i * 7, y, i * 7 + 7, y + CARD_H, dark);
            g.fill(w - i * 7 - 7, y, w - i * 7, y + CARD_H, dark);
        }

        // The frame stays still. Its card is drawn again on top, so the text inside is never cut off.
        int fw = CARD_W / 2 + 4, card = (int) Math.round(pos);
        int edge = done ? 0xFF000000 | Glow.light(prize, .15f) : GOLD;
        g.fill(cx - fw - 1, y - 6, cx + fw + 1, y + CARD_H + 6, 0xFF17181B);
        g.fill(cx - fw, y - 5, cx + fw, y + CARD_H + 5, GOLD_DARK);
        g.fill(cx - fw + 1, y - 4, cx + fw - 1, y + CARD_H + 4, edge);
        g.fill(cx - fw + 3, y - 2, cx + fw - 3, y + CARD_H + 2, 0xFF1A1B20);
        for (int sx : new int[]{-1, 1}) for (int sy : new int[]{0, 1}) {
            int x = cx + sx * (fw - 6), yy = sy == 0 ? y + 1 : y + CARD_H - 4;
            g.fill(x - 1, yy, x + 2, yy + 3, GOLD);
        }
        card(g, font, seg.get(Math.floorMod(card, n)), cx, y, true);
        for (int i = 0; i < 8; i++) g.fill(cx - 8 + i, y - 11 + i, cx + 8 - i, y - 10 + i, GOLD);
        g.fill(cx - 3, y - 17, cx + 3, y - 11, GOLD);

        String under = done ? won.good() ? "Lucky!" : "Uh oh..." : fit(font, wh.user(), 160) + " spun the wheel";
        int hw = (int) (font.width(under) * .65f) + 7;
        panel(g, cx - hw, y + CARD_H + 10, hw * 2, 16, 0xD0141218);
        centred(g, font, under, cx, y + CARD_H + 13, 1.25f, done ? 0xFF000000 | prize : TEXT);
        g.pose().popMatrix();
        if (card != lastCard && !done) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 1.4f, .5f));
        lastCard = card;
    }

    private static void card(GuiGraphics g, Font font, HudState.WheelSegment s, int cx, int y, boolean front) {
        float room = CARD_W - 40, wide = font.width(s.label()), scale = Math.min(front ? 1.4f : 1.2f, room / Math.max(1, wide));
        float tx = cx + 11, ty = y + 9 + (1.4f - scale) * 4;
        Matrix3x2fStack m = g.pose();
        m.pushMatrix();
        m.translate(cx - CARD_W / 2f + 7, y + 9);
        m.scale(1.25f, 1.25f);
        g.renderItem(s.icon(), 0, 0);
        m.popMatrix();
        centred(g, font, s.label(), tx, ty, scale, front ? TEXT : 0xFFC8CACF);
        centred(g, font, s.detail(), tx, y + 24, .7f, s.good() ? 0xFF7FDB8A : 0xFFE58A8A);
    }

    /** One flash: white at once, then the eyes slowly get used to it again. It never goes dark and white in turns. */
    private static void flash(GuiGraphics g, int w, int h, long now) {
        long after = 1200;
        if (now >= HudState.flashEnd + after) return;
        float t = Math.max(0, (now - HudState.flashEnd) / (float) after), a = (1 - t) * (1 - t);
        g.fill(0, 0, w, h, alpha(t < .3f ? 0xFFFFFF : 0xFFF6E0, a));
    }
}
