package com.santi.webaapk;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import javax.security.auth.x500.X500Principal;

/** La interfaz (Material UI) vive en assets/ui; esta clase genera y guarda los APK. */
public class MainActivity extends Activity {
    private static final int SAVE_APK = 1;
    private static final String KEY_ALIAS = "firma_apk";
    private static final String APK_MIME = "application/vnd.android.package-archive";

    private WebView web;
    private String pendingName;
    private String pendingUrl;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            pendingName = state.getString("name");
            pendingUrl = state.getString("url");
        }
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true; // la interfaz nunca navega fuera de sí misma
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/ui/index.html");
    }

    private class Bridge {
        @JavascriptInterface
        public void generate(final String name, final String url) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    chooseDestination(name.trim(), url.trim());
                }
            });
        }
    }

    private void chooseDestination(String name, String url) {
        Uri parsed = Uri.parse(url);
        boolean web = "https".equals(parsed.getScheme()) || "http".equals(parsed.getScheme());
        if (name.isEmpty() || name.length() > 40 || !web
                || parsed.getHost() == null || parsed.getHost().isEmpty()) {
            report("error", "Revisá el nombre y el link.");
            return;
        }
        pendingName = name;
        pendingUrl = url;
        String file = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + ".apk";
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(APK_MIME);
        i.putExtra(Intent.EXTRA_TITLE, file);
        try {
            startActivityForResult(i, SAVE_APK);
        } catch (Exception e) {
            report("error", "No se encontró un gestor de archivos en este dispositivo.");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != SAVE_APK) return;
        if (result != RESULT_OK || data == null || data.getData() == null || pendingName == null) {
            report("cancelled", "");
            return;
        }
        final Uri target = data.getData();
        final String name = pendingName;
        final String url = pendingUrl;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] apk = createApk(name, url);
                    OutputStream out = getContentResolver().openOutputStream(target, "w");
                    try {
                        out.write(apk);
                    } finally {
                        out.close();
                    }
                    report("success", displayName(target, name + ".apk"));
                } catch (Throwable e) {
                    try {
                        DocumentsContract.deleteDocument(getContentResolver(), target);
                    } catch (Throwable ignored) {
                        // Algunos proveedores no permiten borrar.
                    }
                    String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                    report("error", "No se pudo generar el APK: " + detail);
                }
            }
        }).start();
    }

    private byte[] createApk(String name, String url) throws Exception {
        // El identificador depende del link: regenerar el mismo sitio actualiza la app instalada.
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(url.getBytes("UTF-8"));
        StringBuilder id = new StringBuilder("com.webapk.a");
        for (int i = 0; i < 8; i++) id.append(String.format("%02x", hash[i] & 0xff));

        Map<String, String> manifest = new HashMap<String, String>();
        manifest.put("com.webapk.template", id.toString());
        manifest.put("__APP_NAME__", name);

        Map<String, byte[]> files = new HashMap<String, byte[]>();
        JSONObject config = new JSONObject().put("name", name).put("url", url);
        files.put("assets/config.json", config.toString().getBytes("UTF-8"));
        files.put("res/mipmap-xxxhdpi-v4/ic_launcher.png", icon(name, hash));

        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY_ALIAS)) createKey();
        PrivateKey key = (PrivateKey) store.getKey(KEY_ALIAS, null);
        X509Certificate cert = (X509Certificate) store.getCertificate(KEY_ALIAS);

        InputStream in = getAssets().open("template.apk");
        ByteArrayOutputStream template = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) template.write(buf, 0, n);
        in.close();
        return ApkBuilder.build(template.toByteArray(), manifest, files, key, cert);
    }

    private void createKey() throws Exception {
        long now = System.currentTimeMillis();
        KeyPairGenerator generator =
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
        generator.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(new X500Principal("CN=Web a APK"))
                .setCertificateNotBefore(new Date(now - 86400000L))
                .setCertificateNotAfter(new Date(now + 40L * 365 * 86400000L))
                .build());
        generator.generateKeyPair();
    }

    /** Ícono simple: la inicial del nombre sobre un círculo de color. */
    private byte[] icon(String name, byte[] hash) {
        int[] colors = {0xff6750a4, 0xff1565c0, 0xff00796b, 0xff2e7d32,
                0xffc62828, 0xffad1457, 0xffe65100, 0xff455a64};
        Bitmap bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(colors[(hash[8] & 0xff) % colors.length]);
        canvas.drawCircle(96, 96, 92, paint);
        paint.setColor(0xffffffff);
        paint.setTextSize(104);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        String letter = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
        canvas.drawText(letter, 96, 96 - (paint.ascent() + paint.descent()) / 2, paint);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    private String displayName(Uri uri, String fallback) {
        try {
            Cursor c = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            try {
                if (c != null && c.moveToFirst()) return c.getString(0);
            } finally {
                if (c != null) c.close();
            }
        } catch (Exception ignored) {
            // Se usa el nombre sugerido.
        }
        return fallback;
    }

    private void report(final String status, final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject result = new JSONObject().put("status", status).put("message", message);
                    web.evaluateJavascript(
                            "window.onApkResult && window.onApkResult(" + result + ")", null);
                } catch (JSONException ignored) {
                    // No puede ocurrir con valores de texto.
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("name", pendingName);
        state.putString("url", pendingUrl);
    }
}
