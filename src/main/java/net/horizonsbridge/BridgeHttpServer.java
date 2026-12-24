package net.horizonsbridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Small authenticated JSON API for the Discord bot.
 *
 *   GET  /api/status                   world, season and player snapshot
 *   GET  /api/events?after=N&wait=S    long-poll for events with id > N (after=-1: just return the latest id)
 *   POST /api/chat  {"author","message"}  show a Discord message in game chat
 */
final class BridgeHttpServer {
    private static final int MAX_BODY = 8 * 1024;

    private final MinecraftServer mc;
    private final EventLog events;
    private final String bootId;
    private final long startedAt;
    private final byte[] token;
    private HttpServer http;
    private ExecutorService pool;

    BridgeHttpServer(MinecraftServer mc, EventLog events, String bootId, long startedAt, String token) {
        this.mc = mc;
        this.events = events;
        this.bootId = bootId;
        this.startedAt = startedAt;
        this.token = token.getBytes(StandardCharsets.UTF_8);
    }

    void start(String bindAddress, int port) throws IOException {
        http = HttpServer.create(new InetSocketAddress(bindAddress, port), 16);
        AtomicInteger n = new AtomicInteger();
        pool = Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "HorizonsBridge-HTTP-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        http.setExecutor(pool);
        http.createContext("/api/", this::handle);
        http.start();
    }

    void stop() {
        if (http != null) http.stop(1);
        if (pool != null) pool.shutdownNow();
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            if (!authorized(ex)) {
                send(ex, 401, error("unauthorized"));
                return;
            }
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            switch (path) {
                case "/api/status" -> {
                    if (!method.equals("GET")) { send(ex, 405, error("method not allowed")); return; }
                    JsonObject status = mc.submit(() -> StatusBuilder.build(mc, bootId, startedAt))
                            .get(5, TimeUnit.SECONDS);
                    send(ex, 200, status);
                }
                case "/api/events" -> {
                    if (!method.equals("GET")) { send(ex, 405, error("method not allowed")); return; }
                    long after = queryLong(ex.getRequestURI(), "after", -1);
                    long wait = Math.min(Math.max(queryLong(ex.getRequestURI(), "wait", 25), 0), 30);
                    JsonObject out = new JsonObject();
                    out.addProperty("bootId", bootId);
                    JsonArray list = after < 0 ? new JsonArray() : events.after(after, wait * 1000);
                    out.addProperty("latest", events.lastId());
                    out.add("events", list);
                    send(ex, 200, out);
                }
                case "/api/chat" -> {
                    if (!method.equals("POST")) { send(ex, 405, error("method not allowed")); return; }
                    JsonObject body = JsonParser.parseString(readBody(ex)).getAsJsonObject();
                    String author = clean(body.has("author") ? body.get("author").getAsString() : "Discord", 32);
                    String message = clean(body.has("message") ? body.get("message").getAsString() : "", 1000);
                    if (message.isEmpty()) { send(ex, 400, error("empty message")); return; }
                    mc.execute(() -> HorizonsBridge.broadcastDiscordChat(mc, author, message));
                    JsonObject ok = new JsonObject();
                    ok.addProperty("ok", true);
                    send(ex, 200, ok);
                }
                default -> send(ex, 404, error("not found"));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            try {
                send(ex, 500, error(e.getClass().getSimpleName()));
            } catch (IOException ignored) {
            }
        }
    }

    private boolean authorized(HttpExchange ex) {
        String h = ex.getRequestHeaders().getFirst("Authorization");
        if (h == null || !h.startsWith("Bearer ")) return false;
        byte[] given = h.substring(7).trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(given, token);
    }

    /** Remove formatting codes and newlines so Discord text can't fake game messages. */
    private static String clean(String s, int max) {
        String out = s.replace('§', ' ').replaceAll("[\\r\\n\\t]+", " ").strip();
        return out.length() > max ? out.substring(0, max) + "…" : out;
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] data = in.readNBytes(MAX_BODY + 1);
            if (data.length > MAX_BODY) throw new IOException("body too large");
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    private static long queryLong(URI uri, String key, long def) {
        String q = uri.getRawQuery();
        if (q == null) return def;
        for (String part : q.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) {
                try {
                    return Long.parseLong(part.substring(eq + 1));
                } catch (NumberFormatException e) {
                    return def;
                }
            }
        }
        return def;
    }

    private static JsonObject error(String msg) {
        JsonObject o = new JsonObject();
        o.addProperty("error", msg);
        return o;
    }

    private static void send(HttpExchange ex, int code, JsonObject body) throws IOException {
        byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, data.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(data);
        }
    }
}
