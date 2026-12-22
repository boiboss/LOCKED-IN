# Pause
app/src/main/
  AndroidManifest.xml
  res/xml/accessibility_service_config.xml, res/values/strings.xml
  java/com/pause/app/
    data/Data.kt          Room + repository (manual DI)
    service/PauseService.kt  interception + timers
    ui/Home.kt            permissions, dashboard, app picker
    ui/Gate.kt            question overlay

Setup: Android Studio "Empty Activity" (Compose), package com.pause.app, minSdk 29.
Add: room-runtime, room-ktx, room-compiler (KSP), lifecycle-runtime-compose,
lifecycle-viewmodel-compose, activity-compose, material3.
Sideloaded on Android 13+: App info > menu > Allow restricted settings.
Play Store: AccessibilityService use needs a declaration and prominent disclosure.
