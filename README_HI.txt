AMITIC VR 4.0 — Android hand-controlled immersive workspace

Implemented in this build:
- Full-screen single-view VR workspace; no left/right split-screen.
- Front-camera hand tracking powered by MediaPipe Gesture Recognizer.
- Air pointer follows the index fingertip.
- Thumb + index pinch grabs and repositions the active floating panel.
- Pinch opening changes panel size.
- Open Palm shows the panel; Closed Fist hides it.
- Victory enters the immersive single-screen workspace.
- Thumb Up opens Cinema mode.
- Point Up and air-swipe gestures open/close the phone app library.
- Searchable installed-app launcher with app icons.
- App launch requests freeform window bounds / adjacent placement on Android builds that support it (for example compatible desktop modes).
- Gyroscope orientation feedback for AR/MOTION modes.
- Full-screen landscape layout and immersive system bars.

Gesture guide:
- OPEN PALM: show panel
- CLOSED FIST: hide panel
- PINCH + MOVE: grab and reposition the active panel
- PINCH OPEN/CLOSE: resize the active panel
- VICTORY: enter single-screen VR workspace
- THUMB UP: Cinema mode
- POINT UP: open app library
- AIR SWIPE RIGHT/DOWN: open app library
- AIR SWIPE LEFT/UP: close app library
- THUMB DOWN: return to hands-free mode

Important limitations:
- This is a phone-based hand-tracking workspace, not a Meta Quest 3 replacement or an exact copy of Meta's proprietary UI.
- It is not stereoscopic headset rendering, full 6DoF room tracking, or a spatial operating system.
- Arbitrary third-party Android apps cannot be embedded as independent floating windows inside this app. The launcher requests Android freeform/adjacent window placement; the device OS must support and allow it. On ordinary phone mode, apps may still open full-screen.
- Gesture accuracy depends on front-camera lighting, hand visibility, camera performance and device hardware. Actual behavior must be tested on the target phone.
- The camera permission is required for hand tracking.

Build:
- Android / Kotlin, compileSdk 35, minSdk 26, targetSdk 35.
- CameraX + MediaPipe Gesture Recognizer.
- GitHub Actions workflow: .github/workflows/build-apk.yml
- APK uses the project's stable debug signing key; this is a debug build, not a Play Store release.

Install:
1. Download the APK artifact from the successful GitHub Actions run.
2. Open the APK on Android.
3. Allow installation from the browser/file manager if Android asks.
4. Open AMITIC VR and grant Camera permission.
5. Keep your hand visible in front of the front camera; use the gesture guide.


AMITIC VR 4.1: hand pointer, pinch select/double pinch/hold, two-hand zoom and orbit, universal menu, recenter, palm status HUD (time, battery, network), app library and gesture feedback. Network status requires ACCESS_NETWORK_STATE permission.
