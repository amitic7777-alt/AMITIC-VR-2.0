AMITIC VR 2.0 — Phone prototype

इस version में:
- Rear camera live preview (permission मिलने के बाद)
- Landscape immersive fullscreen
- Gyroscope sensor availability/status
- Floating demo panel जिसे touch से drag किया जा सकता है
- दो उँगलियों से panel resize किया जा सकता है
- GitHub Actions workflow से cloud में debug APK build

महत्वपूर्ण:
- यह Meta Quest 3 का पूरा replacement नहीं है।
- अभी असली hand tracking / pinch-in-air / grab / hand-menu gestures शामिल नहीं हैं।
- Panel को उँगलियों से चलाया जाता है, हवा में हाथ दिखाकर नहीं।
- Gyroscope status/motion signal prototype है; यह अभी 3D world का पूर्ण head-tracked rendering नहीं करता।
- Rear camera preview के साथ उसी rear camera से हाथों की tracking अलग से संभव नहीं; उसके लिए front camera या external tracking hardware तथा dedicated ML implementation चाहिए।
- YouTube floating playback / DRM-protected video embedding शामिल नहीं है।
- Phone-only prototype है; VR headset mode बाद में अलग से implement और test होगा।

फोन से cloud APK build:
1. ZIP को डाउनलोड और extract करने के लिए Android पर कोई ZIP/file manager app इस्तेमाल करें।
2. GitHub पर sign in करें और नया public/private repository AMITIC-VR-2.0 बनाएँ।
3. Extracted project की सभी files/folders upload करें। Hidden .github/workflows/build-apk.yml भी upload होना चाहिए।
4. Commit to main करें।
5. Repository > Actions > Build AMITIC VR APK खोलें।
6. Workflow run होने दें। हरे Success status के बाद run खोलें।
7. Artifacts में AMITIC-VR-2.0-debug-APK डाउनलोड करें। ZIP artifact extract करें; अंदर app-debug.apk होगा।
8. APK खोलें और Android prompt आने पर उस source से install permission दें।

अगर Actions workflow नहीं दिखे:
- Repository > Actions में workflows enable करें।
- `.github/workflows/build-apk.yml` path सही है या नहीं जाँचें।
- सभी files repository के root पर हों, किसी extra nested folder के अंदर नहीं।

Build settings:
- Kotlin / AndroidX CameraX
- compileSdk 35, minSdk 26, targetSdk 35
- applicationId com.amitic.vr
- versionName 2.0
