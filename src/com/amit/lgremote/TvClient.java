package com.amit.lgremote;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LG webOS SSAP client: pairing, requests, buttons, text input and Wake-on-LAN.
 */
public class TvClient {
    public interface Status {
        void on(String message);
    }

    // Well-known LG remote-app pairing manifest (signed variant).
    private static final String MANIFEST_SIGNED =
        "{\"manifestVersion\":1,\"appVersion\":\"1.1\","
      + "\"signed\":{\"created\":\"20140509\",\"appId\":\"com.lge.test\","
      + "\"vendorId\":\"com.lge\",\"localizedAppNames\":{\"\":\"LG Remote App\","
      + "\"ko-KR\":\"리모컨 앱\",\"zxx-XX\":\"ЛГ Rэмotэ AПП\"},"
      + "\"localizedVendorNames\":{\"\":\"LG Electronics\"},"
      + "\"permissions\":[\"TEST_SECURE\",\"CONTROL_INPUT_TEXT\","
      + "\"CONTROL_MOUSE_AND_KEYBOARD\",\"READ_INSTALLED_APPS\",\"READ_LGE_SDX\","
      + "\"READ_NOTIFICATIONS\",\"SEARCH\",\"WRITE_SETTINGS\","
      + "\"WRITE_NOTIFICATION_ALERT\",\"CONTROL_POWER\",\"READ_CURRENT_CHANNEL\","
      + "\"READ_RUNNING_APPS\",\"READ_UPDATE_INFO\",\"UPDATE_FROM_REMOTE_APP\","
      + "\"READ_LGE_TV_INPUT_EVENTS\",\"READ_TV_CURRENT_TIME\"],"
      + "\"serial\":\"2f930e2d2cfe083771f68e4fe7bb07\"},"
      + "\"permissions\":[\"LAUNCH\",\"LAUNCH_WEBAPP\",\"APP_TO_APP\",\"CLOSE\","
      + "\"TEST_OPEN\",\"TEST_PROTECTED\",\"CONTROL_AUDIO\",\"CONTROL_DISPLAY\","
      + "\"CONTROL_INPUT_JOYSTICK\",\"CONTROL_INPUT_MEDIA_RECORDING\","
      + "\"CONTROL_INPUT_MEDIA_PLAYBACK\",\"CONTROL_INPUT_TV\",\"CONTROL_POWER\","
      + "\"READ_APP_STATUS\",\"READ_CURRENT_CHANNEL\",\"READ_INPUT_DEVICE_LIST\","
      + "\"READ_NETWORK_STATE\",\"READ_RUNNING_APPS\",\"READ_TV_CHANNEL_LIST\","
      + "\"WRITE_NOTIFICATION_TOAST\",\"READ_POWER_STATE\",\"READ_COUNTRY_INFO\"],"
      + "\"signatures\":[{\"signatureVersion\":1,\"signature\":"
      + "\"eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0LXNpZ25pbmctY2VydCIs"
      + "InNpZ25hdHVyZVZlcnNpb24iOjF9.hrVRgjCwXVvE2OOSpDZ58hR+59aFNwYDyjQgKk3auukd7pcegmE2"
      + "CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G128qvIlpMT0YNY+n/FaOHE73uLrS/g7swl3"
      + "/qH/BGFG2Hu4RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2A27Pq1n50cMchmcaX"
      + "adJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM2DXzdKX9NmmyqzJ3o/0lkk/N97gfVRLW5h"
      + "A29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw==\"}]}";

    // Newer webOS firmware rejects the stale signature; send the unsigned set instead.
    private static final String MANIFEST_UNSIGNED =
        "{\"manifestVersion\":1,\"appVersion\":\"1.1\",\"permissions\":["
      + "\"LAUNCH\",\"LAUNCH_WEBAPP\",\"APP_TO_APP\",\"CLOSE\",\"TEST_OPEN\","
      + "\"TEST_PROTECTED\",\"CONTROL_AUDIO\",\"CONTROL_DISPLAY\","
      + "\"CONTROL_INPUT_JOYSTICK\",\"CONTROL_INPUT_MEDIA_RECORDING\","
      + "\"CONTROL_INPUT_MEDIA_PLAYBACK\",\"CONTROL_INPUT_TV\",\"CONTROL_POWER\","
      + "\"READ_APP_STATUS\",\"READ_CURRENT_CHANNEL\",\"READ_INPUT_DEVICE_LIST\","
      + "\"READ_NETWORK_STATE\",\"READ_RUNNING_APPS\",\"READ_TV_CHANNEL_LIST\","
      + "\"WRITE_NOTIFICATION_TOAST\",\"READ_POWER_STATE\",\"READ_COUNTRY_INFO\","
      + "\"TEST_SECURE\",\"CONTROL_INPUT_TEXT\",\"CONTROL_MOUSE_AND_KEYBOARD\","
      + "\"READ_INSTALLED_APPS\",\"READ_LGE_SDX\",\"READ_NOTIFICATIONS\",\"SEARCH\","
      + "\"WRITE_SETTINGS\",\"WRITE_NOTIFICATION_ALERT\",\"READ_UPDATE_INFO\","
      + "\"UPDATE_FROM_REMOTE_APP\",\"READ_LGE_TV_INPUT_EVENTS\","
      + "\"READ_TV_CURRENT_TIME\"]}";

