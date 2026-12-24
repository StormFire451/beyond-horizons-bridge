package net.horizonsbridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayDeque;

/**
 * Bounded, numbered list of recent events. The bot long-polls it with
 * "give me everything after id N", so nothing is lost between polls.
 */
public final class EventLog {
    private static final int CAPACITY = 500;

    private final ArrayDeque<JsonObject> events = new ArrayDeque<>();
    private long lastId = 0;

    public synchronized void add(String type, JsonObject data) {
        JsonObject e = data == null ? new JsonObject() : data.deepCopy();
        e.addProperty("id", ++lastId);
        e.addProperty("type", type);
        e.addProperty("time", System.currentTimeMillis());
        events.addLast(e);
        while (events.size() > CAPACITY) events.removeFirst();
        notifyAll();
    }

    public synchronized long lastId() {
        return lastId;
    }

    /** Events with id > after; waits up to waitMillis for at least one to arrive. */
    public synchronized JsonArray after(long after, long waitMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + waitMillis;
        while (lastId <= after) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) break;
            wait(left);
        }
        JsonArray out = new JsonArray();
        for (JsonObject e : events) {
            if (e.get("id").getAsLong() > after) out.add(e);
        }
        return out;
    }

    /** Wake any waiting long-polls (used on shutdown). */
    public synchronized void wakeAll() {
        notifyAll();
    }
}
