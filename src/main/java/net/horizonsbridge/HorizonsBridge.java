package net.horizonsbridge;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;

@Mod(HorizonsBridge.MOD_ID)
public final class HorizonsBridge {
    public static final String MOD_ID = "horizonsbridge";
    private static final Logger LOG = LogUtils.getLogger();
    private static final int SEASON_CHECK_TICKS = 100;

    private final EventLog events = new EventLog();
    private BridgeHttpServer http;
    private String lastSubSeason;
    private int tickCounter;

    public HorizonsBridge(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, BridgeConfig.SPEC);
        NeoForge.EVENT_BUS.register(this);
    }

    private boolean active() {
        return http != null;
    }

    // ---- lifecycle -------------------------------------------------------

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent e) {
        MinecraftServer server = e.getServer();
        if (!server.isDedicatedServer() && !BridgeConfig.ENABLE_ON_INTEGRATED_SERVER.get()) {
            return;
        }

        String token = BridgeConfig.TOKEN.get().trim();
        if (token.isEmpty()) {
            byte[] b = new byte[24];
            new SecureRandom().nextBytes(b);
            token = HexFormat.of().formatHex(b);
            BridgeConfig.TOKEN.set(token);
            BridgeConfig.TOKEN.save();
            LOG.warn("[HorizonsBridge] Generated a new API token in config/horizonsbridge-common.toml. "
                    + "Copy it into the bot's MC_BRIDGE_TOKEN setting.");
        }

        String bootId = UUID.randomUUID().toString();
        BridgeHttpServer h = new BridgeHttpServer(server, events, bootId, System.currentTimeMillis(), token);
        try {
            h.start(BridgeConfig.BIND_ADDRESS.get(), BridgeConfig.PORT.get());
        } catch (Exception ex) {
            LOG.error("[HorizonsBridge] Could not start the bridge API on {}:{}",
                    BridgeConfig.BIND_ADDRESS.get(), BridgeConfig.PORT.get(), ex);
            return;
        }
        http = h;
        LOG.info("[HorizonsBridge] Bridge API listening on {}:{}", BridgeConfig.BIND_ADDRESS.get(), BridgeConfig.PORT.get());

        lastSubSeason = currentSubSeason(server);

        JsonObject d = new JsonObject();
        d.addProperty("bootId", bootId);
        d.addProperty("version", server.getServerVersion());
        events.add("server_started", d);
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent e) {
        if (!active()) return;
        events.add("server_stopping", new JsonObject());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) {
        if (!active()) return;
        events.wakeAll();
        http.stop();
        http = null;
    }

    // ---- players and chat ------------------------------------------------

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!active() || !(e.getEntity() instanceof ServerPlayer p)) return;
        events.add("join", playerData(p));
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (!active() || !(e.getEntity() instanceof ServerPlayer p)) return;
        JsonObject d = playerData(p);
        // The leaving player is still in the list while this event fires.
        d.addProperty("playerCount", Math.max(0, p.server.getPlayerCount() - 1));
        events.add("leave", d);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onChat(ServerChatEvent e) {
        if (!active()) return;
        JsonObject d = playerData(e.getPlayer());
        d.addProperty("message", e.getRawText());
        events.add("chat", d);
    }

    private static JsonObject playerData(ServerPlayer p) {
        JsonObject d = new JsonObject();
        d.addProperty("name", p.getGameProfile().getName());
        d.addProperty("uuid", p.getUUID().toString());
        d.addProperty("playerCount", p.server.getPlayerCount());
        d.addProperty("maxPlayers", p.server.getMaxPlayers());
        return d;
    }

    /** Called on the server thread by the HTTP API. */
    static void broadcastDiscordChat(MinecraftServer server, String author, String message) {
        Component line = Component.literal("[Discord] ").withStyle(ChatFormatting.BLUE)
                .append(Component.literal(author).withStyle(ChatFormatting.AQUA))
                .append(Component.literal(": " + message).withStyle(ChatFormatting.WHITE));
        server.getPlayerList().broadcastSystemMessage(line, false);
    }

    // ---- seasons ---------------------------------------------------------

    @SubscribeEvent
    public void onTick(ServerTickEvent.Post e) {
        if (!active() || ++tickCounter < SEASON_CHECK_TICKS) return;
        tickCounter = 0;

        MinecraftServer server = e.getServer();
        String now = currentSubSeason(server);
        if (now == null || now.equals(lastSubSeason)) return;

        String previous = lastSubSeason;
        lastSubSeason = now;
        if (previous == null) return;

        JsonObject season = StatusBuilder.season(server.overworld());
        boolean newSeason = !seasonOf(previous).equals(seasonOf(now));
        season.addProperty("newSeason", newSeason);
        events.add("season_change", season);

        if (BridgeConfig.ANNOUNCE_SEASONS_IN_GAME.get()) {
            String name = SeasonCompat.pretty(now);
            String text = newSeason ? seasonOf(now) + " has arrived!" : name + " has begun.";
            Component line = Component.literal("[Seasons] ").withStyle(colorFor(now))
                    .append(Component.literal(text).withStyle(ChatFormatting.WHITE));
            server.getPlayerList().broadcastSystemMessage(line, false);
        }
    }

    private static String currentSubSeason(MinecraftServer server) {
        if (!StatusBuilder.seasonsLoaded()) return null;
        try {
            return SeasonCompat.subSeasonKey(server.overworld());
        } catch (Throwable t) {
            return null;
        }
    }

    /** MID_SPRING -> Spring */
    private static String seasonOf(String subSeasonKey) {
        String s = subSeasonKey.substring(subSeasonKey.indexOf('_') + 1);
        return SeasonCompat.pretty(s);
    }

    private static ChatFormatting colorFor(String subSeasonKey) {
        return switch (seasonOf(subSeasonKey)) {
            case "Spring" -> ChatFormatting.GREEN;
            case "Summer" -> ChatFormatting.YELLOW;
            case "Autumn" -> ChatFormatting.GOLD;
            default -> ChatFormatting.AQUA;
        };
    }
}
