# filmLitSuite

Unified Android Gradle monorepo for the sibling film-emulation camera apps **phosLit** (stills) and **reelLit** (cinema video). Both apps maintain separate `applicationId`s so they install side-by-side on Android devices.

| Module | Application ID | Role | Rolling Release Tag |
| --- | --- | --- | --- |
| `:phosLit` (`phosLit/`) | `com.phoslit.app` | Still / photo camera (`.dng` + graded `.jpg`) | `phosLit-latest` |
| `:reelLit` (`reelLit/`) | `com.reellits.app` | Cinema video camera (`.mp4` H.264/HEVC + AAC) | `reelLit-latest` |

See [`docs/PHOSLIT_REELLIT_AGREEMENT.md`](docs/PHOSLIT_REELLIT_AGREEMENT.md) for the shared architecture, grading pipeline, `.phoslit` preset format, and parity contract.

## Toolchain

- Kotlin `2.0.21`, JVM `17`
- Android Gradle Plugin `8.7.3`, Gradle `8.10.2`
- `compileSdk = 35`, `minSdk = 31`, `targetSdk = 35`

## Common Commands

```bash
# Build both debug APKs
./gradlew assembleDebug

# Build or test a single app
./gradlew :phosLit:testDebugUnitTest :phosLit:assembleDebug
./gradlew :reelLit:assembleDebug

# Build release APKs (falls back to debug signing when KEYSTORE_PATH is unset)
./gradlew :phosLit:assembleRelease
./gradlew :reelLit:assembleRelease
```

## CI & GitHub Self-Updater Secrets

Workflows live in `.github/workflows/build-phoslit.yml` and `.github/workflows/build-reellit.yml` (path-filtered to their respective modules and shared Gradle root files). Configure these repository secrets in `Settings -> Secrets and variables -> Actions` for signed OTA releases:

- **phosLit:** `PHOSLIT_KEYSTORE_BASE64`, `PHOSLIT_KEYSTORE_PASSWORD`, `PHOSLIT_KEY_ALIAS`, `PHOSLIT_KEY_PASSWORD`
- **reelLit:** `REELLIT_KEYSTORE_BASE64`, `REELLIT_KEYSTORE_PASSWORD`, `REELLIT_KEY_ALIAS`, `REELLIT_KEY_PASSWORD`
- **Shared (if private repo):** `UPDATER_GITHUB_PAT`
