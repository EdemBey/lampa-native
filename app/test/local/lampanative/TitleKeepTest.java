package local.lampanative;

class TitleKeepTest {
    void testExpiresAndForgets() {
        long[] now = {0};
        TitleKeep<String> k = new TitleKeep<>(() -> now[0]);
        k.put("a", "x", 100);
        now[0] = 99;
        assert "x".equals(k.get("a"));
        now[0] = 100;
        assert k.get("a") == null;
        k.put("a", "y", 100);
        k.drop("a");
        assert k.get("a") == null;
    }

    void testKeepsAFewCards() {
        TitleKeep<String> k = new TitleKeep<>(() -> 0);
        for (int i = 0; i < TitleKeep.CARDS; i++) k.put("c" + i, "v", 10);
        assert "v".equals(k.get("c0")); // c0 is now the most recent
        k.put("new", "v", 10);
        assert k.get("c1") == null && k.get("c0") != null && k.get("new") != null;
    }
}
