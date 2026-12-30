package local.tvcast.remote;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    private static final String SERVICE_TYPE = "_tvcast._tcp";
    private static final int HUB_PORT = 8990;
    private static final String DEFAULT_IP = "";
    private static final String PREFS = "tvcast";

    private WebView web;
    private SharedPreferences prefs;
    private String device = "";
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discoveryListener;
    private final AtomicBoolean resolving = new AtomicBoolean(false);

    private static final String CONNECTING_HTML =
        "<!doctype html><html><head><meta charset='utf-8'>" +
        "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
        "<style>html,body{margin:0;height:100%;background:#0d1117;color:#f2f6fc;" +
        "font-family:system-ui,sans-serif;display:flex;align-items:center;justify-content:center}" +
        ".b{text-align:center;padding:24px}.t{font-size:22px;font-weight:700;margin-bottom:10px}" +
        ".s{color:#93a0b8;font-size:15px}@keyframes p{0%{opacity:.35}50%{opacity:1}100%{opacity:.35}}" +
        ".s{animation:p 1.2s ease-in-out infinite}</style></head><body>" +
        "<div class='b'><div class='t'>TV Cast</div><div class='s'>Finding the laptop\u2026</div></div>" +
        "</body></html>";

    private static final String OFFLINE_HTML =
        "<!doctype html><html><head><meta charset='utf-8'>" +
        "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
        "<style>html,body{margin:0;height:100%;background:#0d1117;color:#f2f6fc;" +
        "font-family:system-ui,sans-serif;display:flex;align-items:center;justify-content:center}" +
        ".b{text-align:center;padding:24px;max-width:420px}.t{font-size:22px;font-weight:700;margin-bottom:12px}" +
        ".s{color:#93a0b8;font-size:15px;line-height:1.45}" +
        "button{margin-top:22px;font:inherit;font-size:17px;font-weight:650;color:#fff;border:0;" +
        "border-radius:14px;padding:14px 28px;background:#3271e8}" +
        "</style></head><body><div class='b'><div class='t'>Cannot find the laptop</div>" +
        "<div class='s'>Check that the tablet is on the same Wi-Fi and the TV Cast service is running on the laptop.</div>" +
        "<button onclick='Android.retry()'>Try again</button></div></body></html>";

    private class Bridge {
        @JavascriptInterface
        public void retry() {
            runOnUiThread(new Runnable() {
                public void run() {
                    connect();
                }
            });
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        String model = Build.MODEL == null ? "" : Build.MODEL.toLowerCase();
        if (model.contains("tablet")) {
            device = "tablet";
        } else if (model.contains("pixel")) {
            device = "phone";
        }

        web = new WebView(this);
        web.setBackgroundColor(0xFF0D1117);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                if (failingUrl != null && failingUrl.startsWith("http")) {
                    view.loadDataWithBaseURL(null, OFFLINE_HTML, "text/html", "utf-8", null);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !(url != null && (url.startsWith("http://") || url.startsWith("https://")));
            }
        });
        setContentView(web);
        connect();
    }

    private void connect() {
        if (!resolving.compareAndSet(false, true)) return;
        web.loadDataWithBaseURL(null, CONNECTING_HTML, "text/html", "utf-8", null);
        Thread t = new Thread(new Runnable() {
            public void run() {
                String ip = findHub();
                resolving.set(false);
                if (ip == null) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            web.loadDataWithBaseURL(null, OFFLINE_HTML, "text/html", "utf-8", null);
                        }
                    });
                    return;
                }
                final String url = "http://" + ip + ":" + HUB_PORT + "/?device=" + device + "&auto=1";
                runOnUiThread(new Runnable() {
                    public void run() {
                        web.loadUrl(url);
                    }
                });
            }
        }, "tvcast-connect");
        t.start();
    }

    private String findHub() {
        String saved = prefs.getString("last_ip", "");
        if (saved.length() > 0 && ping(saved)) {
            return saved;
        }
        final List<String> nsdHosts = new ArrayList<String>();
        final CountDownLatch latch = new CountDownLatch(1);
        startNsd(nsdHosts, latch);

        try {
            latch.await(2600, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        stopNsd();
        synchronized (nsdHosts) {
            for (String host : new ArrayList<String>(nsdHosts)) {
                if (host == null || host.length() == 0) continue;
                String clean = host;
                while (clean.endsWith(".")) clean = clean.substring(0, clean.length() - 1);
                if (ping(clean)) {
                    if (isIpv4(clean)) {
                        prefs.edit().putString("last_ip", clean).apply();
                    }
                    return clean;
                }
            }
        }
        if (DEFAULT_IP.length() > 0 && ping(DEFAULT_IP)) {
            prefs.edit().putString("last_ip", DEFAULT_IP).apply();
            return DEFAULT_IP;
        }
        return null;
    }

    private static boolean isIpv4(String s) {
        return s.matches("\\d{1,3}(\\.\\d{1,3}){3}");
    }

    private boolean ping(String host) {
        HttpURLConnection c = null;
        try {
            URL u = new URL("http://" + host + ":" + HUB_PORT + "/ping");
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(900);
            c.setReadTimeout(900);
            c.setUseCaches(false);
            if (c.getResponseCode() != 200) return false;
            InputStream in = c.getInputStream();
            byte[] buf = new byte[64];
            int n = in.read(buf);
            in.close();
            if (n <= 0) return false;
            String text = new String(buf, 0, n, "UTF-8");
            return text.contains("tvcast");
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void startNsd(final List<String> out, final CountDownLatch latch) {
        try {
            nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
            if (nsd == null) {
                latch.countDown();
                return;
            }
            discoveryListener = new NsdManager.DiscoveryListener() {
                public void onDiscoveryStarted(String serviceType) {}
                public void onDiscoveryStopped(String serviceType) {}
                public void onServiceFound(NsdServiceInfo info) {
                    if (latch.getCount() == 0) return;
                    String name = info.getServiceName();
                    if (name != null && !name.toLowerCase().contains("tv cast")) return;
                    resolve(info, out, latch);
                }
                public void onServiceLost(NsdServiceInfo info) {}
                public void onStartDiscoveryFailed(String serviceType, int errorCode) { latch.countDown(); }
                public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            };
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
        } catch (Exception e) {
            latch.countDown();
        }
    }

    private void resolve(final NsdServiceInfo info, final List<String> out, final CountDownLatch latch) {
        try {
            nsd.resolveService(info, new NsdManager.ResolveListener() {
                public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {}
                public void onServiceResolved(NsdServiceInfo resolved) {
                    try {
                        if (Build.VERSION.SDK_INT >= 34) {
                            java.util.List<InetAddress> addrs = resolved.getHostAddresses();
                            if (addrs != null && !addrs.isEmpty()) {
                                String picked = null;
                                for (InetAddress a : addrs) {
                                    if (a instanceof Inet4Address) {
                                        picked = a.getHostAddress();
                                        break;
                                    }
                                }
                                if (picked == null) picked = addrs.get(0).getHostAddress();
                                if (picked != null) {
                                    synchronized (out) { out.add(picked); }
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    }
                    latch.countDown();
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void stopNsd() {
        if (nsd != null && discoveryListener != null) {
            try {
                nsd.stopServiceDiscovery(discoveryListener);
            } catch (Exception ignored) {
            }
        }
        discoveryListener = null;
    }

    @Override
    protected void onDestroy() {
        stopNsd();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
