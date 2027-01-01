package tr.akillikurye;

import android.graphics.Rect;

import com.google.mlkit.vision.text.Text;

import java.util.ArrayList;
import java.util.List;

final class StopParser {
    private StopParser() { }

    static Delivery parseCard(Text recognized, int width, int height,
                              boolean greenCard, boolean fullyVisible) {
        List<OcrCardParser.OcrLine> lines = new ArrayList<>();
        for (Text.TextBlock block : recognized.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect box = line.getBoundingBox();
                if (box != null) {
                    lines.add(new OcrCardParser.OcrLine(line.getText(), box.left, box.top,
                            box.right, box.bottom));
                }
            }
        }
        return OcrCardParser.parseCardLines(lines, width, height, greenCard, fullyVisible);
    }
}
