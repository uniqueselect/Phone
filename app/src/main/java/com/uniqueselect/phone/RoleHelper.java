package com.uniqueselect.phone;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

final class RoleHelper {
    private RoleHelper() {}

    static boolean isDialerRoleHeld(Context context) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            RoleManager rm = (RoleManager) context.getSystemService(Context.ROLE_SERVICE);
            return rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)
                    && rm.isRoleHeld(RoleManager.ROLE_DIALER);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean requestDialerRole(Activity activity, int requestCode) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            RoleManager rm = (RoleManager) activity.getSystemService(Context.ROLE_SERVICE);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                if (!rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
                    activity.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), requestCode);
                } else {
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                }
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
}
