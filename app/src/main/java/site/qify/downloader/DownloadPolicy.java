package site.qify.downloader;

import java.util.Locale;
import java.util.regex.*;

/** Small pure helpers for progress, error classification and history searching. */
final class DownloadPolicy {
    private static final Pattern SPEED=Pattern.compile("\\bat\\s+([0-9.]+\\s*[KMGT]?i?B/s)",Pattern.CASE_INSENSITIVE);
    private DownloadPolicy(){}
    static boolean transientFailure(String detail) {
        String s=detail.toLowerCase(Locale.ROOT);
        if(s.contains("login")||s.contains("sign in")||s.contains("private")||s.contains("403")||s.contains("429")
            ||s.contains("not available")||s.contains("drm")||s.contains("no space")||s.contains("permission")||s.contains("destination"))return false;
        return s.contains("timed out")||s.contains("timeout")||s.contains("connection reset")||s.contains("temporary failure")
            ||s.contains("network is unreachable")||s.contains("connection refused")||s.contains("failed to resolve")
            ||s.matches("(?s).*\\b(?:502|503|504)\\b.*");
    }
    static String friendly(String detail) {
        String s=detail.toLowerCase(Locale.ROOT);
        if(s.contains("no space")||s.contains("enospc"))return "Not enough storage. Free some space and retry.";
        if(s.contains("destination")||s.contains("permission denied")||s.contains("securityexception"))
            return "Cannot save the file. Check your download folder or choose the default folder in Settings.";
        if(s.contains("drm"))return "This media is protected and cannot be downloaded by QIFY.";
        if(s.contains("429")||s.contains("rate-limit")||s.contains("rate limit"))return "The website is limiting requests. Wait before trying again.";
        if(s.contains("login")||s.contains("sign in")||s.contains("private")||s.contains("cookies")||s.contains("403"))
            return "This site requires sign-in or is restricting access. Use an accessible link you have permission to save.";
        if(s.contains("unsupported url"))return "This website or link is not supported.";
        if(s.contains("unavailable")||s.contains("not available")||s.contains("404"))return "The media is not available. Check the link.";
        if(transientFailure(detail))return "Connection problem. Check your internet and retry.";
        if(s.contains("extract")||s.contains("format")||s.contains("javascript"))return "The site could not be processed. Check for an engine update or try another supported format.";
        return "The download could not finish. Retry or view technical details.";
    }
    static String progress(String line,long eta) {
        Matcher m=SPEED.matcher(line);
        String speed=m.find()?m.group(1):"";
        String remaining=eta>0?String.format(Locale.ROOT,"%d:%02d",eta/60,eta%60):"";
        if(speed.isEmpty()&&remaining.isEmpty())return line.isEmpty()?"Downloading…":line;
        return (speed.isEmpty()?"":speed)+(speed.isEmpty()||remaining.isEmpty()?"":"  ·  ")+(remaining.isEmpty()?"":"ETA "+remaining);
    }
    static boolean matches(String query,String... fields) {
        String q=query.trim().toLowerCase(Locale.ROOT);
        if(q.isEmpty())return true;
        for(String f:fields)if(f!=null&&f.toLowerCase(Locale.ROOT).contains(q))return true;
        return false;
    }
}
