package tr.akillikurye;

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
    boolean locationVerified;
    boolean delivered;
    boolean needsReview = true;
    String reviewReason = "OCR bilgileri doğrulanmadı";

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("id", id).put("customer", customer).put("address", address)
                .put("stopNumber", stopNumber).put("floor", floor).put("apartment", apartment)
                .put("block", block).put("pieces", pieces).put("latitude", latitude)
                .put("longitude", longitude).put("hasLocation", hasLocation)
                .put("locationVerified", locationVerified).put("delivered", delivered).put("needsReview", needsReview)
                .put("reviewReason", reviewReason);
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
        delivery.locationVerified = json.optBoolean("locationVerified", false);
        delivery.delivered = json.optBoolean("delivered", false);
        delivery.needsReview = json.optBoolean("needsReview", true);
        delivery.reviewReason = json.optString("reviewReason",
                delivery.needsReview ? "Eski OCR kaydı manuel doğrulama bekliyor" : "");
        return delivery;
    }

    String normalizedRecord() {
        return normalize(customer) + "|" + normalize(address) + "|" + normalize(floor) + "|"
                + normalize(apartment) + "|" + normalize(block) + "|" + pieces;
    }

    int completenessScore() {
        int score = 0;
        if (!stopNumber.isEmpty()) score += 2;
        if (hasName(customer)) score += 3;
        if (hasStreetAddress(address)) score += 4;
        if (pieces > 0) score += 2;
        if (!floor.isEmpty()) score++;
        if (!apartment.isEmpty()) score++;
        if (!block.isEmpty()) score++;
        if (address != null) {
            score += Math.min(5, address.length() / 18);
            java.util.regex.Matcher numbers = Pattern.compile("\\d+").matcher(address);
            while (numbers.find()) score++;
        }
        return score;
    }

    static boolean hasName(String value) {
        return value != null && value.trim().matches("(?iu).*\\p{L}{2,}\\s+\\p{L}{2,}.*");
    }

    static boolean hasStreetAddress(String value) {
        if (value == null) return false;
        return value.matches("(?iu).*(?:cadde(?:si)?|cad\\.?|sokak|sok\\.?|sk\\.?|"
                + "bulvar(?:ı|i)?|blv\\.?|mahalle(?:si)?|mah\\.?|\\bno\\.?)[^,;]*\\d+.*");
    }

    boolean isRouteEligible() {
        return !needsReview && hasLocation && locationVerified && !delivered
                && hasName(customer) && hasStreetAddress(address) && pieces > 0;
    }

    boolean mergeMoreCompleteOcr(Delivery candidate) {
        if (!needsReview) return false;
        int before = completenessScore();
        if (candidate.completenessScore() > before) {
            customer = candidate.customer;
            address = candidate.address;
            floor = candidate.floor;
            apartment = candidate.apartment;
            block = candidate.block;
            pieces = candidate.pieces;
        } else {
            if (customer.isEmpty() && !candidate.customer.isEmpty()) customer = candidate.customer;
            if (address.isEmpty() && !candidate.address.isEmpty()) address = candidate.address;
            if (floor.isEmpty()) floor = candidate.floor;
            if (apartment.isEmpty()) apartment = candidate.apartment;
            if (block.isEmpty()) block = candidate.block;
            if (pieces <= 0) pieces = candidate.pieces;
        }
        if (completenessScore() <= before) return false;
        needsReview = candidate.needsReview || !hasName(customer)
                || !hasStreetAddress(address) || pieces <= 0;
        reviewReason = needsReview
                ? (candidate.reviewReason.isEmpty() ? "OCR alanları tamamlanmamış" : candidate.reviewReason) : "";
        return true;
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
        if (value == null || value.isEmpty()) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return normalized.replaceAll("[^a-z0-9]+", " ").trim().replaceAll("\\s+", " ");
    }
}
