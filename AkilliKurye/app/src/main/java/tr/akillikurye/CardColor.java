package tr.akillikurye;

final class CardColor {
    private CardColor() { }

    static boolean isPaleGreen(int color) {
        int red = (color >> 16) & 0xff;
        int green = (color >> 8) & 0xff;
        int blue = color & 0xff;
        return green >= 170 && red >= 150 && blue >= 135
                && green - red >= 7 && green - blue >= 3
                && red - blue <= 75;
    }
}
