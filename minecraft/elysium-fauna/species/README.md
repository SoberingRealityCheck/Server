One entry per real species. Regions name them in `../regions/<ecoregion>.yaml`.

    slug:
      entity: the creature that stands for it
      name:   its common name as in running text; short: what follows a region's name ("Canyon Country raven"), if not the name
      latin:  the species
      skin:   the look in ../skins.yaml it goes with, if the animal has one and keeps it (Naturalist's, cows, pigs, wolves)
      old:    the same for an animal that doesn't keep it: what it was recorded as before
      ramp:   colors from the darkest pixels of the animal's own texture to the lightest (fish: back, side, belly)
      parts:  birds of Birds and Flocks: a color for body, wing, tail, face, head, tip, breast, bill, legs
      swaps:  [from, to, how near] for single colors, before the rest
      texture, winter: another texture to start from, and the one for the cold half of the year

Paint duller than the photographs: the shader adds color. Leave `ramp` and `parts` out to keep the animal's own coat.
