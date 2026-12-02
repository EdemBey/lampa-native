package local.lampanative;

import java.util.List;

class ButtonEditTest {
    void testOrder() {
        // remembered first, in their order; the unknown after, as the page has them
        assert ButtonEdit.order(List.of("Trailer", "Favorites", "Wiki", "More"), List.of("More", "Sources", "Trailer")).equals(List.of(3, 0, 1, 2));
        assert ButtonEdit.order(List.of("a", "b"), List.of()).equals(List.of(0, 1));
    }

    void testMergeKeepsButtonsThePageLacks() {
        // the page has no Trailer: it keeps its place among the others
        assert ButtonEdit.merge(List.of("Favorites", "Trailer", "Wiki", "More"), List.of("More", "Favorites", "Wiki"))
            .equals(List.of("More", "Trailer", "Favorites", "Wiki"));
        assert ButtonEdit.merge(List.of(), List.of("b", "a")).equals(List.of("b", "a"));
    }

    void testSizesGoRound() {
        assert ButtonEdit.size("", "Watch", ButtonEdit.FULL) == ButtonEdit.FULL;
        String j = ButtonEdit.resized("", "Watch", ButtonEdit.FULL); // always -> under the focus -> never -> always
        assert ButtonEdit.size(j, "Watch", ButtonEdit.FULL) == ButtonEdit.FOCUS && ButtonEdit.size(j, "Wiki", ButtonEdit.FOCUS) == ButtonEdit.FOCUS;
        j = ButtonEdit.resized(j, "Watch", ButtonEdit.FULL);
        assert ButtonEdit.size(j, "Watch", ButtonEdit.FULL) == ButtonEdit.SMALL;
        assert ButtonEdit.size(ButtonEdit.resized(j, "Watch", ButtonEdit.FULL), "Watch", ButtonEdit.FULL) == ButtonEdit.FULL;
    }

    void testJson() {
        assert ButtonEdit.list(ButtonEdit.json(List.of("a", "Порядок просмотра"))).equals(List.of("a", "Порядок просмотра"));
        assert ButtonEdit.list("").isEmpty();
    }
}
