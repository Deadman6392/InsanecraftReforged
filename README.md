# InsaneCraft Reforged

Releases and patch notes of the InsaneCraft Reforged modpack, and the small updater that keeps your profile current.

| I want to... | Go here |
|---|---|
| Read what changed | [Latest patch notes](https://github.com/Deadman6392/InsanecraftReforged/releases/latest) · [all releases](https://github.com/Deadman6392/InsanecraftReforged/releases) |
| Update my game | Press **Play**. A profile with the updater brings itself up to date. |
| Know what the updater does to my PC | Read on. |

> You never need to download `files.pack`, `manifest.txt`, `latest.txt` or `latest.sig` from the Releases page.
> Those are for the updater.

## How updating works

1. You press **Play**.
2. Before any mod loads, the updater asks this page which release is current.
3. **Already current:** the game starts as usual.
   **Behind:** a window shows the patch notes and a progress bar while the changed files are downloaded.
4. If mods were replaced, the game closes once. Press **Play** again and you are on the new release.

If this site cannot be reached, the game simply starts.

## What happens to my files

| | |
|---|---|
| **Never touched** | Your worlds (`saves`), screenshots, key and video settings (`options.txt`, `optionsof.txt`), logs |
| **Never touched** | Anything the pack did not ship: mods you added, OptiFine, shader packs, resource packs |
| **Updated** | The pack's own mods, to match the release |
| **Updated only if the release changed them** | Config files. Your other settings stay. |
| **Backed up first** | Any pack file you had changed yourself, into `icupdater/backup/<date>-before-<version>/` |

The updater writes only inside the game's profile folder.

## Is it safe?

- **Downloads come from here only**, over https, from this repository's releases.
- **Releases are signed.** The updater carries the public key and ignores anything not signed by the pack's
  maintainers, so nobody else can hand it a different file.
- **Every file is checked** against a SHA-256 from the signed list before it is used.
- **Nothing about you is sent.** The only requests are plain downloads of release files.
- **No background program.** It runs for a moment when the game starts and is done. It does not start with Windows
  and does nothing while you play.
- **Readable.** No native code and no executable: 12 Java classes in [`src/`](src/main/java) that you can read and
  build yourself with `gradlew build`.

## Turning it off

Set `enabled=false` in `icupdater/updater.properties`, or delete `mods/!!icupdater-1.0.0.jar`.

## If something goes wrong

`icupdater/updater.log` in the profile folder says what happened on each start. Your changed files are in
`icupdater/backup/`.
