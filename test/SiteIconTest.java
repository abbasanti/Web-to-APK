package com.santi.webaapk;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/** Prueba la búsqueda del logo contra un servidor local. Requiere org.json en el classpath. */
public class SiteIconTest {
    static final Map<String, byte[]> files = new HashMap<String, byte[]>();

    static byte[] png(int size) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }

    static void page(String path, String html) throws Exception {
        files.put(path, html.getBytes("UTF-8"));
    }

    public static void main(String[] args) throws Exception {
        page("/manifest/", "<link rel='icon' href='/small.png' sizes='32x32'>"
                + "<link rel=\"manifest\" href=\"app.webmanifest\">");
        page("/manifest/app.webmanifest", "{\"icons\":[{\"src\":\"i192.png\",\"sizes\":\"192x192\"},"
                + "{\"src\":\"mono.png\",\"sizes\":\"999x999\",\"purpose\":\"monochrome\"}]}");
        files.put("/manifest/i192.png", png(192));
        files.put("/small.png", png(32));
        page("/apple/", "<!-- <link rel=icon href=/small.png> --><base href='/assets/'>"
                + "<LINK REL=apple-touch-icon HREF=touch.png?v=1&amp;x=2>");
        files.put("/assets/touch.png", png(180));
        page("/broken/", "<link rel='apple-touch-icon' href='missing.png'>"
                + "<link rel='shortcut icon' href='/small.png'>");
        page("/svg/", "<link rel='icon' type='image/svg+xml' href='logo.svg'>");

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new HttpHandler() {
            public void handle(HttpExchange x) throws java.io.IOException {
                String path = x.getRequestURI().getPath();
                if (path.equals("/redirect")) {
                    x.getResponseHeaders().add("Location", "/apple/");
                    x.sendResponseHeaders(302, -1);
                } else if (files.containsKey(path)) {
                    byte[] b = files.get(path);
                    x.sendResponseHeaders(200, b.length);
                    OutputStream o = x.getResponseBody();
                    o.write(b);
                } else {
                    x.sendResponseHeaders(404, -1);
                }
                x.close();
            }
        });
        server.start();
        String root = "http://127.0.0.1:" + server.getAddress().getPort();

        check(root + "/manifest/", 192);
        check(root + "/apple/", 180);
        check(root + "/redirect", 180);
        check(root + "/broken/", 32);
        check(root + "/svg/", 0);
        files.put("/favicon.ico", png(48));
        check(root + "/svg/", 48);
        check(root + "/no-existe", 48);
        server.stop(0);
        System.out.println("TODO OK");
    }

    static void check(String url, int expected) {
        byte[] image = new SiteIcon("test").find(url, new SiteIcon.Measurer() {
            public int measure(byte[] data) {
                try {
                    BufferedImage i = ImageIO.read(new ByteArrayInputStream(data));
                    return i == null ? 0 : Math.min(i.getWidth(), i.getHeight());
                } catch (Exception e) {
                    return 0;
                }
            }
        });
        int got = image == null ? 0 : new SizeOf().of(image);
        System.out.println(url.replaceAll(".*:\\d+", "") + " -> " + got);
        if (got != expected) throw new AssertionError("esperado " + expected);
    }

    static class SizeOf {
        int of(byte[] data) {
            try {
                return ImageIO.read(new ByteArrayInputStream(data)).getWidth();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
    }
}
