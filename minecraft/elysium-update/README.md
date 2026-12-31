# Updates from inside the game

`elysium_update` tells players that their pack is out of date and updates it, on the client.
On the server it turns players with an older pack away with a sentence that says what to do.

```
release.py -> friend_pack.py --sign   signs a list of every file in the pack (Ed25519)
publish.py pack                       puts the files that changed on the pack page
title screen                          asks the page for the newest list, shows a button
Download                              fetches the changed parts, checks each one, sets them aside
quit                                  a small separate Java process swaps them in, then the player presses Play
```

- **Small.** Mods on Modrinth come from there. Our own jars are cut at the borders of their
  entries (`pieces()` in `friend_pack.py`), so a changed class doesn't fetch the whole jar. The
  update from adf425092 to b906f3fc3 was 13 MB, the whole pack is 465 MB.
- **Safe.** The mod holds the public key. A list that isn't signed with the private one, or is
  older than the installed one, is ignored. Every file must match its SHA-256 in the list. Files
  come only from the pack page and `cdn.modrinth.com/data`, and go only into `mods`, `config`,
  `resourcepacks`, `shaderpacks`, `global_packs` and `aeronautics-assets`. Nothing is
  downloaded before the player presses Download.
- **Undone if it fails.** Replaced files wait in `elysium-update/before` until the game has
  started again. A step that fails takes the whole update back, and one that was cut off, by a
  power cut for example, goes on at the next start.
- **Players' own things stay.** Only files on the old list are touched, never mods the player
  added. A config the player changed is replaced only if the pack changed that file too, and
  their copy goes to `elysium-update/yours`. Keybinds, video and shader settings and the server
  list are in the pack as Default Options, which are used only where there is no file yet.
- **What it can't do.** A new Minecraft or Fabric Loader version belongs to the launcher. The
  button then says to get the full pack.
- **The right shader.** Where Iris would refuse `Illuminate.zip` (no compute shaders or custom
  images, as on a Mac with an Intel chip), `Intelluminate.zip` is opened in its place
  (`SmallShader.java`). The choice in `iris.properties` stays as it is.

## Releasing

1. `publish.py deploy`, only when `cloudflare/pack` changed.
2. `release.py --notes "What is new, in a sentence or two"`, as always. It gives the server and
   the pack the same number (the time of the release) and signs the pack.
3. Deploy the server and publish the pack right after each other. In between, the two don't match.

Without `--sign` a pack has no list: it can't update itself, and the server lets it in unchecked.

The private key and the page's key are in the private inputs folder of `release.py`, never in
this repo and never on Cloudflare. If the private key gets out, make a new pair, replace
`src/main/resources/elysium_update.pub` and have everyone import the full pack once. If it is
lost, the same.

## Building and testing

`build.sh` writes the jar into `../overrides/mods`. `test/test.py` updates a made-up pack from a
made-up page and breaks it in every way we could think of: forged, changed and replayed lists,
paths outside the pack, damaged and cut-off downloads, a crash at every step. It takes a
minute and needs no game.
