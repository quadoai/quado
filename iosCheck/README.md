# Quado Check (iPhone test app)

The first iPhone build: runs Quado's shared engine (QuadoCore, from `shared/`) on a real iPhone,
Phase A's proof, before the real screens (Phase B) and the real `iosApp/` (Phase C). It is named
`iosCheck` so `scripts/build-all.sh` and Jenkins never try to ship it.

On the Mac:
1. `./gradlew :shared:linkDebugFrameworkIosArm64` (from the repo root, `QUADRANT_DESKTOP_ONLY=1`)
2. Open `iosCheck/QuadoCheck.xcodeproj`, pick your team under Signing & Capabilities,
   plug in the iPhone, choose it as the run destination and press Run.

The bundle id is `com.quado.app.check`, never `com.quado.app`, so a free (personal team)
signature never claims the id the store app needs.