    private final String host;
    private final AtomicInteger seq = new AtomicInteger(1);
    private WsClient ws;
    private WsClient inputWs;
    private boolean secure;
    private int port;
    private String clientKey;

    public TvClient(String host, String clientKey) {
        this.host = host;
        this.clientKey = clientKey;
    }

    public String getClientKey() { return clientKey; }
    public String getHost() { return host; }
    public void setClientKey(String key) { this.clientKey = key; }
    public boolean isConnected() { return ws != null && !ws.isClosed(); }

    public void connect(Status status) throws Exception {
        Exception last = null;
        int[] ports = {3001, 3000};
        boolean[] secureModes = {true, false};
        for (int i = 0; i < ports.length; i++) {
            WsClient candidate = null;
            try {
                status.on("Connecting to " + host + ":" + ports[i] + " …");
                candidate = new WsClient(host, ports[i], secureModes[i], 8000);
                ws = candidate;
                secure = secureModes[i];
                port = ports[i];
                ws.setTimeout(70000);
                register(status);
                ws.setTimeout(15000);
                status.on("Connected to " + host);
                return;
            } catch (Exception e) {
                last = e;
                if (candidate != null) candidate.closeQuietly();
                ws = null;
            }
        }
        throw new IOException("Could not connect to " + host + ": " +
                (last == null ? "unknown error" : last.getMessage()));
    }

    private void register(Status status) throws Exception {
        JSONObject response = sendRegistration(true);
        String type = response.optString("type");
        if ("error".equals(type)) {
            // Firmware may reject the signed manifest -> retry with the unsigned set.
            response = sendRegistration(false);
            type = response.optString("type");
        }
        for (int i = 0; i < 12 && !"registered".equals(type) && !"error".equals(type); i++) {
            if ("response".equals(type)) {
                JSONObject p = response.optJSONObject("payload");
                if (p != null && p.has("pairingType")) {
                    status.on("Approve the connection request on your TV screen …");
                }
            }
            response = new JSONObject(ws.receive());
            type = response.optString("type");
        }
        if ("error".equals(type)) {
            throw new IOException("Pairing rejected: " + response.optString("error", "unknown"));
        }
        if (!"registered".equals(type)) {
            throw new IOException("Pairing timed out. Approve the prompt on the TV and try again.");
        }
        JSONObject p = response.optJSONObject("payload");
        if (p != null) {
            String key = p.optString("client-key", "");
            if (key.length() > 0) clientKey = key;
        }
        if (clientKey == null || clientKey.length() == 0) {
            throw new IOException("TV did not return a client key.");
        }
    }

    private JSONObject sendRegistration(boolean signed) throws Exception {
        JSONObject manifest;
        try {
            manifest = new JSONObject(signed ? MANIFEST_SIGNED : MANIFEST_UNSIGNED);
        } catch (Exception e) {
            throw new IOException(e);
        }
        JSONObject payload = new JSONObject();
        payload.put("forcePairing", false);
        payload.put("pairingType", "PROMPT");
        payload.put("manifest", manifest);
        if (clientKey != null && clientKey.length() > 0) {
            payload.put("client-key", clientKey);
        }
        JSONObject message = new JSONObject();
        message.put("type", "register");
        message.put("id", "register_" + seq.getAndIncrement());
        message.put("payload", payload);
        ws.send(message.toString());
        return new JSONObject(ws.receive());
    }

