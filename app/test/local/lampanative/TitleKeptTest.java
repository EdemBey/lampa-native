package local.lampanative;

class TitleKeptTest {
    void testLifeAndBound() {
        long[] now = {0};
        TitleKept<String> k = new TitleKept<>(() -> now[0]);
        k.put("a", new TitleKept.Held<>("x", null, null, false, null), TitleKept.LIFE);
        k.put("bad", new TitleKept.Held<>(null, null, null, false, "down"), TitleKept.BAD);
        now[0] = TitleKept.BAD + 1;
        assert k.get("a") != null && k.get("bad") == null; // a failure is asked again soon, a title is kept
        now[0] = TitleKept.LIFE + 1;
        assert k.get("a") == null;
        for (int i = 0; i < TitleKept.MAX + 2; i++) k.put("c" + i, new TitleKept.Held<>("y", null, null, false, null), TitleKept.LIFE);
        assert k.get("c0") == null && k.get("c" + (TitleKept.MAX + 1)) != null; // the oldest goes
        k.forget("c" + (TitleKept.MAX + 1));
        assert k.get("c" + (TitleKept.MAX + 1)) == null;
    }
}
