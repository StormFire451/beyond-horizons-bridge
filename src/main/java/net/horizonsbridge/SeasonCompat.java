package net.horizonsbridge;

import com.google.gson.JsonObject;
import net.minecraft.world.level.Level;
import sereneseasons.api.season.ISeasonState;
import sereneseasons.api.season.Season;
import sereneseasons.api.season.SeasonHelper;

/**
 * The only class that touches Serene Seasons. It is loaded only after
 * checking the mod is present, so the bridge still works without it.
 */
final class SeasonCompat {
    private SeasonCompat() {}

    static String subSeasonKey(Level level) {
        return SeasonHelper.getSeasonState(level).getSubSeason().name();
    }

    static JsonObject describe(Level level) {
        ISeasonState s = SeasonHelper.getSeasonState(level);
        Season.SubSeason sub = s.getSubSeason();
        Season.SubSeason[] all = Season.SubSeason.VALUES;

        int dayTicks = Math.max(1, s.getDayDuration());
        int subTicks = Math.max(1, s.getSubSeasonDuration());
        int seasonTicks = Math.max(1, s.getSeasonDuration());
        int cycleTicks = s.getSeasonCycleTicks();

        int ticksLeftInSub = subTicks - (cycleTicks % subTicks);
        int ticksLeftInSeason = seasonTicks - (cycleTicks % seasonTicks);

        Season.SubSeason nextSub = all[(sub.ordinal() + 1) % all.length];
        Season nextSeason = Season.values()[(s.getSeason().ordinal() + 1) % Season.values().length];

        JsonObject o = new JsonObject();
        o.addProperty("available", true);
        o.addProperty("season", pretty(s.getSeason().name()));
        o.addProperty("subSeason", pretty(sub.name()));
        o.addProperty("subSeasonKey", sub.name());
        o.addProperty("dayOfSeason", (cycleTicks % seasonTicks) / dayTicks + 1);
        o.addProperty("daysPerSeason", seasonTicks / dayTicks);
        o.addProperty("daysPerSubSeason", subTicks / dayTicks);
        o.addProperty("daysUntilNextSubSeason", ceilDiv(ticksLeftInSub, dayTicks));
        o.addProperty("daysUntilNextSeason", ceilDiv(ticksLeftInSeason, dayTicks));
        o.addProperty("nextSubSeason", pretty(nextSub.name()));
        o.addProperty("nextSeason", pretty(nextSeason.name()));
        return o;
    }

    private static int ceilDiv(int a, int b) {
        return (a + b - 1) / b;
    }

    /** EARLY_SPRING -> Early Spring */
    static String pretty(String enumName) {
        StringBuilder sb = new StringBuilder();
        for (String part : enumName.toLowerCase().split("_")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }
}
