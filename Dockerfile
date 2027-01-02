# Reproducible dual Host C++20 + Android build environment for ArbitalStar (Hardening #4)
# Pins JDK 17, Android NDK 28.2.13676358, CMake 3.22.1, Build-Tools 36.0.0, and C++20 host toolchains.
FROM eclipse-temurin:17-jdk-jammy

ARG CMDLINE_TOOLS_REV=13114758
ARG NDK_VERSION=28.2.13676358
ARG CMAKE_VERSION=3.22.1
ARG BUILD_TOOLS_VERSION=36.0.0
ARG PLATFORM_API=android-36

ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    ANDROID_NDK_HOME=/opt/android-sdk/ndk/${NDK_VERSION} \
    PATH=/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/android-sdk/build-tools/${BUILD_TOOLS_VERSION}:${PATH} \
    DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    ca-certificates \
    clang \
    clang-format \
    cmake \
    cppcheck \
    curl \
    git \
    ninja-build \
    python3 \
    unzip \
    && rm -rf /var/lib/apt/lists/*

RUN mkdir -p "${ANDROID_HOME}/cmdline-tools" \
    && curl -fsSL "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_REV}_latest.zip" -o /tmp/cmdline-tools.zip \
    && unzip -q /tmp/cmdline-tools.zip -d "${ANDROID_HOME}/cmdline-tools" \
    && mv "${ANDROID_HOME}/cmdline-tools/cmdline-tools" "${ANDROID_HOME}/cmdline-tools/latest" \
    && rm -f /tmp/cmdline-tools.zip \
    && yes | sdkmanager --sdk_root="${ANDROID_HOME}" --licenses >/dev/null || true \
    && sdkmanager --sdk_root="${ANDROID_HOME}" \
        "platform-tools" \
        "build-tools;${BUILD_TOOLS_VERSION}" \
        "platforms;${PLATFORM_API}" \
        "cmake;${CMAKE_VERSION}" \
        "ndk;${NDK_VERSION}"

WORKDIR /workspace
CMD ["/bin/bash"]
