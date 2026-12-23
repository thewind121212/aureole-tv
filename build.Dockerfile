# Build environment for the Aureole Android TV app, so the host needs no JDK or SDK.
# docker build -f android-tv/build.Dockerfile -t aureole-android-build android-tv
FROM eclipse-temurin:17-jdk
ENV ANDROID_HOME=/opt/android-sdk GRADLE_USER_HOME=/cache/gradle
RUN apt-get update && apt-get install -y --no-install-recommends unzip curl && rm -rf /var/lib/apt/lists/*
RUN mkdir -p $ANDROID_HOME/cmdline-tools && cd /tmp \
    && curl -fsSL -o tools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip \
    && unzip -q tools.zip && mv cmdline-tools $ANDROID_HOME/cmdline-tools/latest && rm tools.zip
ENV PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools
RUN yes | sdkmanager --licenses >/dev/null \
    && sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0" >/dev/null
RUN cd /tmp && curl -fsSL -o gradle.zip https://services.gradle.org/distributions/gradle-8.11.1-bin.zip \
    && unzip -q gradle.zip -d /opt && rm gradle.zip
ENV PATH=$PATH:/opt/gradle-8.11.1/bin
WORKDIR /src
