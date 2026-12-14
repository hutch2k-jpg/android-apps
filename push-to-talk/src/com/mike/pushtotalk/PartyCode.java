package com.mike.pushtotalk;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Party-code handling (app 1.5). Pure Java, no Android dependencies, so
 * it can be unit-tested on a desktop JVM.
 *
 * The invite code is the SOLE party key. The party name is only a
 * label on your own phone and never affects where you connect, so a
 * difference in name spelling/case/spacing between phones can no
 * longer silently put people in different parties.
 *
 * Codes are normalised aggressively: upper-cased with every
 * non-alphanumeric character (spaces, hyphens, underscores, quotes)
 * stripped. "amber-anchor-12345", "AMBER ANCHOR 12345" and
 * "amberanchor12345" are therefore the same party.
 *
 * Joining accepts either the bare code or the whole shared invite
 * block pasted in; the code is extracted automatically.
 */
public final class PartyCode {

    /** Minimum normalised length. Generated codes are ~25 characters. */
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;

    // "Party code: XXXX" line in a shared invite.
    private static final Pattern LABELLED_CODE =
            Pattern.compile("(?i)party\\s*code\\s*[:=]\\s*([A-Za-z0-9][A-Za-z0-9 \\-_]*)");
    // Generated-code shape: word-word-digits-word-digits (separators optional-ish).
    private static final Pattern GENERATED_SHAPE =
            Pattern.compile("(?i)\\b[a-z]{3,}[-_ ][a-z]{3,}[-_ ]\\d{3,}[-_ ][a-z]{3,}[-_ ]\\d{3,}\\b");
    // Party name in an invite: Join my Push to Talk party "Night Crew"
    private static final Pattern INVITE_NAME =
            Pattern.compile("(?i)party\\s*[\"\\u201c]([^\"\\u201d]{1,40})[\"\\u201d]");
    private static final Pattern LABELLED_NAME =
            Pattern.compile("(?im)^\\s*party\\s*name\\s*[:=]\\s*(.+)$");

    private PartyCode() {}

    /** Upper-case and strip everything that is not a letter or digit. */
    public static String normalize(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                sb.append(Character.toUpperCase(c));
            }
        }
        String s = sb.toString();
        if (s.length() > MAX_LENGTH) s = s.substring(0, MAX_LENGTH);
        return s;
    }

    public static boolean isValid(String normalized) {
        return normalized != null
                && normalized.length() >= MIN_LENGTH
                && normalized.length() <= MAX_LENGTH;
    }

    /**
     * Extract the normalised party code from whatever the user typed
     * or pasted: a bare code, a code with spaces/hyphens in any
     * grouping, or the whole shared invite block. Returns "" if no
     * plausible code is present.
     */
    public static String extract(String rawInput) {
        if (rawInput == null) return "";
        String input = rawInput.trim();
        if (input.isEmpty()) return "";

        // 1. A labelled "Party code: ..." line wins outright.
        Matcher labelled = LABELLED_CODE.matcher(input);
        if (labelled.find()) {
            String code = normalize(labelled.group(1));
            if (isValid(code)) return code;
        }

        // 2. A generated-shape code anywhere in the text.
        Matcher generated = GENERATED_SHAPE.matcher(input);
        if (generated.find()) {
            String code = normalize(generated.group());
            if (isValid(code)) return code;
        }

        // 3. Single token (the common case: just the code, maybe with
        //    spaces/hyphens typed in a different grouping). If the
        //    whole input normalises to a plausible code and contains
        //    no sentence-like run of words, take it whole.
        String whole = normalize(input);
        if (isValid(whole) && !looksLikeSentence(input)) {
            return whole;
        }

        // 4. Otherwise scan tokens for the best code-like candidate:
        //    longest token mixing letters and digits. This rescues a
        //    code pasted inside a message without a label.
        String best = "";
        for (String token : input.split("[\\s\"'\\u201c\\u201d\\u2018\\u2019<>()\\[\\]{}]+")) {
            String code = normalize(token);
            if (isValid(code) && hasLetterAndDigit(code) && code.length() > best.length()) {
                best = code;
            }
        }
        return best;
    }

    /** Heuristic: plain words with no digits read as a sentence or a
     *  party name typed into the code box, not a code typed with
     *  spaces. Generated codes contain digits; a letters-only code
     *  must be typed as one token. */
    private static boolean looksLikeSentence(String input) {
        String[] words = input.trim().split("\\s+");
        if (words.length < 2) return false;
        for (String w : words) {
            for (int i = 0; i < w.length(); i++) {
                if (Character.isDigit(w.charAt(i))) return false;
            }
        }
        return true;
    }

    private static boolean hasLetterAndDigit(String s) {
        boolean letter = false, digit = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) letter = true;
            if (Character.isDigit(c)) digit = true;
        }
        return letter && digit;
    }

    /** Party name from a pasted invite block, or "" if none. The name
     *  is only a local label; this just saves retyping it. */
    public static String extractInviteName(String rawInput) {
        if (rawInput == null) return "";
        Matcher labelled = LABELLED_NAME.matcher(rawInput);
        if (labelled.find()) {
            String name = labelled.group(1).trim();
            if (name.length() > 40) name = name.substring(0, 40);
            return name;
        }
        Matcher quoted = INVITE_NAME.matcher(rawInput);
        if (quoted.find()) return quoted.group(1).trim();
        return "";
    }

    /** Human-readable grouping for display/share: ABCD-EFGH-IJKL... */
    public static String format(String normalized) {
        if (normalized == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            if (i > 0 && i % 4 == 0) sb.append('-');
            sb.append(normalized.charAt(i));
        }
        return sb.toString();
    }

    /**
     * Short party fingerprint ("party check"): first 6 hex chars of
     * SHA-256 of the normalised code, upper-case. Two phones in the
     * same party show the same check; different checks mean different
     * codes, whatever the party names say. Safe to read aloud - it
     * does not reveal the code.
     */
    public static String fingerprint(String normalized) {
        if (normalized == null || normalized.isEmpty()) return "------";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(("mike-ptt-party:" + normalized).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                sb.append(String.format(Locale.US, "%02X", digest[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            // SHA-256 is guaranteed on Android/JVM; fall back to hashCode.
            return String.format(Locale.US, "%06X", normalized.hashCode() & 0xffffff);
        }
    }

    /** MQTT topic base for a party. v2 namespace: 1.5 parties are a
     *  clean break from 1.4 (whose topics used the raw, case-sensitive
     *  code), so everyone creates/joins fresh on 1.5. */
    public static String topicBase(String normalized) {
        return "mike-ptt/v2/" + normalized;
    }

    /**
     * Deterministic "home" broker index for a party: every phone in
     * the same party computes the same home broker from the code, so
     * the party converges on one broker instead of each phone
     * wandering between primary/fallback independently (which split
     * parties into two invisible halves in 1.4).
     */
    public static int homeBrokerIndex(String normalized, int brokerCount) {
        if (brokerCount <= 1) return 0;
        String fp = fingerprint(normalized);
        long value = Long.parseLong(fp, 16);
        return (int) (value % brokerCount);
    }
}
