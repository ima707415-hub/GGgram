package com.gggram.test;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import okhttp3.*;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** HTTP auth and reconnecting WebSocket client for GGgram. */
public final class ApiClient {
    public interface Callback { void done(JSONObject data, String error); }
    public interface ConnectionListener { void onState(String state); void onMessage(JSONObject message); }
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
            .build();
    private final Handler main = new Handler(Looper.getMainLooper());
    private String baseUrl;
    private String token;
    private WebSocket socket;
    private ConnectionListener listener;
    private boolean wanted;
    private long retryMs = 1000;
    private final Runnable reconnect = () -> connectNow();

    public ApiClient(String baseUrl) { setBaseUrl(baseUrl); }
    public void setBaseUrl(String value) {
        String v = value == null ? "" : value.trim();
        while (v.endsWith("/")) v = v.substring(0, v.length()-1);
        if (!v.startsWith("https://") && !v.startsWith("http://")) throw new IllegalArgumentException("Адрес должен начинаться с https://");
        baseUrl = v;
    }
    public void request(String path, JSONObject body, Callback callback) {
        Request.Builder b = new Request.Builder().url(baseUrl + path);
        if (body == null) b.get();
        else b.post(RequestBody.create(body.toString(), MediaType.parse("application/json; charset=utf-8")));
        http.newCall(b.build()).enqueue(new okhttp3.Callback() {
            public void onFailure(Call call, IOException e) { main.post(() -> callback.done(null, "Нет соединения: " + e.getMessage())); }
            public void onResponse(Call call, Response response) throws IOException {
                String text = response.body() == null ? "{}" : response.body().string();
                try {
                    JSONObject json = new JSONObject(text);
                    if (response.isSuccessful()) main.post(() -> callback.done(json, null));
                    else {
                        String error = json.optString("error", "Ошибка сервера (" + response.code() + ")");
                        main.post(() -> callback.done(null, error));
                    }
                } catch (Exception e) { main.post(() -> callback.done(null, "Некорректный ответ сервера")); }
                finally { response.close(); }
            }
        });
    }
    public void connect(String accessToken, ConnectionListener callback) {
        token = accessToken; listener = callback; wanted = true; retryMs = 1000;
        main.removeCallbacks(reconnect); connectNow();
    }
    private void connectNow() {
        if (!wanted || token == null || token.isEmpty()) return;
        if (listener != null) listener.onState("Подключение…");
        String wsUrl = baseUrl.replaceFirst("^https://", "wss://").replaceFirst("^http://", "ws://") + "/ws";
        HttpUrl url = HttpUrl.parse(wsUrl);
        if (url == null) { scheduleReconnect(); return; }
        Request request = new Request.Builder().url(url.newBuilder().addQueryParameter("token", token).build()).build();
        socket = http.newWebSocket(request, new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) {
                retryMs = 1000; if (listener != null) main.post(() -> listener.onState("Подключено"));
            }
            @Override public void onMessage(WebSocket ws, String text) {
                try { JSONObject data = new JSONObject(text); if (listener != null) main.post(() -> listener.onMessage(data)); } catch (Exception ignored) {}
            }
            @Override public void onFailure(WebSocket ws, Throwable t, Response response) {
                if (listener != null) main.post(() -> listener.onState("Нет соединения. Повторяем…"));
                scheduleReconnect();
            }
            @Override public void onClosed(WebSocket ws, int code, String reason) { scheduleReconnect(); }
        });
    }
    private void scheduleReconnect() {
        if (!wanted) return;
        main.removeCallbacks(reconnect);
        main.postDelayed(reconnect, retryMs);
        retryMs = Math.min(retryMs * 2, 30000);
    }
    public boolean sendMessage(long recipientId, String text) {
        if (socket == null || recipientId <= 0 || text == null || text.trim().isEmpty()) return false;
        try {
            JSONObject data = new JSONObject(); data.put("type", "message");
            data.put("recipientId", recipientId); data.put("body", text.trim());
            return socket.send(data.toString());
        } catch (Exception e) { return false; }
    }
    public void close() {
        wanted = false; main.removeCallbacks(reconnect);
        if (socket != null) socket.close(1000, "App backgrounded");
        socket = null;
    }
}
