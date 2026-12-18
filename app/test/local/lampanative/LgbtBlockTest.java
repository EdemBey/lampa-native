package local.lampanative;

import java.util.List;
import java.util.Set;

final class LgbtBlockTest {
    void testListAndKeywordsBlock() throws Exception {
        Set<String> list = LgbtBlock.parse("[{\"id\":5,\"type\":\"tv\"},{\"id\":7,\"type\":\"movie\"}]");
        assert list.equals(Set.of("5_tv", "7_movie")) : list;
        assert LgbtBlock.blocked(list, "tv", 5, List.of());
        assert !LgbtBlock.blocked(list, "movie", 5, List.of("drama")) : "the type is part of the key";
        assert LgbtBlock.blocked(Set.of(), "movie", 1, List.of("Gay Kiss")) : "keywords compare lower-cased";
        assert !LgbtBlock.blocked(Set.of(), "movie", 1, List.of("gay kisses", "sexuality"));
    }
}
