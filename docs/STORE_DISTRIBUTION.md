# Store distribution

## Build flavors

One code base, two distribution flavors (`app/build.gradle.kts`, dimension `distribution`):

| | `foss` | `play` |
|---|---|---|
| Artifact | APK (`app-foss-release.apk`): GitHub releases, F-Droid | Android App Bundle (`app-play-release.aab`): Google Play |
| Application ID | `dev.fern.wallet` | `dev.fern.wallet` |
| Signed by `release.yml` with | the release key; unsigned when the `SIGNING_*` variables are not set | the same release key (the Play *upload* key) |
| `INTERNET` permission | yes, only for the one-time logo import | yes, the same |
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

To move a wallet between channels where the table says no, **do not uninstall until the backup is checked**: uninstalling
deletes the app's data, and a backup is not a copy of everything.

1. **Settings → Backup data.** Save the file somewhere that is not Fern's own storage, and keep it until the move is done.
   If it is encrypted, the password is the only way to open it and cannot be recovered.
2. **Read the confirmation.** If it says images were left out, those account images (logos and card backgrounds) are *not* in
   the file: a backup holds at most 512 images and 64 MiB in total, and an image beyond that, or one that has gone missing,
   is left out and counted (`docs/BACKUP_FORMAT.md`). If you need them, keep your own copy of those pictures before you
   uninstall; the app cannot get them back from the backup.
3. Uninstall, install the other build, then **Settings → Import data** and pick the file.
4. **Set these up again, they are never in a backup:**
   - scheduled backups: the folder, the schedule and a saved password (the folder access grant belongs to the old install,
     so choose the folder again);
   - app lock timeout, "Hide in recents", "Block screenshots" (a backup can turn the app lock *on*, never off, and restores no
     other security setting);
   - the launcher icon you picked, any widgets, shortcuts and the Quick Settings tile;
   - recent searches and saved report filters, and one-time flags (the accepted disclaimer, dismissed cards, the
     notification permission, which Android asks for again).

   What a backup does restore: every table (accounts, transactions, budgets, loans, planned payments, tags, cards, settings),
   exchange rates, the appearance and the feature switches, and these preferences: show notifications, reminder days, hide
   balance, hide income, transfers as income and expense, start day of the month, category sort order. Check the totals of a
   few accounts against the old install before you delete the file.



## Google Play

Store screenshots are `fastlane/metadata/android/en-US/images/phoneScreenshots/1.png`–`8.png` (Play's maximum is 8). The
owner designs them outside this repository; to refresh them, replace the PNGs (no alpha channel). The README shows
rounded copies of them and of `docs/branding/cover.png`: run `python3 scripts/readme_screenshots.py` after a change.

The `.github/workflows/play-publish.yml` workflow uploads the signed AAB attached to an existing stable GitHub release. It is deliberately manual and never builds or signs from a pull request.

One-time setup:

1. Create the app in Play Console with package name `dev.fern.wallet` and complete the initial Play Console setup. The first upload may need to be made manually.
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

Brand logos (`app/src/brandLogos`) are left out of the F-Droid build by the recipe's `rm:`; GitHub and Play builds keep them.

The code is ready for a F-Droid build recipe, the submission is not made. What the repository guarantees:

- the `foss` flavor has no Google Play Services, Play Core or Firebase library (a Gradle check and the SBOM show it),
  no prebuilt binary in `app/`, GPL-3.0 licensed source, and an `INTERNET` permission that only the user-started logo
  import uses (the F-Droid "network" anti-feature question is the owner's to answer; nothing runs in the background);
- the release APK needs no signing secrets to build (it is left unsigned), and carries no encrypted dependency
  block (`dependenciesInfo.includeInApk = false`);
- `fdroid/dev.fern.wallet.yml` is the draft recipe (build with `gradle: foss`, JDK 21).

Still open, none of it done from this repository:

1. A real `fdroid lint` and `fdroid build` run, and the F-Droid scanner (it was not run; it needs fdroidserver and a
   published tag), then the merge request to `fdroiddata`. The recipe has no `Builds:` entry until a release tag exists.
2. A first published release: `gradle/libs.versions.toml` is at `1.0.0` / `1`, waiting for the `v1.0.0` tag
   ([RELEASE.md](RELEASE.md#cutting-a-release)).

Do not treat a successful GitHub APK build as F-Droid eligibility; F-Droid signs its own APKs and is not an upload target.
