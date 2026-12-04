# Game-Server

Authoritative server for Project Machina, a hacking-sim game. Players own **virtual machines** (VMs) with hardware, software, processes, logs and system accounts, and attack other VMs (bruteforce, upload/download software, hide/edit logs). The JavaFX client is in the sibling repo `Game-Client`. The asset web server is `Project-Machine-WebServer`.

## Stack
- Kotlin JVM (plugin 1.7.21; subprojects pin stdlib 1.6.0), Gradle 7.3 wrapper, Kotlin DSL
- Netty 4.1 for TCP, Koin 3.1 for DI, kotlinx.coroutines, kotlinx.serialization JSON, kotlin-argparser for VM commands
- JUnit 5 tests

## Modules (`settings.gradle.kts`, root project `ServerGameEngine`)
- `application`: entry point `com.server.engine.application.Application`. `GameServer` starts Koin, loads the test world, wires the world tick and listens; its `shutdown()` runs from the JVM shutdown hook. The port is **43595** unless given as the first argument.
- `network-engine`: Netty server, frame decoding (4-byte length prefix, 64 KiB max), `Packet`, `PacketHandler`, `NetworkSession`, login handshake (`NetworkLoginHandler`).
- `game-engine`: all game logic plus the game packet handlers/encoders (`com.server.engine.packets`).
- `utilities`: ByteBuf/JSON/Koin extensions, password and RSA key generators, dispatchers.
- `probe`: scripted client for the wire protocol (`probe/.../Probe.kt` lists the script actions).
- `game-db`: placeholder with no sources yet. Login has a `TODO` for DB validation.

## Commands
```
./gradlew build                 # compile + tests
./gradlew test                  # JUnit 5
./gradlew :game-engine:test --tests '*VmCommandTest*'
./gradlew :application:run      # start the server on 43595 (--args="<port>" for another)
./gradlew -q :probe:run --args="127.0.0.1 43595 script.probe"  # drive a running server
```

## Tests and workflow
- Write a test only when it is truly needed: command and process logic, save/load round-trips, or protocol encode/decode with real edge cases. No tests for config plumbing, glue or one-line fixes. Verify those by running the server.
- Personal project: commit straight to `master`, with no PRs.

## Architecture
- **Component/entity model:** `VirtualMachine`, `VirtualSoftware` and `VirtualProcess` are bags of components (`game/components`). Serialisable components have a `ComponentFactory` registered by class simple name in `game/module.kt` (`softCompsModule`, `processCompsModule`, `vmCompsModule`). Save/load resolves factories by that name, so **a new persisted component must be registered there** or loading fails.
- **VM commands:** the client sends a command line (incoming opcode 2, `VmCommandHandler`). It is emitted as a `SystemCall` and dispatched by `CommandManager`, which maps names (`connect`, `bf`, `install`, `hide`, `seek`, `upload`, `download`, `elog`, `rmlg`, `hidelg`, `lgcls`, `login`, `logout`, `fproc`, `killproc`, `pproc`, `spawn`, `echo`) to `VmCommand` implementations in `vms/commands/impl`. To add a command, implement `VmCommand` (args via the `ArgParser`), register it in `CommandManager.commands`, and return a `VirtualProcess` (or `VirtualProcess.NO_PROCESS` for instant ones). Long-running effects live in an `OnFinishProcessComponent` under `vms/processes/components`, registered in `processCompsModule`.
- `CommandManager` checks RAM and thread cost against the target's `MotherboardComponent` before queuing a process.
- **Events to the client:** VMs emit `SystemOutput` events (`vms/events/impl`), which become outgoing packets. The process table and the log list are only sent on change; whoever starts watching a VM calls `requestResync()` to get them in full.
- **Threading:** all game state belongs to the `machina-game` thread (`GameDispatcher`). Netty threads only decode and hand off.
- **Ticking:** `PlayerTick`, `VirtualMachineTick` and `NpcTick` are subscription-based (`world/tick`). Logins are handled directly by the session's consumer.
- **World:** `GameWorld` holds public VMs by IP and domain (`InternetProtocolManager`). `loadTestWorld()` seeds a player VM (`74.97.118.97`) and an NPC whois VM (`1.1.1.1`).

## Wire protocol (shared with Game-Client, so change both sides together)
- Incoming (client → server): 0 login (`LoginHandler`), 1 ping, 2 VM command (string + `remote` bool), 3 logout, 4 widget update.
- Outgoing opcodes are in `packets/outgoing/PacketOpcodes.kt` (1 `VIRTUAL_INFO` … 11 `PARAMETER_MESSAGE`). Every encoder must also be registered in `outgoingPacketModule` (`packets/module.kt`) with `register(...)`.
- Login is answered with opcode 0 and one byte, the `LoginResponse` ordinal; anything but ACCEPTED is followed by a close. Clients must not send other packets before that answer. Strings are CP1252.
- **Dead connections:** neither client sends keepalives, so read silence (60 s) closes only a connection that is not logged in. A logged-in one is never closed for silence; it goes when its channel stays unwritable for 60 s, on a write error or when TCP keepalive gives up. Both durations are constants in `NetworkChannelInitializer`. A client that pings regularly would allow a read timeout for logged-in sessions too.
- **Sessions:** one consumer coroutine per `NetworkSession` handles its packets on the game thread. `OnlinePlayers` is the list of who is online, and `Player.logout()` is the one way out: anything a player starts must be cancelled there.
- Matching client code: `Game-Client/javafx/src/main/kotlin/com/client/packets/`.

## Known gotchas
- On-disk data paths come from `ServerPaths` (`utilities`). The data dir is the `-Dmachina.data.dir` system property, else the `MACHINA_DATA_DIR` env var, else the working directory. Under it, VM saves go to `world/vms/`, keys to `keys/` and assets to `world/assets/`. `./gradlew :application:run` runs from the repo root. Never hard-code absolute paths; add new locations to `ServerPaths`. `keys/` and `world/` are gitignored and must never be committed.
- Login is a dev stub: only the username `javatar` is accepted, with the password from `-Dmachina.dev.password` or the `MACHINA_DEV_PASSWORD` env var (neither set: every login is refused). An account name locks for 5 minutes after 3 failed attempts. The `spawn`/`echo` commands are whitelisted to `javatar` in `VmCommandHandler`.
- The Netty version is `nettyVersion` in `gradle.properties`; depend on the specific `netty-*` modules, not `netty-all`.
- Default branch is `master`.
