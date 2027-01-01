package tr.akillikurye;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

public final class StopParserContractTest {
    private static final int WIDTH = 500;
    private static final int HEIGHT = 240;

    public static void main(String[] args) {
        parsesSeparateFieldsAndKeepsDoorDigits();
        rejectsOtherAppTextAndUnverifiedCards();
        keepsIncompleteValidatedCardsOutOfRoute();
        identifiesPaleGreenCardsOnly();
        mergesRepeatedStopReadsWithoutLosingOtherStops();
    }

    private static void parsesSeparateFieldsAndKeepsDoorDigits() {
        Delivery delivery = OcrCardParser.parseCardLines(Arrays.asList(
                line("17", 18, 30, 55),
                line("Teslimat", 190, 25, 50),
                line("Ada Yilmaz", 205, 58, 76),
                line("Ornek Mah. 128. Sokak", 205, 92, 113),
                line("No: 47, Kat: 3, Daire: 8", 205, 120, 142),
                line("2 Parca", 205, 164, 184)), WIDTH, HEIGHT, true, true);

        check(delivery != null, "valid green delivery card was rejected");
        check("17".equals(delivery.stopNumber), "left-hand original stop number was not parsed");
        check("Ada Yilmaz".equals(delivery.customer), "customer was not separated from the address");
        check(delivery.address.contains("128.") && delivery.address.contains("47"),
                "street/building numbers were lost");
        check("3".equals(delivery.floor) && "8".equals(delivery.apartment),
                "floor/apartment fields were not separated");
        check(delivery.pieces == 2 && !delivery.needsReview, "complete synthetic card was not accepted");
    }

    private static void rejectsOtherAppTextAndUnverifiedCards() {
        List<OcrCardParser.OcrLine> unrelated = Arrays.asList(
                line("lub", 22, 30, 48),
                line("ChatGPT", 180, 30, 60),
                line("tGPT", 190, 80, 110));
        check(OcrCardParser.parseCardLines(unrelated, WIDTH, HEIGHT, true, true) == null,
                "unrelated app text created a delivery");

        List<OcrCardParser.OcrLine> cardWithoutLabel = Arrays.asList(
                line("17", 18, 30, 55),
                line("Ada Yilmaz", 205, 58, 76),
                line("Ornek Mah. 128 Sokak No: 47", 205, 92, 113),
                line("2 Parca", 205, 164, 184));
        check(OcrCardParser.parseCardLines(cardWithoutLabel, WIDTH, HEIGHT, true, true) == null,
                "card without a delivery label created a record");
        check(OcrCardParser.parseCardLines(cardWithoutLabel, WIDTH, HEIGHT, true, false) == null,
                "partially visible card was accepted");
        check(OcrCardParser.parseCardLines(cardWithoutLabel, WIDTH, HEIGHT, false, true) == null,
                "non-green screen area was accepted");
    }

    private static void keepsIncompleteValidatedCardsOutOfRoute() {
        Delivery delivery = OcrCardParser.parseCardLines(Arrays.asList(
                line("23", 18, 30, 55),
                line("Teslimat", 190, 25, 50),
                line("Ornek Mah. 128. Sokak No: 47", 205, 92, 113),
                line("1 Parca", 205, 164, 184)), WIDTH, HEIGHT, true, true);
        check(delivery != null && delivery.needsReview, "unmatched customer/address card was not flagged");
        delivery.hasLocation = true;
        delivery.locationVerified = true;
        check(!delivery.isRouteEligible(), "record with unresolved customer was admitted to the route");
    }

    private static void identifiesPaleGreenCardsOnly() {
        check(CardColor.isPaleGreen(0xffd9ead3), "synthetic pale-green card color was not detected");
        check(!CardColor.isPaleGreen(0xffffffff), "white screen background was detected as a card");
    }

    private static void mergesRepeatedStopReadsWithoutLosingOtherStops() {
        Delivery partial = OcrCardParser.parseCardLines(Arrays.asList(
                line("31", 18, 30, 55),
                line("Teslimat", 190, 25, 50),
                line("1 Parca", 205, 164, 184)), WIDTH, HEIGHT, true, true);
        Delivery complete = OcrCardParser.parseCardLines(Arrays.asList(
                line("31", 18, 30, 55),
                line("Teslimat", 190, 25, 50),
                line("Deniz Ornek", 205, 58, 76),
                line("Yapay Mah. 62. Sokak No: 14", 205, 92, 113),
                line("1 Parca", 205, 164, 184)), WIDTH, HEIGHT, true, true);
        Delivery otherStop = OcrCardParser.parseCardLines(Arrays.asList(
                line("32", 18, 30, 55),
                line("Teslimat", 190, 25, 50),
                line("Ece Ornek", 205, 58, 76),
                line("Deneme Cad. 26 No: 9", 205, 92, 113),
                line("3 Parca", 205, 164, 184)), WIDTH, HEIGHT, true, true);

        List<Delivery> records = new ArrayList<>();
        OcrRecordMerger.merge(records, Arrays.asList(partial));
        OcrRecordMerger.merge(records, Arrays.asList(complete, complete, otherStop));
        check(records.size() == 2, "repeat scans duplicated a stop or removed a distinct stop");
        check("Deniz Ornek".equals(records.get(0).customer) && !records.get(0).needsReview,
                "more complete frame did not improve the existing stop record");
    }

    private static OcrCardParser.OcrLine line(String text, int left, int top, int bottom) {
        return new OcrCardParser.OcrLine(text, left, top, left + 180, bottom);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
