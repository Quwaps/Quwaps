package tr.akillikurye;

import org.json.JSONException;
import org.json.JSONObject;

final class DeliveryJson {
    private DeliveryJson() { }

    static JSONObject toJson(Delivery delivery) throws JSONException {
        return new JSONObject().put("id", delivery.id).put("customer", delivery.customer)
                .put("address", delivery.address).put("stopNumber", delivery.stopNumber)
                .put("floor", delivery.floor).put("apartment", delivery.apartment)
                .put("block", delivery.block).put("pieces", delivery.pieces)
                .put("latitude", delivery.latitude).put("longitude", delivery.longitude)
                .put("hasLocation", delivery.hasLocation).put("locationVerified", delivery.locationVerified)
                .put("delivered", delivery.delivered).put("needsReview", delivery.needsReview)
                .put("reviewReason", delivery.reviewReason);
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
}
