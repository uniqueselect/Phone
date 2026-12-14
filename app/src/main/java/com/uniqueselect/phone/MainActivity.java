package com.uniqueselect.phone;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQUEST_PHONE_PERMS = 7101;
    private static final int REQUEST_DEFAULT_DIALER = 7102;

    private FrameLayout rootContainer;
    private WebView webView;
    private boolean pageReady;
    private String pendingDialNumber = "";
    private ToneGenerator toneGenerator;
    private final PhoneBridge bridge = new PhoneBridge();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int bgColor = Color.rgb(12, 15, 20);
        setBars(bgColor);
        getWindow().setBackgroundDrawable(new ColorDrawable(bgColor));

        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(bgColor);

        webView = new WebView(this);
        webView.setBackgroundColor(bgColor);
        rootContainer.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(rootContainer);

        applySystemBarInsets();

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);

        webView.addJavascriptInterface(bridge, "AndroidPhone");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                String savedTheme = getSharedPreferences(PhoneStore.PREFS, MODE_PRIVATE)
                        .getString(PhoneStore.PREF_THEME, PhoneStore.DEFAULT_THEME);
                StringBuilder js = new StringBuilder();
                js.append("if(window.nativeReady) nativeReady(").append(JSONObject.quote(savedTheme)).append(");");
                if (!pendingDialNumber.isEmpty()) {
                    js.append("if(window.setExternalNumber) setExternalNumber(")
                            .append(JSONObject.quote(pendingDialNumber)).append(");");
                    pendingDialNumber = "";
                }
                webView.evaluateJavascript(js.toString(), null);
            }
        });

        if (Build.VERSION.SDK_INT >= 23) {
            PhoneInCallService.setUiListener(new PhoneInCallService.CallListener() {
                @Override
                public void onActiveCallChanged(final String callJson) {
                    notifyJs("if(window.onNativeCallChanged) onNativeCallChanged(" + callJson + ");");
                }
            });
        }

        webView.loadUrl("file:///android_asset/webroot/index.html");
        handleIncomingIntent(getIntent());

        if (!hasCorePermissions()) {
            requestCorePermissions();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (data != null && "tel".equalsIgnoreCase(data.getScheme())) {
            String number = data.getSchemeSpecificPart();
            if (number != null && !number.trim().isEmpty()) {
                String clean = number.trim();
                if (pageReady) {
                    notifyJs("if(window.setExternalNumber) setExternalNumber(" + JSONObject.quote(clean) + ");");
                } else {
                    pendingDialNumber = clean;
                }
            }
        }
    }

    private void applySystemBarInsets() {
        if (Build.VERSION.SDK_INT >= 20) {
            rootContainer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int left = 0, top = 0, right = 0, bottom = 0;
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars = insets.getInsets(
                                WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                        left = bars.left;
                        top = bars.top;
                        right = bars.right;
                        bottom = bars.bottom;
                    } else {
                        left = insets.getSystemWindowInsetLeft();
                        top = insets.getSystemWindowInsetTop();
                        right = insets.getSystemWindowInsetRight();
                        bottom = insets.getSystemWindowInsetBottom();
                    }
                    v.setPadding(left, top, right, bottom);
                    return insets;
                }
            });
            rootContainer.requestApplyInsets();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pageReady) {
            notifyJs("if(window.refreshPhone) refreshPhone();");
        }
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 23) {
            PhoneInCallService.setUiListener(null);
        }
        if (toneGenerator != null) {
            try {
                toneGenerator.release();
            } catch (Exception ignored) {}
            toneGenerator = null;
        }
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidPhone");
            webView.destroy();
        }
        super.onDestroy();
    }

    private void setBars(int bgColor) {
        if (Build.VERSION.SDK_INT >= 21) {
            try {
                Window window = getWindow();
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                window.setStatusBarColor(bgColor);
                window.setNavigationBarColor(bgColor);
            } catch (Exception ignored) {}
        }
    }

    private boolean hasPermission(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasCorePermissions() {
        return hasPermission(Manifest.permission.READ_CALL_LOG)
                && hasPermission(Manifest.permission.READ_CONTACTS)
                && hasPermission(Manifest.permission.CALL_PHONE);
    }

    private void requestCorePermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> list = new ArrayList<>();
        list.add(Manifest.permission.READ_CALL_LOG);
        list.add(Manifest.permission.WRITE_CALL_LOG);
        list.add(Manifest.permission.READ_CONTACTS);
        list.add(Manifest.permission.CALL_PHONE);
        list.add(Manifest.permission.READ_PHONE_STATE);
        if (Build.VERSION.SDK_INT >= 26) {
            list.add(Manifest.permission.READ_PHONE_NUMBERS);
            list.add(Manifest.permission.ANSWER_PHONE_CALLS);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            list.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        requestPermissions(list.toArray(new String[0]), REQUEST_PHONE_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (pageReady) {
            notifyJs("if(window.refreshPhone) refreshPhone();");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (pageReady) {
            notifyJs("if(window.refreshPhone) refreshPhone();");
        }
    }

    private void notifyJs(final String script) {
        if (!pageReady || webView == null) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (webView != null) {
                    webView.evaluateJavascript(script, null);
                }
            }
        });
    }

    private void playLocalDtmf(String key) {
        if (key == null || key.isEmpty()) return;
        if (!getSharedPreferences(PhoneStore.PREFS, MODE_PRIVATE)
                .getBoolean(PhoneStore.PREF_DTMF_SOUND, true)) {
            return;
        }
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
            if (toneGenerator == null) {
                toneGenerator = new ToneGenerator(AudioManager.STREAM_DTMF, 60);
            }
            int tone = -1;
            char ch = key.charAt(0);
            switch (ch) {
                case '0': tone = ToneGenerator.TONE_DTMF_0; break;
                case '1': tone = ToneGenerator.TONE_DTMF_1; break;
                case '2': tone = ToneGenerator.TONE_DTMF_2; break;
                case '3': tone = ToneGenerator.TONE_DTMF_3; break;
                case '4': tone = ToneGenerator.TONE_DTMF_4; break;
                case '5': tone = ToneGenerator.TONE_DTMF_5; break;
                case '6': tone = ToneGenerator.TONE_DTMF_6; break;
                case '7': tone = ToneGenerator.TONE_DTMF_7; break;
                case '8': tone = ToneGenerator.TONE_DTMF_8; break;
                case '9': tone = ToneGenerator.TONE_DTMF_9; break;
                case '*': tone = ToneGenerator.TONE_DTMF_S; break;
                case '#': tone = ToneGenerator.TONE_DTMF_P; break;
                default: break;
            }
            if (tone >= 0) {
                toneGenerator.startTone(tone, 85);
            }
        } catch (Exception ignored) {}
    }

    private final class PhoneBridge {
        @JavascriptInterface
        public String getSnapshot() {
            boolean isDef = Build.VERSION.SDK_INT >= 23 && TelecomHelper.isDefaultDialer(MainActivity.this);
            return PhoneStore.loadSnapshot(
                    MainActivity.this,
                    hasPermission(Manifest.permission.READ_CALL_LOG),
                    hasPermission(Manifest.permission.WRITE_CALL_LOG),
                    hasPermission(Manifest.permission.READ_CONTACTS),
                    hasPermission(Manifest.permission.CALL_PHONE),
                    hasPermission(Manifest.permission.READ_PHONE_STATE),
                    isDef).toString();
        }

        @JavascriptInterface
        public void requestPermissions() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    requestCorePermissions();
                }
            });
        }

        @JavascriptInterface
        public void requestDefaultDialer() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Build.VERSION.SDK_INT >= 23) {
                        TelecomHelper.requestDefaultDialer(MainActivity.this, REQUEST_DEFAULT_DIALER);
                    } else {
                        Toast.makeText(MainActivity.this, "Android 6.0+ required for Default Phone role.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public boolean placeCall(final String number, final int simSlot) {
            if (number == null || number.trim().isEmpty()) return false;
            final String clean = number.trim();
            final boolean canCall = hasPermission(Manifest.permission.CALL_PHONE);
            final boolean hasState = hasPermission(Manifest.permission.READ_PHONE_STATE);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Build.VERSION.SDK_INT >= 23
                            && TelecomHelper.placeCall(MainActivity.this, clean, simSlot, canCall, hasState)) {
                        return;
                    }
                    Uri uri = Uri.fromParts("tel", clean, null);
                    try {
                        String action = canCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL;
                        Intent intent = new Intent(action, uri);
                        if (simSlot >= 0) {
                            intent.putExtra("com.android.phone.extra.slot", simSlot);
                            intent.putExtra("slot", simSlot);
                        }
                        startActivity(intent);
                    } catch (Exception e) {
                        try {
                            startActivity(new Intent(Intent.ACTION_DIAL, uri));
                        } catch (Exception ignored) {
                            Toast.makeText(MainActivity.this, "No calling service available.", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });
            return true;
        }

        @JavascriptInterface
        public void openVoicemail() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("voicemail:")));
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "Voicemail is not configured.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public void sendSms(final String number) {
            if (number == null || number.trim().isEmpty()) return;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number.trim()))));
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "No SMS app available.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public void addContact(final String number, final String name) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent intent = new Intent(ContactsContract.Intents.Insert.ACTION);
                        intent.setType(ContactsContract.RawContacts.CONTENT_TYPE);
                        if (number != null && !number.trim().isEmpty()) {
                            intent.putExtra(ContactsContract.Intents.Insert.PHONE, number.trim());
                        }
                        if (name != null && !name.trim().isEmpty()) {
                            intent.putExtra(ContactsContract.Intents.Insert.NAME, name.trim());
                        }
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "No contacts editor available.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public boolean deleteCallEntry(long callId) {
            if (!hasPermission(Manifest.permission.WRITE_CALL_LOG)) {
                requestPermissions();
                return false;
            }
            return PhoneStore.deleteCallEntry(MainActivity.this, callId);
        }

        @JavascriptInterface
        public int clearCallLog() {
            if (!hasPermission(Manifest.permission.WRITE_CALL_LOG)) {
                requestPermissions();
                return -1;
            }
            return PhoneStore.clearCallLog(MainActivity.this);
        }

        @JavascriptInterface
        public void setSpeedDial(int key, String number, String name) {
            PhoneStore.saveSpeedDial(MainActivity.this, key, number, name);
        }

        @JavascriptInterface
        public void setSelectedSimSlot(int slot) {
            getSharedPreferences(PhoneStore.PREFS, MODE_PRIVATE).edit()
                    .putInt(PhoneStore.PREF_SELECTED_SIM_SLOT, slot).apply();
        }

        @JavascriptInterface
        public void setDtmfSound(boolean enabled) {
            getSharedPreferences(PhoneStore.PREFS, MODE_PRIVATE).edit()
                    .putBoolean(PhoneStore.PREF_DTMF_SOUND, enabled).apply();
        }

        @JavascriptInterface
        public void playTone(String key) {
            playLocalDtmf(key);
        }

        @JavascriptInterface
        public void inCallAction(String action, String arg) {
            if (Build.VERSION.SDK_INT >= 23) {
                PhoneInCallService.performAction(action, arg);
            }
        }

        @JavascriptInterface
        public String getThemeColor() {
            return getSharedPreferences(PhoneStore.PREFS, MODE_PRIVATE)
                    .getString(PhoneStore.PREF_THEME, PhoneStore.DEFAULT_THEME);
        }

        @JavascriptInterface
        public void saveThemeColor(String color) {
            if (color == null || !color.matches("#[0-9a-fA-F]{6}")) return;
            getSharedPreferences(PhoneStore.PREFS, MODE_PRIVATE).edit()
                    .putString(PhoneStore.PREF_THEME, color.toUpperCase()).apply();
        }

        @JavascriptInterface
        public void copyText(String text) {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Phone", text == null ? "" : text));
            }
        }

        @JavascriptInterface
        public String readClipboard() {
            try {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null && clipboard.hasPrimaryClip()) {
                    ClipData clip = clipboard.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0) {
                        CharSequence seq = clip.getItemAt(0).coerceToText(MainActivity.this);
                        return seq == null ? "" : seq.toString();
                    }
                }
            } catch (Exception ignored) {}
            return "";
        }

        @JavascriptInterface
        public void openRepository() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/uniqueselect/Phone/")));
                    } catch (Exception ignored) {
                        Toast.makeText(MainActivity.this, "No browser available.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    }
}
