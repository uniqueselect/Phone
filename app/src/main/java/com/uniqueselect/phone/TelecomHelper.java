package com.uniqueselect.phone;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.util.Log;
import android.widget.Toast;

import java.util.List;

final class TelecomHelper {
    private static final String TAG = "TelecomHelper";

    private TelecomHelper() {}

    static boolean isDefaultDialer(Context context) {
        if (Build.VERSION.SDK_INT < 23) return false;
        try {
            if (Build.VERSION.SDK_INT >= 29 && RoleHelper.isDialerRoleHeld(context)) {
                return true;
            }
            TelecomManager tm = (TelecomManager) context.getSystemService(Context.TELECOM_SERVICE);
            return tm != null && context.getPackageName().equals(tm.getDefaultDialerPackage());
        } catch (Exception e) {
            return false;
        }
    }

    static void requestDefaultDialer(Activity activity, int requestCode) {
        if (Build.VERSION.SDK_INT < 23) {
            Toast.makeText(activity, "Default phone selection requires Android 6.0 or newer.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 29 && RoleHelper.requestDialerRole(activity, requestCode)) {
                return;
            }
            TelecomManager tm = (TelecomManager) activity.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null && activity.getPackageName().equals(tm.getDefaultDialerPackage())) {
                if (Build.VERSION.SDK_INT >= 24) {
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                } else {
                    activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
                return;
            }
            Intent intent = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER);
            intent.putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, activity.getPackageName());
            activity.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            Toast.makeText(activity, "Open Settings > Apps > Default apps to set Phone.", Toast.LENGTH_LONG).show();
        }
    }

    static boolean placeCall(Activity activity, String number, int simSlotIndex, boolean hasCallPhone, boolean hasPhoneState) {
        if (Build.VERSION.SDK_INT < 23 || !hasCallPhone) return false;
        String clean = number == null ? "" : number.trim();
        if (clean.isEmpty()) return false;
        Uri uri = Uri.fromParts("tel", clean, null);

        try {
            TelecomManager tm = (TelecomManager) activity.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null) {
                Bundle extras = new Bundle();
                if (simSlotIndex >= 0 && hasPhoneState) {
                    PhoneAccountHandle handle = findAccountForSlot(tm, simSlotIndex);
                    if (handle != null) {
                        extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle);
                    }
                }
                tm.placeCall(uri, extras);
                return true;
            }
        } catch (Exception e) {
            Log.w(TAG, "TelecomManager.placeCall fallback", e);
        }
        return false;
    }

    private static PhoneAccountHandle findAccountForSlot(TelecomManager tm, int simSlotIndex) {
        if (Build.VERSION.SDK_INT < 23) return null;
        try {
            List<PhoneAccountHandle> accounts = tm.getCallCapablePhoneAccounts();
            if (accounts != null && simSlotIndex >= 0 && simSlotIndex < accounts.size()) {
                return accounts.get(simSlotIndex);
            }
        } catch (Exception ignored) {}
        return null;
    }
}
