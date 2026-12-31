# elysium-mail

Mail by pigeon: our port of [Envelope](https://modrinth.com/mod/envelope) to 26.2 and to the 1:1 world. The mod id is still
`envelope`, so its wiki and ids hold. Both sides. See `CREDITS.md` for authors and licenses (GPL-3.0).

Write a letter or pack a box, tie an address tag to it, put it in a mailbox with some seeds and open the mailbox: a pigeon that
lives nearby in a pigeonhole takes it by day, a bat by night. The mail also arrives where nobody is and no land is loaded.

## What differs from Envelope

- **Travel time** grows with the square root of the distance, up to `longest_travel_minutes` (20) at `longest_travel_distance`
  (8,000,000 blocks), in `envelope-server.toml`. One way: 13 seconds for 1 km, 2 minutes for 100 km, 7 for 1,000 km, 12.5 from
  Santa Fe to Boston. The first and last stretch add under a minute, so nothing takes 30. The way between is never loaded: the
  bird leaves the world at one end and comes back at the other.
- **Pigeons** don't spawn in the wild. They come from the rooftop flocks of `../elysium-pigeons`: sneak up to one and feed it seeds,
  and one time in four it stays. After that they breed.
- **Height**: the point that couriers climb to is 300 blocks above the sender, not y 320, and land that isn't loaded is never asked for.
- **Finding mailboxes**: Lithium's faster search for points of interest skips land above the usual build height, so at 1:1 no pigeon
  found a mailbox (nor would a villager find a bed). `fabric.mod.json` switches that part of Lithium off (`mixin.ai.poi`).
- **Saving**: every world save also writes down the mail in loaded mailboxes, which Envelope only does when they unload.
- **Left out**: Envelope's own structures (dovecotes, the mail hub in the End) and what only they use, chalk marks, the cardboard
  recipe, the JEI and Every Compat add-ons, the author's debug tools.

## Build and test

`./build.sh` (plain javac, Java 25) writes `../overrides/mods/elysium_mail.jar`. Build this before `../elysium-pigeons`.
It needs Forge Config API Port, which the pack ships.

`test/MailTest.java` sends mail in the running game:
`../elysium-moments/test/run.py LAYOUT SCRIPT OUT --with test/MailTest.java`, with `call MailTest send Home Barn` and the like in SCRIPT.
