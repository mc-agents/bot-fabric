#!/bin/sh
# Launches the Fabric client under a virtual X server. Minecraft itself is not in this image; it
# is expected in MC_ASSETS_DIR, filled either by an init container running fetch-minecraft.py or,
# when that directory is empty, by this script.
#
# The names are mcp-server's docs/bot-protocol.md, under "How a bot is told where to dial". They
# were this image's own, which meant the operator set MC_ASSETS_DIR and this read MC_CACHE, and a
# bot pod went looking for a client in a directory nothing had filled.
set -eu

if [ "${1:-}" = login ]; then
    exec /opt/bot-fabric/microsoft-auth.py login
fi

# Signed in before anything slow, so a refresh token that no longer works is the first line out and
# not something found after a minute of fetching the client.
case "${BOT_AUTH:-offline}" in
    offline)
        set -- --username "${BOT_NAME:-${HOSTNAME:-fabric_bot}}" \
            --uuid 00000000-0000-0000-0000-000000000000 \
            --accessToken 0 \
            --userType legacy \
            "$@"
        ;;
    microsoft)
        account=$(/opt/bot-fabric/microsoft-auth.py session)
        name=$(echo "$account" | sed -n 1p)
        # Read by the mod, which turns down a join the session will not last through.
        BOT_AUTH_EXPIRES_AT=$(echo "$account" | sed -n 4p)
        export BOT_AUTH_EXPIRES_AT
        echo "signed in to Microsoft as $name" >&2
        set -- --username "$name" \
            --uuid "$(echo "$account" | sed -n 2p)" \
            --accessToken "$(echo "$account" | sed -n 3p)" \
            "$@"
        ;;
    *)
        echo "BOT_AUTH is \"$BOT_AUTH\"; it is offline or microsoft" >&2
        exit 1
        ;;
esac

MC_ASSETS_DIR="${MC_ASSETS_DIR:-/mc}"
BOT_WORK_DIR="${BOT_WORK_DIR:-/data}"
MC_VERSION="${MC_VERSION:-$BOT_FABRIC_MINECRAFT}"
LOADER_VERSION="${LOADER_VERSION:-$BOT_FABRIC_LOADER}"
BOT_SCREEN="${BOT_SCREEN:-1280x720x24}"
# No -Xmx. Left alone the JVM takes a quarter of the container's memory limit, so raising the limit
# raises the heap with it and an operator's profile, which has a limit but no environment, is
# enough. The fixed 1G this used to be ran out while a large server resource pack was applied,
# whatever the limit was. Under the operator's default of 4Gi the quarter is the same 1G.
JAVA_OPTS="${JAVA_OPTS:-}"
# Fabric loader opens a Swing window to report a failed mod resolution, which in a container
# turns a clear error into an UnsatisfiedLinkError on top of it.
JAVA_OPTS="$JAVA_OPTS -Djava.awt.headless=true"

launch="$MC_ASSETS_DIR/versions/$MC_VERSION/launch.json"
if [ ! -f "$launch" ]; then
    echo "no minecraft $MC_VERSION in $MC_ASSETS_DIR, fetching it" >&2
    /opt/bot-fabric/fetch-minecraft.py \
        --minecraft "$MC_VERSION" \
        --loader "$LOADER_VERSION" \
        --cache "$MC_ASSETS_DIR"
fi

mkdir -p "$BOT_WORK_DIR/mods"
cp -f /opt/bot-fabric/mods/*.jar "$BOT_WORK_DIR/mods/"

classpath=$(python3 - "$launch" "$MC_ASSETS_DIR" <<'PY'
import json, sys
launch, cache = sys.argv[1], sys.argv[2]
entries = json.load(open(launch))["classpath"]
print(":".join(f"{cache}/{entry}" for entry in entries))
PY
)
asset_index=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["assetIndex"])' "$launch")
main_class=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["mainClass"])' "$launch")

DISPLAY_NUMBER="${DISPLAY_NUMBER:-99}"

# A restarted container keeps its filesystem, so the lock and socket of the X server that died
# with the last process are still here -- and Xvfb refuses to start on a display that looks taken
# ("Server is already active for display 99"). The check below then saw the stale socket, called
# it success, and the client started against a display with nothing behind it and crashed on
# GLFW. Two restarts in one afternoon, and the second went round as a crash loop.
rm -f "/tmp/.X$DISPLAY_NUMBER-lock" "/tmp/.X11-unix/X$DISPLAY_NUMBER"

Xvfb ":$DISPLAY_NUMBER" -screen 0 "$BOT_SCREEN" -nolisten tcp &
xvfb=$!
for _ in $(seq 1 50); do
    [ -e "/tmp/.X11-unix/X$DISPLAY_NUMBER" ] && break
    # Watched as well as waited for: an Xvfb that exited leaves whatever socket it had made, and
    # waiting for a file it is no longer serving is waiting for the wrong thing.
    kill -0 "$xvfb" 2>/dev/null || { echo "Xvfb exited before it served display $DISPLAY_NUMBER" >&2; exit 1; }
    sleep 0.2
done
[ -e "/tmp/.X11-unix/X$DISPLAY_NUMBER" ] || { echo "Xvfb did not come up" >&2; exit 1; }
export DISPLAY=":$DISPLAY_NUMBER"

exec java $JAVA_OPTS -cp "$classpath" "$main_class" \
    --versionType release \
    --version "$MC_VERSION" \
    --gameDir "$BOT_WORK_DIR" \
    --assetsDir "$MC_ASSETS_DIR/assets" \
    --assetIndex "$asset_index" \
    "$@"
