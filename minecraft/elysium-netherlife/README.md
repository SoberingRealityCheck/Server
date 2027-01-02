# Elysium Netherlife

The Nether's own wildlife and monsters. Both sides need it. Models, skins and sounds are other people's (see `tools/art.py`), fetched
while the jar is built and never committed; behavior is ours.

| Great roots | What it does | Counterplay or gift |
|---|---|---|
| Lantern toad | eats mosquitoes and the smallest magma cubes with its tongue | magma cream befriends it; then it follows, sits, and keeps mosquitoes off you. A cube it eats comes back as a shroomlight |
| Glowsilk moth | goes to glowing blocks, or to a light in someone's hand | a brush takes 1 or 2 glowstone dust, every 5 to 10 minutes |
| Dropbear | creeps along the roof till it is over you, growls for a second, drops | bits fall first; step aside and it lies stunned. Shot off its perch it is hurt by the fall and stunned for longer |
| Crimson mosquito | lands on you, takes four sips, makes off slowly | swat it while it is full and you get the blood back |

`Cast.java` says who lives in which biome. It does its own spawning, because vanilla's knows only floors. Numbers go by place and hour:
each 96-block cell draws its own plenty for each kind and draws again every 15 minutes.

- Build: `JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" ./build.sh`
- What each does (flat server, 1 minute): `test/run.py`
- Who spawns in the real Nether: `test/run.py Census --server DIR --jvm=...` (see its head)
- Pictures: `test/film.py test/dropbear.film OUT`; `test/roots.film` needs a 1:1 world and its mods (`--world`, `--files`, `--with`)
- New creature: add its model and skin to `tools/art.py` (`javageo.py` reads the original Java model), a pose to `Poses`, a role to `Cast`
