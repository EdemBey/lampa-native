package local.lampanative;

class TitleNormTest {
    void testNormalizeIsThePlugins() {
        assert TitleNorm.norm("  Ёлка: Kimi-no  Na wa! ").equals("елка kimi-no na wa");
        assert TitleNorm.norm("a–b").equals("a-b");
    }
}
