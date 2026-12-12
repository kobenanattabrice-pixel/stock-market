package com.stockmaster;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.webkit.WebViewAssetLoader;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class MainActivity extends ComponentActivity {
    private static final int CAMERA_PERMISSION_REQUEST = 20;
    private static final String ASSET_HOST = "appassets.androidplatform.net";
    private static final String CAMERA_RESOURCE = PermissionRequest.RESOURCE_VIDEO_CAPTURE;

    private WebView webView;
    private PermissionRequest pendingCameraRequest;
    private ValueCallback<Uri[]> fileChooserCallback;
    private String pendingExport;
    private ActivityResultLauncher<Intent> filePicker;
    private ActivityResultLauncher<Intent> exportPicker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        filePicker = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (fileChooserCallback == null) return;
                    Uri[] selected = null;
                    Intent data = result.getData();
                    if (result.getResultCode() == RESULT_OK && data != null) {
                        if (data.getClipData() != null) {
                            int count = data.getClipData().getItemCount();
                            selected = new Uri[count];
                            for (int i = 0; i < count; i++) {
                                selected[i] = data.getClipData().getItemAt(i).getUri();
                            }
                        } else if (data.getData() != null) {
                            selected = new Uri[]{data.getData()};
                        }
                    }
                    fileChooserCallback.onReceiveValue(selected);
                    fileChooserCallback = null;
                });

        exportPicker = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    Uri destination = result.getResultCode() == RESULT_OK && result.getData() != null
                            ? result.getData().getData() : null;
                    if (destination == null || pendingExport == null) {
                        pendingExport = null;
                        return;
                    }
                    try (OutputStream output = getContentResolver().openOutputStream(destination)) {
                        if (output == null) throw new IllegalStateException("Unable to open export file");
                        output.write(pendingExport.getBytes(StandardCharsets.UTF_8));
                        Toast.makeText(this, "Sauvegarde exportée", Toast.LENGTH_SHORT).show();
                    } catch (Exception error) {
                        Toast.makeText(this, "Impossible d’exporter la sauvegarde", Toast.LENGTH_LONG).show();
                    } finally {
                        pendingExport = null;
                    }
                });

        WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(false);
        webView.getSettings().setAllowContentAccess(true);
        webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        webView.addJavascriptInterface(new StockMasterBridge(), "StockMaster");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (ASSET_HOST.equals(uri.getHost())) return false;
                if ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(
                        "(()=>{const blobs=new Map();const create=URL.createObjectURL.bind(URL);"
                                + "URL.createObjectURL=b=>{const u=create(b);blobs.set(u,b);return u};"
                                + "document.addEventListener('click',e=>{const a=e.target.closest('a[download]');"
                                + "if(!a||!blobs.has(a.href))return;e.preventDefault();const b=blobs.get(a.href);"
                                + "blobs.delete(a.href);b.text().then(t=>StockMaster.saveFile(t,a.download,b.type||'application/octet-stream'))"
                                + ".catch(()=>alert('Impossible d’exporter la sauvegarde'))},true)})()",
                        null);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileChooserCallback != null) fileChooserCallback.onReceiveValue(null);
                fileChooserCallback = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                filePicker.launch(intent);
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> grantCameraPermission(request));
            }
        });
        setContentView(webView);
        webView.loadUrl("https://" + ASSET_HOST + "/assets/index.html");
    }

    private void grantCameraPermission(PermissionRequest request) {
        String[] resources = request.getResources();
        if (!Arrays.asList(resources).contains(CAMERA_RESOURCE)
                || resources.length != 1) {
            request.deny();
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            request.grant(new String[]{CAMERA_RESOURCE});
        } else {
            pendingCameraRequest = request;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_REQUEST);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != CAMERA_PERMISSION_REQUEST || pendingCameraRequest == null) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            pendingCameraRequest.grant(new String[]{CAMERA_RESOURCE});
        } else {
            pendingCameraRequest.deny();
        }
        pendingCameraRequest = null;
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (fileChooserCallback != null) fileChooserCallback.onReceiveValue(null);
        if (pendingCameraRequest != null) pendingCameraRequest.deny();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }

    private final class StockMasterBridge {
        @android.webkit.JavascriptInterface
        public void saveFile(String content, String fileName, String mimeType) {
            runOnUiThread(() -> {
                pendingExport = content;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(mimeType.split(";", 2)[0]);
                intent.putExtra(Intent.EXTRA_TITLE, fileName);
                exportPicker.launch(intent);
            });
        }
    }
}
