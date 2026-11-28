package com.santi.webaapk;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Busca el logo que declara un sitio web: íconos del manifest, apple-touch-icon,
 * favicons y, como último recurso, las rutas habituales.
 */
final class SiteIcon {
    /** Devuelve el lado menor de la imagen en píxeles, o 0 si no se puede leer. */
    interface Measurer {
        int measure(byte[] image);
    }

    private static final int GOOD_SIZE = 128;
    private static final int MAX_PAGE = 2 * 1024 * 1024;
    private static final int MAX_IMAGE = 5 * 1024 * 1024;
    private static final int MAX_DOWNLOADS = 8;
    private static final long TIME_LIMIT_MS = 25000;

    private static final Pattern TAG = Pattern.compile(
            "<(link|base)\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
    private static final Pattern COMMENT_OR_SCRIPT = Pattern.compile(
            "<!--.*?-->|<script\\b[^>]*>.*?</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final String userAgent;
    private long deadline;

    SiteIcon(String userAgent) {
        this.userAgent = userAgent;
    }

    private static final class Candidate {
        final URL url;
        final int score;

        Candidate(URL url, int score) {
            this.url = url;
            this.score = score;
        }
    }

    private static final class Response {
        URL url;
        byte[] body;
    }

    /** Bytes de la mejor imagen encontrada, o null si el sitio no ofrece ninguna legible. */
    byte[] find(String pageUrl, Measurer measurer) {
        deadline = System.currentTimeMillis() + TIME_LIMIT_MS;
        List<Candidate> candidates = new ArrayList<Candidate>();
        URL base;
        try {
            base = new URL(pageUrl);
        } catch (IOException e) {
            return null;
        }
        try {
            Response page = download(base, MAX_PAGE, true);
            base = page.url;
            readPage(new String(page.body, "UTF-8"), base, candidates);
        } catch (Exception ignored) {
            // Aunque falle la página, se prueban las rutas habituales.
        }
        add(candidates, base, "/apple-touch-icon.png", 100);
        add(candidates, base, "/favicon.ico", 10);

        Collections.sort(candidates, new Comparator<Candidate>() {
            @Override
            public int compare(Candidate a, Candidate b) {
                return b.score - a.score;
            }
        });

        byte[] best = null;
        int bestSize = 0;
        int downloads = 0;
        Set<String> seen = new HashSet<String>();
        for (Candidate c : candidates) {
            if (downloads >= MAX_DOWNLOADS || System.currentTimeMillis() > deadline) break;
            if (!seen.add(c.url.toString())) continue;
            downloads++;
            try {
                byte[] image = download(c.url, MAX_IMAGE, false).body;
                int size = measurer.measure(image);
                if (size > bestSize) {
                    best = image;
                    bestSize = size;
                }
                if (bestSize >= GOOD_SIZE) break;
            } catch (Exception ignored) {
                // Se prueba el siguiente.
            }
        }
        return best;
    }

    private void readPage(String html, URL pageUrl, List<Candidate> out) {
        html = COMMENT_OR_SCRIPT.matcher(html).replaceAll(" ");
        URL base = pageUrl;
        URL manifest = null;
        Matcher tags = TAG.matcher(html);
        while (tags.find()) {
            String href = null;
            String rel = "";
            String sizes = "";
            String type = "";
            Matcher a = ATTRIBUTE.matcher(tags.group(2));
            while (a.find()) {
                String key = a.group(1).toLowerCase(Locale.ROOT);
                String value = a.group(2) != null ? a.group(2)
                        : a.group(3) != null ? a.group(3) : a.group(4);
                value = value.replace("&amp;", "&").replace("&#38;", "&")
                        .replace("&#x2F;", "/").replace("&#47;", "/").trim();
                if (key.equals("href")) href = value;
                else if (key.equals("rel")) rel = value.toLowerCase(Locale.ROOT);
                else if (key.equals("sizes")) sizes = value;
                else if (key.equals("type")) type = value.toLowerCase(Locale.ROOT);
            }
            if (href == null || href.isEmpty()) continue;
            if (tags.group(1).equalsIgnoreCase("base")) {
                try {
                    base = new URL(pageUrl, href);
                } catch (IOException ignored) {
                    // Base inválida.
                }
                continue;
            }
            List<String> rels = java.util.Arrays.asList(rel.split("\\s+"));
            if (rels.contains("manifest")) {
                try {
                    manifest = new URL(base, href);
                } catch (IOException ignored) {
                    // Manifest inválido.
                }
            } else if (rels.contains("apple-touch-icon") || rels.contains("apple-touch-icon-precomposed")) {
                int size = largest(sizes);
                add(out, base, href, size > 0 ? size : 180);
            } else if (rels.contains("icon") && !type.contains("svg")) {
                int size = largest(sizes);
                add(out, base, href, size > 0 ? size : 48);
            }
        }
        if (manifest != null) readManifest(manifest, out);
    }

    private void readManifest(URL url, List<Candidate> out) {
        try {
            Response r = download(url, MAX_PAGE, false);
            String text = new String(r.body, "UTF-8").replace("\uFEFF", "");
            JSONArray icons = new JSONObject(text).getJSONArray("icons");
            for (int i = 0; i < icons.length(); i++) {
                JSONObject icon = icons.getJSONObject(i);
                String purpose = icon.optString("purpose", "any");
                if (!purpose.contains("any") && !purpose.contains("maskable")) continue; // monocromos
                if (icon.optString("type").contains("svg")) continue;
                int size = Math.min(largest(icon.optString("sizes")), 512);
                // Los "maskable" traen márgenes extra: solo si no hay otra opción buena.
                int score = purpose.contains("any") ? size + 1 : size / 2;
                add(out, r.url, icon.getString("src"), score);
            }
        } catch (Exception ignored) {
            // Sin manifest utilizable.
        }
    }

    private static int largest(String sizes) {
        int best = 0;
        Matcher m = Pattern.compile("(\\d{1,5})[xX](\\d{1,5})").matcher(sizes);
        while (m.find()) best = Math.max(best, Integer.parseInt(m.group(1)));
        return best;
    }

    private static void add(List<Candidate> out, URL base, String href, int score) {
        try {
            if (href.startsWith("data:")) return;
            URL url = new URL(base, href.replace(" ", "%20"));
            if (url.getPath().toLowerCase(Locale.ROOT).endsWith(".svg")) return;
            if (url.getProtocol().equals("http") || url.getProtocol().equals("https")) {
                out.add(new Candidate(url, score));
            }
        } catch (IOException ignored) {
            // Dirección inválida.
        }
    }

    /** GET con redirecciones (incluso de http a https) y tamaño máximo. */
    private Response download(URL url, int limit, boolean truncate) throws IOException {
        for (int redirects = 0; redirects < 6; redirects++) {
            if (!url.getProtocol().equals("http") && !url.getProtocol().equals("https")) break;
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", userAgent);
                c.setRequestProperty("Accept", "text/html,image/png,image/webp,image/*,*/*;q=0.8");
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = c.getHeaderField("Location");
                    if (location == null) break;
                    url = new URL(url, location);
                    continue;
                }
                if (status != 200) throw new IOException("HTTP " + status);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                InputStream in = c.getInputStream();
                try {
                    byte[] buf = new byte[8192];
                    for (int n; (n = in.read(buf)) > 0; ) {
                        if (System.currentTimeMillis() > deadline) throw new IOException("Demasiado lento");
                        if (out.size() + n > limit) {
                            if (truncate) break;
                            throw new IOException("Demasiado grande");
                        }
                        out.write(buf, 0, n);
                    }
                } finally {
                    in.close();
                }
                Response r = new Response();
                r.url = url;
                r.body = out.toByteArray();
                return r;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("No se pudo descargar");
    }
}
