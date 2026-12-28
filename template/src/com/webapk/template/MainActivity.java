package com.webapk.template;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Movie;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.DownloadListener;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Muestra una sola aplicación web a pantalla completa. */
public class MainActivity extends Activity {
    private static final int PICK_FILE = 1;

    private FrameLayout root;
    private WebView web;
    private ProgressBar progress;
    private LinearLayout errorView;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private ValueCallback<Uri[]> fileCallback;
    private String startUrl = "about:blank";
    private String failedUrl;

    // Opciones elegidas al generar el APK.
    private boolean tv;
    private String navigation = "default"; // default | pointer | js
    private boolean gifLoading;

    private View loading;
    private long shownAt;
    private PointerView pointer;
    private String tvScript;
    private long downTime;
    private boolean okPressed;
    private final Runnable removeLoading = new Runnable() {
        @Override
        public void run() {
            if (loading == null) return;
            root.removeView(loading);
            loading = null;
            showPointer();
        }
    };
    private final Runnable hidePointer = new Runnable() {
        @Override
        public void run() {
            pointer.setVisibility(View.INVISIBLE);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        readConfig();

        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, match());

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        root.addView(progress, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.TOP));

        errorView = buildErrorView();
        root.addView(errorView, match());

        loading = buildLoading();
        shownAt = SystemClock.uptimeMillis();
        root.addView(loading, match());

