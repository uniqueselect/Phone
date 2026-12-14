package com.uniqueselect.phone;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;

import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.List;

public class PhoneInCallService extends InCallService {
    private static WeakReference<PhoneInCallService> serviceRef = new WeakReference<>(null);
    private static WeakReference<CallListener> uiListenerRef = new WeakReference<>(null);
    private static Call currentCall;
    private static boolean muted;
    private static boolean speakerOn;

    interface CallListener {
        void onActiveCallChanged(String callJson);
    }

    private final Call.Callback callCallback = new Call.Callback() {
        @Override
        public void onStateChanged(Call call, int state) {
            notifyUi();
        }

        @Override
        public void onDetailsChanged(Call call, Call.Details details) {
            notifyUi();
        }
    };

    static void setUiListener(CallListener listener) {
        uiListenerRef = new WeakReference<>(listener);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        serviceRef = new WeakReference<>(this);
    }

    @Override
    public void onDestroy() {
        if (currentCall != null) {
            try {
                currentCall.unregisterCallback(callCallback);
            } catch (Exception ignored) {}
            currentCall = null;
        }
        serviceRef = new WeakReference<>(null);
        super.onDestroy();
    }

    @Override
    public void onCallAdded(Call call) {
        super.onCallAdded(call);
        if (currentCall != null && currentCall != call) {
            try {
                currentCall.unregisterCallback(callCallback);
            } catch (Exception ignored) {}
        }
        currentCall = call;
        call.registerCallback(callCallback);
        notifyUi();

        try {
            Intent launch = new Intent(this, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            launch.putExtra("from_in_call", true);
            startActivity(launch);
        } catch (Exception ignored) {}
    }

    @Override
    public void onCallRemoved(Call call) {
        super.onCallRemoved(call);
        try {
            call.unregisterCallback(callCallback);
        } catch (Exception ignored) {}

        List<Call> remaining = getCalls();
        if (remaining != null && !remaining.isEmpty()) {
            currentCall = remaining.get(0);
            currentCall.registerCallback(callCallback);
        } else {
            currentCall = null;
            muted = false;
            speakerOn = false;
        }
        notifyUi();
    }

    @Override
    public void onCallAudioStateChanged(CallAudioState audioState) {
        super.onCallAudioStateChanged(audioState);
        if (audioState != null) {
            muted = audioState.isMuted();
            speakerOn = audioState.getRoute() == CallAudioState.ROUTE_SPEAKER;
            notifyUi();
        }
    }

    private static void notifyUi() {
        CallListener listener = uiListenerRef.get();
        if (listener != null) {
            JSONObject obj = getActiveCallJson();
            listener.onActiveCallChanged(obj == null ? "null" : obj.toString());
        }
    }

    static JSONObject getActiveCallJson() {
        if (Build.VERSION.SDK_INT < 23 || currentCall == null) return null;
        try {
            int state = currentCall.getState();
            if (state == Call.STATE_DISCONNECTED) return null;
            Call.Details details = currentCall.getDetails();
            String number = "";
            String name = "";
            long connectTime = 0L;
            boolean canHold = false;
            if (details != null) {
                Uri handle = details.getHandle();
                if (handle != null) number = handle.getSchemeSpecificPart();
                if (details.getContactDisplayName() != null) name = details.getContactDisplayName();
                else if (details.getCallerDisplayName() != null) name = details.getCallerDisplayName();
                connectTime = details.getConnectTimeMillis();
                canHold = details.can(Call.Details.CAPABILITY_HOLD) || details.can(Call.Details.CAPABILITY_SUPPORT_HOLD);
            }
            JSONObject obj = new JSONObject();
            obj.put("state", state);
            obj.put("stateLabel", stateLabel(state));
            obj.put("number", number == null ? "" : number);
            obj.put("name", name == null ? "" : name);
            obj.put("connectTime", connectTime);
            obj.put("muted", muted);
            obj.put("speaker", speakerOn);
            obj.put("canHold", canHold);
            return obj;
        } catch (Exception e) {
            return null;
        }
    }

    static void performAction(String action, String arg) {
        if (Build.VERSION.SDK_INT < 23) return;
        PhoneInCallService service = serviceRef.get();
        Call call = currentCall;
        if (call == null) return;

        try {
            if ("answer".equals(action)) {
                call.answer(0);
            } else if ("reject".equals(action)) {
                call.reject(false, null);
            } else if ("hangup".equals(action)) {
                if (call.getState() == Call.STATE_RINGING) {
                    call.reject(false, null);
                } else {
                    call.disconnect();
                }
            } else if ("hold".equals(action)) {
                if (call.getState() == Call.STATE_HOLDING) call.unhold();
                else call.hold();
            } else if ("mute".equals(action) && service != null) {
                muted = !muted;
                service.setMuted(muted);
                notifyUi();
            } else if ("speaker".equals(action) && service != null) {
                speakerOn = !speakerOn;
                service.setAudioRoute(speakerOn
                        ? CallAudioState.ROUTE_SPEAKER
                        : CallAudioState.ROUTE_WIRED_OR_EARPIECE);
                notifyUi();
            } else if ("dtmf".equals(action) && arg != null && !arg.isEmpty()) {
                call.playDtmfTone(arg.charAt(0));
                call.stopDtmfTone();
            }
        } catch (Exception ignored) {}
    }

    private static String stateLabel(int state) {
        switch (state) {
            case Call.STATE_RINGING:
                return "Incoming Call";
            case Call.STATE_DIALING:
            case Call.STATE_CONNECTING:
                return "Calling…";
            case Call.STATE_ACTIVE:
                return "Active Call";
            case Call.STATE_HOLDING:
                return "On Hold";
            case Call.STATE_DISCONNECTING:
                return "Ending…";
            default:
                return "Connecting…";
        }
    }
}