    public JSONObject request(String uri, JSONObject payload) throws Exception {
        if (ws == null || ws.isClosed()) throw new IOException("Not connected");
        String id = "req_" + seq.getAndIncrement();
        JSONObject message = new JSONObject();
        message.put("type", "request");
        message.put("id", id);
        message.put("uri", uri.startsWith("ssap://") ? uri : "ssap://" + uri);
        message.put("payload", payload == null ? new JSONObject() : payload);
        ws.send(message.toString());
        long deadline = System.currentTimeMillis() + 12000;
        while (System.currentTimeMillis() < deadline) {
            JSONObject reply = new JSONObject(ws.receive());
            if (id.equals(reply.optString("id"))) return reply;
        }
        throw new IOException("No response from TV for " + uri);
    }

    private JSONObject requestOk(String uri, JSONObject payload) throws Exception {
        JSONObject reply = request(uri, payload);
        if ("error".equals(reply.optString("type"))) {
            throw new IOException(reply.optString("error", "TV returned an error"));
        }
        JSONObject p = reply.optJSONObject("payload");
        if (p != null && p.has("returnValue") && !p.optBoolean("returnValue", true)) {
            throw new IOException(p.optString("errorText", "Request failed"));
        }
        return p == null ? new JSONObject() : p;
    }

    /** Open the specialized pointer-input socket used by LG's own remote. */
    private void openInputSocket() throws Exception {
        JSONObject payload = requestOk("ssap://com.webos.service.networkinput/getPointerInputSocket", null);
        String path = payload.optString("socketPath", "");
        if (path.length() == 0) throw new IOException("No pointer socket path returned");
        String h = host;
        int p = port;
        boolean sec = secure;
        String socketPath = "/";
        try {
            URI uri = new URI(path);
            String scheme = uri.getScheme();
            if (uri.getHost() != null) h = uri.getHost();
            if (uri.getPath() != null && uri.getPath().length() > 0) socketPath = uri.getPath();
            if ("ws".equals(scheme)) { sec = false; p = uri.getPort() > 0 ? uri.getPort() : 3000; }
            if ("wss".equals(scheme)) { sec = true; p = uri.getPort() > 0 ? uri.getPort() : 3001; }
        } catch (Exception ignored) {
        }
        Log.d("CleanRemote", "pointer socket: " + h + ":" + p + socketPath);
        inputWs = new WsClient(h, p, sec, 8000, socketPath);
        inputWs.setTimeout(5000);
    }

    private static String keyId(String name) {
        if ("ENTER".equals(name)) return "OK";
        if (name.length() == 1 && Character.isDigit(name.charAt(0))) return "NUM" + name;
        return name;
    }

    /**
     * LG's specialist input socket uses a line protocol, not JSON:
     *   type:button\nname:HOME\n\n
     * (confirmed against this TV: VOLUMEUP changed 18 -> 23).
     */
    public void button(String name) throws Exception {
        try {
            sendPointer("type:button\nname:" + name + "\n\n");
            Log.d("CleanRemote", "button " + name + " via pointer socket");
            return;
        } catch (Exception e) {
            Log.d("CleanRemote", "pointer failed, falling back to keyDown: " + e.getMessage());
        }
        // Some older firmware supports SSAP key events instead.
        JSONObject down = new JSONObject();
        down.put("keyId", keyId(name));
        request("ssap://com.webos.service.input/keyDown", down);
        Thread.sleep(40);
        request("ssap://com.webos.service.input/keyUp", down);
    }

    /** Move the TV's mouse pointer by a relative amount. */
    public void move(int dx, int dy) throws Exception {
        sendPointer("type:move\ndx:" + dx + "\ndy:" + dy + "\n\n");
    }

    /** Click at the current pointer position. */
    public void click() throws Exception {
        sendPointer("type:click\n\n");
    }

