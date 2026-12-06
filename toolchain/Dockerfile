FROM gradle:8.9-jdk17 AS gradle

FROM eclipse-temurin:17-jdk-jammy

ENV DEBIAN_FRONTEND=noninteractive
ENV ANDROID_HOME=/opt/android-sdk
ENV ANDROID_SDK_ROOT=/opt/android-sdk
ENV PATH=${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:${PATH}

RUN apt-get update && apt-get install -y --no-install-recommends \
      curl unzip zip git ca-certificates bash patch \
    && rm -rf /var/lib/apt/lists/*

# Android command-line tools (downloaded on the host: dl.google.com is slow here)
COPY commandlinetools.zip /tmp/commandlinetools.zip
RUN mkdir -p ${ANDROID_HOME}/cmdline-tools \
    && unzip -q /tmp/commandlinetools.zip -d ${ANDROID_HOME}/cmdline-tools \
    && mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest \
    && rm /tmp/commandlinetools.zip

# SDK platform + build-tools (downloaded on the host, sha1-verified)
COPY platform-35_r02.zip /tmp/platform.zip
COPY build-tools_r35_linux.zip /tmp/build-tools.zip
RUN mkdir -p ${ANDROID_HOME}/platforms ${ANDROID_HOME}/build-tools \
    && unzip -q /tmp/platform.zip -d /tmp/pkgs \
    && mv /tmp/pkgs/android-35 ${ANDROID_HOME}/platforms/android-35 \
    && unzip -q /tmp/build-tools.zip -d /tmp/bt \
    && mv /tmp/bt/android-15 ${ANDROID_HOME}/build-tools/35.0.0 \
    && rm -rf /tmp/pkgs /tmp/bt /tmp/platform.zip /tmp/build-tools.zip

# Gradle 8.9 (copied from the official image, no download)
COPY --from=gradle /opt/gradle /opt/gradle
RUN ln -sf /opt/gradle/bin/gradle /usr/local/bin/gradle

WORKDIR /workspace
CMD ["bash"]
