package dev.elysium.update;

import java.nio.file.Path;

/** Lets test.py press the buttons, and break a swap at a chosen point. */
public final class Drive {
    public static void main(String[] args) throws Exception {
        Path game = Path.of(args[1]).toRealPath();
        switch (args[0]) {
            case "stage" -> {
                try {
                    Updater u = Updater.open(game);
                    if (u == null) { System.out.println("no updater"); return; }
                    Updater.Update found = u.check();
                    if (found == null) { System.out.println("none"); return; }
                    u.stage(found);
                    System.out.println("staged " + found.bytes());
                } catch (java.io.IOException e) { System.out.println("refused: " + e.getMessage()); }
            }
            case "tidy" -> Updater.open(game).tidy();
            case "break" -> {
                var step = Swap.plan(game).get(Integer.parseInt(args[2]));
                Swap.hook = moves -> { if (moves.equals("after " + step.path())) throw new java.io.IOException("made to fail"); };
                System.out.println(Swap.run(game, 0));
            }
            case "cut" -> {
                int[] left = {Integer.parseInt(args[2])};
                Swap.hook = moves -> { if (left[0]-- == 0) Runtime.getRuntime().halt(1); };
                Swap.run(game, 0);
            }
        }
    }
}
