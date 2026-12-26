package com.majidshekarii.playlistmaker;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.concurrent.ExecutionException;

public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;
    private String pendingUrl, pendingTitle, pendingArtist;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private final Runnable progressSync = new Runnable() {
        @Override public void run() {
            if (controller != null && webView != null) {
                long position = Math.max(0, controller.getCurrentPosition());
                long duration = controller.getDuration() == androidx.media3.common.C.TIME_UNSET ? 0 : Math.max(0, controller.getDuration());
                boolean playing = controller.isPlaying();
                String js = "window.__nativeProgress && window.__nativeProgress(" + position + "," + duration + "," + playing + ")";
                webView.evaluateJavascript(js, null);
            }
            progressHandler.postDelayed(this, 500);
        }
    };

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        setContentView(webView);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new PlayerBridge(), "AndroidPlayer");
        SessionToken token = new SessionToken(this,
            new android.content.ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
                progressHandler.post(progressSync);
                if (pendingUrl != null) playNative(pendingUrl, pendingTitle, pendingArtist);
            } catch (ExecutionException | InterruptedException e) {
                android.util.Log.e("PlaylistMaker", "Media controller connection failed", e);
            }
        }, command -> runOnUiThread(command));
        webView.loadUrl("file:///android_asset/index.html");
    }

    private void playNative(String url, String title, String artist) {
        if (controller == null || url == null || url.isEmpty()) return;
        MediaMetadata metadata = new MediaMetadata.Builder()
            .setTitle(title == null || title.isEmpty() ? "PlaylistMaker" : title)
            .setArtist(artist == null ? "" : artist).build();
        MediaItem item = new MediaItem.Builder().setUri(Uri.parse(url))
            .setMediaMetadata(metadata).build();
        controller.setMediaItem(item);
        controller.prepare();
        controller.play();
    }

    private class PlayerBridge {
        @JavascriptInterface public void play(String url, String title, String artist) {
            runOnUiThread(() -> {
                pendingUrl = url; pendingTitle = title; pendingArtist = artist;
                playNative(url, title, artist);
            });
        }
        @JavascriptInterface public void pause() {
            runOnUiThread(() -> { if (controller != null) controller.pause(); });
        }
        @JavascriptInterface public void resume() {
            runOnUiThread(() -> { if (controller != null) controller.play(); });
        }
        @JavascriptInterface public void seekTo(long positionMs) {
            runOnUiThread(() -> { if (controller != null) controller.seekTo(Math.max(0, positionMs)); });
        }
        @JavascriptInterface public void setVolume(float volume) {
            runOnUiThread(() -> { if (controller != null) controller.setVolume(Math.max(0f, Math.min(1f, volume))); });
        }
        @JavascriptInterface public void setSpeed(float speed) {
            runOnUiThread(() -> { if (controller != null && speed > 0f) controller.setPlaybackSpeed(speed); });
        }
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidPlayer");
            webView.destroy();
        }
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        super.onDestroy();
    }
}
