package dev.musiclink.lyrics;

import java.util.List;

/**
 * Parsed, time-sorted lyrics of one track plus the provider they came from.
 */
public record Lyrics(List<LyricLine> lines, String source, boolean instrumental) {

    public static final Lyrics EMPTY = new Lyrics(List.of(), "", false);

    public Lyrics {
        lines = List.copyOf(lines);
        source = source == null ? "" : source;
    }

    public boolean isEmpty() {
        return this.lines.isEmpty();
    }

    /** Index of the last line that starts at or before {@code timeMs}, or {@code -1}. */
    public int indexAt(long timeMs) {
        int low = 0;
        int high = this.lines.size() - 1;
        int result = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (this.lines.get(mid).timeMs() <= timeMs) {
                result = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return result;
    }

    public int firstTextLine() {
        for (int i = 0; i < this.lines.size(); i++) {
            if (!this.lines.get(i).text().isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /** Next line with text after {@code index}, or {@code -1}. */
    public int nextTextLine(int index) {
        for (int i = index + 1; i < this.lines.size(); i++) {
            if (!this.lines.get(i).text().isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Line that should be on screen at {@code timeMs}: the line currently being sung, or - during
     * instrumental gaps - the next line, which then renders as "not played yet".
     */
    public int displayIndexAt(long timeMs) {
        int index = indexAt(timeMs);
        if (index < 0) {
            return firstTextLine();
        }
        if (!this.lines.get(index).text().isEmpty()) {
            return index;
        }
        return nextTextLine(index);
    }

    /** Start time of the following lyric line, used as the end of the current one. */
    public long endOf(int index, long fallbackMillis) {
        int next = nextTextLine(index);
        if (next >= 0) {
            return this.lines.get(next).timeMs();
        }
        return this.lines.get(index).timeMs() + fallbackMillis;
    }
}
