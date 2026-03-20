package id.kointoko.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.UpdateAvailability;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.google.android.play.core.tasks.Task;

@SuppressLint("SetJavaScriptEnabled")
public class MainActivity extends AppCompatActivity {

    private static final String BASE_URL = "https://kointoko.id";
    private static final int UPDATE_REQUEST_CODE = 500;

    private WebView webView;
    private ProgressBar progressBar;
    private SwipeRefreshLayout swipeRefresh;
    private RelativeLayout noInternetLayout;
    private TextView tvNetworkStatus;

    private ValueCallback<Uri[]> filePathCallback;
    private ActivityResultLauncher<Intent> fileChooserLauncher;
    private AppUpdateManager appUpdateManager;
    private ReviewManager reviewManager;

    private boolean isSecureScreen = false;
    private long backPressedTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView          = findViewById(R.id.webView);
        progressBar      = findViewById(R.id.progressBar);
        swipeRefresh     = findViewById(R.id.swipeRefresh);
        noInternetLayout = findViewById(R.id.noInternetLayout);
        tvNetworkStatus  = findViewById(R.id.tvNetworkStatus);

        setupFileChooser();
        setupWebView();
        setupSwipeRefresh();
        setupInAppUpdate();
        setupReview();

        // Handle deep link / notification URL
        String targetUrl = resolveTargetUrl(getIntent());
        if (isConnected()) {
            loadUrl(targetUrl);
        } else {
            showNoInternet();
        }

        // Retry button
        findViewById(R.id.btnRetry).setOnClickListener(v -> {
            if (isConnected()) {
                hideNoInternet();
                loadUrl(BASE_URL);
            } else {
                vibrate();
                Toast.makeText(this, "Masih tidak ada koneksi", Toast.LENGTH_SHORT).show();
            }
        });

        // Request notification permission (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    // ─── WebView Setup ────────────────────────────────────────────────────────

    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        // Inject dark mode info into User-Agent
        boolean isDark = isDarkMode();
        String ua = s.getUserAgentString() + " KoinTokoApp/1.0" + (isDark ? " DarkMode/1" : " DarkMode/0");
        s.setUserAgentString(ua);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cm.setAcceptThirdPartyCookies(webView, true);
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();

