package tr.akillikurye;

import android.graphics.Rect;

import com.google.mlkit.vision.text.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class StopParser {
    private static final Pattern STOP = Pattern.compile(
            "(?iu)(?:aras\\s*)?(?:orijinal\\s*)?(?:durak|stop)\\s*[:#-]?\\s*(\\d{1,4})|^\\s*(\\d{1,4})\\s*[.)-]");
    private static final Pattern PIECES = Pattern.compile(
            "(?iu)(\\d{1,3})\\s*(?:adet\\s*)?(?:parça|parca|paket|koli)");
    private static final Pattern FLOOR = Pattern.compile("(?iu)\\bkat\\s*[:#-]?\\s*([\\w/-]+)");
    private static final Pattern APARTMENT = Pattern.compile(
            "(?iu)\\b(?:daire|apt|apartman\\s*dairesi)\\s*[:#-]?\\s*([\\w/-]+)");
    private static final Pattern BLOCK = Pattern.compile("(?iu)\\b(?:blok|block)\\s*[:#-]?\\s*([\\w/-]+)");
    private static final Pattern NOISE = Pattern.compile(
            "(?iu).*(eta|gönderim oranı|gonderim orani|kalan durak|kalan teslimat|"
                    + "\\b\\d{1,2}:\\d{2}\\b|yüzde|%\\s*\\d|arama|filtrele|sırala|"
                    + "teslimat oranı|teslimat sayısı).*");
    private static final Pattern ADDRESS_HINT = Pattern.compile(
            "(?iu).*(mahalle|\\bmh\\.?\\b|cadde|\\bcad\\.?\\b|sokak|\\bsk\\.?\\b|"
                    + "bulvar|\\bblv\\.?\\b|\\bno\\.?\\b|\\bnumara\\b|\\bapt\\b|\\bblok\\b|"
                    + "\\bkat\\b|\\bdaire\\b|izmir|istanbul|ankara|bornova|konak|karşıyaka|"
                    + "karsiyaka).*");

    private static final class Line {
        final String text;
        final Rect box;

        Line(String text, Rect box) {
            this.text = text == null ? "" : text.trim();
            this.box = box == null ? new Rect() : new Rect(box);
        }
    }

    private StopParser() { }

    static List<Delivery> parse(Text recognized) {
        List<Line> lines = new ArrayList<>();
        for (Text.TextBlock block : recognized.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                if (!line.getText().trim().isEmpty()) lines.add(new Line(line.getText(), line.getBoundingBox()));
            }
        }
        Collections.sort(lines, Comparator.comparingInt(line -> line.box.centerY()));
        List<Delivery> parsed = new ArrayList<>();
        List<Line> card = new ArrayList<>();
        int previousBottom = -1;
        int typicalHeight = 24;
        for (Line line : lines) {
            int height = Math.max(1, line.box.height());
            typicalHeight = Math.max(typicalHeight, height);
            int gap = previousBottom < 0 ? 0 : line.box.top - previousBottom;
            boolean newStopCard = isStopHeader(line.text) && containsStopHeader(card);
            if (!card.isEmpty() && (newStopCard || gap > Math.max(52, typicalHeight * 2))) {
                addCard(card, parsed);
                card.clear();
            }
            card.add(line);
            previousBottom = line.box.bottom;
        }
        addCard(card, parsed);
        return parsed;
    }

    private static boolean isStopHeader(String text) {
        return STOP.matcher(text).find();
    }

    private static boolean containsStopHeader(List<Line> lines) {
        for (Line line : lines) if (isStopHeader(line.text)) return true;
        return false;
    }

    private static void addCard(List<Line> lines, List<Delivery> result) {
        if (lines.isEmpty()) return;
        StringBuilder all = new StringBuilder();
        for (Line line : lines) {
            if (all.length() > 0) all.append(' ');
            all.append(line.text);
        }
        String joined = all.toString();
        if (NOISE.matcher(joined).matches() && !STOP.matcher(joined).find()) return;

        Delivery delivery = new Delivery();
        Matcher stopMatcher = STOP.matcher(joined);
        if (stopMatcher.find()) {
            delivery.stopNumber = stopMatcher.group(1) != null ? stopMatcher.group(1) : stopMatcher.group(2);
        }
        Matcher piecesMatcher = PIECES.matcher(joined);
        if (piecesMatcher.find()) {
            try {
                delivery.pieces = Integer.parseInt(piecesMatcher.group(1));
            } catch (NumberFormatException ignored) {
                delivery.pieces = 0;
            }
        }
        Matcher floorMatcher = FLOOR.matcher(joined);
        if (floorMatcher.find()) delivery.floor = floorMatcher.group(1);
        Matcher apartmentMatcher = APARTMENT.matcher(joined);
        if (apartmentMatcher.find()) delivery.apartment = apartmentMatcher.group(1);
        Matcher blockMatcher = BLOCK.matcher(joined);
        if (blockMatcher.find()) delivery.block = blockMatcher.group(1);

        List<String> content = new ArrayList<>();
        boolean foundAddress = false;
        for (Line line : lines) {
            String value = clean(line.text);
            if (value.isEmpty() || NOISE.matcher(value).matches()
                    || value.matches("(?iu).*\\b(?:durak|stop)\\s*[:#-]?\\s*\\d+.*")
                    || PIECES.matcher(value).find()) continue;
            Matcher field;
            if ((field = FLOOR.matcher(value)).find() && value.matches("(?iu).*kat.*")) continue;
            if (APARTMENT.matcher(value).find() && !ADDRESS_HINT.matcher(value).matches()) continue;
            if (BLOCK.matcher(value).find() && !ADDRESS_HINT.matcher(value).matches()) continue;
            if (STOP.matcher(value).find()) value = STOP.matcher(value).replaceAll("").trim();
            if (value.isEmpty()) continue;
            if (ADDRESS_HINT.matcher(value).matches()) foundAddress = true;
            if (foundAddress || content.isEmpty()) content.add(value);
        }

        String explicitCustomer = extractLabel(joined, "(?iu)(?:müşteri|musteri|alıcı|alici|ad soyad)\\s*[:：-]\\s*([^,;]+)");
        if (explicitCustomer != null) delivery.customer = explicitCustomer;
        if (content.size() > 0) {
            if (delivery.customer.isEmpty() && content.size() > 1 && !ADDRESS_HINT.matcher(content.get(0)).matches()) {
                delivery.customer = content.remove(0);
            }
            delivery.address = String.join(" ", content).replaceAll("\\s+", " ").trim();
        }
        delivery.customer = clean(delivery.customer);
        delivery.address = clean(delivery.address);
        boolean addressLooksValid = ADDRESS_HINT.matcher(delivery.address).matches()
                || delivery.address.matches("(?iu).*\\bno\\.?\\s*\\d+.*");
        delivery.needsReview = delivery.stopNumber.isEmpty() || delivery.customer.isEmpty()
                || !addressLooksValid || delivery.pieces <= 0;
        if (!delivery.stopNumber.isEmpty() || !delivery.customer.isEmpty() || !delivery.address.isEmpty()) {
            result.add(delivery);
        }
    }

    private static String extractLabel(String source, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(source);
        return matcher.find() ? clean(matcher.group(1)) : null;
    }

    private static String clean(String value) {
        if (value == null) return "";
        return value.replaceAll("[|•·]+", " ").replaceAll("\\s+", " ").trim();
    }
}
