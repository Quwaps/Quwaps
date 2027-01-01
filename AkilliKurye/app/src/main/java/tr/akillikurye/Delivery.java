package tr.akillikurye;

import android.text.TextUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

final class Delivery {
    private static final Pattern ADDRESS_TOKEN = Pattern.compile(
            "(?iu)(?:^|\\b)(?:mahalle(?:si)?|mah\\.?|cadde(?:si)?|cad\\.?|sokak|sok\\.?|sk\\.?|"
                    + "bulvar(?:ı|i)?|blv\\.?|no\\.?|numara)(?=\\W|$)");
    String id = UUID.randomUUID().toString();
    String customer = "";
    String address = "";
    String stopNumber = "";
    String floor = "";
    String apartment = "";
    String block = "";
    int pieces = 0;
    double latitude;
    double longitude;
    boolean hasLocation;
    boolean delivered;
    boolean needsReview = true;

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("id", id).put("customer", customer).put("address", address)
                .put("stopNumber", stopNumber).put("floor", floor).put("apartment", apartment)
                .put("block", block).put("pieces", pieces).put("latitude", latitude)
                .put("longitude", longitude).put("hasLocation", hasLocation)
                .put("delivered", delivered).put("needsReview", needsReview);
    }

    static Delivery fromJson(JSONObject json) {
        Delivery delivery = new Delivery();
        delivery.id = json.optString("id", delivery.id);
        delivery.customer = json.optString("customer", "");
        delivery.address = json.optString("address", "");
        delivery.stopNumber = json.optString("stopNumber", "");
        delivery.floor = json.optString("floor", "");
        delivery.apartment = json.optString("apartment", "");
        delivery.block = json.optString("block", "");
        delivery.pieces = json.optInt("pieces", 0);
        delivery.latitude = json.optDouble("latitude", 0);
        delivery.longitude = json.optDouble("longitude", 0);
        delivery.hasLocation = json.optBoolean("hasLocation", false);
        delivery.delivered = json.optBoolean("delivered", false);
        delivery.needsReview = json.optBoolean("needsReview", true);
        return delivery;
    }

    String normalizedRecord() {
        return normalize(customer) + "|" + normalize(address) + "|" + normalize(floor) + "|"
                + normalize(apartment) + "|" + normalize(block) + "|" + pieces;
    }

    String duplicateKey() {
        return normalize(stopNumber) + "|" + normalizedRecord();
    }

    String physicalStopKey() {
        return normalize(buildingAddress()) + "|" + normalize(block);
    }

    String buildingAddress() {
        String value = address;
        value = value.replaceAll("(?iu)\\b(?:kat|daire|apt|apartman\\s*dairesi)\\s*[:#-]?\\s*[\\w/-]+", " ");
        value = value.replaceAll("(?iu)\\b(?:blok|block)\\s*[:#-]?\\s*[\\w/-]+", " ");
        return value.replaceAll("\\s+", " ").trim();
    }

    String geocodingQuery() {
        String value = buildingAddress();
        if (!customer.isEmpty()) {
            value = Pattern.compile(Pattern.quote(customer), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(value).replaceAll(" ");
        } else {
            java.util.regex.Matcher addressStart = ADDRESS_TOKEN.matcher(value);
            if (!addressStart.find()) return "";
            value = value.substring(addressStart.start());
        }
        value = value.replaceAll("(?iu)\\b(?:kat|daire|apt|apartman\\s*dairesi)\\s*[:#-]?\\s*[\\w/-]+", " ");
        value = value.replaceAll("(?iu)\\b(?:blok|block)\\s*[:#-]?\\s*[\\w/-]+", " ");
        return value.replaceAll("\\s+", " ").trim();
    }

    static String normalize(String value) {
        if (TextUtils.isEmpty(value)) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return normalized.replaceAll("[^a-z0-9]+", " ").trim().replaceAll("\\s+", " ");
    }
}