                // External links → browser
                if (!url.startsWith("https://kointoko.id") && !url.startsWith("http://kointoko.id")) {
                    if (url.startsWith("whatsapp://") || url.startsWith("tg://") ||
                        url.startsWith("tel:") || url.startsWith("mailto:") ||
                        url.startsWith("intent://")) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Tidak dapat membuka link", Toast.LENGTH_SHORT).show();
                        }
                        return true;
                    }
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    return true;
                }

                // Secure pages (invoice, riwayat) → enable screenshot prevention
                boolean isSecure = url.contains("/invoice") || url.contains("/history") ||
                                   url.contains("/riwayat") || url.contains("/settings");
                setScreenshotPrevention(isSecure);

                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progressBar.setVisibility(View.VISIBLE);
                tvNetworkStatus.setVisibility(View.GONE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progressBar.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                CookieManager.getInstance().flush();

                // Inject dark mode CSS if system is in dark mode
                if (isDarkMode()) {
                    injectDarkModeCSS();
                }

                // Inject JS bridge for share & haptic
                injectJsBridge();

                // Check if this is a transaction success page → count for review prompt
                if (url.contains("sukses") || url.contains("success") || url.contains("berhasil")) {
                    KoinTokoApp.getInstance().incrementTransactionCount();
                    checkAndShowReview();
                    vibrate();
                }
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                progressBar.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                if (!isConnected()) showNoInternet();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                if (newProgress == 100) progressBar.setVisibility(View.GONE);
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                                             FileChooserParams fileChooserParams) {
                MainActivity.this.filePathCallback = filePathCallback;
                try {
                    fileChooserLauncher.launch(fileChooserParams.createIntent());
                } catch (Exception e) {
                    MainActivity.this.filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        // Download listener
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 102);
                return;
            }
            startDownload(url, userAgent, contentDisposition, mimeType);
        });
    }

    // ─── JS Bridge ────────────────────────────────────────────────────────────

    private void injectJsBridge() {
        // Native share function callable from website JS
        webView.evaluateJavascript(
            "window.AndroidBridge = {" +
            "  shareText: function(text) { Android.shareText(text); }," +
            "  haptic: function() { Android.haptic(); }," +
            "  copyText: function(text) { Android.copyText(text); }" +
            "};", null);
    }

    // ─── Dark Mode ────────────────────────────────────────────────────────────

    private boolean isDarkMode() {
        int nightMode = getResources().getConfiguration().uiMode &
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return nightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private void injectDarkModeCSS() {
        String js = "javascript:(function(){" +
            "var m = document.querySelector('meta[name=color-scheme]');" +
            "if(!m){ m = document.createElement('meta'); m.name='color-scheme'; document.head.appendChild(m); }" +
            "m.content='dark';" +
            "if(!document.documentElement.classList.contains('dark')){" +
            "  document.documentElement.classList.add('dark');" +
            "}" +
            "})();";
        webView.loadUrl(js);
    }

    // ─── Screenshot Prevention ────────────────────────────────────────────────

    private void setScreenshotPrevention(boolean secure) {
        if (secure && !isSecureScreen) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            isSecureScreen = true;
        } else if (!secure && isSecureScreen) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            isSecureScreen = false;
        }
    }

    // ─── In-App Update ────────────────────────────────────────────────────────

    private void setupInAppUpdate() {
        appUpdateManager = AppUpdateManagerFactory.create(this);
        Task<AppUpdateInfo> appUpdateInfoTask = appUpdateManager.getAppUpdateInfo();
        appUpdateInfoTask.addOnSuccessListener(appUpdateInfo -> {
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                try {
                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        AppUpdateType.IMMEDIATE,
                        this,
                        UPDATE_REQUEST_CODE);
                } catch (Exception e) {
                    // Ignore
                }
            }
        });
    }

    // ─── In-App Review ────────────────────────────────────────────────────────

    private void setupReview() {
        reviewManager = ReviewManagerFactory.create(this);
    }

    private void checkAndShowReview() {
        int txCount = KoinTokoApp.getInstance().getTransactionCount();
        // Show review prompt after 3rd, 10th, 25th transaction
        if (txCount == 3 || txCount == 10 || txCount == 25) {
            reviewManager.requestReviewFlow().addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    ReviewInfo reviewInfo = task.getResult();
                    reviewManager.launchReviewFlow(this, reviewInfo);
                }
            });
        }
    }

    // ─── Share Invoice ────────────────────────────────────────────────────────

    public void shareCurrentPage() {
        String url = webView.getUrl();
        String title = webView.getTitle();
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
        shareIntent.putExtra(Intent.EXTRA_TEXT, title + "\n" + url);
        startActivity(Intent.createChooser(shareIntent, "Bagikan via"));
    }

    // ─── Haptic Feedback ─────────────────────────────────────────────────────

    private void vibrate() {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            v.vibrate(50);
        }
    }

    // ─── Download ─────────────────────────────────────────────────────────────

    private void startDownload(String url, String userAgent, String contentDisposition, String mimeType) {
        String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        request.setMimeType(mimeType);
        request.addRequestHeader("User-Agent", userAgent);
        String cookie = CookieManager.getInstance().getCookie(url);
        if (cookie != null) request.addRequestHeader("Cookie", cookie);
        request.setDescription("Mengunduh...");
        request.setTitle(fileName);
        request.allowScanningByMediaScanner();
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
        DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm != null) {
            dm.enqueue(request);
            Toast.makeText(this, "Mengunduh " + fileName, Toast.LENGTH_SHORT).show();
        }
    }

    // ─── File Chooser ─────────────────────────────────────────────────────────

    private void setupFileChooser() {
        fileChooserLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (filePathCallback == null) return;
                Uri[] results = null;
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    results = new Uri[]{result.getData().getData()};
                }
                filePathCallback.onReceiveValue(results);
                filePathCallback = null;
            });
    }

    // ─── Swipe Refresh ────────────────────────────────────────────────────────

    private void setupSwipeRefresh() {
        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.green_primary));
        swipeRefresh.setOnRefreshListener(() -> {
            if (isConnected()) {
                webView.reload();
            } else {
                swipeRefresh.setRefreshing(false);
                Toast.makeText(this, "Tidak ada koneksi", Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ─── Deep Link ────────────────────────────────────────────────────────────

    private String resolveTargetUrl(Intent intent) {
        if (intent == null) return BASE_URL;

        // From notification
        if (intent.hasExtra("url")) {
            String url = intent.getStringExtra("url");
            if (url != null && !url.isEmpty()) return url;
        }

        // From deep link (https://kointoko.id/... or kointoko://...)
        Uri data = intent.getData();
        if (data != null) {
            if ("kointoko".equals(data.getScheme())) {
                String path = data.getHost() + data.getPath();
                return BASE_URL + "/" + path;
            }
            return data.toString();
        }

        return BASE_URL;
    }

    // ─── Network ──────────────────────────────────────────────────────────────

    private boolean isConnected() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        NetworkInfo info = cm.getActiveNetworkInfo();
        return info != null && info.isConnected();
    }

    private void loadUrl(String url) {
        hideNoInternet();
        webView.loadUrl(url);
    }

    private void showNoInternet() {
        noInternetLayout.setVisibility(View.VISIBLE);
        webView.setVisibility(View.GONE);
    }

    private void hideNoInternet() {
        noInternetLayout.setVisibility(View.GONE);
        webView.setVisibility(View.VISIBLE);
    }

    // ─── Back Press (double tap to exit) ─────────────────────────────────────

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - backPressedTime < 2000) {
            super.onBackPressed();
        } else {
            backPressedTime = now;
            vibrate();
            Toast.makeText(this, "Tekan sekali lagi untuk keluar", Toast.LENGTH_SHORT).show();
        }
    }

    // ─── New Intent (notification / deep link while running) ─────────────────

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String url = resolveTargetUrl(intent);
        if (!url.equals(BASE_URL)) loadUrl(url);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == UPDATE_REQUEST_CODE && resultCode != RESULT_OK) {
            Toast.makeText(this, "Update diperlukan untuk keamanan aplikasi", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
        // Resume in-app update if user came back without updating
        if (appUpdateManager != null) {
            appUpdateManager.getAppUpdateInfo().addOnSuccessListener(info -> {
                if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    try {
                        appUpdateManager.startUpdateFlowForResult(
                            info, AppUpdateType.IMMEDIATE, this, UPDATE_REQUEST_CODE);
                    } catch (Exception e) { /* ignore */ }
                }
            });
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        webView.onPause();
    }

    @Override
    protected void onDestroy() {
        webView.destroy();
        super.onDestroy();
    }
}
