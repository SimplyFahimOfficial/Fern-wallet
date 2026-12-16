# Store distribution

## Build flavors

One code base, two distribution flavors (`app/build.gradle.kts`, dimension `distribution`):

| | `foss` | `play` |
|---|---|---|
| Artifact | APK (`app-foss-release.apk`): GitHub releases, F-Droid | Android App Bundle (`app-play-release.aab`): Google Play |
| Application ID | `com.fernwallet.app` | `com.fernwallet.app` |
| Signed by `release.yml` with | the release key; unsigned when the `SIGNING_*` variables are not set | the same release key (the Play *upload* key) |
| `INTERNET` permission | no | no |
| Proprietary Google libraries | none, enforced: the build fails when one reaches the flavor's classpath | none today; may be added as `playImplementation` |
| Other variants | debug, demo, benchmark and baseline-profile builds | debug and release only |

Today the two contain the same classes (their dex files differ in one obfuscated name, because R8 naming is not
guaranteed to be bit-stable), so the split is a guard and a route, not a feature difference: the master plan's
`SUP-02` wanted the Play review call behind the `play` flavor, but the only caller was unreachable and was deleted
instead (there is no "rate us" card, and nothing to show a Play dialog). Play-only code, when there is some, goes in
`app/src/play`.

Never publish the same `versionCode` twice. Both flavors are built, signature-checked and policy-checked on every pull request
(`android-checks.yml`); `release.yml` ships the `foss` APK and the `play` bundle with both R8 mapping files.

### Updating between channels

The application ID is the same everywhere, so two copies never run side by side. Whether one copy updates the other
in place depends only on the **certificate that signed the installed copy**. Android refuses an update signed by a
different key (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), whatever the flavor:

| From to | In-place update? |
|---|---|
| GitHub APK to GitHub APK | yes: one Fern release key |
| GitHub APK to Google Play | **only if** the Play *app-signing* key is Fern's release certificate (see "App signing compatibility" below; Play re-signs what it delivers, `release.yml` signs the *upload*). Check it before the first upload |
| Google Play to GitHub APK | same condition |
| Official F-Droid to or from GitHub or Play | **no.** F-Droid builds the `foss` flavor from source and signs it with its own key (this repository's draft recipe does not use F-Droid's reproducible-build route, which could publish the Fern-signed APK) |

To move a wallet between channels where the table says no: **Settings → Backup data**, uninstall, install the other
build, **Settings → Import data**. A backup restores everything the app stores (backup format 4), including settings
and account images.


## Google Play

The `.github/workflows/play-publish.yml` workflow uploads the signed AAB attached to an existing stable GitHub release. It is deliberately manual and never builds or signs from a pull request.

One-time setup:

1. Create the app in Play Console with package name `com.fernwallet.app` and complete the initial Play Console setup. The first upload may need to be made manually.
2. Enable the Google Play Android Developer API in the Google Cloud project.
3. Configure Workload Identity Federation for GitHub Actions. Restrict the provider's attribute condition to this repository and the `play-store` GitHub environment. Do not create a downloadable service-account JSON key.
4. Create a service account with only the Play Console app permissions needed to upload releases for this app. Add it in Play Console API access.
5. Create a GitHub environment named `play-store`, restrict deployments to the default branch, and add required reviewers. Add these environment variables:
   - `PLAY_WIF_PROVIDER`: the full Workload Identity Provider resource name.
   - `PLAY_SERVICE_ACCOUNT`: the service-account email address.
6. Publish the GitHub draft release after reviewing it. Run **Actions → Publish to Google Play**, enter the same stable tag, and choose the track. Production uploads are created as drafts and still require a human to finish publishing in Play Console.

The Play upload uses the AAB already signed and verified by `release.yml`; it does not have access to the APK release-signing secrets.

**Target SDK:** Fern's `target-sdk` is 36 since PR-09 (it was 34), which is what Google Play requires for new apps and app updates submitted from 31 August 2026. The workflow reads the target SDK from the selected release tag and fails before authentication if it is below 36. The platform changes were reviewed in code and covered by JVM tests (see the master plan, `PLAT-02`); they have **not** been exercised on API 35 and 36 devices or emulators, so run the release smoke test and the checklist in `PLAT-02` on those before the first Play upload. The Google dependency bundle that used to be a second blocker is gone (see "Build flavors").

### Narrow Workload Identity Federation trust

Configure the OIDC provider to map these GitHub claims:

```
google.subject=assertion.sub
attribute.repository=assertion.repository
attribute.ref=assertion.ref
attribute.environment=assertion.environment
```

Set the provider condition to require all three values:
`assertion.repository == 'SimplyFahimOfficial/Fern-wallet'`,
`assertion.ref == 'refs/heads/main'`, and
`assertion.environment == 'play-store'`.

Grant the Google service account `roles/iam.workloadIdentityUser` to the provider's
`principalSet` for this repository. The `PLAY_WIF_PROVIDER` variable must contain the full
provider resource name:
`projects/PROJECT_NUMBER/locations/global/workloadIdentityPools/POOL_ID/providers/PROVIDER_ID`.
Do not grant this identity broad project-owner permissions.

### App signing compatibility

Google Play App Signing uses a separate app-signing key to sign APKs delivered to users; the
key that signs the AAB is the upload key. When enrolling, preserve the existing Fern signing
certificate as the Play app-signing key if users who installed Fern from GitHub must be able to
update that installation through Play. Configure the AAB upload certificate in Play Console as
the accepted upload key. Test the first release with internal testing before production.
Before the first upload, verify in Play Console **App integrity** that the **App signing key certificate SHA-256** matches `RELEASE_CERT_SHA256`. The upload-key fingerprint alone is not sufficient. If the app-signing fingerprint differs, stop: GitHub-installed users may not be able to update through Play.

## F-Droid status

The code is ready for a F-Droid build recipe, the submission is not made. What the repository guarantees:

- the `foss` flavor has no Google Play Services, Play Core or Firebase library (a Gradle check and the SBOM show it),
  no prebuilt binary in `app/`, GPL-3.0 licensed source, and no `INTERNET` permission;
- the release APK needs no signing secrets to build (it is left unsigned), and carries no encrypted dependency
  block (`dependenciesInfo.includeInApk = false`);
- `fdroid/com.fernwallet.app.yml` is the draft recipe (build with `gradle: foss`, JDK 21).

Still open, none of it done from this repository:

1. **Icon licence (owner decision).** The 305 `ic_vue_*` icons are Iconsax V1 files under a proprietary licence that
   forbids redistribution outside the publisher's site ([ICON_LICENSES.md](../ICON_LICENSES.md)). F-Droid reviews
   assets, and the question applies to every channel. Nothing was removed because the icons are saved user data.
2. A real `fdroid lint` and `fdroid build` run, and the F-Droid scanner (it was not run; it needs fdroidserver and a
   published tag), then the merge request to `fdroiddata`. The recipe has no `Builds:` entry until a release tag exists.
3. A first published release: the version in `gradle/libs.versions.toml` is still `2025.07.17` / `206`, the last
   upstream value; `prepare_release.yml` sets the real one.

Do not treat a successful GitHub APK build as F-Droid eligibility; F-Droid signs its own APKs and is not an upload target.
