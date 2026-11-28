# WMC IPTV

Native Android TV IPTV player, targeting Android 8+ and ARMv7/ARM64.

## First milestone
- Kotlin + AndroidX Media3 ExoPlayer
- M3U/M3U8 channel parsing
- China-oriented channel filtering
- D-pad friendly list and player layout
- XMLTV EPG source integration is being expanded; missing EPG never blocks playback
- GitHub Actions APK build

## Build
Open this project in Android Studio or run:
`gradle :app:assembleDebug`

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Public source references
- cs3306/IPTV-Sources (MIT; playlist generated from public upstreams): https://github.com/cs3306/IPTV-Sources
- BurningC4/Chinese-IPTV (playlist and XMLTV endpoint; upstream IPv4 list notes may be stale): https://github.com/BurningC4/Chinese-IPTV

Channel links are third-party streams. Availability, authorization and regional accessibility vary. The app does not host or redistribute video.
