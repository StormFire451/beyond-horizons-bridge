# Horizons Discord Bridge

A server-side NeoForge mod that gives a Discord bot a small, authenticated HTTP API into a Minecraft server: status, players, chat relay, join/leave events and seasons. Made for the Beyond Horizons modpack, but nothing in it depends on the pack.

**Minecraft 1.21.1 · NeoForge 21.1+ · server only** (players don't need it)

This repository is only the Minecraft side. You need your own bot or script to talk to it.

## Features

- **Server status:** uptime, version, MOTD, player list, in-game day and clock, moon phase and weather.
- **Two-way chat:** in-game chat is readable as events, and messages posted to the API appear in game as `[Discord] name: message`.
- **Events by long polling:** server started/stopping, joins, leaves, chat and season changes. The last 500 are kept, so a bot that polls again doesn't miss any.
- **Serene Seasons support (optional):** reports the current season, and can announce season changes in game.

## Setup

1. Put the jar in the server's `mods` folder and start the server once.
2. The mod generates a secret token and saves it in `config/horizonsbridge-common.toml`. Give that token to your bot and keep it private.
3. The API listens on port 8765 on all network interfaces by default. It is plain HTTP, so don't expose it to the internet: allow the port only from the bot's machine, or set `bindAddress` to `127.0.0.1` if the bot runs on the same one.

## API

Send `Authorization: Bearer <token>` with every request.

| Request | What it does |
|---|---|
| `GET /api/status` | World, season and player snapshot |
| `GET /api/events?after=N&wait=S` | Events with an id above N, waiting up to S seconds (max 30) for one. `after=-1` returns only the latest id |
| `POST /api/chat` with `{"author": "...", "message": "..."}` | Shows a message in game chat |

Event types: `server_started`, `server_stopping`, `join`, `leave`, `chat`, `season_change`. Event ids start over when the server restarts; `bootId` changes when that happens.

## Configuration

`config/horizonsbridge-common.toml`: `bindAddress`, `port`, `token`, `announceSeasonsInGame`, `enableOnIntegratedServer` (off by default, for singleplayer/LAN).

## Building

Needs JDK 21 and the Serene Seasons jar in `libs/` (see [libs/README.md](libs/README.md)). Run `./gradlew build`; the jar lands in `build/libs/`.

## License

All rights reserved. The source is public so you can read it and see what the mod does. Please ask before redistributing it or reusing the code.
