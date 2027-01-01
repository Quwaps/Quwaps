package tr.akillikurye;

import android.graphics.Bitmap;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class CardDetector {
    private static final float MIN_CARD_WIDTH = 0.58f;
    private static final float MIN_CARD_HEIGHT = 0.055f;
    private static final float MAX_CARD_HEIGHT = 0.38f;

    private CardDetector() { }

    static List<Rect> detect(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width < 200 || height < 300) return Collections.emptyList();

        List<Integer> rowStarts = new ArrayList<>();
        List<Integer> rowEnds = new ArrayList<>();
        int samplingStep = Math.max(1, width / 500);
        int minimumGreen = Math.max(10, (int) (width * 0.22f / samplingStep));
        int[] pixels = new int[width];
        for (int y = 0; y < height; y += 2) {
            bitmap.getPixels(pixels, 0, width, 0, y, width, 1);
            int green = 0;
            int left = width;
            int right = 0;
            for (int x = width / 20; x < width - width / 20; x += samplingStep) {
                if (isPaleGreen(pixels[x])) {
                    green++;
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                }
            }
            if (green >= minimumGreen && right - left >= width * MIN_CARD_WIDTH) {
                rowStarts.add(y);
                rowEnds.add(y + 1);
            }
        }

        List<Rect> cards = new ArrayList<>();
        int gapLimit = Math.max(14, height / 55);
        int top = -1;
        int bottom = -1;
        for (int i = 0; i < rowStarts.size(); i++) {
            int rowTop = rowStarts.get(i);
            int rowBottom = rowEnds.get(i);
            if (top < 0) {
                top = rowTop;
                bottom = rowBottom;
            } else if (rowTop - bottom <= gapLimit) {
                bottom = rowBottom;
            } else {
                addCard(cards, width, height, top, bottom);
                top = rowTop;
                bottom = rowBottom;
            }
        }
        if (top >= 0) addCard(cards, width, height, top, bottom);
        return cards;
    }

    static boolean isPaleGreen(int color) {
        int red = (color >> 16) & 0xff;
        int green = (color >> 8) & 0xff;
        int blue = color & 0xff;
        return green >= 170 && red >= 150 && blue >= 135
                && green - red >= 7 && green - blue >= 3
                && red - blue <= 75;
    }

    private static void addCard(List<Rect> cards, int width, int height, int top, int bottom) {
        int cardHeight = bottom - top;
        float heightRatio = (float) cardHeight / height;
        if (cardHeight < height * MIN_CARD_HEIGHT || heightRatio > MAX_CARD_HEIGHT) return;

        int edgeGuard = Math.max(8, height / 100);
        if (top <= edgeGuard || bottom >= height - edgeGuard) return;
        int padding = Math.max(3, height / 500);
        cards.add(new Rect(0, Math.max(0, top - padding), width,
                Math.min(height, bottom + padding)));
    }
}
