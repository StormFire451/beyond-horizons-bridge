package net.horizonsbridge;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/horizonsbridge-common.toml */
public final class BridgeConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.ConfigValue<String> BIND_ADDRESS;
    public static final ModConfigSpec.IntValue PORT;
    public static final ModConfigSpec.ConfigValue<String> TOKEN;
    public static final ModConfigSpec.BooleanValue ANNOUNCE_SEASONS_IN_GAME;
    public static final ModConfigSpec.BooleanValue ENABLE_ON_INTEGRATED_SERVER;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("http");
        BIND_ADDRESS = b.comment("Address the bridge API listens on. 0.0.0.0 = all network interfaces.")
                .define("bindAddress", "0.0.0.0");
        PORT = b.comment("TCP port for the bridge API. Allow it through the firewall for the bot's machine only.")
                .defineInRange("port", 8765, 1, 65535);
        TOKEN = b.comment("Shared secret the Discord bot must send. Leave empty to generate one on first start;",
                        "copy it into MC_BRIDGE_TOKEN in the bot's env file.")
                .define("token", "");
        b.pop();

        b.push("announcements");
        ANNOUNCE_SEASONS_IN_GAME = b.comment("Broadcast a chat message in game when a new season or sub-season begins.")
                .define("announceSeasonsInGame", true);
        b.pop();

        b.push("advanced");
        ENABLE_ON_INTEGRATED_SERVER = b.comment("Also run the bridge in singleplayer/LAN worlds. Normally off.")
                .define("enableOnIntegratedServer", false);
        b.pop();

        SPEC = b.build();
    }

    private BridgeConfig() {}
}
