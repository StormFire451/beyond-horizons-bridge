package net.horizonsbridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

/** Builds the /api/status snapshot. Must run on the server thread. */
final class StatusBuilder {
    private static final String[] MOON_PHASES = {
            "Full Moon", "Waning Gibbous", "Last Quarter", "Waning Crescent",
            "New Moon", "Waxing Crescent", "First Quarter", "Waxing Gibbous"
    };

    private StatusBuilder() {}

    static boolean seasonsLoaded() {
        return ModList.get().isLoaded("sereneseasons");
    }

    static JsonObject build(MinecraftServer server, String bootId, long startedAt) {
        JsonObject root = new JsonObject();
        root.addProperty("online", true);
        root.addProperty("bootId", bootId);
        root.addProperty("uptimeSeconds", (System.currentTimeMillis() - startedAt) / 1000);
        root.addProperty("version", server.getServerVersion());
        root.addProperty("motd", server.getMotd());
        root.addProperty("maxPlayers", server.getMaxPlayers());

        JsonArray players = new JsonArray();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            JsonObject po = new JsonObject();
            po.addProperty("name", p.getGameProfile().getName());
            po.addProperty("uuid", p.getUUID().toString());
            po.addProperty("dimension", p.level().dimension().location().toString());
            players.add(po);
        }
        root.addProperty("playerCount", players.size());
        root.add("players", players);

        ServerLevel overworld = server.overworld();
        root.add("world", world(overworld));
        root.add("season", season(overworld));
        return root;
    }

    static JsonObject world(ServerLevel level) {
        long dayTime = level.getDayTime();
        int t = (int) (dayTime % 24000L);
        int hour = (t / 1000 + 6) % 24;      // tick 0 is 06:00
        int minute = (t % 1000) * 60 / 1000;

        JsonObject w = new JsonObject();
        w.addProperty("day", dayTime / 24000L + 1);
        w.addProperty("timeTicks", t);
        w.addProperty("clock", String.format("%02d:%02d", hour, minute));
        w.addProperty("phase", phase(t));
        w.addProperty("isNight", t >= 13000 && t < 23000);
        int moon = level.getMoonPhase();
        w.addProperty("moonPhase", MOON_PHASES[Math.floorMod(moon, 8)]);
        w.addProperty("weather", level.isThundering() ? "Thunderstorm" : level.isRaining() ? "Rain" : "Clear");
        return w;
    }

    static JsonObject season(ServerLevel level) {
        if (seasonsLoaded()) {
            try {
                return SeasonCompat.describe(level);
            } catch (Throwable ignored) {
                // fall through
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("available", false);
        return o;
    }

    private static String phase(int t) {
        if (t < 1000) return "Sunrise";
        if (t < 6000) return "Morning";
        if (t < 11000) return "Afternoon";
        if (t < 13000) return "Sunset";
        if (t < 18000) return "Night";
        if (t < 23000) return "Late Night";
        return "Dawn";
    }
}
