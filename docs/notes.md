# Notes from building this

Things measured against a real 26.1.2 client and a real Paper server. Each one was a guess
before it was run, and several guesses were wrong.

## Yarn is gone on 26.x

The plan said "Yarn mapping names change between versions, so compile and find out". Yarn does
not have 26.x at all — `meta.fabricmc.net/v2/versions/yarn` stops at `1.21.11`, and
`v2/versions/intermediary/26.1.2` answers `0.0.0`. 26.1+ ships with Mojang's own names and Loom
applies no remapping, which is why this build has no `mappings` line.

So it is `net.minecraft.client.Minecraft`, not `MinecraftClient`. Everything else follows:
`Component`, `ClientPacketListener`, `LocalPlayer`, `AbstractContainerMenu`. Access wideners are
now class tweakers (`classTweaker v2 official` in a `.ct` file); this mod needs neither.

Names that moved and cost a compile round each: `ResourceKey.location()` is now
`identifier()`, `com.mojang.authlib.GameProfile` is a record (`name()`, not `getName()`),
`Style.getFont()` returns a `FontDescription` rather than an identifier, and
`AbstractButton.onPress` takes an `InputWithModifiers` — `new MouseButtonInfo(0, 0)` is the
cheapest one to hand it.

## The frame limiter is on FramerateLimitTracker, not Minecraft

`Minecraft` has no `getFramerateLimit()`. It has `getFramerateLimitTracker()`, and
`FramerateLimitTracker.getFramerateLimit()` is what the main loop consults every frame, after
folding in its own throttle reasons (out of a level: 10fps, iconified: 10, AFK: min(limit, 30)).
`setFramerateLimit(int)` is public but the tracker overwrites it from options, so the mixin
returns the budget from `HEAD` and cancels.

## One fps costs a second of latency per tool call

Tick and frame are separated in the sense that the game still averages 20 ticks a second, but
`Minecraft.run()` runs ticks and a frame in the same loop iteration. At 1fps the loop iterates
once a second and executes ~20 ticks in a burst. Everything queued with `client.submit(...)`
waits for the next iteration, so every immediate tool measured ~950ms.

The fix is in `Dispatcher.track`: a call in flight boosts the budget and settling releases it.
Idle stays at 1fps, work runs at 60. That is also why `screenshot` waits on wall-clock time
rather than tick count — ticks arrive in bursts, frames do not.

## Screenshot readback is asynchronous

`Screenshot.takeScreenshot(RenderTarget, Consumer<NativeImage>)` issues
`CommandEncoder.copyTextureToBuffer(..., Runnable, int)`; the consumer fires when the copy
lands, a frame or more later. It is a task, not a read. `NativeImage` has no `asByteArray()` on
26.1.2 — `writeToFile(Path)` is the only PNG encoder, so the tool writes a temp file and reads
it back.

## A dialog button press can open a second screen

`DialogScreen.runAction` sends a `run_command` action through
`ClientPacketListener.sendUnattendedCommand`, which first calls `verifyCommand`:

| result | what the client does |
| --- | --- |
| `NO_ISSUES` | sends `ServerboundChatCommandPacket` |
| `PARSE_ERRORS` | opens a `ConfirmScreen` |
| `PERMISSIONS_REQUIRED` | opens a `ConfirmScreen` |
| `SIGNATURE_REQUIRED` | opens a `ConfirmScreen` whose accept button depends on `ChatAbilities` |

`/help` from a dialog button goes straight out. `/say something` does not: it is op-only and its
message argument is signable, so the client opens *Confirm Command Execution*. An offline-mode
bot has no profile key, so `canSendCommands()` is false and the accept button on that screen is
**Copy to Chat Screen** — it puts the command in the chat box instead of running it.

`press-dialog-button` therefore presses the confirmation and reports exactly which button it
pressed and what screen it landed on, rather than claiming the command ran.

## Dialogs are a datapack registry

`data/<ns>/dialog/*.json` is a dynamic registry, and `/reload` does not rebuild it. The server
has to restart before `/dialog show <player> <ns>:<id>` resolves. `docker cp` of a directory
into an existing directory nests it one level deeper, which looks exactly like the same failure.

## Mojang's manifest has no linux-arm64 natives, and LWJGL does

Mojang's 26.1.2 manifest lists LWJGL 3.4.1 natives for `linux`, `macos`, `macos-arm64`,
`windows`, `windows-arm64` and `windows-x86`. No `linux-arm64` -- and worse than absent, it
serves the x86_64 `natives-linux` to an arm64 machine as though it fit, so the client starts and
dies inside GLFW.

