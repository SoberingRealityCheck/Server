# Updates from inside the game

`elysium_update` tells players that their pack is out of date and updates it, on the client.
On the server it turns players with an older pack away with a sentence that says what to do.

```
release.py -> friend_pack.py          writes a list of every file in the pack
sign.py, on Clay's Mac                signs the list (Ed25519), after showing what is new
publish.py pack                       puts the files that changed on the pack page
title screen                          asks the page for the newest list, shows a button
Download                              fetches the changed parts, checks each one, sets them aside
quit                                  a small separate Java process swaps them in, then the player presses Play
```

- **Small.** Mods on Modrinth come from there. Our own jars are cut at the borders of their
  entries (`pieces()` in `friend_pack.py`), so a changed class doesn't fetch the whole jar. The
  update from adf425092 to b906f3fc3 was 13 MB, the whole pack is 465 MB.
- **Safe.** The mod holds two public keys, one for releases and its backup. A list that
  neither has signed, is older than the installed one or is dated in the future is ignored. Every file must match its SHA-256 in the list. Files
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
2. `release.py --notes "What is new, in a sentence or two"` with both shaders, from the commit
   to release. It gives the server and the pack the same number (the time of the release) and
   prints it, with the path of the list to sign.
3. Copy that list to `.signing/list.json` in the checkout on Clay's Mac. Clay runs
   `~/.elysium-sign/sign`, which shows what is new and asks for the passphrase. The signature is
   then in `.signing/list.sig`, and how it went in `.signing/outcome.txt`. Neither is secret.
4. With the server asleep, `release.py` once more from the same commit, with the same shaders and
   notes, plus `--serial NUMBER --signature list.sig --deploy --friends ../cloudflare/publish.py`.
   It checks the signature before it touches the server, then deploys and publishes right after
   each other. In between, the two don't match.

Without `--updates` `friend_pack.py` makes a pack that has no list: it can't update itself, and
the server lets it in unchecked.

## Keys

| Key | Where | If it is lost | If it gets out |
| --- | --- | --- | --- |
| Signing key | `~/.elysium-sign` on Clay's Mac, behind a passphrase only Clay knows | `sign new-key`, then sign the next release with `--backup` | the same, at once |
| Backup code | on paper or in a password manager, off the Mac | `sign new-backup`, then sign as always | the same, at once |
| Update key | `update-key.txt` in the private inputs folder, and in every pack | it is in every pack | write a new one there and release |

- `python3 .signing/sign.py setup` makes the first two, once. It leaves only the public halves in
  `.signing/keys.pub`; they go into `src/main/resources/elysium_update.pub`, and then the jar has
  to be built again. After `new-key` or `new-backup` too, before the release that is signed next:
  that release brings players the new keys.
- While that file is empty, the mod takes no update and `publish.py` publishes none.
- With both the key and the backup lost, everyone imports the full pack once more.
- Players who haven't updated yet still trust a stolen key. The date limit keeps a thief from
  blocking later releases with a huge number.
- Signing keeps anyone but Clay from releasing. It doesn't look into the code: what Clay signs,
  players run.
- The page takes the update key of the pack before for another 90 days (`OLD_KEY_DAYS`), so
  players can still get the update that brings the new one. `publish.py drop-old-update-keys` ends
  that at once; who hasn't updated by then needs the full pack.

## Building and testing

`build.sh` writes the jar into `../overrides/mods`. `test/test.py` updates a made-up pack from a
made-up page and breaks it in every way we could think of: forged, changed and replayed lists,
paths outside the pack, damaged and cut-off downloads, a crash at every step. It takes a
minute and needs no game. `test/sign_test.py` types its way through `sign.py`.
