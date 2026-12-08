package com.mayaultron.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FloatingCoreService extends Service {
    private WindowManager windowManager;
    private View floatingOrb;
    private LinearLayout miniHudPill;
    private TextView hudStatusText;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private boolean isListening = false;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundNotif();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("hi", "IN"));
            }
        });

        setupFloatingOrb();
        setupMiniHudPill();
    }

    private void setupFloatingOrb() {
        GradientDrawable orbBg = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { Color.parseColor("#00E5FF"), Color.parseColor("#1D4ED8"), Color.parseColor("#020B24") }
        );
        orbBg.setShape(GradientDrawable.OVAL);
        orbBg.setStroke(5, Color.parseColor("#7DD3FC"));

        floatingOrb = new View(this);
        floatingOrb.setBackground(orbBg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            floatingOrb.setElevation(20f);
        }

        int layoutFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        int sizePx = (int) (58 * getResources().getDisplayMetrics().density);
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            sizePx, sizePx, layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 24;
        params.y = 420;

        floatingOrb.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private long downTime;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x; initialY = params.y;
                        initialTouchX = event.getRawX(); initialTouchY = event.getRawY();
                        downTime = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(floatingOrb, params);
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(event.getRawX() - initialTouchX);
                        float dy = Math.abs(event.getRawY() - initialTouchY);
                        if (dx < 14 && dy < 14 && (System.currentTimeMillis() - downTime) < 400) {
                            // Do NOT open full app! Wake up voice command right over the current app!
                            triggerOverlayVoiceCommand();
                        }
                        return true;
                }
                return false;
            }
        });

        windowManager.addView(floatingOrb, params);
    }

    private void setupMiniHudPill() {
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor("#E6020B24"));
        pillBg.setCornerRadius(36f);
        pillBg.setStroke(3, Color.parseColor("#00E5FF"));

        miniHudPill = new LinearLayout(this);
        miniHudPill.setOrientation(LinearLayout.VERTICAL);
        miniHudPill.setBackground(pillBg);
        miniHudPill.setPadding(32, 20, 32, 20);
        miniHudPill.setVisibility(View.GONE);

        hudStatusText = new TextView(this);
        hudStatusText.setTextColor(Color.parseColor("#E0F2FE"));
        hudStatusText.setTextSize(13f);
        hudStatusText.setText("Listening...");
        miniHudPill.addView(hudStatusText);

        miniHudPill.setOnClickListener(v -> miniHudPill.setVisibility(View.GONE));

        int layoutFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams pillParams = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        pillParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        pillParams.y = 120;
        pillParams.width = (int) (290 * getResources().getDisplayMetrics().density);

        windowManager.addView(miniHudPill, pillParams);
    }

    private void triggerOverlayVoiceCommand() {
        mainHandler.post(() -> {
            if (isListening && speechRecognizer != null) {
                speechRecognizer.stopListening();
                isListening = false;
                miniHudPill.setVisibility(View.GONE);
                return;
            }
            miniHudPill.setVisibility(View.VISIBLE);
            hudStatusText.setText("Maya/Ultron Listening... Boliye!");
            startSpeechCapture();
        });
    }

    private void startSpeechCapture() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            hudStatusText.setText("Voice recognition unavailable on device.");
            return;
        }
        if (speechRecognizer != null) {
            try { speechRecognizer.destroy(); } catch (Exception ignored) {}
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { isListening = true; }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { isListening = false; }
            @Override public void onError(int error) {
                isListening = false;
                hudStatusText.setText("Tap orb again to speak.");
                mainHandler.postDelayed(() -> miniHudPill.setVisibility(View.GONE), 2500);
            }
            @Override public void onResults(Bundle results) {
                isListening = false;
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    handleSpokenCommand(matches.get(0));
                }
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
        speechRecognizer.startListening(intent);
    }

    private void handleSpokenCommand(String cmd) {
        String lower = cmd.toLowerCase(Locale.ROOT);
        hudStatusText.setText("You: " + cmd);

        // 1. Instant Wake Greeting
        if (lower.equals("hey maya") || lower.equals("hay maya") || lower.equals("hello maya")) {
            speakAndShow("Yes Boss, boliye kya kaam hai?", "maya");
            return;
        }
        if (lower.equals("hey ultron") || lower.equals("hay ultron") || lower.equals("hello ultron")) {
            speakAndShow("Yes Boss, Ultron online. Command dijiye.", "ultron");
            return;
        }

        // 2. YouTube Search Command
        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("chalao") || lower.contains("play"))) {
            String q = cmd.replaceAll("(?i).*youtube\\s*(par|pe|me|on)?", "").replaceAll("(?i)(search|karo|kholo|chalao|play)", "").trim();
            speakAndShow("Okk Boss, YouTube par search kar rahi hoon.", "maya");
            openUri("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q));
            return;
        }

        // 3. Spotify Search Command
        if (lower.contains("spotify") && (lower.contains("play") || lower.contains("chalao") || lower.contains("song"))) {
            String q = cmd.replaceAll("(?i).*spotify\\s*(par|pe|me|on)?", "").replaceAll("(?i)(play|chalao|song|gaana)", "").trim();
            speakAndShow("Okk Boss, Spotify par chala rahi hoon.", "maya");
            openUri("spotify:search:" + URLEncoder.encode(q));
            return;
        }

        // 4. Open Any Popular App
        if (lower.contains("kholo") || lower.contains("open") || lower.contains("chalu") || lower.contains("start")) {
            PackageManager pm = getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);
            for (ResolveInfo ri : apps) {
                String label = ri.loadLabel(pm).toString();
                String lowLabel = label.toLowerCase(Locale.ROOT);
                if (lowLabel.length() >= 2 && lower.contains(lowLabel)) {
                    String who = lower.contains("ultron") ? "ultron" : "maya";
                    speakAndShow("Okk Boss, " + label + (who.equals("maya") ? " khol rahi hoon." : " open kar raha hoon."), who);
                    openPackage(ri.activityInfo.packageName);
                    return;
                }
            }
        }

        // 4b. Cross-App Voice Message (WhatsApp / Instagram / Share Sheet with user confirmation)
        if (lower.contains("message") || lower.contains("bhejo") || lower.contains("send")) {
            String msgText = cmd.replaceAll("(?i)(whatsapp|instagram|insta|par|pe|me|ko|message|bhejo|send|karo|maya|ultron)", " ").replaceAll("\\s+", " ").trim();
            if (msgText.isEmpty()) msgText = cmd;
            String who = lower.contains("ultron") ? "ultron" : "maya";
            speakAndShow("Message tayyar hai, Boss! Send karne ke liye app khol rahi hoon.", who);
            shareTextToApp(msgText, lower.contains("instagram") || lower.contains("insta") ? "com.instagram.android" : (lower.contains("whatsapp") ? "com.whatsapp" : null));
            return;
        }

        // 4c. Voice Dialer Command
        if (lower.contains("call") && lower.matches(".*\\d{5,}.*")) {
            String num = cmd.replaceAll("[^0-9+]", "");
            speakAndShow("Dialer khol rahi hoon, Boss.", "maya");
            openUri("tel:" + num);
            return;
        }

        // 5. General Question -> Call Gemini API directly over HTTPS in background
        askGeminiOverOverlay(cmd, lower.contains("ultron") ? "ultron" : "maya");
    }

    private void askGeminiOverOverlay(String cmd, String who) {
        SharedPreferences prefs = getSharedPreferences("maya_ultron_prefs", MODE_PRIVATE);
        String apiKey = prefs.getString("geminiKey", "");
        if (apiKey.isEmpty()) {
            speakAndShow("App ke 8. Deploy me Gemini API key daalein.", who);
            return;
        }
        hudStatusText.setText("Thinking...");
        executor.execute(() -> {
            try {
                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + URLEncoder.encode(apiKey, "UTF-8"));
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);

                String sys = who.equals("maya")
                    ? "You are MAYA, a loving, caring AI assistant. Reply concisely in 1-2 sentences in Hinglish."
                    : "You are ULTRON, a strict, work-focused AI assistant. Reply concisely in 1-2 sentences in Hinglish.";

                JSONObject body = new JSONObject();
                body.put("system_instruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))));
                body.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray().put(new JSONObject().put("text", cmd)))));

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes("UTF-8"));
                }
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                JSONObject resp = new JSONObject(sb.toString());
                String reply = resp.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
                mainHandler.post(() -> speakAndShow(reply, who));
            } catch (Exception e) {
                mainHandler.post(() -> speakAndShow("Network ya API key check karein.", who));
            }
        });
    }

    private void speakAndShow(String text, String who) {
        hudStatusText.setText(text);
        if (tts != null) {
            tts.setPitch(who.equals("maya") ? 1.15f : 0.85f);
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "overlay_tts");
        }
        mainHandler.postDelayed(() -> miniHudPill.setVisibility(View.GONE), 7000);
    }

    private void openPackage(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
        } catch (Exception ignored) {}
    }

    private void shareTextToApp(String text, String targetPkg) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("MayaUltronMsg", text));
            Intent sendIntent = new Intent(Intent.ACTION_SEND);
            sendIntent.setType("text/plain");
            sendIntent.putExtra(Intent.EXTRA_TEXT, text);
            if (targetPkg != null) sendIntent.setPackage(targetPkg);
            sendIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(sendIntent);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_SEND);
                fallback.setType("text/plain");
                fallback.putExtra(Intent.EXTRA_TEXT, text);
                Intent chooser = Intent.createChooser(fallback, "Send via");
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(chooser);
            } catch (Exception ignored) {}
        }
    }

    private void openUri(String uri) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private void startForegroundNotif() {
        String channelId = "maya_ultron_overlay";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(channelId, "Maya & Ultron Live Core", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
            Notification n = new Notification.Builder(this, channelId)
                .setContentTitle("Maya & Ultron Live Core")
                .setContentText("Tap floating blue core anytime to speak")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();
            startForeground(101, n);
        } else {
            Notification n = new Notification.Builder(this)
                .setContentTitle("Maya & Ultron Live Core")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();
            startForeground(101, n);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (floatingOrb != null && windowManager != null) { try { windowManager.removeView(floatingOrb); } catch (Exception ignored) {} }
        if (miniHudPill != null && windowManager != null) { try { windowManager.removeView(miniHudPill); } catch (Exception ignored) {} }
        if (speechRecognizer != null) { try { speechRecognizer.destroy(); } catch (Exception ignored) {} }
        if (tts != null) { try { tts.shutdown(); } catch (Exception ignored) {} }
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
