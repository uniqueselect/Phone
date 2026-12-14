package com.uniqueselect.phone;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Build;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class PhoneStore {
    private static final String TAG = "PhoneStore";
    static final String PREFS = "phone_settings";
    static final String PREF_THEME = "theme_color";
    static final String PREF_SELECTED_SIM_SLOT = "selected_sim_slot";
    static final String PREF_DTMF_SOUND = "dtmf_sound";
    static final String DEFAULT_THEME = "#3B82F6";

    private PhoneStore() {}

    private static final class ContactItem {
        long id;
        String displayName = "";
        boolean starred;
        final List<JSONObject> phones = new ArrayList<>();
    }

    static JSONObject loadSnapshot(
            Context context,
            boolean hasCallLogRead,
            boolean hasCallLogWrite,
            boolean hasContactsRead,
            boolean hasCallPhone,
            boolean hasPhoneState,
            boolean isDefaultDialer) {
        JSONObject root = new JSONObject();
        JSONArray callsArr = new JSONArray();
        JSONArray contactsArr = new JSONArray();
        Map<String, String> normalizedToName = new HashMap<>();

        int missedCount = 0;
        int incomingCount = 0;
        int outgoingCount = 0;

        try {
            root.put("hasCallLogRead", hasCallLogRead);
            root.put("hasCallLogWrite", hasCallLogWrite);
            root.put("hasContactsRead", hasContactsRead);
            root.put("hasCallPhone", hasCallPhone);
            root.put("hasPhoneState", hasPhoneState);
            root.put("isDefaultDialer", isDefaultDialer);
            root.put("sdkInt", Build.VERSION.SDK_INT);
            root.put("androidRelease", Build.VERSION.RELEASE == null ? "" : Build.VERSION.RELEASE);

            if (hasContactsRead) {
                loadContacts(context, contactsArr, normalizedToName);
            }

            if (hasCallLogRead) {
                ContentResolver resolver = context.getContentResolver();
                List<String> cols = new ArrayList<>();
                cols.add(CallLog.Calls._ID);
                cols.add(CallLog.Calls.NUMBER);
                cols.add(CallLog.Calls.CACHED_NAME);
                cols.add(CallLog.Calls.TYPE);
                cols.add(CallLog.Calls.DATE);
                cols.add(CallLog.Calls.DURATION);
                cols.add(CallLog.Calls.CACHED_NUMBER_TYPE);
                cols.add(CallLog.Calls.CACHED_NUMBER_LABEL);
                if (Build.VERSION.SDK_INT >= 21) {
                    cols.add(CallLog.Calls.PHONE_ACCOUNT_ID);
                }

                String[] projection = cols.toArray(new String[0]);
                try (Cursor c = resolver.query(
                        CallLog.Calls.CONTENT_URI,
                        projection,
                        null,
                        null,
                        CallLog.Calls.DATE + " DESC")) {
                    if (c != null) {
                        int idCol = c.getColumnIndex(CallLog.Calls._ID);
                        int numCol = c.getColumnIndex(CallLog.Calls.NUMBER);
                        int nameCol = c.getColumnIndex(CallLog.Calls.CACHED_NAME);
                        int typeCol = c.getColumnIndex(CallLog.Calls.TYPE);
                        int dateCol = c.getColumnIndex(CallLog.Calls.DATE);
                        int durCol = c.getColumnIndex(CallLog.Calls.DURATION);
                        int nTypeCol = c.getColumnIndex(CallLog.Calls.CACHED_NUMBER_TYPE);
                        int nLblCol = c.getColumnIndex(CallLog.Calls.CACHED_NUMBER_LABEL);
                        int acctCol = Build.VERSION.SDK_INT >= 21
                                ? c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                                : -1;

                        int count = 0;
                        while (c.moveToNext() && count < 250) {
                            count++;
                            long id = idCol >= 0 ? c.getLong(idCol) : 0;
                            String number = numCol >= 0 ? safe(c.getString(numCol)) : "";
                            String cachedName = nameCol >= 0 ? safe(c.getString(nameCol)) : "";
                            int type = typeCol >= 0 ? c.getInt(typeCol) : 1;
                            long date = dateCol >= 0 ? c.getLong(dateCol) : 0;
                            long duration = durCol >= 0 ? c.getLong(durCol) : 0;
                            int numberType = nTypeCol >= 0 ? c.getInt(nTypeCol) : 0;
                            String customLabel = nLblCol >= 0 ? safe(c.getString(nLblCol)) : "";
                            String accountId = acctCol >= 0 ? safe(c.getString(acctCol)) : "";

                            if (cachedName.isEmpty() && !number.isEmpty()) {
                                String resolved = normalizedToName.get(normalizeDigits(number));
                                if (resolved != null) cachedName = resolved;
                            }

                            if (type == CallLog.Calls.MISSED_TYPE) missedCount++;
                            else if (type == CallLog.Calls.INCOMING_TYPE) incomingCount++;
                            else if (type == CallLog.Calls.OUTGOING_TYPE) outgoingCount++;

                            JSONObject item = new JSONObject();
                            item.put("id", id);
                            item.put("number", number);
                            item.put("name", cachedName);
                            item.put("type", type);
                            item.put("date", date);
                            item.put("duration", duration);
                            item.put("numberLabel", phoneTypeLabel(numberType, customLabel));
                            item.put("accountId", accountId);
                            callsArr.put(item);
                        }
                    }
                }
            }

            root.put("calls", callsArr);
            root.put("contacts", contactsArr);
            root.put("totalCalls", callsArr.length());
            root.put("missedCount", missedCount);
            root.put("incomingCount", incomingCount);
            root.put("outgoingCount", outgoingCount);
            root.put("totalContacts", contactsArr.length());
            root.put("speedDials", getSpeedDials(context));
            root.put("selectedSimSlot", context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getInt(PREF_SELECTED_SIM_SLOT, -1));
            root.put("dtmfSound", context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(PREF_DTMF_SOUND, true));

            if (Build.VERSION.SDK_INT >= 22) {
                root.put("sims", SimHelper.getSimsJson(context, hasPhoneState));
            } else {
                root.put("sims", new JSONArray());
            }
            if (Build.VERSION.SDK_INT >= 23) {
                root.put("activeCall", PhoneInCallService.getActiveCallJson());
            } else {
                root.put("activeCall", JSONObject.NULL);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed loading phone snapshot", e);
        }
        return root;
    }

    private static void loadContacts(Context context, JSONArray out, Map<String, String> normalizedToName) {
        ContentResolver resolver = context.getContentResolver();
        LinkedHashMap<Long, ContactItem> map = new LinkedHashMap<>();

        String[] projection = {
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.STARRED
        };

        try (Cursor c = resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                ContactsContract.CommonDataKinds.Phone.NUMBER + " IS NOT NULL",
                null,
                ContactsContract.CommonDataKinds.Phone.STARRED + " DESC, "
                        + ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC")) {
            if (c == null) return;
            int idCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
            int nameCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY);
            int numCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
            int typeCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE);
            int lblCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL);
            int starCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED);

            while (c.moveToNext()) {
                long contactId = c.getLong(idCol);
                String name = safe(c.getString(nameCol));
                String number = safe(c.getString(numCol));
                if (number.isEmpty()) continue;
                int type = typeCol >= 0 ? c.getInt(typeCol) : ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE;
                String customLabel = lblCol >= 0 ? safe(c.getString(lblCol)) : "";
                boolean starred = starCol >= 0 && c.getInt(starCol) != 0;

                String norm = normalizeDigits(number);
                if (!norm.isEmpty() && !name.isEmpty() && !normalizedToName.containsKey(norm)) {
                    normalizedToName.put(norm, name);
                }

                ContactItem item = map.get(contactId);
                if (item == null) {
                    item = new ContactItem();
                    item.id = contactId;
                    item.displayName = name.isEmpty() ? number : name;
                    item.starred = starred;
                    map.put(contactId, item);
                }

                boolean duplicate = false;
                for (int i = 0; i < item.phones.size(); i++) {
                    if (normalizeDigits(item.phones.get(i).optString("number")).equals(norm) && !norm.isEmpty()) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    JSONObject p = new JSONObject();
                    try {
                        p.put("number", number);
                        p.put("label", phoneTypeLabel(type, customLabel));
                        item.phones.add(p);
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed reading contacts", e);
        }

        for (ContactItem item : map.values()) {
            if (item.phones.isEmpty()) continue;
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", item.id);
                obj.put("displayName", item.displayName);
                obj.put("starred", item.starred);
                obj.put("primaryPhone", item.phones.get(0).optString("number"));
                JSONArray phones = new JSONArray();
                for (JSONObject p : item.phones) phones.put(p);
                obj.put("phones", phones);
                out.put(obj);
            } catch (Exception ignored) {}
        }
    }

    static boolean deleteCallEntry(Context context, long id) {
        try {
            int deleted = context.getContentResolver().delete(
                    CallLog.Calls.CONTENT_URI,
                    CallLog.Calls._ID + "=?",
                    new String[]{String.valueOf(id)});
            return deleted > 0;
        } catch (Exception e) {
            Log.w(TAG, "Delete call log entry failed", e);
            return false;
        }
    }

    static int clearCallLog(Context context) {
        try {
            return context.getContentResolver().delete(CallLog.Calls.CONTENT_URI, null, null);
        } catch (Exception e) {
            Log.w(TAG, "Clear call log failed", e);
            return -1;
        }
    }

    static JSONObject getSpeedDials(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONObject obj = new JSONObject();
        for (int key = 2; key <= 9; key++) {
            String raw = prefs.getString("speed_dial_" + key, "");
            if (raw != null && !raw.isEmpty()) {
                try {
                    obj.put(String.valueOf(key), new JSONObject(raw));
                } catch (Exception ignored) {}
            }
        }
        return obj;
    }

    static void saveSpeedDial(Context context, int key, String number, String name) {
        if (key < 2 || key > 9) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (number == null || number.trim().isEmpty()) {
            prefs.edit().remove("speed_dial_" + key).apply();
            return;
        }
        try {
            JSONObject obj = new JSONObject();
            obj.put("number", number.trim());
            obj.put("name", name == null ? "" : name.trim());
            prefs.edit().putString("speed_dial_" + key, obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    static String normalizeDigits(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch >= '0' && ch <= '9') sb.append(ch);
        }
        String digits = sb.toString();
        if (digits.length() > 10) {
            return digits.substring(digits.length() - 10);
        }
        return digits;
    }

    private static String phoneTypeLabel(int type, String customLabel) {
        if (type == ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM && !customLabel.isEmpty()) {
            return customLabel;
        }
        switch (type) {
            case ContactsContract.CommonDataKinds.Phone.TYPE_HOME:
                return "Home";
            case ContactsContract.CommonDataKinds.Phone.TYPE_WORK:
                return "Work";
            case ContactsContract.CommonDataKinds.Phone.TYPE_MAIN:
                return "Main";
            case ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE:
                return "Mobile";
            default:
                return "Other";
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
