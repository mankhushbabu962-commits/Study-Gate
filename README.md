# FocusGate (v16 — Clean White & Royal Blue Edition + All Bug Fixes)

- **Clean White & Royal Blue Theme:** `#F8FAFC` crisp white background, `#FFFFFF` elevated cards, `#1D4ED8` royal blue buttons & featured cards, and `#DBEAFE` / `#EFF6FF` soft blue accents.
- **Silent Speech Bubble Mode (Zero Voice/TTS):** `PetVoiceEngine.kt`, Android TTS, `SpeechRecognizer`, and `RECORD_AUDIO` permission are completely removed. Characters gently wander while idle, react playfully when tapped with directional speech bubbles + silent WebP motion, and never dismiss lock overlays on tap.
- **Modern 3-Column Pets / GIF Card Grid:** All 17 animated buddy avatars arranged in a 3-column card grid with a live animated WebP preview on selection.
- **New Royal Blue 'F' Portal Ribbon Logo:** `app_logo_img.png` and all `mipmap-*` launcher icons (`ic_launcher`, `ic_launcher_round`, `ic_launcher_foreground`) on pure `#FFFFFF` white.
- **Merged v16 Fixes + Additional Audit Fixes:**
  - Visible-only & proximity-checked uninstall and Settings tamper detection (eliminates home-screen & Settings-list white-flash popups).
  - Hardened 900ms foreground watchdog (respects notification shade, unlock grace, Recents, and `onInterrupt`), decoupled from optional Battery/Admin/Usage exemptions, plus `com.facebook.aura` & `com.instagram.lite`.
  - Safe `triggerTamperBlock()` (re-checks foreground package after 400ms before sending Home) and explicit `isTamper` flag.
  - Hardened YouTube guard & JVM-tested `YouTubeClassifier`: blocks Shorts, non-study long videos, short-title session bypasses, and study-tagged comedy/meme/dance/crypto videos, while allowing genuine lecture series (`Episode` / `Movie Explanation`).
  - Safe `"ब्लॉक करें"` dashboard action with confirmation dialog, last-Study-App protection, and real explicit YouTube blocking.
  - Actionable dashboard permission-fix banner when Usage Access / Battery / Device Admin is revoked.
  - Fixed `FloatingPetOverlayManager` wander animator cancel bug & overlay `pendingShow` race guards.
- **Seamless In-Place Updates:** Same `applicationId` (`com.padhai.focusgate`), same `app/focusgate-signing.jks`, and bumped `versionCode = 2000 + github.run_number` (`FocusGate-v17-APK`).
