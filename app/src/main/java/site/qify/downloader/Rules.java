package site.qify.downloader;

import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Pure policy/argument helpers, independent of Android and the engine. */
public final class Rules {
    private Rules() {}
    public static final List<String> VIDEO = Arrays.asList("Best available", "2160p", "1440p", "1080p", "720p", "480p", "360p");
    public static final List<String> AUDIO = Arrays.asList("320 kbps", "192 kbps", "128 kbps");
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>]+", Pattern.CASE_INSENSITIVE);
    public static List<String> urls(String text) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        Matcher m = URL.matcher(text == null ? "" : text);
        while (m.find()) {
            String s = m.group();
            // Strip only common prose delimiters. Preserve query/fragment characters.
            while (s.endsWith(")") || s.endsWith("]") || s.endsWith(">") || s.endsWith("\"") || s.endsWith("'")) {
                s = s.substring(0, s.length()-1);
            }
            try {
                URI u = URI.create(s);
                if ("https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null && u.getUserInfo() == null && s.length() <= 4096)
                    result.add(s);
            } catch (IllegalArgumentException ignored) {}
        }
        return new ArrayList<>(result);
    }
    public static String selector(String quality) {
        if (!VIDEO.contains(quality)) throw new IllegalArgumentException("Invalid video quality");
        String h = quality.equals(VIDEO.get(0)) ? "" : "[height<=" + quality.replace("p","") + "]";
        return "bv*[ext=mp4]" + h + "+ba[ext=m4a]/b[ext=mp4]" + h + "/bv*" + h + "+ba/b" + h;
    }
    public static String audioQuality(String quality) {
        if (!AUDIO.contains(quality)) throw new IllegalArgumentException("Invalid audio quality");
        return quality.replace(" kbps","K");
    }
    public static String host(String url) {
        try { return URI.create(url).getHost(); } catch (Exception e) { return "Media link"; }
    }
}
