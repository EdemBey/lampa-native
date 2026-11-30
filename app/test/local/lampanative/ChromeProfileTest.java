package local.lampanative;

import java.util.LinkedHashMap;
import java.util.Map;

// The headers a Chrome of a given major sends, and the order it sends them in.
class ChromeProfileTest {
    void testMajorFromCronetVersion() {
        assert ChromeProfile.major("Cronet/119.0.6045.31@abcdef01") == 119;
        assert ChromeProfile.major("Cronet/131.0.6778.39") == 131;
        assert ChromeProfile.major("unknown") == -1 && ChromeProfile.major(null) == -1;
    }

    void testUserAgentCarriesTheMajor() {
        assert ChromeProfile.userAgent(119).equals("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.0.0 Safari/537.36");
        assert ChromeProfile.userAgent(131).contains("Chrome/131.0.0.0 Safari");
    }

    void testClientHintsAreChromes() {
        // What Chrome itself sends: the made-up brand and its place follow the major.
        assert ChromeProfile.secChUa(143).equals("\"Google Chrome\";v=\"143\", \"Chromium\";v=\"143\", \"Not A(Brand\";v=\"24\"");
        assert ChromeProfile.secChUa(131).equals("\"Google Chrome\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"");
        assert ChromeProfile.secChUa(119).equals("\"Google Chrome\";v=\"119\", \"Chromium\";v=\"119\", \"Not?A_Brand\";v=\"24\"");
    }

    void testHeadersGoInChromesOrder() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Priority", "u=1, i");
        h.put("Authorizations", "Bearer x");
        h.put("Referer", "r");
        h.put("Sec-Fetch-Site", "cross-site");
        h.put("Origin", "o");
        h.put("User-Agent", "ua");
        h.put("sec-ch-ua", "x");
        h.put("Accept", "*/*");
        h.put("Accept-Language", "ru");
        StringBuilder names = new StringBuilder();
        for (Map.Entry<String, String> e : ChromeProfile.order(h)) names.append(e.getKey()).append(',');
        assert names.toString().equals("sec-ch-ua,User-Agent,Accept,Authorizations,Origin,Sec-Fetch-Site,Referer,Accept-Language,Priority,")
            : names;
    }
}