        if (tv) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (navigation.equals("pointer")) {
                pointer = new PointerView(this);
                pointer.setVisibility(View.INVISIBLE);
                root.addView(pointer, match());
            } else if (navigation.equals("js")) {
                tvScript = readAsset("tv.js");
            }
        }
        setContentView(root);
        // Si la página tarda demasiado, se muestra igual lo que haya cargado.
        root.postDelayed(removeLoading, 20000);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        if (tv) s.setMediaPlaybackRequiresUserGesture(false);

        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        web.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String ua, String disposition, String mime, long size) {
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    open(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } else {
                    toast("Este tipo de descarga no es compatible");
                }
            }
        });

        web.requestFocus();
        if (state == null || web.restoreState(state) == null) {
            web.loadUrl(startUrl);
        }
    }

    private void readConfig() {
        try {
            InputStream in = getAssets().open("config.json");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            in.close();
            JSONObject config = new JSONObject(out.toString("UTF-8"));
            startUrl = config.getString("url");
            tv = config.optBoolean("tv");
            navigation = config.optString("navigation", "default");
            gifLoading = config.optBoolean("gif");
        } catch (Exception e) {
            toast("No se pudo leer la configuración");
        }
    }

    private class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            String scheme = Uri.parse(url).getScheme();
            if (scheme == null || scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")) {
                return false;
            }
            try {
                if (scheme.equalsIgnoreCase("intent")) {
                    Intent i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                    i.addCategory(Intent.CATEGORY_BROWSABLE);
                    i.setComponent(null);
                    i.setSelector(null);
                    String fallback = i.getStringExtra("browser_fallback_url");
                    if (!open(i) && fallback != null
                            && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
                        view.loadUrl(fallback);
                    }
                } else if (!scheme.equalsIgnoreCase("file") && !scheme.equalsIgnoreCase("content")) {
                    open(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                }
            } catch (Exception e) {
                toast("No se pudo abrir el enlace");
            }
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            injectNavigation();
            hideLoading();
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            if (errorView.getVisibility() == View.VISIBLE) web.requestFocus();
            errorView.setVisibility(View.GONE);
            failedUrl = null;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                failedUrl = request.getUrl().toString();
                errorView.setVisibility(View.VISIBLE);
                root.removeCallbacks(removeLoading);
                removeLoading.run();
                errorView.getChildAt(1).requestFocus(); // "Reintentar", para el control remoto
            }
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int value) {
            progress.setProgress(value);
            progress.setVisibility(value < 100 ? View.VISIBLE : View.GONE);
            if (value == 100) injectNavigation();
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            try {
                Intent i = params.createIntent();
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                startActivityForResult(i, PICK_FILE);
            } catch (Exception e) {
                fileCallback = null;
                return false;
            }
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            if (fullscreenView != null) {
                callback.onCustomViewHidden();
                return;
            }
            fullscreenView = view;
            fullscreenCallback = callback;
            view.setBackgroundColor(Color.BLACK);
            if (pointer != null) root.addView(view, root.indexOfChild(pointer), match());
            else root.addView(view, match());
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }

        @Override
        public void onHideCustomView() {
            if (fullscreenView == null) return;
            root.removeView(fullscreenView);
            fullscreenView = null;
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            fullscreenCallback.onCustomViewHidden();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_FILE || fileCallback == null) return;
        Uri[] uris = null;
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                uris = new Uri[data.getClipData().getItemCount()];
                for (int i = 0; i < uris.length; i++) uris[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) {
                uris = new Uri[]{data.getData()};
            }
        }
        fileCallback.onReceiveValue(uris);
        fileCallback = null;
    }

    // ---------- Pantalla de carga ----------

    private View buildLoading() {
        android.util.TypedValue bg = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.colorBackground, bg, true);

        if (gifLoading) {
            try {
                byte[] data = readBytes("loading.gif");
                Movie movie = Movie.decodeByteArray(data, 0, data.length);
                if (movie != null && movie.width() > 0 && movie.height() > 0) {
                    FrameLayout box = new FrameLayout(this);
                    box.setBackgroundColor(bg.data);
                    box.setClickable(true);
                    box.addView(new LoadingView(this, movie), match());
                    return box;
                }
            } catch (Exception e) {
                // Se usa la pantalla predeterminada.
            }
            gifLoading = false;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(bg.data);
        box.setClickable(true);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        box.addView(icon, new LinearLayout.LayoutParams(dp(96), dp(96)));
        TextView name = new TextView(this);
        name.setText(getApplicationInfo().loadLabel(getPackageManager()));
        name.setTextSize(20);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(16), dp(16), dp(16), dp(16));
        box.addView(name);
        box.addView(new ProgressBar(this), new LinearLayout.LayoutParams(dp(40), dp(40)));
        return box;
    }

    private void hideLoading() {
        if (loading == null) return;
        // El GIF se ve al menos un momento aunque la página cargue enseguida.
        long wait = gifLoading ? Math.max(0, shownAt + 1500 - SystemClock.uptimeMillis()) : 0;
        root.removeCallbacks(removeLoading);
        root.postDelayed(removeLoading, wait);
    }

    // ---------- Navegación para TV ----------

    private void injectNavigation() {
        if (tvScript != null) web.evaluateJavascript(tvScript, null);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (!tv || navigation.equals("default")) return super.dispatchKeyEvent(e);

        int key = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean arrow = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;

        // Con el teclado abierto o en la pantalla de error, el control funciona como siempre.
        if ((!arrow && !ok) || keyboardVisible() || errorView.getVisibility() == View.VISIBLE) {
            return super.dispatchKeyEvent(e);
        }
        if (loading != null) return true;

        if (pointer != null) {
            showPointer();
            if (ok) {
                // Solo se hace clic si la pulsación empezó acá (no al cerrar el teclado).
                if (down) okPressed = true;
                else if (okPressed) {
                    okPressed = false;
                    click();
                }
            } else if (down) {
                move(key, e.getRepeatCount());
            }
            return true;
        }

        // Navegación integrada: en pantalla completa las teclas van al reproductor.
        if (fullscreenView != null) return super.dispatchKeyEvent(e);
        if (ok) {
            if (down) okPressed = true;
            else if (okPressed) {
                okPressed = false;
                clickFocused();
            }
        } else if (down) {
            String dir = key == KeyEvent.KEYCODE_DPAD_LEFT ? "left"
                    : key == KeyEvent.KEYCODE_DPAD_RIGHT ? "right"
                    : key == KeyEvent.KEYCODE_DPAD_UP ? "up" : "down";
            web.evaluateJavascript("window.__wf&&window.__wf.move('" + dir + "')", null);
        }
        return true;
    }

    private boolean keyboardVisible() {
        View decor = getWindow().getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            // Se compila contra una API anterior a la 30, por eso la reflexión.
            try {
                Object insets = View.class.getMethod("getRootWindowInsets").invoke(decor);
                Class<?> type = Class.forName("android.view.WindowInsets$Type");
                int ime = (Integer) type.getMethod("ime").invoke(null);
                return (Boolean) WindowInsets.class.getMethod("isVisible", int.class).invoke(insets, ime);
            } catch (Exception ignored) {
                // Se mide el espacio visible.
            }
        }
        android.graphics.Rect visible = new android.graphics.Rect();
        decor.getWindowVisibleDisplayFrame(visible);
        return decor.getHeight() - visible.bottom > decor.getHeight() / 5;
    }

    private void showPointer() {
        if (pointer == null || loading != null) return;
        pointer.setVisibility(View.VISIBLE);
        pointer.removeCallbacks(hidePointer);
        pointer.postDelayed(hidePointer, 5000);
    }

    private void click() {
        touch(MotionEvent.ACTION_DOWN, pointer.x, pointer.y);
        touch(MotionEvent.ACTION_UP, pointer.x, pointer.y);
    }

    /** Toca el centro del elemento enfocado (así los campos abren el teclado). */
    private void clickFocused() {
        web.evaluateJavascript("window.__wf?window.__wf.point():null",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String json) {
                        try {
                            JSONObject o = new JSONObject(json);
                            float x = web.getLeft() + (float) o.getDouble("x") * web.getWidth();
                            float y = web.getTop() + (float) o.getDouble("y") * web.getHeight();
                            touch(MotionEvent.ACTION_DOWN, x, y);
                            touch(MotionEvent.ACTION_UP, x, y);
                        } catch (org.json.JSONException ignored) {
                            // No hay ningún elemento enfocado.
                        }
                    }
                });
    }

    private void move(int key, int repeat) {
        float d = getResources().getDisplayMetrics().density;
        float step = Math.min(10 + repeat * 3, 50) * d; // acelera al mantener
        float nx = pointer.x, ny = pointer.y;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) nx -= step;
        else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) nx += step;
        else if (key == KeyEvent.KEYCODE_DPAD_UP) ny -= step;
        else ny += step;

        // Al llegar a un borde, desplaza la página o el carrusel.
        if (ny < 0 || ny >= pointer.getHeight()) mouse(MotionEvent.ACTION_SCROLL, 0, ny < 0 ? 1 : -1);
        if (nx < 0 || nx >= pointer.getWidth()) mouse(MotionEvent.ACTION_SCROLL, nx < 0 ? -1 : 1, 0);

        pointer.x = Math.max(0, Math.min(nx, pointer.getWidth() - 1));
        pointer.y = Math.max(0, Math.min(ny, pointer.getHeight() - 1));
        pointer.invalidate();
        mouse(MotionEvent.ACTION_HOVER_MOVE, 0, 0);
    }

    private View target() {
        return fullscreenView != null ? fullscreenView : web;
    }

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent ev = MotionEvent.obtain(downTime, now, action, x, y, 0);
        ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ev.offsetLocation(-target().getLeft(), -target().getTop());
        target().dispatchTouchEvent(ev);
        ev.recycle();
    }

    private void mouse(int action, float h, float v) {
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = pointer.x - target().getLeft();
        c.y = pointer.y - target().getTop();
        c.setAxisValue(MotionEvent.AXIS_HSCROLL, h);
        c.setAxisValue(MotionEvent.AXIS_VSCROLL, v);
        long now = SystemClock.uptimeMillis();
        MotionEvent ev = MotionEvent.obtain(now, now, action, 1,
                new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c},
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        target().dispatchGenericMotionEvent(ev);
        ev.recycle();
    }

    private byte[] readBytes(String asset) throws java.io.IOException {
        InputStream in = getAssets().open(asset);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private String readAsset(String name) {
        try {
            return new String(readBytes(name), "UTF-8");
        } catch (java.io.IOException e) {
            toast("No se pudo cargar la navegación");
            return null;
        }
    }

    @Override
    public void onBackPressed() {
        if (fullscreenView == null && tvScript != null) {
            // Primero se cierra la ventana emergente de la página, si hay una.
            web.evaluateJavascript("window.__wf?window.__wf.back():false", new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String closed) {
                    if (!"true".equals(closed)) goBack();
                }
            });
        } else {
            goBack();
        }
    }

    private void goBack() {
        if (fullscreenView != null) {
            new Chrome().onHideCustomView();
        } else if (web.canGoBack()) {
            errorView.setVisibility(View.GONE);
            web.goBack();
        } else {
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        web.saveState(state);
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        root.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    private LinearLayout buildErrorView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(32), dp(32), dp(32), dp(32));
        android.util.TypedValue bg = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.colorBackground, bg, true);
        box.setBackgroundColor(bg.data);
        box.setClickable(true);
        TextView text = new TextView(this);
        text.setText("No se pudo cargar la página.\nRevisá tu conexión a internet.");
        text.setTextSize(18);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, 0, 0, dp(16));
        box.addView(text);
        Button retry = new Button(this);
        retry.setText("Reintentar");
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                web.loadUrl(failedUrl != null ? failedUrl : startUrl);
            }
        });
        box.addView(retry, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.setVisibility(View.GONE);
        return box;
    }

    private boolean open(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (Exception e) {
            toast("No hay una app para abrir este enlace");
            return false;
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
