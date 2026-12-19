package dev.musiclink.lyrics;

import java.util.Locale;

/**
 * Fuzzy matching between the metadata reported by the media session and a search result.
 */
public final class TrackMatch {

    private TrackMatch() {
    }

    /** Returns a score, {@code -1} when the candidate is obviously unrelated. */
    public static int score(String wantedTitle, String wantedArtist, double wantedDuration,
                            String candidateTitle, String candidateArtist, double candidateDuration) {
        String wanted = normalize(wantedTitle);
        String candidate = normalize(candidateTitle);
        if (wanted.isEmpty() || candidate.isEmpty()) {
            return -1;
        }

        int score;
        if (wanted.equals(candidate)) {
            score = 100;
        } else if (wanted.contains(candidate) || candidate.contains(wanted)) {
            score = 78;
        } else {
            score = (int) Math.round(60 * similarity(wanted, candidate));
        }

        String artistA = normalize(wantedArtist);
        String artistB = normalize(candidateArtist);
        if (!artistA.isEmpty() && !artistB.isEmpty()
                && (artistA.contains(artistB) || artistB.contains(artistA))) {
            score += 12;
        }

        if (wantedDuration > 0 && candidateDuration > 0) {
            double delta = Math.abs(wantedDuration - candidateDuration);
            if (delta <= 3) {
                score += 10;
            } else if (delta <= 10) {
                score += 4;
            } else if (delta > 40) {
                score -= 15;
            }
        }
        return score;
    }

    /** Lowercased, without bracketed suffixes ("(Explicit)", "feat. ...") or punctuation. */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String value = text.toLowerCase(Locale.ROOT);
        value = value.replaceAll("[（(\\[【].*?[)）\\]】]", " ");
        value = value.replaceAll("\\b(feat|ft|featuring|remaster|remastered|explicit|live|version|ver)\\b", " ");
        value = value.replaceAll("[^\\p{L}\\p{N}]", "");
        return value;
    }

    /** 1.0 for identical strings, 0.0 for completely different ones. */
    public static double similarity(String a, String b) {
        if (a.equals(b)) {
            return 1;
        }
        int distance = levenshtein(a, b);
        int longest = Math.max(a.length(), b.length());
        return longest == 0 ? 1 : 1.0 - distance / (double) longest;
    }

    private static int levenshtein(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            char charA = a.charAt(i - 1);
            for (int j = 1; j <= b.length(); j++) {
                int cost = charA == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}
