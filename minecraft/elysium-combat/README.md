# elysium-combat: spears worth fighting with

Built jar: `../overrides/mods/elysium_combat.jar`, on client and server. For players only: mobs with spears are untouched.

- **Jab** (`Jab.java`): hits as hard as Matcha's sword of the same metal, at three quarters of its speed, from the face out to
  the spear's usual 4.5 blocks. Matcha writes stats into each item, so the figures are laid on the player while they hold a
  spear; spears made earlier get them too. The client rewrites the figures in the tooltip. The table goes by item model, which is
  how Matcha tells its alloys apart: a new spear needs a line, or gets 3 more damage than its item says. A click up to 6
  ticks early waits for the arm. The charge reads the attribute's base value, so it stays as it was.
- **Halberds** (`tools/halberds.py`): in the alloys Matcha has no claymore for. A copper spear with a shakudo or hepatizon alloy, or a
  diamond spear with electrum, and the Smithing Upgrade Template. Left click is a heavy stab: 8 damage at 0.8 a second (shakudo), 8 at 0.9
  (hepatizon), 9 at 0.9 (electrum). It throws a mob nearly 4 blocks, twice as far as an iron spear. Each keeps its Matcha spear's enchantments.
  They charge and vault like any spear. A halberd is a spear with `elysium_combat:halberd` in its custom data.
  The built-in enchantment Reaping names their sweep and does nothing itself (`Intrinsic.java`).
- **Sweep** (`Sweep.java`): crouch and strike with a halberd. Hits everyone within 3.5 blocks for two thirds of the stab, but not through walls,
  and never your own pets, villagers or armor stands. Recharges in 6 seconds; until then a crouched click is a stab. With a halberd in hand
  the game's attack bar shows this recharge, and its full mark means that someone is in reach of a sweep. Client and server each keep the
  time. `client/Sweeping.java` draws the turn.
- **Vault** (`Vault.java`, `client/Vaulting.java`): sprint with the spear lowered (hold use) and jump while looking at the
  ground or a wall just ahead. Rises 3.5 blocks. Falling back to where it began does no damage; falling further does.
  The client moves the player, the server checks and pays one durability.
- **Through plants** (`Strike.java`): swords, axes, spears, maces and tridents (tag `reaches_through_plants`) hit a mob behind soft
  growth (vegetation blocks and tag `soft_plants`) and up to two leaf blocks. Never your own pets, villagers or armor stands.
  With nobody in reach the plant is cut as usual.
- **Crosshair** (`client/Crosshairs.java`): Dynamic Crosshair asks `Strike` too, so it can't disagree with the blow. A small
  arrow above it means that jumping now would vault.

Test rig: `/mnt/project-files/spears/rig` (project files): `jab.py`, `plants.py`, `sweep.py`, `forge.py`, `vault.py`, `more.py`, `halberd_clip.py`.
