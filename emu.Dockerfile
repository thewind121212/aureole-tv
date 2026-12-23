# Headless Android TV x86_64 Emulator image for real E2E testing with /dev/kvm.
FROM aureole-android-build:latest
RUN apt-get update && apt-get install -y --no-install-recommends \
    libpulse0 libnss3 libxcomposite1 libxdamage1 libxfixes3 libxrandr2 \
    libasound2t64 libgl1 libglib2.0-0 libstdc++6 zlib1g && rm -rf /var/lib/apt/lists/*
RUN yes | sdkmanager "emulator" "system-images;android-36;android-tv;x86_64" >/dev/null
ENV PATH=$PATH:$ANDROID_HOME/emulator
RUN echo "no" | avdmanager create avd -n tv_1080p \
    -k "system-images;android-36;android-tv;x86_64" \
    --device "tv_1080p" --force
RUN printf '\nhw.ramSize=2048\nhw.lcd.width=1920\nhw.lcd.height=1080\nhw.lcd.density=320\nhw.gpu.enabled=yes\nhw.gpu.mode=swiftshader_indirect\nhw.keyboard=yes\nhw.dPad=yes\n' >> /root/.android/avd/tv_1080p.avd/config.ini
