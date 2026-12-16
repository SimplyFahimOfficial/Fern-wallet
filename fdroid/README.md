# F-Droid readiness: Fern Wallet

Application ID: `com.fernwallet.app`

## Distribution boundary

The `foss` product flavor (`app/build.gradle.kts`) is the F-Droid build. It has the same application ID, code and
signing key as the `play` flavor, so a user can move between stores as an update. It must never contain a proprietary
Google library: the build fails if one reaches its runtime classpath, and `.github/workflows/fdroid-readiness.yml`
audits the sources for the same names. Add a Play-only integration as `playImplementation` and put its code in
`app/src/play`.

## State

| Requirement | State |
|---|---|
| FOSS licence for the app | GPL-3.0 (`LICENSE`) |
| No proprietary SDK in the build | done for `foss` (Gradle guard; no gms/play/firebase in dex or SBOM) |
| No prebuilt binaries in `app/` | none (audit workflow) |
| No signing secrets needed | done: without `SIGNING_*` the release APK is unsigned |
| No encrypted dependency block | done: `dependenciesInfo.includeInApk = false` |
| No network permission | done, enforced by `scripts/ci/check_apk_policy.py` |
| Build recipe | draft: `fdroid/com.fernwallet.app.yml` (no `Builds:` entry before the first release tag) |
| `fdroid lint` / `fdroid build` / scanner | **not run** |
| Asset licences | **open**: Iconsax V1 icons, see `ICON_LICENSES.md` |
| First published release | **open** |

Build locally the way F-Droid does: `./gradlew :app:assembleFossRelease` with no `SIGNING_*` set gives
`app/build/outputs/apk/foss/release/app-foss-release-unsigned.apk`.

## Path to the official repository

1. Resolve the icon licence question.
2. Publish a stable release; add its `Builds:` entry (versionName, versionCode, tag) to the recipe.
3. Run `fdroid lint com.fernwallet.app` and `fdroid build -v -l com.fernwallet.app` in a fdroiddata checkout
   (JDK 21), and the scanner.
4. Submit a merge request to `https://gitlab.com/fdroid/fdroiddata`. GitHub Actions here cannot add the app to the
   catalogue.

The F-Droid signing key is separate from the Play upload key and the GitHub release key. Do not expose the release
signing secrets to F-Droid jobs; F-Droid signs official-repository APKs itself.