    private void sendPointer(String message) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (inputWs == null || inputWs.isClosed()) openInputSocket();
                inputWs.send(message);
                return;
            } catch (Exception e) {
                if (inputWs != null) inputWs.closeQuietly();
                inputWs = null;
            }
        }
        throw new IOException("pointer socket unavailable");
    }

    public JSONObject volume() throws Exception {
        return requestOk("ssap://audio/getVolume", null);
    }

    public void volumeUp() throws Exception { requestOk("ssap://audio/volumeUp", new JSONObject()); }
    public void volumeDown() throws Exception { requestOk("ssap://audio/volumeDown", new JSONObject()); }

    public void setMute(boolean mute) throws Exception {
        JSONObject p = new JSONObject();
        p.put("mute", mute);
        requestOk("ssap://audio/setMute", p);
    }

    public void setVolume(int level) throws Exception {
        JSONObject p = new JSONObject();
        p.put("volume", level);
        requestOk("ssap://audio/setVolume", p);
    }

    public void channelUp() throws Exception { requestOk("ssap://tv/channelUp", new JSONObject()); }
    public void channelDown() throws Exception { requestOk("ssap://tv/channelDown", new JSONObject()); }

    public void turnOff() throws Exception { request("ssap://system/turnOff", new JSONObject()); }

    public JSONObject powerState() throws Exception {
        return requestOk("ssap://com.webos.service.tvpower/power/getPowerState", null);
    }

    public String systemInfo() throws Exception {
        JSONObject p = requestOk("ssap://system/getSystemInfo", null);
        return p.optString("modelName", p.optString("product_name", "LG webOS TV"));
    }

    public JSONArray launchPoints() throws Exception {
        JSONObject p = requestOk("ssap://com.webos.applicationManager/listLaunchPoints", null);
        return p.optJSONArray("launchPoints");
    }

    public String findYouTubeId() {
        try {
            JSONArray apps = launchPoints();
            if (apps == null) return "youtube.leanback.v4";
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.optJSONObject(i);
                if (app == null) continue;
                String id = app.optString("id", "");
                String title = app.optString("title", "");
                if (id.toLowerCase().contains("youtube") || title.toLowerCase().contains("youtube")) {
                    return id;
                }
            }
        } catch (Exception ignored) {
        }
        return "youtube.leanback.v4";
    }

    public void launchApp(String id) throws Exception {
        JSONObject p = new JSONObject();
        p.put("id", id);
        requestOk("ssap://com.webos.applicationManager/launch", p);
    }

    /**
     * YouTube draws its own keyboard, so ssap://...ime/insertText is silently ignored there.
     * The reliable path is to launch it with a search deep link (verified on webOS 24).
     */
    public void launchYouTubeSearch(String query, String appId) throws Exception {
        JSONObject params = new JSONObject();
        params.put("contentTarget", "https://www.youtube.com/tv?q="
                + java.net.URLEncoder.encode(query, "UTF-8"));
        params.put("target", "q=" + query);
        JSONObject p = new JSONObject();
        p.put("id", appId);
        p.put("params", params);
        requestOk("ssap://com.webos.applicationManager/launch", p);
    }

    public void insertText(String text) throws Exception {
        JSONObject p = new JSONObject();
        p.put("text", text);
        p.put("replace", 1);
        requestOk("ssap://com.webos.service.ime/insertText", p);
    }

    public void sendEnterKey() throws Exception {
        requestOk("ssap://com.webos.service.ime/sendEnterKey", new JSONObject());
    }

    public void deleteCharacters(int count) throws Exception {
        JSONObject p = new JSONObject();
        p.put("count", count);
        requestOk("ssap://com.webos.service.ime/deleteCharacters", p);
    }

    public JSONArray inputs() throws Exception {
        JSONObject p = requestOk("ssap://tv/getExternalInputList", null);
        return p.optJSONArray("devices");
    }

    public void switchInput(String inputId) throws Exception {
        JSONObject p = new JSONObject();
        p.put("inputId", inputId);
        requestOk("ssap://tv/switchInput", p);
    }

    public void toast(String message) throws Exception {
        JSONObject p = new JSONObject();
        p.put("message", message);
        request("ssap://system.notifications/createToast", p);
    }

    public void close() {
        if (inputWs != null) inputWs.closeQuietly();
        if (ws != null) ws.closeQuietly();
        inputWs = null;
        ws = null;
    }

    public static void wake(String mac) throws IOException {
        if (mac == null) throw new IOException("No TV MAC address configured");
        String clean = mac.replace(":", "").replace("-", "").trim();
        if (clean.length() != 12) throw new IOException("Invalid MAC address");
        byte[] macBytes = new byte[6];
        for (int i = 0; i < 6; i++) {
            macBytes[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        byte[] packet = new byte[102];
        for (int i = 0; i < 6; i++) packet[i] = (byte) 0xFF;
        for (int i = 0; i < 16; i++) System.arraycopy(macBytes, 0, packet, 6 + i * 6, 6);
        DatagramSocket socket = new DatagramSocket();
        try {
            socket.setBroadcast(true);
            String[] targets = {"255.255.255.255", "192.168.29.255"};
            for (String target : targets) {
                for (int n = 0; n < 3; n++) {
                    socket.send(new DatagramPacket(packet, packet.length,
                            InetAddress.getByName(target), 9));
                }
            }
        } finally {
            socket.close();
        }
    }
}
