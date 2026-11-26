package com.amit.lgremote;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class MainActivity extends Activity {
    private static final int BG = Color.parseColor("#0B0F17");
    private static final int CARD = Color.parseColor("#151B28");
    private static final int BTN = Color.parseColor("#222C3E");
    private static final int ACCENT = Color.parseColor("#3D7EFF");
    private static final int POWER = Color.parseColor("#E5484D");
    private static final int MIC = Color.parseColor("#8B5CF6");
    private static final int TEXT = Color.WHITE;
    private static final int MUTED = Color.parseColor("#9AA7BD");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private TvClient tv;
    private SpeechRecognizer speech;
    private TextView statusView;
    private TextView modelView;
    private LinearLayout inputsContainer;
    private TouchPadView touchPad;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("cleanremote", Context.MODE_PRIVATE);
        buildUi();
        if (!prefs.getString("ip", "").trim().isEmpty()) doConnect();
        else status("Enter your TV's IP address to begin.");
    }

    @Override
    protected void onDestroy() {
        if (speech != null) { try { speech.destroy(); } catch (Exception ignored) {} }
        if (tv != null) tv.close();
        executor.shutdownNow();
        super.onDestroy();
    }

    // ---------- UI construction ----------

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                value, getResources().getDisplayMetrics()));
    }

    private GradientDrawable shape(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        d.setStroke(1, Color.parseColor("#2A3446"));
        return d;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        if (bold) t.getPaint().setFakeBoldText(true);
        return t;
    }

    private Button button(String text, int color, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(TEXT);
        // Use density pixels so a user's system font scale cannot break the layout.
        int size = text.length() > 6 ? 11 : (text.length() > 4 ? 13 : 15);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(size));
        b.getPaint().setFakeBoldText(true);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setBackground(shape(color));
        b.setMinHeight(dp(52));
        b.setPadding(dp(2), dp(6), dp(2), dp(6));
        if (listener != null) b.setOnClickListener(listener);
        return b;
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            views[i].setLayoutParams(lp);
            r.addView(views[i]);
        }
        return r;
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(shape(CARD));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(9), 0, 0);
        c.setLayoutParams(lp);
        TextView t = label(title.toUpperCase(), 11, MUTED, true);
        t.setLetterSpacing(0.12f);
        c.addView(t);
        return c;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(18), dp(14), dp(36));
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout header = card("MyLG Remote");
        statusView = label("Starting…", 18, TEXT, true);
        modelView = label("LG webOS TV", 12, MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(6);
        statusView.setLayoutParams(hp);
        modelView.setLayoutParams(hp);
        header.addView(statusView);
        header.addView(modelView);
        header.addView(row(
                button("Settings", BTN, v -> showSettings()),
                button("Scan", BTN, v -> scanNetwork()),
                button("Reconnect", ACCENT, v -> doConnect())));
        root.addView(header);

        LinearLayout power = card("Power");
        power.addView(row(
                button("Power off", POWER, v -> cmd(() -> tv.turnOff(), "Turning TV off")),
                button("Wake on", ACCENT, v -> wake())));
        root.addView(power);

        LinearLayout nav = card("Navigation");
        View s1 = new Space(this);
        View s2 = new Space(this);
        View s3 = new Space(this);
        View s4 = new Space(this);
        nav.addView(row(s1, button("▲", BTN, v -> cmd(() -> tv.button("UP"), "Up")), s2));
        nav.addView(row(
                button("◀", BTN, v -> cmd(() -> tv.button("LEFT"), "Left")),
                button("OK", ACCENT, v -> cmd(() -> tv.button("ENTER"), "OK")),
                button("▶", BTN, v -> cmd(() -> tv.button("RIGHT"), "Right"))));
        nav.addView(row(s3, button("▼", BTN, v -> cmd(() -> tv.button("DOWN"), "Down")), s4));
        nav.addView(row(
                button("Back", BTN, v -> cmd(() -> tv.button("BACK"), "Back")),
                button("Home", BTN, v -> cmd(() -> tv.button("HOME"), "Home")),
                button("Menu", BTN, v -> cmd(() -> tv.button("MENU"), "Menu")),
                button("Info", BTN, v -> cmd(() -> tv.button("INFO"), "Info")),
                button("Exit", BTN, v -> cmd(() -> tv.button("EXIT"), "Exit"))));
        root.addView(nav);

        LinearLayout av = card("Volume & channels");
        av.addView(row(
                button("Vol −", BTN, v -> cmd(() -> tv.volumeDown(), "Volume down")),
                button("Mute", BTN, v -> cmd(() -> tv.setMute(true), "Muted")),
                button("Vol +", BTN, v -> cmd(() -> tv.volumeUp(), "Volume up")),
                button("Unmute", BTN, v -> cmd(() -> tv.setMute(false), "Unmuted"))));
        av.addView(row(
                button("CH −", BTN, v -> cmd(() -> tv.channelDown(), "Channel down")),
                button("CH +", BTN, v -> cmd(() -> tv.channelUp(), "Channel up")),
                button("Red", Color.parseColor("#7F3038"), v -> cmd(() -> tv.button("RED"), "Red")),
                button("Green", Color.parseColor("#2E6B45"), v -> cmd(() -> tv.button("GREEN"), "Green")),
                button("Blue", Color.parseColor("#2F5FA0"), v -> cmd(() -> tv.button("BLUE"), "Blue"))));
        root.addView(av);

        LinearLayout media = card("Playback");
        media.addView(row(
                button("Play", BTN, v -> cmd(() -> tv.button("PLAY"), "Play")),
                button("Pause", BTN, v -> cmd(() -> tv.button("PAUSE"), "Pause")),
                button("Stop", BTN, v -> cmd(() -> tv.button("STOP"), "Stop")),
                button("Rewind", BTN, v -> cmd(() -> tv.button("REWIND"), "Rewind")),
                button("Forward", BTN, v -> cmd(() -> tv.button("FASTFORWARD"), "Fast forward"))));
        root.addView(media);

        LinearLayout apps = card("YouTube & voice");
        apps.addView(row(
                button("Open YouTube", ACCENT, v -> openYouTube()),
                button("🎤 Voice search", MIC, v -> voiceSearch())));
        apps.addView(row(button("Search key", BTN, v -> cmd(() -> tv.button("SEARCH"), "Search"))));
        root.addView(apps);

        LinearLayout cursor = card("Mouse cursor");
        cursor.addView(row(
                button("Open cursor pad", ACCENT, v -> showCursor()),
                button("Click", BTN, v -> cmd(() -> tv.click(), "Click"))));
        root.addView(cursor);

        LinearLayout text = card("Send text to TV");
        EditText input = new EditText(this);
        input.setHint("Type text for the TV's on-screen keyboard");
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setBackground(shape(BTN));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        text.addView(input);
        text.addView(row(
                button("Send text", ACCENT, v -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) { toast("Type something first"); return; }
                    cmd(() -> { tv.insertText(value); tv.sendEnterKey(); }, "Text sent");
                }),
                button("Clear", BTN, v -> input.setText(""))));
        root.addView(text);

        LinearLayout inputs = card("Inputs");
        inputsContainer = new LinearLayout(this);
        inputsContainer.setOrientation(LinearLayout.VERTICAL);
        inputs.addView(inputsContainer);
        root.addView(inputs);

        TextView hint = label("Tip: on first connect, accept the request on your TV screen. " +
                "Pairing is saved for next time. No ads, no account, no LG apps.", 11, MUTED, false);
        hint.setPadding(dp(4), dp(14), dp(4), 0);
        root.addView(hint);
    }

    // ---------- helpers ----------

    private void ui(Runnable r) { runOnUiThread(r); }

    private interface AsyncAction { void run() throws Exception; }

    private void exec(AsyncAction r) { executor.execute(() -> {
        try { r.run(); } catch (Exception e) { ui(() -> toast("Error: " + e.getMessage())); }
    }); }

    private void toast(String message) {
        ui(() -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show());
    }

    private void status(String message) {
        ui(() -> { if (statusView != null) statusView.setText(message); });
    }

    private interface Action { void run() throws Exception; }

    /** Run a TV action, reconnecting once if the TV dropped the socket. */
    private void runAction(Action action) throws Exception {
        try {
            ensureConnected();
            action.run();
        } catch (Exception e) {
            if (tv != null) tv.close();
            tv = null;
            ensureConnected();
            action.run();
        }
    }

    private void cmd(Action action, String message) {
        exec(() -> {
            runAction(action);
            status(message);
        });
    }

    private void ensureConnected() throws Exception {
        if (tv == null || !tv.isConnected()) {
            TvClient client = new TvClient(prefs.getString("ip", "").trim(),
                    prefs.getString("key", ""));
            client.connect(msg -> status(msg));
            tv = client;
            prefs.edit().putString("key", client.getClientKey()).apply();
            loadInputs();
        }
    }

    private void doConnect() {
        String ip = prefs.getString("ip", "").trim();
        if (ip.isEmpty()) { showSettings(); return; }
        status("Connecting to " + ip + " …");
        exec(() -> {
            if (tv != null) tv.close();
            TvClient client = new TvClient(ip, prefs.getString("key", ""));
            try {
                client.connect(msg -> status(msg));
                tv = client;
                prefs.edit().putString("ip", ip).putString("key", client.getClientKey()).apply();
                ui(() -> {
                    status("Connected ✓");
                    loadModel();
                    loadInputs();
                });
            } catch (Exception e) {
                ui(() -> {
                    status("Not connected");
                    toast(e.getMessage());
                });
            }
        });
    }

    private void loadModel() {
        exec(() -> {
            try {
                ensureConnected();
                String name = tv.systemInfo();
                ui(() -> modelView.setText(name + "  •  " + prefs.getString("ip", "")));
            } catch (Exception e) {
                ui(() -> modelView.setText("LG webOS TV  •  " + prefs.getString("ip", "")));
            }
        });
    }

    private void loadInputs() {
        exec(() -> {
            try {
                ensureConnected();
                JSONArray devices = tv.inputs();
                List<String[]> list = new ArrayList<>();
                if (devices != null) {
                    for (int i = 0; i < devices.length(); i++) {
                        JSONObject d = devices.optJSONObject(i);
                        if (d == null) continue;
                        list.add(new String[]{
                                d.optString("id", ""),
                                d.optString("label", d.optString("name", "Input")),
                                d.optBoolean("connected", false) ? " ●" : ""});
                    }
                }
                ui(() -> buildInputButtons(list));
            } catch (Exception e) {
                ui(() -> toast("Inputs unavailable: " + e.getMessage()));
            }
        });
    }

    private void buildInputButtons(List<String[]> devices) {
        inputsContainer.removeAllViews();
        if (devices.isEmpty()) {
            TextView t = label("No external inputs reported", 13, MUTED, false);
            inputsContainer.addView(t);
            return;
        }
        List<View> buttons = new ArrayList<>();
        for (String[] d : devices) {
            final String id = d[0];
            buttons.add(button(d[1] + d[2], BTN, v -> cmd(() -> tv.switchInput(id), d[1])));
        }
        for (int i = 0; i < buttons.size(); i += 3) {
            List<View> slice = new ArrayList<>();
            for (int j = i; j < Math.min(i + 3, buttons.size()); j++) slice.add(buttons.get(j));
            inputsContainer.addView(row(slice.toArray(new View[0])));
        }
    }

    private void wake() {
        String mac = prefs.getString("mac", "").trim();
        if (mac.isEmpty()) {
            toast("Set the TV's MAC address in Settings to wake it");
            return;
        }
        status("Sending wake packets…");
        exec(() -> {
            try {
                TvClient.wake(mac);
                ui(() -> {
                    toast("Wake packets sent");
                    status("Wake packets sent — waiting for TV…");
                });
                Thread.sleep(2500);
                doConnect();
            } catch (Exception e) {
                ui(() -> toast("Wake failed: " + e.getMessage()));
            }
        });
    }

    private void openYouTube() {
        exec(() -> {
            runAction(() -> {
                String id = tv.findYouTubeId();
                tv.launchApp(id);
            });
            status("Opened YouTube on TV");
        });
    }

    // ---------- cursor / touchpad mode ----------

    private void tvAsync(AsyncAction action) {
        executor.execute(() -> {
            try { ensureConnected(); action.run(); } catch (Exception ignored) {}
        });
    }

    private void showCursor() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(14), dp(18), dp(14), dp(22));

        TextView title = label("CURSOR MODE", 18, TEXT, true);
        title.setPadding(0, 0, 0, dp(4));
        root.addView(title);
        TextView hint = label("Drag to move the pointer  •  Tap to click", 12, MUTED, false);
        hint.setPadding(0, 0, 0, dp(10));
        root.addView(hint);

        touchPad = new TouchPadView(this);
        touchPad.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(touchPad);

        LinearLayout bar = row(
                button("Click", ACCENT, v -> tvAsync(() -> tv.click())),
                button("OK", BTN, v -> tvAsync(() -> tv.button("ENTER"))),
                button("Back", BTN, v -> tvAsync(() -> tv.button("BACK"))),
                button("Home", BTN, v -> tvAsync(() -> tv.button("HOME"))));
        root.addView(bar);
        LinearLayout exitBar = row(button("Exit cursor", POWER, v -> exitCursor()));
        root.addView(exitBar);
        setContentView(root);
    }

    private void exitCursor() {
        buildUi();
        status(tv != null && tv.isConnected() ? "Connected ✓" : "Not connected");
        loadModel();
        loadInputs();
    }

    private class TouchPadView extends View {
        private float lastX, lastY;
        private float dotX = -1, dotY = -1;
        private float travel;
        private long downTime;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TouchPadView(Context context) {
            super(context);
            setBackground(shape(CARD));
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = x;
                    lastY = y;
                    dotX = x;
                    dotY = y;
                    travel = 0;
                    downTime = System.currentTimeMillis();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    final int dx = Math.round((x - lastX) * 2);
                    final int dy = Math.round((y - lastY) * 2);
                    travel += Math.abs(x - lastX) + Math.abs(y - lastY);
                    lastX = x;
                    lastY = y;
                    dotX = x;
                    dotY = y;
                    if (dx != 0 || dy != 0) {
                        final int mx = dx, my = dy;
                        tvAsync(() -> tv.move(mx, my));
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (travel < 18 && System.currentTimeMillis() - downTime < 500) {
                        tvAsync(() -> tv.click());
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            paint.setStrokeWidth(2);
            paint.setColor(Color.parseColor("#273149"));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(w / 2f, 0, w / 2f, h, paint);
            canvas.drawLine(0, h / 2f, w, h / 2f, paint);
            if (dotX >= 0) {
                paint.setColor(ACCENT);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(dotX, dotY, dp(7), paint);
            }
        }
    }

    // ---------- voice search ----------

    private void voiceSearch() {
        // Use the system voice dialog: it handles the mic UI and permissions reliably.
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.getString("lang", "en-IN"));
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what you want to watch on YouTube");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        try {
            startActivityForResult(intent, 12);
        } catch (Exception e) {
            toast("Voice input unavailable: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != 12) return;
        if (resultCode == RESULT_OK && data != null) {
            ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (heard != null && !heard.isEmpty()) {
                String query = heard.get(0);
                status("Heard: " + query);
                sendToYouTube(query);
            }
        } else {
            toast("Voice input cancelled or failed");
        }
    }

    private void sendToYouTube(String query) {
        exec(() -> {
            runAction(() -> tv.launchYouTubeSearch(query, tv.findYouTubeId()));
            status("YouTube: " + query);
        });
    }

    // ---------- settings & discovery ----------

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(6));

        EditText ip = new EditText(this);
        ip.setHint("TV IP  (e.g. 192.168.29.25)");
        ip.setText(prefs.getString("ip", ""));
        EditText mac = new EditText(this);
        mac.setHint("TV MAC for Wake-on-LAN (optional)");
        mac.setText(prefs.getString("mac", ""));
        EditText lang = new EditText(this);
        lang.setHint("Voice language (e.g. en-IN, hi-IN)");
        lang.setText(prefs.getString("lang", "en-IN"));
        for (EditText e : new EditText[]{ip, mac, lang}) {
            e.setTextColor(TEXT);
            e.setHintTextColor(MUTED);
            box.addView(e);
        }
        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setView(box)
                .setPositiveButton("Save & connect", (d, w) -> {
                    prefs.edit()
                            .putString("ip", ip.getText().toString().trim())
                            .putString("mac", mac.getText().toString().trim())
                            .putString("lang", lang.getText().toString().trim())
                            .apply();
                    doConnect();
                })
                .setNeutralButton("Reset pairing", (d, w) -> {
                    prefs.edit().putString("key", "").apply();
                    if (tv != null) { tv.close(); tv = null; }
                    toast("Pairing key cleared — reconnect to pair again");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String subnetPrefix() {
        try {
            WifiManager wifi = (WifiManager) getSystemService(Context.WIFI_SERVICE);
            int address = wifi.getConnectionInfo().getIpAddress();
            if (address != 0) {
                return (address & 0xff) + "." + ((address >> 8) & 0xff) + "."
                        + ((address >> 16) & 0xff) + ".";
            }
        } catch (Exception ignored) {
        }
        return "192.168.29.";
    }

    private void scanNetwork() {
        status("Scanning network for your TV…");
        exec(() -> {
            String prefix = subnetPrefix();
            final Set<String> found = ConcurrentHashMap.newKeySet();
            ExecutorService pool = Executors.newFixedThreadPool(48);
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 1; i < 255; i++) {
                final String ip = prefix + i;
                futures.add(pool.submit(() -> {
                    for (int port : new int[]{3001, 3000, 8080}) {
                        try (Socket s = new Socket()) {
                            s.connect(new InetSocketAddress(ip, port), 350);
                            found.add(ip);
                            break;
                        } catch (Exception ignored) {
                        }
                    }
                }));
            }
            for (Future<?> f : futures) { try { f.get(); } catch (Exception ignored) {} }
            pool.shutdownNow();
            final List<String> results = new ArrayList<>(found);
            Collections.sort(results);
            ui(() -> {
                if (results.isEmpty()) {
                    status("No TV found — enter its IP in Settings");
                    toast("No device found. Is the TV on and on the same Wi-Fi?");
                } else {
                    showIpPicker(results.toArray(new String[0]));
                }
            });
        });
    }

    private void showIpPicker(final String[] ips) {
        new AlertDialog.Builder(this)
                .setTitle("Devices found")
                .setItems(ips, (DialogInterface d, int which) -> {
                    prefs.edit().putString("ip", ips[which]).apply();
                    doConnect();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
