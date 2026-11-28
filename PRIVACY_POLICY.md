# Privacy Policy - STORM SATURN

Last updated: 2026-11-28

STORM SATURN is a free, open-source Sega Saturn and ST-V emulator licensed under GNU GPLv3 (`GPL-3.0-or-later`) with zero advertisements, zero in-app purchases, zero tracking SDKs, and zero telemetry collection by the STORM SATURN developers.

## 1. Data Collected & Local Storage
- **No developer telemetry or analytics:** STORM SATURN does not collect, sell, or transmit usage analytics, crash telemetry, device fingerprints, or advertising identifiers to STORM TEAM servers or third-party analytics providers.
- **Local settings and game files:** ROM/ISO/CHD paths, controller profiles, skin selections, screen layouts, SRAM/Backup RAM saves, save states, shader caches, BIOS dumps, and user preferences are stored exclusively on your device.
- **Optional credentials & security:**
  - **RetroAchievements:** Your username and Connect API session token (`ra_token`) are encrypted at rest using **Android Keystore (`AES/GCM/NoPadding`)** on Android and **Windows DPAPI** (`ProtectedData`) on Windows x64. Credentials are transmitted solely to RetroAchievements (`https://retroachievements.org/dorequest.php`) when you explicitly sign in or sync achievements. Your password is never persisted to disk.
  - **Screen Translator (Android):** OCR runs locally on-device via Google ML Kit. External translation requests occur only if you manually enable and trigger translation.

## 2. External Network Endpoints & Server Jurisdictions
Network requests occur strictly for user-initiated or explicitly enabled features:
1. **STORM GAMES WORLD Games & Translations Database & Update Mirror:**
   - `stormgamesworld.ru` and `storm-games.world` (Russian Federation) - Games catalog (`platformId = 246`), Russian translations verification/update badges, program page, and release mirror downloads.
2. **RetroAchievements Integration (optional, opt-in):**
   - `retroachievements.org` and `media.retroachievements.org` (United States) - Authentication, game hash identification, achievement unlocks, leaderboards, rich presence, and badge icons.
   - All requests use the unique client identifier `STORM_SATURN/1.0.0 (<OS>) <Core>/<Ver>`.
3. **GitHub Updates, Releases & GPU Driver Database:**
   - `github.com`, `api.github.com`, and `raw.githubusercontent.com` (United States) - App update checks, release package downloads, and `STORM_DRIVER` GPU driver manifest/downloads.
4. **Libretro Boxart & Assets (optional, opt-in):**
   - `thumbnails.libretro.com` and `buildbot.libretro.com` (United States / CDN) - Optional Sega Saturn boxart thumbnails and core/shader metadata.

## 3. Data Retention Periods
- **Local data on your device** (configuration, saves, caches, Offline Ledger, and encrypted RetroAchievements token) remains stored locally until you sign out, clear app data, or uninstall STORM SATURN.
- **RetroAchievements account data** (achievements, leaderboards, rich presence) is governed by the [RetroAchievements Privacy Policy](https://retroachievements.org/terms).
- **Zero retention by STORM TEAM:** STORM TEAM operates no user accounts, cloud save databases, or telemetry logs for STORM SATURN; retention on developer servers is **0 days**.

## 4. Third-Party Services & Children's Privacy
- Because STORM SATURN collects no developer telemetry and displays no advertisements, no third-party ad networks or analytics processors receive your personal data.
- Users remain responsible for the privacy policies of optional external services they explicitly enable (such as RetroAchievements).

## 5. GDPR & User Rights
Under GDPR and applicable privacy laws, because all STORM SATURN state is stored locally on your device:
- **Access & Portability:** You have full direct file access to all configuration files, saves, save states, and logs inside your local STORM SATURN data directory.
- **Erasure ("Right to be Forgotten"):** Signing out of RetroAchievements immediately clears stored encrypted tokens, and uninstalling or deleting the STORM SATURN data directory erases 100% of local data.
- For privacy inquiries, open an issue at https://github.com/ReiKatari/STORM_SATURN/issues or contact STORM TEAM via https://stormgamesworld.ru.
