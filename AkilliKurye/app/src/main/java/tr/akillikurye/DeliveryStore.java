package tr.akillikurye;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class DeliveryStore {
    private static final String PREFERENCES = "local";
    private static final String RECORDS = "deliveries_v2";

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
                    if (record != null) deliveries.add(Delivery.fromJson(record));
                }
            } catch (JSONException exception) {
                throw new IllegalStateException("Yerel teslimat kayıtları okunamadı", exception);
            }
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
            for (Delivery delivery : deliveries) records.put(delivery.toJson());
        } catch (JSONException exception) {
            throw new IllegalStateException("Teslimatlar yerel olarak kaydedilemedi", exception);
        }
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(RECORDS, records.toString()).apply();
    }

    static int merge(Context context, List<Delivery> incoming) {
        if (incoming.isEmpty()) return 0;
        List<Delivery> all = load(context);
        Set<String> seen = new HashSet<>();
        for (Delivery existing : all) seen.add(existing.duplicateKey());
        int added = 0;
        for (Delivery delivery : incoming) {
            if (delivery.address.isEmpty() && delivery.customer.isEmpty()) continue;
            if (seen.add(delivery.duplicateKey())) {
                all.add(delivery);
                added++;
            }
        }
        if (added > 0) save(context, all);
        return added;
    }
}
