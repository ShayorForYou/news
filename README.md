# News

[![CI](https://github.com/ShayorForYou/news/actions/workflows/ci.yml/badge.svg)](https://github.com/ShayorForYou/news/actions/workflows/ci.yml)

**Meridian** is a news app for Android 8.0 and later. It reads stories straight from publishers' own feeds and receives breaking news live from verified newsroom accounts. No account, no server and no API key.

## What it does

**Today**
- A black ticker of the latest headlines, breaking news first. It stays at the top while you scroll, rests under your finger, can be pushed along, and opens the story you tap.
- The stories that matter most as large pictures to swipe through.
- Videos from verified newsrooms, played inside the app one at a time. They begin silent, and don't start by themselves on mobile data while the data saver is on.
- What just came in on small panes of glass, more if you ask.
- The same event from several outlets becomes one story, with the number of outlets on it.

**Topics** has a page per subject. By day its colour washes over the background as you swipe.

**Live** shows posts from verified newsrooms (Reuters, AP, CNN, Bloomberg and others) in the second they are published, with filters for breaking news and videos.

**Reading**
- The text of a story without clutter, in a serif or sans typeface and nine sizes.
- Read aloud, with the current paragraph lit.
- "How others tell it": the same event in other outlets' words.
- Saved stories keep their text for reading offline.
- Subscriber stories stay with their publisher. The app shows the summary and links to the site.

**Alerts**
- Breaking news, each event announced once however many outlets report it.
- Words you follow, and silent alerts at night.
- A morning briefing in one notification. Tapping it opens the same stories with full headlines and summaries.
- Banners instead of notifications while the app is open.

**Yours to shape:** 51 sources in English and Bangla, any other site with an RSS or Atom feed, topics, muted words, light, dark or automatic theme, and a mobile data saver.

## How alerts arrive

| | When | How |
|---|---|---|
| Standard | Every 15 minutes to 3 hours, as you choose. Android may delay it to save battery | WorkManager loads the feeds |
| Instant (off by default) | Within seconds | A foreground service keeps a connection to [Jetstream](https://github.com/bluesky-social/jetstream), Bluesky's public event stream, filtered to the newsroom accounts in the catalogue |

A story counts as breaking when its outlet labels it so, or when at least four outlets report the same event within four hours.

## Updates

Settings shows the installed version and checks for a newer one when asked. It reads the latest GitHub release of this repository, shows its notes, downloads the APK, compares its SHA-256 with the one GitHub lists and hands it to Android, which asks for confirmation and accepts only an APK signed with the same key. The file is deleted when the updated app first starts. This works while the repository is public.

## Building

Needs the Android SDK and Java 17 or later to start Gradle, which then fetches JDK 25 if it is missing.

```sh
./gradlew installRelease                  # the optimised app
./gradlew installRelease -Ptrial          # a copy that installs beside it, for testing
./gradlew testDebugUnitTest lintDebug
```

Without a release key, local builds are signed with the debug key. Android will not install a build signed with one key over a build signed with the other: uninstall the first, which also removes its saved stories and settings.

| Where in `app/src/main/java/com/shayor/meridian` | What |
|---|---|
| `data/` | Sources, feed parser, grouping, storage, article reader, live wire, settings |
| `alerts/` | Which stories to announce, notifications, background work |
| `ui/kit/` | The design system: theme, backdrop, controls, icons |
| `ui/screens/` | The screens |

To add a source for everyone, add an entry to `data/Catalog.kt`.

## Builds and releases

[`ci.yml`](.github/workflows/ci.yml) runs the tests and lint, and builds the app.

| When | Result |
|---|---|
| Pull request to `main` | Checks only |
| Push to `main` | A signed APK, under "Artifacts" on the run's page for 30 days |
| A tag equal to `versionName`, such as `1.0.0` | A signed APK, published as a GitHub release |

To release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, describe the changes in `.github/release-notes/<version>.md` (the app shows this text with the update), push to `main`, then:

```sh
git tag 1.0.0 && git push origin 1.0.0
```

Signing uses the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

## Before publishing on Google Play

- Google asks for a declaration for the `specialUse` foreground service. The reason is in the manifest.
- Remove the updater and `REQUEST_INSTALL_PACKAGES`. Google Play does not allow apps that update themselves.
- Check each publisher's terms for feeds and for showing article text, above all for commercial use.

## Credits

[Newsreader](https://github.com/productiontype/Newsreader) and [Outfit](https://github.com/Outfitio/Outfit-Fonts), both under the SIL Open Font License (see `licenses/`). Stories, pictures and names belong to their publishers, who are not affiliated with this app.
