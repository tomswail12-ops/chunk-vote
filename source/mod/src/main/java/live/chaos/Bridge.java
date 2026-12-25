package live.chaos;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Keeps a connection to the launcher open on this computer only, retrying for as long as the game runs. */
final class Bridge extends Thread implements WebSocket.Listener {
    private final Path config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final StringBuilder partial = new StringBuilder();
    private volatile WebSocket socket;
    private volatile CountDownLatch closed;
    private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);

    Bridge(Path config) {
        super("TikTokChaos-bridge");
        this.config = config;
        setDaemon(true);
    }

    @Override public void run() {
        while (true) {
            try {
                JsonObject c = JsonParser.parseString(Files.readString(config)).getAsJsonObject();
                closed = new CountDownLatch(1);
                partial.setLength(0);
                synchronized (this) { sending = CompletableFuture.completedFuture(null); } // a send stuck on the old connection must not hold up this one
                socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(3))
                        .buildAsync(URI.create("ws://127.0.0.1:" + c.get("port").getAsInt() + "/?token=" + c.get("token").getAsString()), this)
                        .get(5, TimeUnit.SECONDS);
                HudState.connected = true;
                Engine.LOG.info("Connected to the launcher");
                closed.await();
            } catch (Exception e) {
                Engine.LOG.debug("Launcher not reachable", e);
            }
            HudState.connected = false;
            socket = null;
            try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
        }
    }

    /** Called from the game and server threads. A socket takes one message at a time, so sends are chained. */
    synchronized void send(JsonObject o) {
        WebSocket s = socket;
        if (s == null || !HudState.connected) return;
        sending = sending.handle((ok, err) -> null).thenCompose(x -> s.sendText(o.toString(), true));
    }

    @Override public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        partial.append(data);
        if (last) {
            try { Engine.receive(JsonParser.parseString(partial.toString()).getAsJsonObject()); }
            catch (RuntimeException e) { Engine.LOG.warn("Unreadable message from launcher", e); }
            partial.setLength(0);
        }
        ws.request(1);
        return null;
    }

    @Override public CompletionStage<?> onClose(WebSocket ws, int code, String reason) { closed.countDown(); return null; }
    @Override public void onError(WebSocket ws, Throwable t) { closed.countDown(); }
}
