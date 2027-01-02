# Elysium Mounts

Riding for long distances: an animal that is nudged and not driven, gear and prayers for it, a villager who sells them, and elk as a
second kind of mount.
Both sides (it adds an animal and items). Needs the Field Guide (`elysium-guide`) and Elysium Moments (its elk model).

## Riding

Any saddled horse, donkey, mule or elk. Camels and llamas are as the game has them.

The rider asks for a pace and a direction; the animal carries them out in its own way and keeps the pace until told otherwise.

| | |
|---|---|
| Forward, tapped | a walk, which it keeps up by itself while the view is free |
| Forward, held | head where the rider looks, building up to a canter (the animal's own speed, about 10 blocks a second for an average horse) |
| Sprint key | one pace faster: walk, trot, canter, gallop. With forward held, straight to a gallop: 55% faster, never above about 20 blocks a second, the speed the land is made at |
| Back | tapped, one pace slower; held, stop, then step back |
| Left, right | nudge the heading |
| Stamina (`wind` in the code) | the line in the lower right corner. 26 to 42 seconds of gallop for a horse, 38 to 54 for an elk, set per animal; comes back at any slower pace, and is kept when the rider gets off; on a road it drains at 0.3 of the rate |
| Whistle (Z) | on foot: the last mount ridden comes from up to 128 blocks away. It runs there. With Epona's blessing, from anywhere in the same world (below). Riding: a pat, which calms it |

It holds its speed on a slope: the game drops a mount off every step down and halves its speed in the air, which made a gallop on hilly
land no faster than a canter (`Rider.descend`).

## Seeing and hearing it

It explains itself in marks, sounds and movement, never in lines of text (Clay: "Icons and art should carry the message").

All of it goes by the speed the animal really has (`Gait`), and the beats fall as the drawn legs do.

- **In the lower right corner** (`Gauge`): four horseshoes, lit up to the pace it takes, the fourth in gold. One that pulses was asked for and is
  held back by the ground or the animal. The line below is its stamina. Out of it, the fourth shoe and the line are red, with a gold mark where it can gallop
  again, and the animal carries its head low until then. They come and go with AutoHUD's own timing: 2 seconds after the last change they fade and sink in half a second. They stay while it gallops and
  while it is spent, but not while stamina slowly comes back. They are not on the jump bar because AutoHUD hides that unless the jump key is down.
- **Sound**: four beats to a walk's stride, two to a trot's, three to a canter's, four quick ones and a rest to a gallop's, by what the ground is made of. Breath gets louder
  and quicker as stamina runs out. Air rushes by at a gallop. Others hear the game's own steps. Presence Footsteps is hushed for the mount being ridden.
- **View**: wider by up to 20% at a gallop, under the game's "FOV Effects" setting; up and down with the stride, under "View Bobbing".
- **Dust** in the colour of dry ground (the game's puffs: Matcha makes its dust a single dot), and bits of what it runs over, for other riders' mounts too.
- **A pat** always gets a hand, a sound and a nod, and shows trust as five hearts. One that adds to trust also gets the animal's voice and hearts in the air;
  one too soon after gets a breath and pale hearts. The same hearts are in the animal's inventory.

## A mind of its own

It goes round trees and walls, follows a road if it is on one, slows on very rough or narrow ground, takes a fence in its stride from a canter
up, and grazes when left standing. It snorts when it notices a monster or a hunter within 16 blocks, and edges away from it if the rider
is not holding forward. It will not go over a drop of more than five blocks.

**Insisting always wins.** Forward held steers past what it fears (a charge has to land). At a drop it stops however long forward has been
held; let go and press again, and after a moment it goes.

Each animal differs, from its id: how bold, how eager to answer, how steady on a line. **Trust** (saved with the animal) makes up for a
timid one: it answers sooner, shies less and wanders less.

It is full after about 4 hours of riding: a fifth after 18 minutes, two fifths after 40, three fifths after 70 and four fifths after two hours. Time counts
at any pace from a trot up, and only on the way somewhere: a leg counts once it is 48 blocks from each of the last 32 marks, so laps of less than a mile, and
being carried by a ship, teach it nothing. One pat in five minutes adds a little, whoever gives it, and Epona's blessing makes it a fifth quicker: with both,
three hours and a bit. A mount keeps the trust it has (`Company.travel`, `learn`).

Whistle is in Key Binds under Riding. A mount left alone
stays within seven blocks of where its rider got off. Steps up are drawn smoothly, for the animal and for the view.

## Gear

| Item | Made of | Does |
|---|---|---|
| Saddlebags | either leather and string | nine slots, on a horse or an elk (donkeys and mules keep the chest) |
| Iron horseshoes | five iron ingots | 8% faster. Horses, donkeys and mules |
| Adamant horseshoes | iron horseshoes and an Adamant alloy | 16% faster, and falls four blocks further unhurt |

Each has a slot in the animal's inventory (ride it and press the inventory key, or sneak and right-click it): horseshoes under the saddle
and the armor, saddlebags beside what they hold. Bags come off once they are empty; pointing at full ones lights up what is in them. Right-clicking the animal with either still puts it
on, and shears still take the shoes off. Everything drops if the animal dies.

## Prayers

They work as Matcha's do: a Hell-Bound Book ringed at a crafting table with things that suit the prayer makes a Blessing, which an anvil puts on. The
recipes show up once a Hell-Bound Book has been made. An ostler sells them as ofuda, for obols and a Crystal Heart.

| Prayer of | Goes on | Does |
|---|---|---|
| Pegasus, Stamina (`long_wind`) | horseshoes | the gallop lasts twice as long |
| Poseidon, Wave Rider | horseshoes | carries it over water while it keeps moving; one that stops sinks, and swims up again when it goes on |
| Epona, Kinship | saddle | it hears the whistle from anywhere in the same world. Also, it is bolder, and trust grows a fifth quicker |
| Bucephalus, Warhorse | saddle | nothing startles it, and it tramples 60% harder |
| Chiron, Shelter | saddle | the mount takes 40% less harm |

**Called from afar** (`Afar`): the world keeps where each blessed mount was last seen. The whistle loads the land there, moves the animal itself to firm ground 26 to
44 blocks from its rider and out of their sight, and it runs the rest. If a fence, a canyon or the like stops it, it tries again from nearer, three times. In a cave it
comes along the cave. It answers who rode it last and whose it is. Nothing is written on the screen. The whistle of a blessed mount's rider echoes twice. If it is coming
it is heard from the side it comes from; tied up, or with no ground near its rider to stand on, it is heard far off on its own side; from another dimension its voice is low and slow.
Ridden by someone else, or without the blessing, there is silence. Both ends of the move stay loaded until the next save of the world writes them together, so a crash
leaves neither two nor none. A mount blessed before this existed is known once it has been ridden again.

**The ostler** is a villager who takes a hay bale as a place of work. In order of level: hay and leads; saddles and saddlebags; iron
horseshoes and golden carrots; then the prayers. Numbers are in `tools/make.py`. An obol buys three hay bales and six bales fetch an obol, so that buying and selling back makes no
money, even with the discount of a Hero of the Village. After changing a trade run `../tools/trade_check.py`, which looks through every
villager's trades and all recipes for such loops. Villagers save their offers, so ostlers get today's prices when they load (`Prayers.reprice`).

## On ships

Sable (under Create Aeronautics) keeps a ship's blocks in a far corner of the world. `Deck` reads them from there, so an animal sees a deck, what stands on it and its
edge as it does the land, and the hooves sound like what it walks on. It does not leap aboard. Sable also put a ridden animal back where it last stood on a ship every
tick, so that none could take a step on a deck it had moved on before, camels included; `DeckMixin` lets it go. Sable is asked by name, and the mod runs without it.

`SableContextMixin` puts right a mix-up in Sable (under Create Aeronautics) that kept every creature from standing on a fluid, striders on
lava included.

## Elk

Slower than most horses on the flat (6.7 to 9.7 blocks a second) and with more stamina. Ridden, they step up two blocks, which also clears
fences; left alone they do not, so a paddock holds them. They trample at twice a horse's strength, bulls a quarter more.

Wild ones walk off from anyone standing upright without food in hand. They are tamed by feeding: hay bales work fastest,
and everything counts double in winter. (The elk page of the Field Guide says so once the player has watched one feed.)
A golden carrot or apple breeds a bull with a cow.

Trampling hits monsters, and whatever is hunting the rider. Other animals and players are never hurt.

Naturalist's deer with the old elk skin turn into these when they load.

## Where they live

`fauna` lines in `../elysium-atlas/variants/db/ecoregions`: mustangs in the Great Basin, the Wyoming Basin, the Colorado
Plateau and on the plains; burros in the Mojave and Sonoran deserts; elk in the Rockies, the Pacific Northwest and on the
northern plains. Before this no ecoregion of North America listed horses, and a region's list replaces the biome's own, so
there were none in the wild.

## Building and testing

`tools/make.py` draws the item icons and tack and writes the recipes, tags and names; run it after changing any. Then
`build.sh` (Java 25 and `MC_CP`, see the script).

`test/*.txt` are directions for `../elysium-moments/test/run.py`, two to four minutes each: `ride`, `edge` (never leaves a
platform), `elk` (taming, steps, a fence), `trample`, `keep` (bags, shoes, trust, whistle), `mind` (paces, a fence, a monster, a drop) and `prayers`
(with the ostler and a strider), `ostler` (old prices put right), `gait` (marks, pats, stamina run out, the marks at each interface size), `land` (a gallop over the real hills), `timid` (a fence), `ground` (ten kinds of ground), `looks` (for `--shader`), `odd` (a donkey, a camel, spyglass, glider, atlas, a portal), `two` (two players: `--guest elysium-mounts/test/two-guest.txt`), `ship` (a deck on two piers), `afar`, `afar2`, `afar3`, `afar-heard` (Epona's whistle and its odd cases, what hours and laps teach), `afar-two` (`--guest test/afar-two-guest.txt`), `clip` (pictures and a log of sounds for a clip; also needs `Slots.java`; these need `--with test/Check.java`), `aloft` and `deck` and `afar-ship` (a ship that rises and flies, its edge, a mount called off it; also `--with test/Ship.java`, with the unpacked Sable jar in `EXTRA_CP`), `slots` (the animal's inventory; `--with test/Slots.java`), and `pictures` and `pictures2` (with `--shader`). On a slow computer the client ticks slower than the server; `mount` counts client ticks.
