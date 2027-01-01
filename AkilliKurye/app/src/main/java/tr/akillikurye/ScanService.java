package tr.akillikurye;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;

import com.google.android.gms.tasks.Task;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ScanService extends Service {
    private static final String CHANNEL_ID = "scan";
    private static final int NOTIFICATION_ID = 1;
    private static final long FRAME_INTERVAL_MS = 1400;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> seenStops = new HashSet<>();

    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private TextRecognizer ocr;
    private boolean busy;
    private boolean running;
    private long lastFrameAt;
    private int validStopCount;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || "stop".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (projection != null) return START_NOT_STICKY;

        getSharedPreferences("local", MODE_PRIVATE).edit().putInt("scan_valid_stops", 0).apply();
        validStopCount = 0;
        seenStops.clear();
        startForegroundNotification();
        try {
            MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
            projection = manager.getMediaProjection(intent.getIntExtra("code", 0),
                    intent.getParcelableExtra("data"));
            if (projection == null) {
                stopSelf();
                return START_NOT_STICKY;
            }
            running = true;
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() {
                    stopSelf();
                }
            }, handler);
            DisplayMetrics metrics = getResources().getDisplayMetrics();
            int width = metrics.widthPixels;
            int height = metrics.heightPixels;
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            reader.setOnImageAvailableListener(this::onImageAvailable, handler);
            display = projection.createVirtualDisplay("AkilliKuryeScan", width, height,
                    metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(), null, handler);
        } catch (Exception exception) {
            android.util.Log.e("AkilliKurye", "Ekran taraması başlatılamadı", exception);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void startForegroundNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "Ekran tarama",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ScanService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Aras Prod kart taraması")
                .setContentText("Doğrulanan durak: 0")
                .addAction(new Notification.Action.Builder(null, "Taramayı durdur", stop).build())
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void onImageAvailable(ImageReader source) {
        try (Image image = source.acquireLatestImage()) {
            if (image == null || !running || busy
                    || SystemClock.elapsedRealtime() - lastFrameAt < FRAME_INTERVAL_MS) return;
            lastFrameAt = SystemClock.elapsedRealtime();
            Bitmap screen = bitmapFrom(image);
            if (screen == null) return;
            List<Rect> cards = CardDetector.detect(screen);
            if (cards.isEmpty()) {
                screen.recycle();
                return;
            }
            busy = true;
            processCard(screen, cards, 0);
        } catch (Exception exception) {
            android.util.Log.e("AkilliKurye", "Ekran karesi işlenemedi", exception);
        }
    }

    private Bitmap bitmapFrom(Image image) {
        Image.Plane[] planes = image.getPlanes();
        if (planes.length == 0) return null;
        Image.Plane plane = planes[0];
        int width = image.getWidth();
        int height = image.getHeight();
        int paddedWidth = plane.getRowStride() / plane.getPixelStride();
        Bitmap padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888);
        ByteBuffer buffer = plane.getBuffer();
        buffer.rewind();
        padded.copyPixelsFromBuffer(buffer);
        if (paddedWidth == width) return padded;
        Bitmap screen = Bitmap.createBitmap(padded, 0, 0, width, height);
        padded.recycle();
        return screen;
    }

    private void processCard(Bitmap screen, List<Rect> cards, int index) {
        if (index >= cards.size() || !running) {
            if (!screen.isRecycled()) screen.recycle();
            busy = false;
            return;
        }
        Rect bounds = cards.get(index);
        Bitmap crop = Bitmap.createBitmap(screen, bounds.left, bounds.top, bounds.width(), bounds.height());
        Task<Text> task = ocr.process(InputImage.fromBitmap(crop, 0));
        task.addOnSuccessListener(text -> {
            if (!running) return;
            Delivery candidate = StopParser.parseCard(text, crop.getWidth(), crop.getHeight(), true, true);
            if (candidate == null) return;
            try {
                DeliveryStore.merge(this, java.util.Collections.singletonList(candidate));
                if (seenStops.add(Delivery.normalize(candidate.stopNumber))) {
                    validStopCount = seenStops.size();
                    getSharedPreferences("local", MODE_PRIVATE).edit()
                            .putInt("scan_valid_stops", validStopCount).apply();
                    updateNotificationCount();
                }
            } catch (RuntimeException exception) {
                android.util.Log.e("AkilliKurye", "Doğrulanmış OCR kartı kaydedilemedi", exception);
            }
        }).addOnCompleteListener(result -> {
            crop.recycle();
            processCard(screen, cards, index + 1);
        });
    }

    private void updateNotificationCount() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ScanService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Aras Prod kart taraması")
                .setContentText("Doğrulanan durak: " + validStopCount)
                .addAction(new Notification.Action.Builder(null, "Taramayı durdur", stop).build())
                .build();
        manager.notify(NOTIFICATION_ID, notification);
    }

    @Override public void onDestroy() {
        running = false;
        if (reader != null) {
            reader.setOnImageAvailableListener(null, null);
            reader.close();
            reader = null;
        }
        if (display != null) {
            display.release();
            display = null;
        }
        if (projection != null) {
            projection.stop();
            projection = null;
        }
        if (ocr != null) {
            ocr.close();
            ocr = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
