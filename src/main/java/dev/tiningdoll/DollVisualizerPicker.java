package dev.tiningdoll;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure selection rules shared by the music picker and its regression tests. */
public final class DollVisualizerPicker {
    public static final int VISIBLE_ROWS = 6;
    public static final int ROW_HEIGHT = 14;
    public static final int HEADER_HEIGHT = 19;
    public static final int SEARCH_HEIGHT = 18;
    public static final int LIST_OFFSET = HEADER_HEIGHT + SEARCH_HEIGHT;
    public static final int FOOTER_HEIGHT = 4;

    private DollVisualizerPicker() {
    }

    public static int maxScroll(int itemCount) {
        return Math.max(0, itemCount - VISIBLE_ROWS);
    }

    public static int scrollBy(int scroll, int itemCount, int steps) {
        return Math.clamp(scroll + steps, 0, maxScroll(itemCount));
    }

    public static int scrollToSelection(int selectedIndex, int itemCount) {
        if (selectedIndex < 0 || itemCount <= VISIBLE_ROWS) return 0;
        int centered = selectedIndex - VISIBLE_ROWS / 2;
        return Math.clamp(centered, 0, maxScroll(itemCount));
    }

    /** Moves cyclically through a music-file catalog; an empty or missing selection starts at either end. */
    public static int stepTrack(int currentIndex, int itemCount, int direction) {
        if (itemCount <= 0) return -1;
        if (direction == 0) return Math.clamp(currentIndex, 0, itemCount - 1);
        int normalized = currentIndex < 0 || currentIndex >= itemCount
                ? (direction > 0 ? -1 : 0) : currentIndex;
        return Math.floorMod(normalized + (direction > 0 ? 1 : -1), itemCount);
    }

    public static int hoveredIndex(double rowY, int scroll, int itemCount) {
        if (rowY < 0.0D || rowY >= VISIBLE_ROWS * ROW_HEIGHT) return -1;
        int row = (int)(rowY / ROW_HEIGHT);
        int index = scroll + row;
        return index >= 0 && index < itemCount ? index : -1;
    }

    public static int popupHeight(int itemCount) {
        int rows = Math.clamp(itemCount, 1, VISIBLE_ROWS);
        return LIST_OFFSET + rows * ROW_HEIGHT + FOOTER_HEIGHT;
    }

    /** Returns source-list indexes matching every whitespace-separated search term, ignoring case. */
    public static List<Integer> filterIndices(List<String> entries, String query) {
        if (entries.isEmpty()) return List.of();
        String normalized = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        String[] terms = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        List<Integer> matches = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            String candidate = entries.get(index).toLowerCase(Locale.ROOT);
            boolean matchesAll = true;
            for (String term : terms) {
                if (!candidate.contains(term)) {
                    matchesAll = false;
                    break;
                }
            }
            if (matchesAll) matches.add(index);
        }
        return List.copyOf(matches);
    }
}
