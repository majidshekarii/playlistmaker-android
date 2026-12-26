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
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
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
                controller.addListener(new Player.Listener() {
                    @Override public void onMediaItemTransition(MediaItem mediaItem, int reason) {
                        int index = controller.getCurrentMediaItemIndex();
                        if (webView != null) webView.evaluateJavascript("window.__nativeTrackChanged && window.__nativeTrackChanged(" + index + ")", null);
                    }
                });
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

    private void setNativeQueue(String json) {
        if (controller == null) return;
        try {
            JSONObject root = new JSONObject(json);
            JSONArray array = root.getJSONArray("items");
            List<MediaItem> items = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject track = array.getJSONObject(i);
                MediaMetadata metadata = new MediaMetadata.Builder()
                    .setTitle(track.optString("title", "PlaylistMaker"))
                    .setArtist(track.optString("artist", "")).build();
                items.add(new MediaItem.Builder()
                    .setUri(Uri.parse(track.getString("url")))
                    .setMediaMetadata(metadata).build());
            }
            if (items.isEmpty()) return;
            int index = Math.max(0, Math.min(root.optInt("index", 0), items.size() - 1));
            controller.setMediaItems(items, index, 0L);
            controller.prepare();
            controller.play();
        } catch (Exception e) {
            android.util.Log.e("PlaylistMaker", "Invalid native queue", e);
        }
    }

    private class PlayerBridge {
        @JavascriptInterface public void play(String url, String title, String artist) {
            runOnUiThread(() -> {
                pendingUrl = url; pendingTitle = title; pendingArtist = artist;
                playNative(url, title, artist);
            });
        }
        @JavascriptInterface public void setQueue(String json) { runOnUiThread(() -> setNativeQueue(json)); }
        @JavascriptInterface public void playAt(int index) {
            runOnUiThread(() -> { if (controller != null && index >= 0 && index < controller.getMediaItemCount()) { controller.seekToDefaultPosition(index); controller.play(); } });
        }
        @JavascriptInterface public void setRepeatMode(int mode) {
            runOnUiThread(() -> { if (controller != null) controller.setRepeatMode(mode == 1 ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF); });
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
