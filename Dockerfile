FROM eclipse-temurin:25-jre

ARG MINECRAFT_VERSION
ARG LOADER_VERSION
ARG FABRIC_API_VERSION

RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      python3 \
      curl \
      xvfb \
      libgl1 libglx-mesa0 libgl1-mesa-dri libegl1 libegl-mesa0 \
      libx11-6 libxext6 libxrandr2 libxinerama1 libxcursor1 libxi6 libxxf86vm1 libxtst6 \
      libopenal1 \
      ca-certificates \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --create-home --uid 10001 bot \
 && mkdir -p /mc /data /tmp/.X11-unix \
 && chmod 1777 /tmp/.X11-unix \
 && chown bot:bot /mc /data

# glibc gives each busy thread a malloc arena of its own and hands little of one back. Applying a
# 55MB resource pack on 18 cores, two arenas instead of the default eight per core peaked 1.2GiB lower.
ENV MALLOC_ARENA_MAX=2

# EGL rather than GLX. Since 26.3 the client opens its window through SDL and asks for an
# sRGB-capable framebuffer, and Xvfb's GLX offers no visual with one, so OpenGL failed with
# "Couldn't find matching GLX visual", Vulkan found no surface, and the client never loaded.
# Mesa's EGL has the config on the same llvmpipe.
ENV SDL_VIDEO_FORCE_EGL=1 \
    LIBGL_ALWAYS_SOFTWARE=1 \
    MESA_LOADER_DRIVER_OVERRIDE=llvmpipe \
    GALLIUM_DRIVER=llvmpipe \
    MC_ASSETS_DIR=/mc \
    BOT_WORK_DIR=/data \
    BOT_FABRIC_MINECRAFT=${MINECRAFT_VERSION} \
    BOT_FABRIC_LOADER=${LOADER_VERSION}

COPY docker/fetch-minecraft.py docker/microsoft-auth.py docker/entrypoint.sh /opt/bot-fabric/
# Flat: one jar for the Minecraft version this image is for, not a directory per version. The
# entrypoint copies mods/*.jar into the game directory, so a nested dist produces an image that
# starts a client with no bot mod in it -- which looks like a client that will not link.
COPY dist/*.jar /opt/bot-fabric/mods/

# Loom puts Fabric API on the classpath in a dev run; a real launch wants it as a mod. It is
# Apache-2.0, so unlike the client jar it can live in the image.
RUN test -n "${FABRIC_API_VERSION}" || { echo "FABRIC_API_VERSION build arg is required" >&2; exit 1; } \
 && curl -fsSL --retry 3 --connect-timeout 20 --max-time 300 \
      -o "/opt/bot-fabric/mods/fabric-api-${FABRIC_API_VERSION}.jar" \
      "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/${FABRIC_API_VERSION}/fabric-api-${FABRIC_API_VERSION}.jar"

# Numeric, not a name. Kubernetes refuses to start a container under runAsNonRoot when the
# image's user is a name it cannot resolve, and the pod sits in CreateContainerConfigError
# saying so -- which is where an operator-built bot pod ended up the first time one ran.
USER 10001
WORKDIR /data
ENTRYPOINT ["/opt/bot-fabric/entrypoint.sh"]
