package tr.akillikurye;

import android.graphics.Rect;

import com.google.mlkit.vision.text.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class StopParser {
    private static final Pattern DELIVERY_LABEL = Pattern.compile("(?iu)\\bteslimat\\b");
    private static final Pattern STOP_NUMBER = Pattern.compile("(?iu)^\\s*(?:#|durak\\s*)?(\\d{1,4})\\s*[.)-]?\\s*$");
    private static final Pattern PIECES = Pattern.compile(
            "(?iu)(?:(\\d{1,3})\\s*(?:adet\\s*)?(?:parça|parca|paket|koli)|"
                    + "(?:parça|parca|paket|koli)\\s*[:#-]?\\s*(\\d{1,3}))");
    private static final Pattern FLOOR = Pattern.compile("(?iu)\\bkat\\s*[:#-]?\\s*([\\p{L}\\d/-]+)");
    private static final Pattern APARTMENT = Pattern.compile(
            "(?iu)\\b(?:daire|apt|apartman\\s*dairesi)\\s*[:#-]?\\s*([\\p{L}\\d/-]+)");
    private static final Pattern BLOCK = Pattern.compile("(?iu)\\b(?:blok|block)\\s*[:#-]?\\s*([\\p{L}\\d/-]+)");
    private static final Pattern STREET = Pattern.compile(
            "(?iu)\\b(?:cadde(?:si)?|cad\\.?|sokak|sok\\.?|sk\\.?|bulvar(?:ı|i)?|blv\\.?|"
                    + "mahalle(?:si)?|mah\\.?|no\\.?|numara)\\b");
    private static final Pattern ADDRESS_CONTINUATION = Pattern.compile(
            "(?iu).*(?:\\d|cadde|\\bcad\\.?\\b|sokak|\\bsok\\.?\\b|\\bsk\\.?\\b|bulvar|\\bblv\\.?\\b|"
                    + "mahalle|\\bmah\\.?\\b|\\bno\\.?\\b|numara|bornova|konak|karşıyaka|karsiyaka|izmir).*");
    private static final Pattern UI_NOISE = Pattern.compile(
            "(?iu).*(?:\\beta\\b|gönderim oranı|gonderim orani|kalan durak|kalan teslimat|"
                    + "\\b\\d{1,2}:\\d{2}\\b|yüzde|%\\s*\\d|chatgpt|openai|aras\\s*prod|"
                    + "arama|filtrele|sırala).*");
    private static final Pattern NAME = Pattern.compile(
            "(?iu)^[\\p{L}][\\p{L}'’-]{1,}(?:\\s+[\\p{L}][\\p{L}'’-]{1,}){1,3}$");

    static final class OcrLine {
        final String text;
        final int left;
        final int top;
        final int right;
        final int bottom;

        OcrLine(String text, int left, int top, int right, int bottom) {
            this.text = text == null ? "" : text.trim();
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        int centerX() { return (left + right) / 2; }
        int centerY() { return (top + bottom) / 2; }
        int height() { return Math.max(1, bottom - top); }
    }

    private StopParser() { }

    static Delivery parseCard(Text recognized, int width, int height, boolean greenCard, boolean fullyVisible) {
        List<OcrLine> lines = new ArrayList<>();
        for (Text.TextBlock block : recognized.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect box = line.getBoundingBox();
                if (box != null) lines.add(new OcrLine(line.getText(), box.left, box.top, box.right, box.bottom));
            }
        }
        return parseCardLines(lines, width, height, greenCard, fullyVisible);
    }

    static Delivery parseCardLines(List<OcrLine> input, int width, int height,
                                   boolean greenCard, boolean fullyVisible) {
        if (!greenCard || !fullyVisible || input == null || width <= 0 || height <= 0) return null;
        List<OcrLine> lines = new ArrayList<>();
        for (OcrLine line : input) if (!line.text.isEmpty()) lines.add(line);
        Collections.sort(lines, Comparator.comparingInt(OcrLine::centerY));
        if (lines.size() < 3 || countDeliveryLabels(lines) != 1) return null;

        Delivery delivery = new Delivery();
        delivery.stopNumber = readStopNumber(lines, width, height);
        if (delivery.stopNumber.isEmpty()) return null;

        delivery.pieces = readPieces(lines);
        delivery.floor = firstGroup(FLOOR, joined(lines));
        delivery.apartment = firstGroup(APARTMENT, joined(lines));
        delivery.block = firstGroup(BLOCK, joined(lines));

        int addressIndex = findAddressLine(lines, width);
        int nameIndex = findNameLine(lines, width, addressIndex);
        if (nameIndex >= 0) delivery.customer = cleanName(stripFieldPrefix(lines.get(nameIndex).text));
        delivery.address = readAddress(lines, width, addressIndex);
        delivery.needsReview = !Delivery.hasName(delivery.customer)
                || !Delivery.hasStreetAddress(delivery.address) || delivery.pieces <= 0;
        if (delivery.needsReview) {
            delivery.reviewReason = reviewReason(delivery);
        } else {
            delivery.reviewReason = "";
        }
        return delivery;
    }

    private static int countDeliveryLabels(List<OcrLine> lines) {
        int count = 0;
        for (OcrLine line : lines) if (DELIVERY_LABEL.matcher(line.text).find()) count++;
        return count;
    }

    private static String readStopNumber(List<OcrLine> lines, int width, int height) {
        String result = "";
        for (OcrLine line : lines) {
            if (line.centerX() > width * 0.30f || line.centerY() > height * 0.65f) continue;
            Matcher matcher = STOP_NUMBER.matcher(line.text);
            if (matcher.matches()) {
                int number;
                try {
                    number = Integer.parseInt(matcher.group(1));
                } catch (NumberFormatException exception) {
                    continue;
                }
                if (number > 0) {
                    if (!result.isEmpty()) return "";
                    result = String.valueOf(number);
                }
            }
        }
        return result;
    }

    private static int readPieces(List<OcrLine> lines) {
        for (OcrLine line : lines) {
            Matcher matcher = PIECES.matcher(line.text);
            if (!matcher.find()) continue;
            try {
                return Integer.parseInt(matcher.group(1) == null ? matcher.group(2) : matcher.group(1));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static int findAddressLine(List<OcrLine> lines, int width) {
        for (int i = 0; i < lines.size(); i++) {
            OcrLine line = lines.get(i);
            if (line.centerX() < width * 0.23f || UI_NOISE.matcher(line.text).matches()) continue;
            if (!STREET.matcher(line.text).find()) continue;
            int previousY = line.centerY();
            int maxGap = Math.max(70, line.height() * 3);
            for (int next = i; next < lines.size() && next <= i + 2; next++) {
                OcrLine nearby = lines.get(next);
                if (next > i && nearby.centerY() - previousY > maxGap) break;
                if (nearby.centerX() >= width * 0.23f && nearby.text.matches("(?iu).*\\d+.*")) return i;
                previousY = nearby.centerY();
            }
        }
        return -1;
    }

    private static int findNameLine(List<OcrLine> lines, int width, int addressIndex) {
        for (int i = 0; i < lines.size(); i++) {
            OcrLine line = lines.get(i);
            if (i == addressIndex || line.centerX() < width * 0.22f || line.centerX() > width * 0.88f) continue;
            if (addressIndex >= 0 && i > addressIndex) continue;
            String text = stripFieldPrefix(line.text);
            if (UI_NOISE.matcher(text).matches() || DELIVERY_LABEL.matcher(text).find()
                    || PIECES.matcher(text).find() || STREET.matcher(text).find()
                    || STOP_NUMBER.matcher(text).matches()) continue;
            if (NAME.matcher(text).matches()) return i;
        }
        return -1;
    }

    private static String readAddress(List<OcrLine> lines, int width, int startIndex) {
        if (startIndex < 0) return "";
        List<String> addressLines = new ArrayList<>();
        int previousY = lines.get(startIndex).centerY();
        int maxGap = Math.max(64, lines.get(startIndex).height() * 3);
        for (int i = startIndex; i < lines.size(); i++) {
            OcrLine line = lines.get(i);
            if (line.centerX() < width * 0.23f || UI_NOISE.matcher(line.text).matches()
                    || DELIVERY_LABEL.matcher(line.text).find() || PIECES.matcher(line.text).find()) continue;
            if (i > startIndex && line.centerY() - previousY > maxGap) break;
            if (i > startIndex && NAME.matcher(line.text).matches()) break;
            String value = cleanAddressLine(line.text);
            if (value.isEmpty()) continue;
            if (i > startIndex && !ADDRESS_CONTINUATION.matcher(value).matches()) break;
            addressLines.add(value);
            previousY = line.centerY();
        }
        return String.join(", ", addressLines).replaceAll("\\s+", " ").trim();
    }

    private static String cleanAddressLine(String value) {
        String cleaned = value.trim().replaceAll("(?iu)^adres\\s*[:：-]?\\s*", "");
        return cleaned.replaceAll("[|•·]+", " ").replaceAll("\\s+", " ").trim();
    }

    private static String stripFieldPrefix(String value) {
        return value.replaceAll("(?iu)^(?:müşteri|musteri|alıcı|alici|ad soyad)\\s*[:：-]\\s*", "").trim();
    }

    private static String cleanName(String value) {
        return value.replaceAll("[|•·]+", " ").replaceAll("\\s+", " ").trim();
    }

    private static String firstGroup(Pattern pattern, String value) {
        Matcher matcher = pattern.matcher(value);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private static String joined(List<OcrLine> lines) {
        StringBuilder text = new StringBuilder();
        for (OcrLine line : lines) {
            if (text.length() > 0) text.append(' ');
            text.append(line.text);
        }
        return text.toString();
    }

    private static String reviewReason(Delivery delivery) {
        List<String> missing = new ArrayList<>();
        if (!Delivery.hasName(delivery.customer)) missing.add("müşteri adı");
        if (!Delivery.hasStreetAddress(delivery.address)) missing.add("adres");
        if (delivery.pieces <= 0) missing.add("parça sayısı");
        return "Manuel kontrol: " + String.join(", ", missing);
    }
}
