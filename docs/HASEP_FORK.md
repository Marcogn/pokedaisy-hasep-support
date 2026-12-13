# The Hasep fork

Based on PokeDaisy by Lidor Itzhari - https://pokedaisy.com (source: https://gitlab.com/pokedaisy/pokedaisy; it was
https://github.com/lidor30/pokedaisy until that GitHub account was suspended, 2026-11-26)

This fork adds support for Hasep (Marcogn/pokehns-expansion-plus), a fork of Pokémon Heart and Soul. Everything else
is PokeDaisy's, merged in as upstream releases. Keep the fork's own changes small and in their own files, so the merges
stay mechanical.

## Why a table in the ROM

PokeDaisy recognises a ROM hack by its SHA-1 and reads it through addresses found by hand for that exact build
(`gamedata/gen3/hacks/heart_and_soul.toml`). Every Hasep build moves the RAM and the code (party +0x58, bag +0xC,
the code and the ROM tables by 0x20000 and more against Heart and Soul 2.0.6), so no fixed address list can follow its
releases. Instead the ROM carries a table the linker fills in (Hasep's `include/hasep_symbols.h`): a `HASEPSYM` header
right after the GF / RHH headers, then `{char name[44]; u32 value}` entries. The app reads the addresses by name.

The struct layouts are Heart and Soul 2.0.6's, pinned in the ROM by `STATIC_ASSERT`s behind a layout version
(`HasepSymbols.LAYOUT_VERSION`). So Hasep runs as `GameKind.HEART_AND_SOUL`: HnS's config, dex, guide, maps, art and
field tools, with the addresses swapped. A ROM with a newer layout or format than the app knows is not read at all
(`HasepSymbols.parse` returns null) rather than read wrong.

## What the fork changes

| Where | What |
| --- | --- |
| `shared/.../companion/data/Hasep.kt` | the table's parser, the config (`hasepConfig`), field items / PC / FLY (`hasepFieldItems`), FREE FLIGHT / the scenic FLY / FLY ON (`hasepFlight`), FLASH (`hasepFlash`) |
| `shared/.../companion/data/Poller.kt` | `detect`: a large BPEE ROM with the table is Hasep, before the SHA-1 list; `runningHasep` cleared for any other ROM; `knownShinyTarget` reads Hasep's species as National Dex ids |
| `shared/.../companion/data/Flash.kt` | `flashCandidatesFor`: Hasep's FLASH |
| `shared/.../companion/data/MonArt.kt` | the follower art: gSpeciesInfo from the table |
| `shared-ui/.../BattleInputController.kt` | the battle POKéMON switch: gPartyMenu / gPlayerParty from the table |
| `shared/src/commonMain/cpp/pk_wide.c` | `playerAvatar`: HnS / Hasep keep gPlayerAvatar 0x30 before gObjectEvents (bike / surf, AUTO-RUN) |
| `shared/.../companion/data/WideTables.kt` | EXPAND and the field reads: Hasep's row (`hasepWideRow`) handed to pk_wide.c under the ROM's CRC (`resolve`'s `hasepRow`) |
| `shared/.../companion/data/RomSupportClassifier.kt` | `isSupported`: a large BPEE ROM with the table is supported (the library, every host) |
| `AppUpdater.kt`, `AppUpdate.kt` | updates from this fork's releases; a notice once per new upstream release |
| `app/build.gradle.kts`, `strings.xml` | `applicationId` `com.pokedaisy.hasep`, version `<upstream>.<n>`, name "PokeDaisy Hasep"; `n3dsDownload` off by default (below) |
| `shared/.../companion/data/Gen3Mon.kt`, `shared/.../companion/data/NativeReader.kt` | `decodeBoxMon` takes the stat formula (`gen3Stats` by default); `readPcBoxes` passes `hasepArceusStats` while Hasep's ARCEUS FORMULAS is on, and keeps that in its cache key |
| `shared/.../companion/data/ActiveTables.kt` | the three item names Hasep appended (`itemNamesHasep`, ids 901 to 903) |
| `shared-ui/.../companion/WhatsNew.kt` | the fork's own release notes, newest first |
| `.github/workflows/release.yml` | a Run workflow button that tags `main` as `v<versionName>` (job `tag`) |
| `NOTICE`, `README.md`, docs/manual, `docs/ROM_FEATURES.md`, `website/src/data/compat.json` | the modification notice, Hasep's rows |
| `shared/src/androidUnitTest/.../HasepTest.kt`, `test-fixtures/hasep/fixtures/hasep*/` | the table, a new game, wild and trainer battles read through it (`shared/`, so it can't use the app's classes) |
| `shared/build.gradle.kts`, `app/build.gradle.kts` (its test resources), `scripts/check_no_fixtures.py` | `test-fixtures/hasep/` on the shared and app tests' resources; the fixture check lets those dumps stay tracked |
| `app/src/test/.../app/HasepLibraryTest.kt` | the library takes a Hasep ROM as supported (`CompanionSupport`, an app class) |

`shared/...` is `shared/src/commonMain/kotlin/com/pokedaisy/app` (PokeDaisy 1.7.0 moved the companion's data there; `shared-ui/...`
likewise). `companion/data` (so `Hasep.kt`) is also built by the `shared/` Kotlin Multiplatform module for iOS (PokeDaisy 1.6.0):
no `java.*` there (`crc32` from Hashes.kt, `decodeToString`, `kotlin.concurrent.Volatile`); CI's "Shared code for iOS" checks.

The code CRCs the field tools check (PC, FLY, FLASH, Repels) are computed from the running ROM itself: the table, not a
known build, vouches for those functions.

The bag's USE / GIVE / TAKE stay off (`bagActions = false` in `hasepFieldItems`): PokeDaisy 1.7.0 turned them on for Heart
and Soul 2.0.6 with its party's item-effect functions at 2.0.6's addresses, which Hasep moves. They come back once the table
names those functions and they've been checked headless on a Hasep build.

From Hasep 2.0.6.PLUS.12 the table also has what PokeDaisy 1.6.0's FREE FLIGHT needs (`hasepFlight`: Heart and Soul's
`FLIGHT_HEART_AND_SOUL` with the table's addresses, the map groups' sizes from `MAP_GROUP_COUNT`, the heal locations' table, size
and count; the movements, sounds and landing ground asserted in the ROM). An older table has no flight, and FLY stays the game's
own warp: Heart and Soul's record can't be used as it is, its addresses are 2.0.6's. RIDE ON isn't there: it works through PLAYER
LOOK, which Heart and Soul doesn't have.

From Hasep 2.0.6.PLUS.12 the table also has gSaveBlock3Ptr, SAVEBLOCK3_EXTRA_OPTIONS_OFFSET and ARCEUS_FORMULAS_MASK: Hasep's
ARCEUS FORMULAS option (off by default) swaps every Pokémon's stats for Pokémon Legends: Arceus' formula, so the PC boxes'
stats, which the app works out itself, use `hasepArceusStats` (Hasep's `src/pokemon.c`, single-precision floats and all;
`HasepTest` has values from that C) while the option is on, read live (`hasepArceusFormulasOn`). The party's stats are the
game's own, read from RAM. An older table reads as off. The save editor doesn't take Hasep (a 32 MB ROM).

From Hasep 2.0.6.PLUS.11 the table also has gEnemyParty (FOE TEAM, SHINY ODDS at SHINY_ODDS with the forced-shiny
bit), gPlayerAvatar (bike / surf) and the Repels' ids (the bag's Repels, SoulGold's way); a table without those names
reads as before. EXPAND and the field reads: `pk_wide_games.h` keys its native rows by ROM CRC, so `WideScreen.tablesCrc` hands
pk_wide.c Hasep's row through `pk_wide_add_derived` (the mechanism upstream uses for retail-engine hacks), built by
`hasepWideRow`: Heart and Soul's row with the table's addresses. PC anywhere, FLY, FLASH and EXPAND were each checked
headless on a Hasep build (docs/ROM_FEATURES.md's footnote ᴴ); none was tried on a device yet.

### Fixtures

PokeDaisy 1.7.0 took every game RAM dump out of its repository (test-fixtures/README.md: they're gitignored in
`test-fixtures/resources/fixtures/`, and `make check`'s `scripts/check_no_fixtures.py` fails on a tracked one). The fork
follows that for upstream's dumps; its own (Hasep's, which `HasepTest` reads) stay tracked in `test-fixtures/hasep/fixtures/`,
the one folder the check lets through. A new Hasep fixture goes there.

### CI on GitHub's runners

Upstream runs its CI on its own machine (GitLab); the fork's runs on GitHub's, which are slower. Two numbers differ there, in
`.github/workflows/ci.yml` only:

- **Stress**: the average time per tab switch may be 800 ms (`-PstressMsPerSwitch=800`, read by `ui-preview/src/render/Stress.kt`;
  400 without it, upstream's). PokeDaisy 1.7.0's companion takes ~480-570 ms there (~80 ms before 1.7.0). The memory and leak
  budgets are upstream's.
- **Co-op relay**: the deploy job runs only where `vars.GCP_WIF_PROVIDER` is set (upstream's relay server; the fork has none).
- **Shared code for iOS**: 120 minutes instead of 60 (1.7.0's native build took it past an hour; ~24 min before).

### Platforms

The fork ships Android (3DS games included), the 3DS homebrew app (`pokedaisy.3dsx` / `.cia`) and Windows. Linux and iOS
are left out of its GitHub workflows, the code stays as upstream's so merges stay plain:

- `release.yml`: no `ios`, `linux` or `linux-attach` job. A release's draft holds the APK, the 3DS app and its QR code
  and the Windows zip.
- `ci.yml`: no `ios-shared` or `ios-app` job.
- Removed: `linux.yml`, `libretro.yml`, `linux-ds-experiment.yml`, `ios-release.yml`, `nightly.yml` (it called upstream's workflows on the suspended `lidor30` account and failed every night). A merge where upstream changed one
  of them conflicts (modified upstream, deleted here): keep them deleted (`git rm`).

### 3DS games' core

PokeDaisy 1.7.0's release builds leave the 3DS core (`libpk_n3ds.so`) out of the APK and download it from
`pokedaisy.com/dl/v<versionName>/` (`NativePacks.kt`). That host is PokeDaisy's and has no fork versions, so the fork turns
`n3dsDownload` off by default (app/build.gradle.kts): a build with the 3DS module keeps the core inside the APK, about
35 MB more. `scripts/ci/android_release.sh` (PokeDaisy's GitLab release) expects the download and isn't used by the fork.

The fork's GitHub release builds it in: `.github/actions/release-build` checks Azahar out (recursively, after the Gradle
wrapper check, which its SDL copy's sample wrapper would fail), installs CMake 3.31.6 for it and fails a release APK without
`lib/arm64-v8a/libpk_n3ds.so` (Azahar is arm64 only: a 32-bit device has no 3DS games). The publish job's timeout is 150 min.
CI's unit tests and debug build stay without n3ds (`-Ppokedaisy.n3ds=false`, upstream's GitHub CI did the same): Azahar
is built only by a release, or `.github/workflows/release-dry-run.yml` (unsigned, on a PR touching the build or Azahar, or by hand; the Nightly that did it is off in the fork).

## Versions

`versionName` is PokeDaisy's version plus one more part: `1.5.0.1.1` is the first fork build on PokeDaisy 1.5.0.1
(PokeDaisy's own hotfixes have four parts, so the fork's part is always the last, whatever PokeDaisy's length).
PokeDaisy's version merged in is `BuildConfig.UPSTREAM_VERSION` (app/build.gradle.kts), which the upstream notice
compares with PokeDaisy's releases list on its website (`AppUpdater.UPSTREAM_RELEASES_API`, GitHub's JSON shape; the
fork's own updates still come from this repo's GitHub releases, `AppUpdater.RELEASES_API`). `versionCode` is PokeDaisy's times 100 plus the fork's part (PokeDaisy
1.5.0.1 is 20, so 2001). Both only grow, since PokeDaisy's do. After merging PokeDaisy X, set `UPSTREAM_VERSION` to X,
`versionName` to X.1 and `versionCode` to X's * 100 + 1; a later fork build on the same X bumps the last part.
WHAT'S NEW: a fork build has notes of its own (`WhatsNew.FORK`, which `isForkBuild` reads: 1.6.0.1 is the fork's first
build on 1.6.0, not a PokeDaisy hotfix), above PokeDaisy's. The first build on a PokeDaisy release is that release's notes
with the fork's line first (`onRelease`), so a player updating sees PokeDaisy's news too.

## Merging upstream

```sh
git remote add upstream https://gitlab.com/pokedaisy/pokedaisy.git   # once (GitHub's lidor30/pokedaisy is gone since 2026-11-26)
git fetch upstream --tags
git merge v<PokeDaisy version>   # a release tag, not main: main may hold unreleased work
# "refusing to merge unrelated histories": see below
# conflicts: keep upstream's side, then put the fork's lines above back in;
# versionCode / versionName: upstream's new ones turned into the fork's scheme
make gamedata && make test-quick
```

PokeDaisy's release tags on GitLab are rewritten histories without the old fixtures (CLAUDE.md: "The release tags are single
commits without the old fixtures"), so a tag may share no commit with the fork. Then merge against the commit in the new
tag's history whose tree is the last merged release's (fixtures aside) - for 1.7.0 that was `f0fdb7df0`, GitLab's 1.6.2.2 -
by grafting it onto the fork's last merged upstream commit for the merge only:

```sh
old=<the upstream commit the fork last merged>; base=<that release in the new tag's history>
git replace --graft $old $(git log -1 --format=%P $old) $base
git merge --no-commit --no-ff v<PokeDaisy version>
git replace -d $old
```

The merge commit's parents are real (the fork and the tag), so the next release tag that keeps this one's history merges plainly.

## Releasing

Bump `versionName` / `versionCode` on `main` first (Versions, above), then start the release one of two ways:

- **On GitHub**: Actions -> Release -> Run workflow, with "Use workflow from" on `main`. That run (job `tag`) only
  tags `main` as `v<versionName>` and starts the Release workflow again on the tag, as its own run in the list. It stops
  if the tag already exists (the version wasn't bumped) or if it's run on another branch.
- **With git**: `git tag v<versionName> origin/main && git push origin v<versionName>`.

Either way the release itself is upstream's `release.yml`, trimmed to the fork's platforms (Platforms, above): it checks the tag against `versionName`, runs CI,
builds the APK signed with the fork's key and puts up a **draft** release. Publish it on GitHub (Releases -> the draft
-> Publish release) and the app offers it as an update (drafts and pre-releases are skipped). The ROM-backed tests are
skipped without a ROM runner, and the release says so. It needs, once, a `release` environment with the secrets
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` and the variable `RELEASE_CERT_SHA256`
(docs/RELEASING.md). If that environment allows only `v*` tags, the button still works: the run that signs is the one on
the tag. A tag ruleset that keeps tag creation to the owner (RELEASING.md suggests one) would refuse the button's tag
unless GitHub Actions is on its bypass list. The website workflow fails in the fork for lack of its deploy secrets:
that's expected, the fork has no website.
