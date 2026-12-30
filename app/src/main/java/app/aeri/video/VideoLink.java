package app.aeri.video;

import java.net.URI;
import java.util.regex.*;

final class VideoLink {
    static boolean youtube(String host) {
        return host != null && (host.equalsIgnoreCase("youtube.com") ||
            host.toLowerCase(java.util.Locale.ROOT).endsWith(".youtube.com") ||
            host.equalsIgnoreCase("youtu.be"));
    }

    static String id(String text) {
        if (text == null) return null;
        Matcher links = Pattern.compile("https?://[^\\s]+").matcher(text);
        while (links.find()) {
            try {
                URI u = URI.create(links.group());
                if (!youtube(u.getHost())) continue;
                String path = u.getPath();
                String candidate = null;
                if ("youtu.be".equalsIgnoreCase(u.getHost())) candidate = path.substring(1);
                else if (path.matches("/(shorts|live|embed)/[^/]+/?")) candidate = path.split("/")[2];
                else if ("/watch".equals(path) && u.getQuery() != null) {
                    for (String pair : u.getQuery().split("&"))
                        if (pair.startsWith("v=")) candidate = pair.substring(2);
                }
                if (candidate != null && candidate.matches("[a-zA-Z0-9_-]{11}")) return candidate;
            } catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {}
        }
        return null;
    }
}
