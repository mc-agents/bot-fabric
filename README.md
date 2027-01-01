# bot-fabric

A real Minecraft client, driven over the mc-agents bot RPC protocol. The other kind of bot is
`bot-azalea`, a headless protocol client for many bots at once; `bot-mineflayer`, the first, is
archived. The contract lives in
[`mcp-server/docs/bot-protocol.md`](https://github.com/mc-agents/mcp-server/blob/main/docs/bot-protocol.md),
and the plan it comes from, with what became of it, is `mcp-server/docs/architecture.md`.

This bot exists for the things a reimplementation of the client cannot do: **see the screen** and
**press a dialog button**. Both are proved below. It answers every tool the catalogue lists
for the `fabric` kind.

## What was proved

Measured against Paper 26.1.2 and a Fabric client on 26.1.2, headless under `xvfb-run` with Mesa
llvmpipe.

### `screenshot` — yes

Under `xvfb-run` with a 1280x720 virtual screen and Mesa llvmpipe, `Screenshot.takeScreenshot`
on the main render target returns a complete frame and the tool delivers it as a PNG blob.
Requesting 854x480 gives 854x480: whatever the framebuffer is, the image is scaled to the size
asked for. The world, the HUD, chat, the hotbar, toasts and open screens are all there; the only
things llvmpipe cost were sound (no OpenAL device) and the narrator, neither of which a bot
needs.

Non-default fonts render. A title in `minecraft:illageralt` and a subtitle in `minecraft:alt`
both come back drawn as runes rather than as latin text, which is the thing a reimplemented client
cannot check at all — it reads the text and has no idea what it looks like. A custom font from a
server resource pack goes through the same `FontManager` path; only the vanilla alternate fonts
were exercised here.

### `press-dialog-button` — yes, and the server receives it

`/dialog show fabric_bot botcheck:check` opens a `multi_action` dialog; `press-dialog-button`
with `{"label": "Ping back"}` finds the button inside the dialog's scroll container, presses it,
and the server logs `fabric_bot issued server command: /help` while the reply arrives back as
chat events. The click round-trips, headless as well as windowed.

The buttons are not direct children of the screen — a dialog puts its body inside a
`ScrollableLayout`, so the search walks nested `ContainerEventHandler`s.

A `dynamic/custom` action goes out as well and the connection survives it — that is the packet
a reimplemented client could not encode, where sending it with the wrong definition dropped the
link.

There is one real limit, and it is Mojang's, not ours. Before sending a command from a dialog
the client runs `verifyCommand`; a command that needs permissions or carries a signable argument
opens a *Confirm Command Execution* screen instead. An offline-mode bot has no profile key, so
the accept button on that screen reads **Copy to Chat Screen** — it moves the command to the
chat box rather than running it. `press-dialog-button` presses the confirmation and reports
which button it pressed and where it landed, so the failure is visible:

```
pressed "Say hello", then "Copy to Chat Screen" on Confirm Command Execution
```

`run_command` actions that need no permission (`/help`) are unaffected, and a command the agent
wants to run directly should go through `send-chat` or `run-command`, which do not take that
path.

## What it costs

Headless under Xvfb with Mesa llvmpipe, one bot on a flat dev world with no resource pack. RSS of
the client process, read from `/proc`, after joining and taking a screenshot.

| | |
| --- | --- |
| Linked, not in a world | 1.10 GiB |
| In a world, after a screenshot | 1.6-1.7 GiB (`arm64`), 1.9 GiB (`amd64` under emulation) |
| Of that, outside the Java heap | ~1.2 GiB — the heap ceiling is 1 GiB and capping it at 384 MiB moved the total by ~100 MiB |
| CPU while idle at 1fps | 3% of a core out of a world, 25-50% in one |
| `screenshot` round trip, call to result | 1.1-2.1s |
| Immediate tool (`get-position`) round trip | 0.05-0.94s |

**The same client windowed on a macOS desktop is 287 MiB.** The difference is the graphics card:
with one, the textures and the chunk meshes live on it and never appear in RSS. Under llvmpipe
there is no card, so all of it is system memory, and no client setting moves it — render distance
4 with no mipmaps, the FAST preset and minimal particles measured the same 1.6 GiB as the defaults
a fresh client picks. What those settings buy is the work of drawing, not the memory.

**A server resource pack costs far more than the client does.** Joining a server that sends a 118MiB
pack with two thousand fonts in it (Minecraft 26.4.1, `arm64`, 18 cores, a 12Gi limit) peaked at 7.9GiB
for the container, most of it outside the heap. The heap is a quarter of the container's memory
limit, which is the JVM's own default, so one number sets both. 10Gi is what to give such a bot: it
joined, left and joined again under that with a peak of 8.2GiB.

It was 9.8GiB before 0.86.0, and the difference is fonts. A pack that draws its interface out of
glyphs has a font provider per picture, thirty thousand in that one, and the client keeps every
image decoded, a 20KB lookup table for each, and a 256KB texture for every font whether or not
anything is drawn with it. The bot keeps the PNG and decodes it for the first glyph drawn, sizes the
table to the glyphs, and makes the texture when something needs it. What is drawn is the same.

The `~1.2 GiB` and `1 GiB` rows above are from when the heap was fixed at 1G.

An earlier version of this table said 253-347 MiB. That figure was wrong: five runs across both
architectures, in and out of a world, put the floor above a gigabyte. It is quoted here because a
plan was written on the strength of it, and because the operator's memory request still is.

For comparison, the bot that was archived asked for 192 MiB a pod. One of these is worth eight of
them, and that gap was the whole of the case for keeping it -- until it turned out to be a gap
between a client with a graphics card and a client without one, rather than between two bots.

**A bot dials once the client has loaded, not when the mod starts.** Everything before the first
client tick is the resource load, and without a graphics card that is a minute and a half of
building texture atlases in software. A bot that linked during it was asked to join a world it
could not join yet: the server logged it arriving and leaving in the same second, and `join-server`
reported that it never spawned. `/readyz` means the same thing now -- a pod that says it is ready
can be given a world.

The second-long floor under most calls is the frame budget. Rendering cannot be turned off —
the window and GL are set up in the `Minecraft` constructor — so it runs at 1fps while idle, and a
loop iteration is where queued work runs. A call in flight raises the budget to 60fps and
settling lowers it again, so the cost is paid once per call rather than per tool, and a call
that arrives while the loop is still spinning fast returns in tens of milliseconds.

## How it works

```
mcp-server :8765  ◀── TCP, length-prefixed frames ── RpcClient (dials, reconnects)
                                                          │
                                                     Dispatcher            (RPC thread)
                                                     ├── immediate → client.submit(...)
                                                     └── multi-tick → TaskScheduler
                                                                          │
                                              ClientTickEvents.END_CLIENT_TICK  (client thread)
```

**Nothing on the RPC thread touches a Minecraft object.** A tool that only reads state hands a
body to `Mc.immediate`, which runs it through `client.submit(...)`. A tool that takes several
ticks — connecting, waiting, capturing a frame — is a `Task` on the `TaskScheduler`.

`Task` is three methods: `start`, `tick` returning whether it is done, and `cleanup`. The
scheduler guarantees `cleanup` runs **exactly once**, whether the task finished, threw, was
cancelled, ran past its deadline, or was abandoned because the link dropped. `ScreenshotTool`
depends on that: it raises the frame budget and hides the HUD in `start`, and `cleanup` is the
only thing that puts them back.

Exactly one `result` per call id is enforced in `CallContext` by a single compare-and-set, so a
deadline firing on the timer thread while a task completes on the client thread cannot produce
two.

### Mixins

Eight, against a budget of eight. Everything else comes from Fabric API events, which do not break
when mappings move; each of these is here because there is no event and no field to read
afterwards.

| mixin | why |
| --- | --- |
| `MinecraftAccessor` | makes `Minecraft.user` writable so `connect` can change the username, and resets `profileFuture` so the game profile follows it |
| `FramerateLimitTrackerMixin` | returns the frame budget from `getFramerateLimit` |
| `ClientPacketListenerMixin` | the five feeds with no Fabric API event: action bar, title, subtitle, sound, particle |
| `ClientCommonPacketListenerMixin` | the client's own verdict on a resource pack, read off the packet it sends; the two dialog packets, which are common ones; and the reason a connection ended, which the DISCONNECT event fires without |
| `BossHealthOverlayAccessor` | the boss bars the HUD is holding, which it keeps privately and only draws |
| `KeyboardInputMixin` | lets a task hold a key down, which is how walking and jumping are done |
| `FishingHookAccessor` | the hook's own synced "biting" flag, rather than guessing from a splash |
| `ConfirmScreenAccessor` | the button a confirmation calls yes, which is not the first one on it |
| `BundleMouseActionsInvoker` | the selection a scroll over a bundle lands on, without counting notches of a wheel that keeps fractions |

Chat, ticks, connection lifecycle and screens are all Fabric API.

## Tools

All forty-six a fabric bot is asked for. The rest of the catalogue's sixty-four are answered by
mcp-server from its own buffers and never reach a bot at all. What is not reported is not offered,
and the protocol treats unreported and unimplemented the same way on purpose.

Reading the world and the HUD, walking, digging and placing, windows and slots, crafting and
smelting, fishing, moving between backends, and the two this bot exists for.

The ones worth naming:

| tool | notes |
| --- | --- |
| `screenshot` | PNG blob, scaled to the requested size |
| `press-dialog-button` | matches a label exactly, then by substring; accepts the client's own confirmation, and refuses when that confirmation will not run the command |
| `press-container-button`, `read-container-options` | what a menu draws rather than keeps in a slot -- enchanting offers, stonecutter results, loom patterns, lectern pages -- chosen by name, with the button number only as the way out; a lectern is reached through its menu, since its screen is the book's and not a container's |
| `set-beacon-effects` | a beacon's effects are icons the screen sends as a pair, not buttons; what its pyramid is too low for is refused before sending, since 26.2 drops a client that sends it and 26.1.2 applies it |
| `select-bundle-item` | the call a scroll over a bundle's tooltip makes, with the index it would have scrolled to; the answer lists what is inside, which read-window does not |
| `pick-block` | a middle-click is only a position the server checks against reach, so the bot walks up and faces it, and answers with the hand the server sent back |
| `click-chat` | presses what a server wrote in chat -- a quest's choices, a shop's items, a plugin's custom action; the client's own in-game handler does it, so a URL cannot be opened from here |
| `press-quick-actions` | the G key: the client opens what the server put in its `minecraft:quick_actions` tag, and a tag with nothing in it is refused by name, since a press there would do nothing and look like it had worked |
| `get-target-block` | the pick the crosshair is drawn from: the block, which face of it, or the entity in the way |
| `read-dialog` | the dialog as the game serialises it, read from the packet rather than from the screen |
| `read-dialog-body`, `click-dialog-body`, `hover-dialog-body` | a dialog whose body is the menu: every run with a click or hover event and every item, with the box its glyphs cover and a point the client's own hit test gives to it; a press goes in through the mouse handler, so a piece covered by the next one or drawn outside its widget is missed the way a player misses it |
| `use-mouse` | moves, presses and scrolls on whatever screen is open, through the mouse handler and never the host's pointer, and leaves the cursor where it was put |
| `craft-item` | the server places the recipe; a grid bigger than the player's own says so rather than placing where it cannot fit, and the answer is what the inventory gained |
| `find-blocks` | the whole cube read, sorted by real distance; the outward walk is what lets it stop early, not what orders the answer |
| `read-block-entity` | sign faces as components; anything else is a block entity the client holds decoded, with no tag to write out, and it says so |
| `fish` | the bite is the hook's own synced flag, not a splash somebody guessed at |
| `move-to-position` | A* over the client's own collision shapes; the reason is in the refusal |
| `can-craft`, `get-recipe`, `list-recipes` | the recipe book, and the DTO says so: a client is taught a recipe as the server unlocks it and never told the whole set |
| `switch-server` | the player object being replaced is the arrival; the proxy's refusals only ever arrive as chat |
| `read-selection` | WorldEdit's selection, read off the `worldedit:cui` channel the plugin describes one on rather than out of chat; the client announces itself there and answers with the description that comes back |

Text crosses the wire as segments — `{text, font?, color?}` — with the font named, because
which font a piece of HUD is drawn in is game knowledge and joining it into a display string is
the server's job.

A `result.blobs[]` entry is `{id, mime, bytes}` with `name`, `width` and `height` added for an
image, and the blob frames go out before the result that names them, as invariant 4 requires.
A screenshot reports its own dimensions rather than making the server parse a PNG header.

## Building and running

Java 25. One Minecraft version, 26.4.1.

```sh
./gradlew build
```

The version lives in five lines of `gradle.properties`, and nothing else names it:

```properties
minecraft_version=26.4.1
loader_version=0.20.1
fabric_api_version=0.170.1+26.4.1
java_version=25
mc_compat=~26.4.1
```

Loom's own version is build tooling rather than a game dependency, so it sits in the root
`gradle.properties` and a plugins block reads it from there.

### Running it

**Headless is the default.** The bot is meant to run without a display; `xvfb-run` plus Mesa
llvmpipe is the environment it is developed and checked in.

```sh
docker compose -f dev/compose.yml up -d                    # Paper 26.4.1 on :25578
python3 dev/rpc-harness.py dev/headless.txt --port 8766    # stand-in for mcp-server
docker build --platform linux/amd64 -f dev/Dockerfile.headless -t bot-fabric-headless dev
docker run --rm --platform linux/amd64 \
    -v "$PWD:/work" -v bot-fabric-gradle:/gradle \
    -e GRADLE_USER_HOME=/gradle -e HOME=/gradle -w /work \
    bot-fabric-headless dev/run-headless.sh
```

Screenshots land in `dev/out/<uuid>.png`; open them to judge anything visual. That loop runs the
mod out of the build directory, which is what you want while changing it — the image below is
what runs anywhere else.

`./gradlew runClient` opens a client with a window on the desktop. It is for looking at
something with your own eyes, not the normal loop — and a focused window means whatever is typed
at that keyboard goes into the game, which is its own source of confusion.

`dev/README.md` covers the Paper server, the datapack the dialog checks need, and the harness
script format.

### The bot image

```sh
./gradlew build
mkdir -p dist && cp build/libs/botfabric-*+26.4.1.jar dist/
docker build --platform linux/amd64 \
    --build-arg MINECRAFT_VERSION=26.4.1 \
    --build-arg LOADER_VERSION=0.20.1 \
    --build-arg FABRIC_API_VERSION=0.170.1+26.4.1 \
    -t bot-fabric:dev .
docker run --rm -v bot-fabric-mc:/mc -e MCP_SERVER_HOST=... bot-fabric:dev
```

The image carries the mod, Fabric API, Fabric loader and a virtual X server — **not Minecraft**.
`docker/fetch-minecraft.py` fills `/mc` from Mojang's version manifest: the client jar, the
libraries this platform's rules select, the asset objects, and Fabric's loader libraries, leaving
a `launch.json` that names the classpath and the main class. Run it as an init container against
a shared volume, or let the entrypoint do it when the volume it finds is empty.

CI publishes one image per Minecraft version, tagged the way the operator composes a reference —
`bot-fabric:<mod version>-mc<minecraft version>`, plus an immutable
`<version>-<timestamp>.g<sha>-mc<minecraft>` and a moving `latest-mc<minecraft>`. The version
matrix comes from `./gradlew printVersions`, so adding a version does not touch the workflow.

A push that publishes also tags the commit `v<mod version>` and makes a GitHub Release from it,
with the mod jar attached and the commits since the previous tag as its notes. A push that changed
nothing the image is built from -- a README, the dev harness, CI itself -- publishes nothing and
tags nothing, so `:<version>` keeps pointing at the build that was smoked; `hack/check-version.sh`
decides which.

### The catalogue

The hashes a bot reports in `hello` are mcp-server's, copied into `CatalogHashes.java` by
`hack/sync-catalog.py --from <mcp-server tag>` along with the tag they came from. CI regenerates
the file from that tag and fails on any difference, so the file cannot drift from the release it
names. Move to a new catalogue with:

```sh
hack/sync-catalog.py --from v0.61.3
```

The path form, `hack/sync-catalog.py [../mcp-server/catalog/catalog.json]`, reads a checkout
instead and pins whatever `git describe` calls it, which passes CI only when the checkout sits on
a tag. A tool the server rejects at the handshake is logged at WARN with the reason, together
with the tag this bot was generated from.

A tool written before the catalogue that names it has no hash to report, so it is left out of the
`hello` capabilities and named once at boot in a WARN. The handshake goes ahead with the rest: the
one tool that is not ready costs itself and nothing else, which is what running
`hack/sync-catalog.py` afterwards fixes.

### Configuration

| variable | default | |
| --- | --- | --- |
| `MCP_SERVER_HOST` | `127.0.0.1` | where `mcp-server` listens |
| `MCP_SERVER_PORT` | `8765` | |
| `BOT_NAME` | `$HOSTNAME`, then `fabric_bot` | reported in `hello`. Left unset, every replica of a scaled service names itself after its own container |
| `BOT_LINK_TOKEN` | | sent as `hello.linkToken` when set. The operator sets it from the MCPServer's link Secret; a server with a token refuses a hello without it |
| `RECONNECT_MIN_MS` | `2000` | |
| `BOT_RPC_ENABLED` | `true` | `false` runs a plain client |
| `HEALTH_PORT` | `8080` | `/healthz` while the process is up, `/readyz` once it has linked |
| `BOT_RENDER_DISTANCE` | `8` | chunks, clamped to 2..32. A fresh client picks 16, which a bot has no use for. Simulation distance follows it down only as far as 5, which is the lowest the client takes |
| `BOT_FRAME_RATE_LIMIT` | `1` | frames a second while idle; a call in flight raises it to 60 |
| `JAVA_OPTS` | | flags for the client's JVM. Unset, the heap is a quarter of the container's memory limit; `-Xmx` here fixes it instead |
| `BOT_AUTH` | `offline` | `offline` or `microsoft`; anything else and the entrypoint says so and stops |
| `BOT_AUTH_REFRESH_TOKEN` | | `microsoft` only, and required: what `login` printed. Never logged |

Of the last two the operator used to send only `BOT_FRAME_RATE_LIMIT`; `BOT_RENDER_DISTANCE` had
no field in the CRD at all, so in a cluster the chunk count -- the largest lever there is on a
pod's memory -- could only be reached by writing the variable into `spec.env` by hand. Operator
0.25.0 gives it `render.distance` and sends both. What a bot's client draws is turned down with
them: the FAST preset, no mipmaps, no clouds, no shadows and minimal particles.
Only drawing is affected -- the effects feed is built from the packets, so a bot that draws no
particles still reports them.

Each has a system property twin (`mcagents.rpc.port` and so on) so the Gradle run configs can
set them: `./gradlew runClient -Prpc.port=8766`.

### A Microsoft account

For a server that stays in online mode. One account is one player, so this is one bot written out
by hand, never a scaled service. Log in once, with a browser to hand:

```sh
docker run --rm -i bot-fabric:local-mc26.4.1 login > refresh-token
```

The link to open and, at the end, the account's Minecraft name go to stderr; only the refresh token
goes to stdout, so it lands in the file or, in a cluster, straight in a Secret that `spec.env` reads
`BOT_AUTH_REFRESH_TOKEN` from. The bot signs in with it at every start, before it fetches anything,
so a token that no longer works is the first line it prints.

The account decides the name. A connect that asks for another joins as the account anyway, says so
in its answer and in a `warn` over the link; set `BOT_NAME` to the account's name and nothing
diverges. The client signs in only at launch, and Minecraft's token lasts a day: a connect the
session would not last through stops the client instead, so the restart signs it in again and the
next `join-server` goes through. A refresh token lasts about ninety days; log in again before that.

## Following a Minecraft version

One version at a time. The mod was built for 26.1.2 and 26.2 side by side through Stonecutter, and
that was undone: a second version doubled every build, every image and every end-to-end run, and
azalea -- the other kind of bot -- supports exactly one version per release anyway. Moving to a new
version is a release of its own: change the five lines above, fix what no longer compiles, and run
the end-to-end suite against it.

What moving costs was measured once, on 26.2. It moved four things -- the screen from a field on
`Minecraft` to `Gui`, the boss bar overlay one level deeper into `Hud`, the render target to
`GameRenderer`, and hiding the HUD from an option to a method on `Hud` -- which was fifteen compile
errors. Those are the methods on `Mc` now, so the same move is one edit each. Every mixin applied
unchanged on 26.2, which is the number that decides what following a version costs.

## Known limits

- **A block entity that is not a sign cannot be written out.** A Minecraft client is handed the
  decoded block entity rather than the server's tag, so there is nothing honest to put in `raw`:
  `read-block-entity` on a chest says it carries one this bot cannot read. The other kind of bot
  is sent whatever tag the server chose to send and prints that, so the two answer differently
  about the same chest -- each truthfully about what it holds. Sign faces, which are the reason
  the tool exists, are read from the components the client was given.

- **The recipe tools answer about this bot.** A Minecraft client is sent a recipe as the server
  unlocks it and is never told the whole set, so "no recipe" from here means "not taught to me".
  The DTO carries `onlyWhatTheBotKnows` and mcp-server writes a sentence that says which.
- **Pathfinding is the client's own collision shapes, and nothing more.** `move-to-position` and
  everything that approaches a thing search a route over the blocks the client can see: round a
  wall, up one block, down three. What they will not do is anything a player cannot -- no flying,
  no swimming up, no breaking through -- and a target behind a door or in an unloaded chunk is
  reported as unreachable with the reason, not waited out. Baritone would mean an unofficial fork
  for 26.x, and an unofficial fork of a thing the game does not owe anything to is how the bot
  this one replaced ended up where it did.
- **The RPC link is a shared secret, not a per-bot identity.** `BOT_LINK_TOKEN` proves a bot was
  deployed for the mcp-server it dials, and a NetworkPolicy keeps the port to that namespace; a
  bot that has the token can call itself any name.
- **Offline by default**, and an offline bot cannot run a command that needs a chat signature from
  a dialog button, as above. A bot signed in to a Microsoft account has a profile key to sign
  with; whether that lifts both this and `send-chat`'s refusal on a secure-chat server has not been
  tried.
- **`com.mojang:jtracy` has no arm64 build.** It is the profiler the client loads lazily, so on
  arm64 the x86_64 jar stays on the classpath and simply never loads. Nothing else needs it.
- **The client jar is not in any image.** `docker/fetch-minecraft.py` fetches it from Mojang's
  manifest into a cache volume, as an init container or on first start.
- **One bot per process.** `Minecraft.getInstance()`, `RenderSystem` and SDL are all JVM-global.
- **Yarn does not exist for 26.x.** Mojang mappings, no remapping; see `docs/notes.md`.

`docs/notes.md` has the rest of what was measured, including the things that were guessed wrong
first.

## License

Apache License 2.0; see [LICENSE](LICENSE).
