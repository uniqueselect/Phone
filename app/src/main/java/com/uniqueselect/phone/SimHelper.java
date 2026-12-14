package com.uniqueselect.phone;

import android.content.Context;
import android.os.Build;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class SimHelper {
    private static final String TAG = "SimHelper";

    private SimHelper() {}

    static JSONArray getSimsJson(Context context, boolean hasPhoneState) {
        JSONArray sims = new JSONArray();
        if (Build.VERSION.SDK_INT < 22 || !hasPhoneState) return sims;
        try {
            SubscriptionManager manager = SubscriptionManager.from(context);
            List<SubscriptionInfo> active = manager.getActiveSubscriptionInfoList();
            if (active == null || active.isEmpty()) return sims;

            Collections.sort(active, new Comparator<SubscriptionInfo>() {
                @Override
                public int compare(SubscriptionInfo a, SubscriptionInfo b) {
                    int s1 = a.getSimSlotIndex() < 0 ? Integer.MAX_VALUE : a.getSimSlotIndex();
                    int s2 = b.getSimSlotIndex() < 0 ? Integer.MAX_VALUE : b.getSimSlotIndex();
                    return Integer.compare(s1, s2);
                }
            });

            Set<Integer> used = new HashSet<>();
            for (SubscriptionInfo info : active) {
                int slot = info.getSimSlotIndex();
                if (slot < 0 || used.contains(slot)) {
                    slot = 0;
                    while (used.contains(slot)) slot++;
                }
                used.add(slot);
                CharSequence carrier = info.getCarrierName();
                JSONObject sim = new JSONObject();
                sim.put("subId", info.getSubscriptionId());
                sim.put("slot", slot);
                sim.put("label", "SIM " + (slot + 1));
                sim.put("carrier", carrier == null ? "" : carrier.toString());
                sims.put(sim);
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to query active SIMs", e);
        }
        return sims;
    }
}
