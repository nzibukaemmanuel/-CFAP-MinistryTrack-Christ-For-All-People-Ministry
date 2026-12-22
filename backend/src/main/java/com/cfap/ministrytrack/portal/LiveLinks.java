package com.cfap.ministrytrack.portal;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live broadcasts are streamed by an external service (YouTube, Vimeo or Facebook); the portal only embeds them. Only those hosts are accepted,
 * over https, and the address handed to browsers is always rebuilt from a recognised pattern, never echoed back.
 */
public final class LiveLinks {
    private static final Pattern YOUTUBE_ID = Pattern.compile("^[A-Za-z0-9_-]{6,20}$");
    private static final Pattern DIGITS = Pattern.compile("^\\d{6,15}$");

    private LiveLinks() { }

    /** Returns the embeddable address for a pasted link, or empty when the link is not an accepted live-stream address. */
    public static Optional<String> embed(String link) {
        if (link == null || link.isBlank()) return Optional.empty();
        try {
            URI u = URI.create(link.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return Optional.empty();
            String host = u.getHost().toLowerCase(Locale.ROOT).replaceFirst("^(www\\.|m\\.)", "");
            String path = u.getPath() == null ? "" : u.getPath();
            switch (host) {
                case "youtube.com", "youtube-nocookie.com" -> {
                    String id = null;
                    if (path.equals("/watch")) id = param(u.getQuery(), "v");
                    else if (path.startsWith("/live/") || path.startsWith("/embed/") || path.startsWith("/shorts/")) id = path.substring(path.indexOf('/', 1) + 1).split("/")[0];
                    return id != null && YOUTUBE_ID.matcher(id).matches() ? Optional.of("https://www.youtube-nocookie.com/embed/" + id) : Optional.empty();
                }
                case "youtu.be" -> {
                    String id = path.length() > 1 ? path.substring(1).split("/")[0] : null;
                    return id != null && YOUTUBE_ID.matcher(id).matches() ? Optional.of("https://www.youtube-nocookie.com/embed/" + id) : Optional.empty();
                }
                case "vimeo.com", "player.vimeo.com" -> {
                    Matcher m = Pattern.compile("(\\d{6,15})").matcher(path);
                    return m.find() && DIGITS.matcher(m.group(1)).matches() ? Optional.of("https://player.vimeo.com/video/" + m.group(1)) : Optional.empty();
                }
                case "facebook.com", "fb.watch" -> {
                    return Optional.of("https://www.facebook.com/plugins/video.php?show_text=false&href=" + URLEncoder.encode("https://" + u.getHost() + path + (u.getQuery() == null ? "" : "?" + u.getQuery()), StandardCharsets.UTF_8));
                }
                default -> { return Optional.empty(); }
            }
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String param(String query, String name) {
        if (query == null) return null;
        for (String p : query.split("&")) {
            int i = p.indexOf('=');
            if (i > 0 && p.substring(0, i).equals(name)) return p.substring(i + 1);
        }
        return null;
    }
}
