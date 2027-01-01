package tr.akillikurye;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

final class DeliveryStore {
    private static final String PREFERENCES = "local";
    private static final String RECORDS = "deliveries_v3";
    private static final String LEGACY_RECORDS = "deliveries_v2";

    private DeliveryStore() { }

    static List<Delivery> load(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        ArrayList<Delivery> deliveries = new ArrayList<>();
        String stored = preferences.getString(RECORDS, null);
        if (stored != null) {
            try {
                JSONArray records = new JSONArray(stored);
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record != null) deliveries.add(DeliveryJson.fromJson(record));
                }
            } catch (JSONException exception) {
                throw new IllegalStateException("Yerel teslimat kayıtları okunamadı", exception);
            }
        } else if (preferences.contains(LEGACY_RECORDS)) {
            try {
                JSONArray records = new JSONArray(preferences.getString(LEGACY_RECORDS, "[]"));
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record == null) continue;
                    Delivery delivery = DeliveryJson.fromJson(record);
                    delivery.needsReview = true;
                    delivery.hasLocation = false;
                    delivery.reviewReason = "v0.2 OCR kaydı manuel doğrulama bekliyor";
                    deliveries.add(delivery);
                }
            } catch (JSONException exception) {
                throw new IllegalStateException("Eski yerel teslimat kayıtları okunamadı", exception);
            }
            save(context, deliveries);
        } else {
            Set<String> legacy = preferences.getStringSet("addresses", new HashSet<>());
            for (String address : legacy) {
                Delivery delivery = new Delivery();
                delivery.address = address;
                delivery.needsReview = true;
                deliveries.add(delivery);
            }
            if (!deliveries.isEmpty()) save(context, deliveries);
        }
        return deliveries;
    }

    static void save(Context context, List<Delivery> deliveries) {
        JSONArray records = new JSONArray();
        try {
            for (Delivery delivery : deliveries) records.put(DeliveryJson.toJson(delivery));
        } catch (JSONException exception) {
            throw new IllegalStateException("Teslimatlar yerel olarak kaydedilemedi", exception);
        }
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(RECORDS, records.toString()).apply();
    }

    static int merge(Context context, List<Delivery> incoming) {
        if (incoming.isEmpty()) return 0;
        List<Delivery> all = load(context);
        int changes = OcrRecordMerger.merge(all, incoming);
        if (changes > 0) save(context, all);
        return changes;
    }
}
