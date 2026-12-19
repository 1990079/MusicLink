package dev.musiclink.lyrics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses LRC (both QQ Music and NetEase return it) into {@link Lyrics}.
 */
public final class LrcParser {

    private static final Pattern TIMESTAMP =
            Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final String INSTRUMENTAL_HINT = "纯音乐";

    private LrcParser() {
    }

    public static Lyrics parse(String raw, String source) {
        if (raw == null || raw.isBlank()) {
            return Lyrics.EMPTY;
        }
        List<LyricLine> lines = new ArrayList<>();
        boolean instrumental = false;

        for (String rawLine : raw.split("\\R")) {
            Matcher matcher = TIMESTAMP.matcher(rawLine);
            List<Long> stamps = new ArrayList<>(2);
            int textStart = 0;
            while (matcher.find()) {
                stamps.add(toMillis(matcher));
                textStart = matcher.end();
            }
            if (stamps.isEmpty()) {
                // metadata such as [ti:...] / [offset:0] - nothing to display
                continue;
            }
            String text = rawLine.substring(textStart).trim();
            if (text.contains(INSTRUMENTAL_HINT)) {
                instrumental = true;
            }
            for (long stamp : stamps) {
                lines.add(new LyricLine(stamp, text));
            }
        }

        if (lines.isEmpty()) {
            return new Lyrics(List.of(), source, instrumental);
        }
        lines.sort(Comparator.comparingLong(LyricLine::timeMs));
        boolean anyText = lines.stream().anyMatch(line -> !line.text().isEmpty());
        return new Lyrics(lines, source, instrumental || !anyText);
    }

    private static long toMillis(Matcher matcher) {
        long minutes = Long.parseLong(matcher.group(1));
        long seconds = Long.parseLong(matcher.group(2));
        String fraction = matcher.group(3);
        long millis = 0;
        if (fraction != null) {
            millis = switch (fraction.length()) {
                case 1 -> Long.parseLong(fraction) * 100;
                case 2 -> Long.parseLong(fraction) * 10;
                default -> Long.parseLong(fraction.substring(0, 3));
            };
        }
        return minutes * 60_000 + seconds * 1_000 + millis;
    }
}
