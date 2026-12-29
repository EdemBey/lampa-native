package local.lampanative;

class ListSourceTest {
    // Where the two files of a collections source are: the pages of its lists, and the pages of one list.
    void testAddresses() {
        ListSource s = ListSource.of("mine", "Mine", "{\"base\":\"https://example.com/lists/\"}");
        assert s != null && s.base().equals("https://example.com/lists/");
        assert s.collections(2).equals("https://example.com/lists/collections/2.json");
        assert s.listPage(55, 3).equals("https://example.com/lists/list/55/3.json");
    }

    // The built-in Trakt is the same shape with the owner's address: no second way of reading it.
    void testTraktIsASource() {
        assert ListSource.TRAKT.collections(1).equals(TraktRows.collections(1)) && ListSource.TRAKT.listPage(5, 2).equals(TraktRows.listPage(5, 2));
        assert ListSource.validBase(Hosts.COLLECTIONS.url());
    }

    // A base is https, ends with a slash, has a host and nothing after the path.
    void testBases() {
        for (String ok : new String[] {"https://a.io/", "https://a.io/x/y/", "https://a.github.io/lists/", "https://a.io:8443/x/"}) assert ListSource.validBase(ok) : ok;
        for (String bad : new String[] {"", "http://a.io/", "https://a.io", "a.io/", "https:///x/", "https://a.io/x y/", "https://u:p@a.io/", "https://a.io/?q=1", "https://a.io/#x",
            "https://a.io/\n", "ftp://a.io/", "https://" + "a".repeat(300) + ".io/"}) assert !ListSource.validBase(bad) : bad;
    }

    void testBadDataIsNull() {
        for (String bad : new String[] {"", "text", "[]", "{}", "{\"base\":5}", "{\"base\":\"http://a.io/\"}", "{\"base\":\"https://a.io/\""}) assert ListSource.of("a", "A", bad) == null : bad;
    }

    // A file of a source is read to 64 KB at most.
    void testLimits() {
        assert ListSource.MAX_BYTES == 64 << 10 && ListSource.MAX_COLLECTIONS == 20 && ListSource.MAX_ITEMS == 20;
    }
}
