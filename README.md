# InsaneCraft Reforged

Releases and patch notes of the InsaneCraft Reforged modpack, and the small updater that keeps your profile current.

| I want to... | Go here |
|---|---|
| Read what changed | [Latest patch notes](https://github.com/Deadman6392/InsanecraftReforged/releases/latest) · [all releases](https://github.com/Deadman6392/InsanecraftReforged/releases) |
| Update my game | Press **Play**. A profile with the updater brings itself up to date. |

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

## Turning it off

Set `enabled=false` in `icupdater/updater.properties`, or delete `mods/!!icupdater-1.0.0.jar`.

## If something goes wrong

`icupdater/updater.log` in the profile folder says what happened on each start. Your changed files are in
`icupdater/backup/`.
