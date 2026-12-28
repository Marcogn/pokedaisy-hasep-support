# The Hasep fork

Based on PokeDaisy by Lidor Itzhari - https://pokedaisy.com (source: https://gitlab.com/pokedaisy/pokedaisy; it was
https://github.com/lidor30/pokedaisy until that GitHub account was suspended, 2026-11-26)

This fork added support for Hasep (Marcogn/pokehns-expansion-plus), a fork of Pokémon Heart and Soul. **PokeDaisy has read
Hasep by itself since 1.7.1**: the fork's code was merged upstream on 2026-12-02 (`Hasep.kt`, its hooks, tests and notes), and
the two apps read it alike. What's left here is a build of its own (its name, version and updates) and a place to try Hasep's
next names before they go upstream. Everything is PokeDaisy's, merged in as upstream releases. Keep the fork's own changes
small, so the merges stay mechanical; a change to Hasep's support is worth sending upstream.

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
| `AppUpdater.kt`, `AppUpdate.kt` | updates from this fork's releases; a notice once per new upstream release |
| `app/build.gradle.kts`, `strings.xml` | `applicationId` `com.pokedaisy.hasep`, version `<upstream>.<n>`, name "PokeDaisy Hasep"; `n3dsDownload` off by default (below) |
| `shared/.../companion/data/Hasep.kt` | upstream's, plus the names of the items Hasep appended after 903 (`itemNamesHasep`, `HasepTableTest`) and what 2.0.6.PLUS.22's table adds (below), with hooks in `Gen3Mon`, `NativeReader`, `QuickHatch`, `Missions`, `RomMissionText` and `MissionsScreen` |
| `shared/.../companion/data/QuestBook.kt` | Hasep's quest book for MISSIONS |
| `shared-ui/.../companion/WhatsNew.kt` | the fork's own release notes, newest first |
| `.github/` | a Run workflow button that tags `main` as `v<versionName>` (job `tag`), the platforms and numbers below |
| `NOTICE`, `README.md`, `CLAUDE.md` | the modification notice and the fork's section |
| `test-fixtures/hasep/fixtures/hasep*/`, `shared/build.gradle.kts`, `app/build.gradle.kts` (test resources), `scripts/check_no_fixtures.py` | the dumps `HasepTest` reads, tracked here; the fixture check lets them through |

Upstream's now, so take its side in a merge: Hasep's hooks in Poller, Flash, MonArt, BattleInputController, `pk_wide.c`,
WideTables, RomSupportClassifier, Gen3Mon, NativeReader and ActiveTables, `HasepTest` / `HasepTableTest` / `HasepLibraryTest`,
Hasep's rows in docs/ROM_FEATURES.md, the manual, `support/` and compat.json. How they work is below.

`shared/...` is `shared/src/commonMain/kotlin/com/pokedaisy/app` (PokeDaisy 1.7.0 moved the companion's data there; `shared-ui/...`
likewise). `companion/data` (so `Hasep.kt`) is also built by the `shared/` Kotlin Multiplatform module for iOS (PokeDaisy 1.6.0):
no `java.*` there (`crc32` from Hashes.kt, `decodeToString`, `kotlin.concurrent.Volatile`); CI's "Shared code for iOS" checks.

The code CRCs the field tools check (PC, FLY, FLASH, Repels) are computed from the running ROM itself: the table, not a
known build, vouches for those functions.

From Hasep 2.0.6.PLUS.22 the table also has (each one off with an older table, `HasepPlus22Test`):

- **USE / GIVE / TAKE**: `HasepApp_UseItemOnMon` stands for the item effect. Not `ExecuteTableBasedItemEffect`: it takes six
  arguments here, and the party menu's own rules (the challenge that blocks EV items) aren't in it. GetMonData's field ids come from the
  table's MON_DATA_MOVE1 / MON_DATA_IS_EGG: Hasep's are one past Heart and Soul's.
- **The move being learned**: the offsets into the summary's struct are the table's. Hasep's struct is 0x800 bytes shorter
  before them than 2.0.6's.
- **QUICK HATCH** (`SAVEBLOCK1_DAYCARE_STEPS_OFFSET`), **TRADE EVOS** (`hasepTradeEvo`) and the hour HERE reads (`gLocalTime`).
- **BOXES**: `PcStorageLayout.expansionBox` reads what newer expansion keeps in vanilla's 80 bytes: a Mint's nature, hyper
  training, the HP lost and the status it was put away with, a forced shininess, a nickname of 12. The stats follow Hasep's
  `CalculateMonStats`, ARCEUS FORMULAS and its same-base-stats challenge (`gHasepEqualizedBaseStat`) included: a new term
  there needs one in `readPcBoxes`. Look only: BoxSwap stays off.
- **GIVE and TAKE** leave an item that changes the Pokémon's form (Arceus' Plates, Giratina's Griseous Core) to the game's menu, which changes the
  form right after; `SetMonData` alone doesn't. `changesForm` reads each species' own table (`gSpeciesInfo` +0xAC).
- **MISSIONS**: `QuestBook` reads the copy of the quest book the ROM keeps in RAM (its `include/hasep_app.h`). Most of the 54 quests
  work out their state in code, so the ROM does it over some frames, and leaves out what the book holds back: the app
  can't show a secret it never gets. `gHasepQuestsReady` is 0 until the first copy is done: about a second in the
  field on a new game, about ten on a save with a full Pokédex (the slow quests are read over several frames).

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

- **Stress**: the average time per tab switch may be 1400 ms (`-PstressMsPerSwitch=1400`, read by
  `ui-preview/src/render/Stress.kt`; 400 without it, upstream's). PokeDaisy 1.7.2's companion takes ~760-1030 ms there: its
  redesign (`289b856f0`) draws about half as much again (it was ~270-570 ms, budget 800), and ~95% of the time is Skia drawing
  in software, without a GPU. The memory and leak budgets are upstream's.
- **Shared code for iOS**: 120 minutes instead of 60 (1.7.0's native build took it past an hour; ~24 min before).

### Platforms

The fork ships Android (3DS games included), the 3DS homebrew app (`pokedaisy.3dsx` / `.cia`) and Windows. Linux and iOS
are left out of its GitHub workflows, the code stays as upstream's so merges stay plain:

- `release.yml`: no `ios`, `linux` or `linux-attach` job. A release's draft holds the APK, the 3DS app and its QR code
  and the Windows zip.
- `ci.yml`: no `ios-shared` or `ios-app` job.
- `windows.yml` runs upstream's `scripts/ci/windows.sh`, with the submodules of upstream's GitLab job but Azahar: the fork's
  Windows zip has no 3DS games. A merge that adds a submodule to that job (`.gitlab-ci.yml`, `windows`) needs it here too.
- Removed: `linux.yml`, `coop-relay.yml` (upstream moved the relay to a private repo), `libretro.yml`, `linux-ds-experiment.yml`, `ios-release.yml`, `nightly.yml` (it called upstream's workflows on the suspended `lidor30` account and failed every night). A merge where upstream changed one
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

PokeDaisy 1.7.2 added a second 3DS core, AZAHAR RF (`third_party/azahar-rf`, `libpk_n3ds_rf.so`), always downloaded from
`pokedaisy.com`. The fork leaves it out: releases pass `-Ppokedaisy.n3dsRf=false`, and the workflows check submodules out with
`-c submodule.third_party/azahar-rf.update=none`. The fork's WHAT'S NEW doesn't mention it.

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

1.7.2.4 merged plainly (a full clone finds the common history). If a tag doesn't: PokeDaisy's release tags on GitLab were rewritten histories without the old fixtures (CLAUDE.md: "The release tags are single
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
