package tr.akillikurye;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class OcrRecordMerger {
    private OcrRecordMerger() { }

    static int merge(List<Delivery> records, List<Delivery> candidates) {
        Map<String, Delivery> existingByStop = new HashMap<>();
        for (Delivery existing : records) {
            if (!existing.stopNumber.isEmpty()) {
                existingByStop.put(Delivery.normalize(existing.stopNumber), existing);
            }
        }
        int changes = 0;
        for (Delivery candidate : candidates) {
            if (candidate.stopNumber.isEmpty()) continue;
            String key = Delivery.normalize(candidate.stopNumber);
            Delivery existing = existingByStop.get(key);
            if (existing == null) {
                records.add(candidate);
                existingByStop.put(key, candidate);
                changes++;
            } else if (existing.mergeMoreCompleteOcr(candidate)) {
                changes++;
            }
        }
        return changes;
    }
}
