package local.lampanative;

class KpRetryTest {
    void testRetriesOnlyOnTheListedErrorsAndOnlyOnce() {
        KpRetry.reset();
        assert KpRetry.retry(false, 429, false);
        assert KpRetry.retry(false, 451, false);
        assert KpRetry.retry(false, 0, false); // a network failure
        assert !KpRetry.retry(false, 0, true); // a timeout is not
        assert !KpRetry.retry(false, 500, false);
        assert !KpRetry.retry(false, 401, false);
        assert !KpRetry.retry(true, 429, false); // it already went through the proxy
    }

    void testProxyStopsAfterTenRetriesThatMostlyFailed() {
        KpRetry.reset();
        for (int i = 0; i < 10; i++) assert KpRetry.retry(false, 429, false);
        assert !KpRetry.retry(false, 429, false); // 10 tried, none good
        KpRetry.succeeded();
        KpRetry.succeeded();
        KpRetry.succeeded();
        KpRetry.succeeded();
        KpRetry.succeeded();
        KpRetry.succeeded(); // 6 of 10 good: more than half
        assert KpRetry.retry(false, 429, false);
    }

    void testProxyFirstOnlyAfterTenDirectRequestsMostlyGoodThroughIt() {
        KpRetry.reset();
        for (int i = 0; i < 10; i++) assert !KpRetry.proxyFirst();
        assert !KpRetry.proxyFirst(); // nothing good yet
        for (int i = 0; i < 7; i++) KpRetry.succeeded();
        assert KpRetry.proxyFirst();
    }

    void testSplitAndUrl() {
        String[] p = KpRetry.split("https://proxy.example.test/ k1");
        assert p != null && "k1".equals(p[1]);
        assert "https://proxy.example.test/https://api.example.test/x".equals(KpRetry.url(p[0], "https://api.example.test/x"));
        assert KpRetry.split("http://p/ k") == null && KpRetry.split("https://p/") == null && KpRetry.split(null) == null;
    }

    void testNobodyAsksForTwoMinutesAfterATimeout() {
        KpRetry.reset();
        assert !KpRetry.silent(1000);
        KpRetry.timedOut(1000);
        assert KpRetry.silent(1001) && KpRetry.silent(120_999);
        assert !KpRetry.silent(121_000);
        KpRetry.reset();
    }
}
