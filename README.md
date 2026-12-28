# InsaneCraft Reforged

Home of the InsaneCraft Reforged modpack's releases and of its updater.

* **Patch notes:** every release on the [Releases page](https://github.com/Deadman6392/InsanecraftReforged/releases) carries its notes.
* **Updating:** a profile that has the updater brings itself up to date when you press Play. The files named
  `files.pack`, `manifest.txt` and `latest.txt` on the Releases page are what the updater reads; you do not need to
  download them yourself.

## The updater

A small Forge 1.12.2 add-on that keeps an InsaneCraft Reforged profile on the current release. This page is for
anyone who wants to know what it does on their PC before running it. The full source is in `src/`.

## What it does

When you press Play, before the game loads any mod, it asks this repository's Releases page which release is current.
If your profile is already on it, nothing happens. Otherwise a window shows the patch notes and a progress bar, the
changed files are downloaded and put in place, and you press Play again.

## What it touches, and what it never touches

* It writes only inside the profile folder of the game.
* Mods that belong to the pack are replaced or removed to match the release.
* A config file is replaced only when the release changed that file. Your other settings stay.
* **Never touched:** your worlds (`saves`), screenshots, `options.txt` and `optionsof.txt` (keys, video settings),
  logs, and any file the pack never shipped: mods you added yourself, OptiFine, shader packs, resource packs.
* Before it replaces or removes a file that you had changed, it puts your copy in
  `icupdater/backup/<date>-before-<version>/`.
* `enabled=false` in `icupdater/updater.properties` turns it off. So does deleting `mods/!!icupdater-1.0.0.jar`.

## Why it is safe to let it download

* Downloads come only over https from this repository's releases.
* The file that names the current release is signed. The updater carries the public key and ignores anything that
  is not signed by the pack's maintainers, so nobody else can hand it a different file, not even with access to the
  download server.
* Every downloaded file is checked against a SHA-256 from that signed list before it is used.
* It sends nothing about you or your PC: the only requests are plain downloads of release files.
* It contains no native code and no executable. It is 12 Java classes that you can read here and build yourself with
  `gradlew build`.

## What it does not do

It does not run in the background, does not start with Windows, does not update anything outside the profile folder,
and does nothing while you play. It runs for a moment at game start and is done.

## If something goes wrong

If the download site cannot be reached the game simply starts. `icupdater/updater.log` in the profile folder says
what happened on each start.
