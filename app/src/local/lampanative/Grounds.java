package local.lampanative;

import java.util.List;

/**
 * Settings → Background color (the owner's ask, 2026-12-09): the dark gradient drawn where no backdrop is
 * (Main.Ground). glow: the main one, right of the middle; second: from the bottom right (alpha in it); 0: none.
 */
final class Grounds {
    private Grounds() {}

    record Ground(String key, String label, int glow, int second) {}

    static final List<Ground> ALL = List.of(
        new Ground("graphite", "Graphite", 0xff1e2026, 0x50282a32),
        new Ground("black", "Black", 0, 0),
        new Ground("coal", "Coal", 0xff241e1a, 0x502e2620),
        new Ground("midnight", "Midnight", 0xff19203a, 0x60241c3a),
        new Ground("indigo", "Indigo", 0xff212b55, 0x90341f4f),
        new Ground("violet", "Violet", 0xff281c40, 0x703c1c3c),
        new Ground("wine", "Wine", 0xff331820, 0x603c1a28),
        new Ground("forest", "Forest", 0xff15291c, 0x50122a24),
        new Ground("teal", "Teal", 0xff112a32, 0x50142436),
        new Ground("amber", "Amber", 0xff30240f, 0x50341a0e));

    static Ground of(String key) {
        for (Ground g : ALL) if (g.key().equals(key)) return g;
        return ALL.get(0);
    }
}