LWJGL publishes `natives-linux-arm64` for all eight artifacts itself, at the same version, on
Maven Central. `fetch-minecraft.py --arch arm64` takes those instead, and LWJGL's loader finds
them under `META-INF/linux/arm64` with nothing else changed. The image is multi-architecture as a
result; measured on an arm64 machine natively, including a screenshot with the HUD and the hand
drawn as expected.

26.3 moves to LWJGL 3.4.3 and changes the set under it: GLFW and tinyfd are gone, SDL took over
the window and input, and shaderc, spvc, vma and vulkan came in with the Vulkan backend. Ten
artifacts carry `natives-linux` now, and Maven Central has `natives-linux-arm64` for all ten.
`lwjgl-vulkan` has no Linux natives in the manifest at all -- it loads the system's Vulkan loader
-- so there is nothing of it to substitute. The client tries OpenGL before Vulkan unless told
otherwise, which is the path llvmpipe takes. Measured on 26.3 on an arm64 machine natively: the
substituted natives load and the client runs on llvmpipe's OpenGL 4.5 core profile.

It did not until the image switched SDL to EGL. The OpenGL backend asks for an sRGB-capable
framebuffer, Xvfb's GLX lists no visual with one, and the client gave up with "Couldn't find
matching GLX visual" before trying Vulkan, which found no surface either. Nothing reaches the link
in that state: the mod logs that it will dial once the client has loaded, and it never loads.
Mesa's EGL on the same llvmpipe has the config, so the image sets `SDL_VIDEO_FORCE_EGL=1` and
installs `libegl1` and `libegl-mesa0`.

26.4 names Mojang's own builds of the same release, `3.4.3-mojang`, and Maven Central has no such
version. Mojang's `natives-linux` jars for nine of the ten hold LWJGL's 3.4.3 libraries byte for
byte; FreeType is the one that differs, built at 2.15.0 under `3.4.3-mojang-2.15.0` as it already
was on 26.3. So `fetch-minecraft.py` drops the `-mojang` suffix and takes LWJGL's own 3.4.3
`natives-linux-arm64`, FreeType included. Not yet measured on an arm64 machine.

`com.mojang:jtracy` is the exception and does not matter: it is a profiler the client loads
lazily, so the x86_64 jar stays on the classpath and never loads.

Emulation is not an alternative. containerd matches the platform at pull time and refuses --
`no match for platform in manifest` -- so the image is never unpacked and there is nothing for a
binfmt handler to run. Docker on an arm64 Mac does run these containers through Rosetta at the
runtime level, which is what makes the cluster case look like it might work too.

## Stray keyboard input reaches a windowed client

A desktop `runClient` has a focused window, and whatever the person at the keyboard types goes
into the game — a stray `/` opens the chat screen and every screen-reading tool then sees
`ChatScreen`. The tick handler closes a chat screen the bot did not open. Headless under Xvfb
there is no keyboard at all, which is the other reason headless is the default.

## A dev launch is not a real launch

Loom puts Fabric API on the classpath; a launched client wants it as a jar in `<gameDir>/mods`,
and loader refuses to start without it — `HARD_DEP_NO_CANDIDATE botfabric {depends fabric-api}`.
It then tries to report that in a Swing window, which in a container fails on
`libXtst.so.6` and buries the real error under an `UnsatisfiedLinkError`. The image runs with
`-Djava.awt.headless=true` and installs `libxtst6` anyway.

`xvfb-run` as PID 1 starts Xvfb and then never runs its command — no output, no java, a container
that sits there. The entrypoint starts `Xvfb` itself and `exec`s java, which also means signals
reach the client.

## The left mouse button is 1

26.x hands the window system's button numbers through unchanged: left is 1, middle 2, right 3.
A widget takes a press only from button 1, and a container screen turns 1 and 3 into the 0 and 1
its click packet carries. Pressed with the old 0 through `MouseHandler`, a dialog's body took the
press, found the run under it, and ran nothing — no error anywhere, the dialog simply stayed up.
`Button.onPress(MouseButtonInfo)` does not look at the number, which is why the tools that call it
directly never noticed.

## A loading overlay drops every press

While the client reloads resources — a pack applied or taken away — `MouseHandler.onButton` sees
the overlay and returns. A press made then is reported by nobody and reaches nothing, and the next
tool call runs into a screen that never heard it. The mouse tools wait for the overlay to go before
they press, and read the screen only then, since a reload can move what is on it.

## A refusal can read as "Disconnected"

`Connection.disconnect` closes the channel and waits for the close before it keeps the reason, and
the client thread, ticking the connection, can see the channel shut in between. It then hands the
listener the generic `multiplayer.disconnect.generic` — "Disconnected" — and the connect screen
shows that. A whitelisted login read as a refusal with no reason, once in a full run of the suite.
The server's words are taken off its disconnect packet as it arrives instead, for the login and for
the common listener both, and the screen's text is used only when the server sent none.
