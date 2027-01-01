package tr.akillikurye;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int REQUEST_SCREEN_CAPTURE = 7;
    private static final int REQUEST_LOCATION = 8;
    private static final int MAX_DELIVERIES = 300;
    private static final int OSRM_CHUNK_SIZE = 50;
    private static final int NAVY = 0xff102b50;
    private static final int YELLOW = 0xffffc928;
    private final Handler scanCountHandler = new Handler(Looper.getMainLooper());
    private final Runnable scanCountRefresh = new Runnable() {
        @Override public void run() {
            updateScanCount();
            if (!isFinishing()) scanCountHandler.postDelayed(this, 1000);
        }
    };
    private final List<Delivery> deliveries = new ArrayList<>();
    private final List<PhysicalStop> stops = new ArrayList<>();

    private LinearLayout root;
    private LinearLayout deliveryList;
    private LinearLayout reviewList;
    private TextView status;
    private TextView metrics;
    private TextView routeSummary;
    private TextView scanCount;
    private WebView map;
    private Spinner mapStopPicker;
    private List<Delivery> routeGeometry = new ArrayList<>();
    private List<double[]> roadGeometry = new ArrayList<>();
    private boolean hasRoadRoute;
    private double roadDistanceMeters;
    private double startLatitude;
    private double startLongitude;
    private boolean hasStart;

    private static final class PhysicalStop {
        final String key;
        final List<Delivery> records = new ArrayList<>();
        Delivery anchor;

        PhysicalStop(String key) { this.key = key; }

        Delivery representative() {
            Delivery result = new Delivery();
            result.id = anchor.id;
            result.address = anchor.address;
            result.block = anchor.block;
            result.stopNumber = anchor.stopNumber;
            result.latitude = anchor.latitude;
            result.longitude = anchor.longitude;
            result.hasLocation = anchor.hasLocation;
            result.locationVerified = anchor.locationVerified;
            result.needsReview = anchor.needsReview;
            for (Delivery delivery : records) {
                if (!delivery.customer.isEmpty()) {
                    if (!result.customer.isEmpty()) result.customer += ", ";
                    result.customer += delivery.customer;
                }
                result.pieces += delivery.pieces;
            }
            return result;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        buildUi();
        deliveries.addAll(DeliveryStore.load(this));
        loadSavedRoute();
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        scanCountHandler.removeCallbacks(scanCountRefresh);
        scanCountHandler.post(scanCountRefresh);
    }

    @Override protected void onPause() {
        scanCountHandler.removeCallbacks(scanCountRefresh);
        super.onPause();
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(18, 30, 18, 16);
        root.setBackgroundColor(0xfff2f5f9);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets system = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(18 + system.left, 30 + system.top, 18 + system.right, 16 + system.bottom);
            return insets;
        });
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("AKILLI KURYE");
        title.setTextColor(NAVY);
        title.setTextSize(25);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("ARAS PROD  •  v0.3");
        subtitle.setTextColor(0xff55677d);
        subtitle.setTextSize(13);
        root.addView(subtitle);

        metrics = new TextView(this);
        metrics.setTextColor(0xffffffff);
        metrics.setTextSize(15);
        metrics.setPadding(14, 14, 14, 14);
        metrics.setBackgroundColor(NAVY);
        LinearLayout.LayoutParams metricParams = new LinearLayout.LayoutParams(-1, -2);
        metricParams.setMargins(0, 14, 0, 10);
        root.addView(metrics, metricParams);
        status = new TextView(this);
        status.setTextColor(NAVY);
        root.addView(status);
        scanCount = new TextView(this);
        scanCount.setTextColor(NAVY);
        scanCount.setTypeface(null, android.graphics.Typeface.BOLD);
        scanCount.setPadding(0, 5, 0, 8);
        root.addView(scanCount);
        addButton("Ekran taramasını başlat", this::startScan);
        addButton("Taramayı durdur / kayıtları al", () -> {
            stopService(new Intent(this, ScanService.class));
            scanCountHandler.postDelayed(() -> {
                reload();
                updateScanCount();
                status.setText("Ekran yakalama kapatıldı. Belirsiz kayıtlar manuel kontrol listesinde.");
            }, 300);
        });
        addButton("Konumları bul ve rotayı hesapla", this::calculateRoute);
        addButton("Mevcut GPS konumundan yeniden hesapla", this::calculateRoute);

        routeSummary = new TextView(this);
        routeSummary.setTextColor(NAVY);
        routeSummary.setPadding(0, 8, 0, 8);
        root.addView(routeSummary);
        map = new WebView(this);
        map.setBackgroundColor(0xffe6edf5);
        WebSettings settings = map.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        map.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("akilli".equals(uri.getScheme()) && "pick".equals(uri.getHost())) {
                    try {
                        applyMapPick(Double.parseDouble(uri.getQueryParameter("lat")),
                                Double.parseDouble(uri.getQueryParameter("lon")));
                    } catch (Exception exception) {
                        status.setText("Haritada seçilen koordinat okunamadı.");
                    }
                    return true;
                }
                return false;
            }

            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                updateMap(orderedStops());
            }
        });
        root.addView(map, new LinearLayout.LayoutParams(-1, dp(370)));
        map.loadDataWithBaseURL("https://unpkg.com/", mapHtml(), "text/html", "UTF-8", null);

        TextView adjustLabel = new TextView(this);
        adjustLabel.setText("Haritada seçili durağın konumunu düzelt");
        adjustLabel.setTextColor(NAVY);
        adjustLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        adjustLabel.setPadding(0, 12, 0, 4);
        root.addView(adjustLabel);
        mapStopPicker = new Spinner(this);
        root.addView(mapStopPicker);
        addButton("Manuel kaydı ekle", this::addManualDelivery);
        addButton("Yeni gün / tüm kayıtları sil", this::confirmClear);
        deliveryList = new LinearLayout(this);
        deliveryList.setOrientation(LinearLayout.VERTICAL);
        root.addView(deliveryList);
        TextView reviewHeader = new TextView(this);
        reviewHeader.setText("MANUEL KONTROL");
        reviewHeader.setTextColor(NAVY);
        reviewHeader.setTextSize(18);
        reviewHeader.setTypeface(null, android.graphics.Typeface.BOLD);
        reviewHeader.setPadding(0, 16, 0, 4);
        root.addView(reviewHeader);
        reviewList = new LinearLayout(this);
        reviewList.setOrientation(LinearLayout.VERTICAL);
        root.addView(reviewList);
    }

    private void addButton(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(NAVY);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(YELLOW));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 5, 0, 5);
        root.addView(button, params);
        button.setOnClickListener(view -> action.run());
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void startScan() {
        routeGeometry.clear();
        roadGeometry.clear();
        hasRoadRoute = false;
        roadDistanceMeters = 0;
        saveRouteOrder(Collections.emptyList());
        saveRoadGeometry();
        status.setText("Android ekran paylaşımında yalnızca Aras Prod uygulamasını seçin.");
        startActivityForResult(getSystemService(android.media.projection.MediaProjectionManager.class)
                .createScreenCaptureIntent(), REQUEST_SCREEN_CAPTURE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SCREEN_CAPTURE && resultCode == RESULT_OK && data != null) {
            startForegroundService(new Intent(this, ScanService.class)
                    .putExtra("code", resultCode).putExtra("data", data));
            Toast.makeText(this, "Yalnızca Aras Prod penceresini paylaşın; kartlar tamamen görünürken yavaşça kaydırın.",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_LOCATION && hasLocationPermission()) calculateRoute();
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private Location currentLocation() {
        LocationManager manager = getSystemService(LocationManager.class);
        Location best = null;
        for (String provider : manager.getProviders(true)) {
            try {
                Location candidate = manager.getLastKnownLocation(provider);
                if (candidate != null && (best == null || candidate.getTime() > best.getTime())) best = candidate;
            } catch (SecurityException exception) {
                status.setText("Konum izni gerekli.");
            }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() > 300000) return null;
        return best;
    }

    private void calculateRoute() {
        if (!hasLocationPermission()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION);
            return;
        }
        Location start = currentLocation();
        if (start == null) {
            status.setText("Güncel GPS konumu bulunamadı. Konum servislerini açıp tekrar deneyin.");
            return;
        }
        startLatitude = start.getLatitude();
        startLongitude = start.getLongitude();
        hasStart = true;
        status.setText("Adres koordinatları aranıyor. Kişi adı ve daire bilgisi harita servislerine gönderilmez…");
        new Thread(() -> {
            try {
                if (activeStops().size() > MAX_DELIVERIES) throw new IllegalStateException("Rota 300 durağı aşamaz.");
                geocodeMissing();
                List<PhysicalStop> active = activeStops();
                List<Delivery> points = new ArrayList<>();
                for (PhysicalStop stop : active) {
                    if (stop.anchor.isRouteEligible()) points.add(stop.representative());
                }
                List<Delivery> ordered = RouteOptimizer.nearestNeighborThenTwoOpt(startLatitude, startLongitude, points);
                List<double[]> geometry = new ArrayList<>();
                double distance = 0;
                for (int from = 0; from < ordered.size(); from += OSRM_CHUNK_SIZE - 1) {
                    int to = Math.min(ordered.size(), from + OSRM_CHUNK_SIZE - 1);
                    List<Delivery> segment = ordered.subList(from, to);
                    Delivery previous = from == 0 ? null : ordered.get(from - 1);
                    if (from > 0) Thread.sleep(1100);
                    RouteResult result = requestRoadRoute(segment, from == 0, previous);
                    if (!geometry.isEmpty() && !result.geometry.isEmpty()) result.geometry.remove(0);
                    geometry.addAll(result.geometry);
                    distance += result.distanceMeters;
                    if (to == ordered.size()) break;
                }
                final List<Delivery> finalOrdered = ordered;
                final List<double[]> finalGeometry = geometry;
                final double finalDistance = distance;
                runOnUiThread(() -> {
                    routeGeometry = finalOrdered;
                    roadGeometry = finalGeometry;
                    roadDistanceMeters = finalDistance;
                    hasRoadRoute = !ordered.isEmpty() && !geometry.isEmpty();
                    saveRouteOrder(ordered);
                    saveRoadGeometry();
                    render();
                    if (ordered.isEmpty()) {
                        status.setText("Rota için doğrulanmış koordinat yok. Haritada durak seçip konumunu onaylayın.");
                    } else {
                        status.setText(hasRoadRoute
                                ? "Rota hazır. OSRM'e yalnızca doğrulanmış koordinatlar gönderildi."
                                : "Yol servisine erişilemedi. Yalnızca kuş uçuşu sırası gösteriliyor.");
                    }
                });
            } catch (Exception exception) {
                runOnUiThread(() -> status.setText("Rota hesaplanamadı: " + exception.getMessage()));
            }
        }, "route-calculation").start();
    }

    private static final class RouteResult {
        final List<double[]> geometry = new ArrayList<>();
        double distanceMeters;
    }

    private RouteResult requestRoadRoute(List<Delivery> stops, boolean includeStart,
                                         Delivery previous) throws Exception {
        RouteResult result = new RouteResult();
        List<String> coordinates = new ArrayList<>();
        if (includeStart) coordinates.add(startLongitude + "," + startLatitude);
        else if (previous != null) coordinates.add(previous.longitude + "," + previous.latitude);
        for (Delivery delivery : stops) coordinates.add(delivery.longitude + "," + delivery.latitude);
        if (coordinates.size() < 2) return result;
        String url = "https://router.project-osrm.org/route/v1/driving/"
                + String.join(";", coordinates) + "?overview=full&geometries=geojson&steps=false";
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("User-Agent", "AkilliKurye/0.3");
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new IllegalStateException("OSRM HTTP " + code);
            String body = readStream(connection.getInputStream());
            JSONObject root = new JSONObject(body);
            if (!"Ok".equals(root.optString("code"))) throw new IllegalStateException("OSRM rota üretmedi");
            JSONObject route = root.getJSONArray("routes").getJSONObject(0);
            result.distanceMeters = route.getDouble("distance");
            JSONArray points = route.getJSONObject("geometry").getJSONArray("coordinates");
            for (int i = 0; i < points.length(); i++) {
                JSONArray point = points.getJSONArray(i);
                result.geometry.add(new double[]{point.getDouble(1), point.getDouble(0)});
            }
            return result;
        } finally {
            connection.disconnect();
        }
    }

    private String readStream(InputStream stream) throws Exception {
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line);
        }
        return text.toString();
    }

    private void geocodeMissing() throws Exception {
        Geocoder geocoder = new Geocoder(this, new Locale("tr", "TR"));
        for (PhysicalStop stop : activeStops()) {
            if (stop.anchor.hasLocation) continue;
            String query = stop.anchor.geocodingQuery();
            if (query.isEmpty()) continue;
            List<Address> found = geocoder.getFromLocationName(query, 1);
            if (found != null && !found.isEmpty() && found.get(0).hasLatitude() && found.get(0).hasLongitude()) {
                for (Delivery delivery : stop.records) {
                    delivery.latitude = found.get(0).getLatitude();
                    delivery.longitude = found.get(0).getLongitude();
                    delivery.hasLocation = true;
                    delivery.locationVerified = false;
                }
                DeliveryStore.save(this, deliveries);
            }
        }
    }

    private List<PhysicalStop> activeStops() {
        Map<String, PhysicalStop> grouped = new LinkedHashMap<>();
        for (Delivery delivery : deliveries) {
            if (delivery.delivered || delivery.needsReview) continue;
            String key = delivery.physicalStopKey();
            if (Delivery.normalize(delivery.buildingAddress()).isEmpty()) key = delivery.id;
            PhysicalStop stop = grouped.get(key);
            if (stop == null) {
                stop = new PhysicalStop(key);
                stop.anchor = delivery;
                grouped.put(key, stop);
            }
            stop.records.add(delivery);
            if ((!stop.anchor.locationVerified && delivery.locationVerified)
                    || (!stop.anchor.hasLocation && delivery.hasLocation)) stop.anchor = delivery;
        }
        return new ArrayList<>(grouped.values());
    }

    private void loadSavedRoute() {
        String saved = getSharedPreferences("local", MODE_PRIVATE).getString("route_ids", "");
        if (saved.isEmpty()) return;
        String[] ids = saved.split(",");
        for (String id : ids) for (Delivery delivery : deliveries) {
            if (delivery.id.equals(id) && delivery.isRouteEligible()) routeGeometry.add(delivery);
        }
        try {
            JSONArray geometry = new JSONArray(getSharedPreferences("local", MODE_PRIVATE)
                    .getString("road_geometry", "[]"));
            for (int i = 0; i < geometry.length(); i++) {
                JSONArray point = geometry.getJSONArray(i);
                roadGeometry.add(new double[]{point.getDouble(0), point.getDouble(1)});
            }
            roadDistanceMeters = getSharedPreferences("local", MODE_PRIVATE).getFloat("road_distance", 0);
            hasRoadRoute = getSharedPreferences("local", MODE_PRIVATE).getBoolean("has_road_route", false)
                    && !roadGeometry.isEmpty();
        } catch (JSONException exception) {
            status.setText("Kaydedilmiş yol geometrisi okunamadı; yeniden rota hesaplayın.");
        }
    }

    private void saveRouteOrder(List<Delivery> order) {
        StringBuilder ids = new StringBuilder();
        for (Delivery point : order) {
            if (ids.length() > 0) ids.append(',');
            ids.append(point.id);
        }
        getSharedPreferences("local", MODE_PRIVATE).edit().putString("route_ids", ids.toString()).apply();
    }

    private void saveRoadGeometry() {
        JSONArray points = new JSONArray();
        try {
            for (double[] point : roadGeometry) points.put(new JSONArray().put(point[0]).put(point[1]));
        } catch (JSONException exception) {
            throw new IllegalStateException("Yol geometrisi önbelleğe alınamadı", exception);
        }
        getSharedPreferences("local", MODE_PRIVATE).edit().putString("road_geometry", points.toString())
                .putFloat("road_distance", (float) roadDistanceMeters)
                .putBoolean("has_road_route", hasRoadRoute).apply();
    }

    private void reload() {
        deliveries.clear();
        deliveries.addAll(DeliveryStore.load(this));
        render();
    }

    private void render() {
        stops.clear();
        stops.addAll(activeStops());
        int parcels = 0;
        int completed = 0;
        int needsReview = 0;
        int unverified = 0;
        for (Delivery delivery : deliveries) {
            parcels += delivery.pieces;
            if (delivery.delivered) completed++;
            if (delivery.needsReview) needsReview++;
            else if (!delivery.locationVerified) unverified++;
        }
        String distanceLabel = hasRoadRoute ? String.format(Locale.getDefault(), "%.1f km yol", roadDistanceMeters / 1000)
                : routeGeometry.size() > 1 ? String.format(Locale.getDefault(), "%.1f km kuş uçuşu",
                straightDistance(routeGeometry)) : "mesafe hesaplanmadı";
        metrics.setText("KARGO  " + parcels + " parça     KALAN  " + stops.size()
                + " durak     TESLİM  " + completed + "/" + deliveries.size());
        routeSummary.setText("Tahmini mesafe: " + distanceLabel + "    •    Manuel kontrol: " + needsReview
                + "    •    Konumu onaylanacak: " + unverified
                + "\nMavi çizgi: gerçek yol  •  kesik çizgi: kuş uçuşu. Onaysız koordinatlar rotaya alınmaz.");
        status.setText("Ekran OCR kayıtları cihazda saklanır.");

        List<Delivery> options = new ArrayList<>();
        for (PhysicalStop stop : stops) options.add(stop.representative());
        ArrayList<String> labels = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            Delivery stop = options.get(i);
            labels.add((i + 1) + ". " + stop.stopNumber + "  " + stop.address);
        }
        if (labels.isEmpty()) labels.add("Düzeltilecek durak yok");
        mapStopPicker.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));

        deliveryList.removeAllViews();
        List<PhysicalStop> ordered = orderedStops();
        int index = 0;
        for (PhysicalStop stop : ordered) addStopCard(stop, ++index);
        updateMap(ordered);
        reviewList.removeAllViews();
        for (Delivery delivery : deliveries) {
            if (delivery.needsReview && !delivery.delivered) addReviewCard(delivery);
        }
        updateScanCount();
    }

    private List<PhysicalStop> orderedStops() {
        List<PhysicalStop> ordered = activeStops();
        if (routeGeometry.isEmpty()) return ordered;
        Map<String, PhysicalStop> byAnchor = new LinkedHashMap<>();
        for (PhysicalStop stop : ordered) byAnchor.put(stop.anchor.id, stop);
        List<PhysicalStop> result = new ArrayList<>();
        for (Delivery delivery : routeGeometry) {
            PhysicalStop stop = byAnchor.remove(delivery.id);
            if (stop != null) result.add(stop);
        }
        result.addAll(byAnchor.values());
        return result;
    }

    private void addStopCard(PhysicalStop stop, int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(12, 8, 12, 8);
        card.setBackgroundColor(0xffffffff);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.setMargins(0, 8, 0, 2);
        deliveryList.addView(card, cardParams);
        TextView header = new TextView(this);
        header.setText(index + ". DURAK" + (stop.anchor.stopNumber.isEmpty()
                ? "" : "  •  ARAS #" + stop.anchor.stopNumber) + (stop.anchor.block.isEmpty()
                ? "" : "  •  BLOK " + stop.anchor.block));
        header.setTextColor(NAVY);
        header.setTextSize(16);
        header.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(header);
        for (Delivery delivery : stop.records) {
            TextView detail = new TextView(this);
            detail.setText((delivery.customer.isEmpty() ? "Müşteri kontrol edilmeli" : delivery.customer)
                    + "\n" + (delivery.address.isEmpty() ? "Adres kontrol edilmeli" : delivery.address)
                    + "\nAras durak: " + (delivery.stopNumber.isEmpty() ? "—" : delivery.stopNumber)
                    + "  •  Parça: " + (delivery.pieces == 0 ? "—" : delivery.pieces)
                    + (!delivery.locationVerified ? "\n⚠ Koordinat haritada doğrulanmadı" : ""));
            detail.setTextColor(!delivery.locationVerified ? 0xff9a5d00 : 0xff24364b);
            card.addView(detail);
            Button edit = new Button(this);
            edit.setText("Kaydı düzenle");
            card.addView(edit);
            edit.setOnClickListener(view -> editDelivery(delivery));
        }
        Button navigate = new Button(this);
        navigate.setText("Navigasyon");
        card.addView(navigate);
        navigate.setOnClickListener(view -> navigate(stop.anchor));
        Button delivered = new Button(this);
        delivered.setText("Teslim edildi");
        delivered.setTextColor(NAVY);
        delivered.setBackgroundTintList(android.content.res.ColorStateList.valueOf(YELLOW));
        card.addView(delivered);
        delivered.setOnClickListener(view -> {
            for (Delivery delivery : stop.records) delivery.delivered = true;
            DeliveryStore.save(this, deliveries);
            routeGeometry.removeIf(item -> stop.records.stream().anyMatch(record -> record.id.equals(item.id)));
            saveRouteOrder(routeGeometry);
            roadGeometry.clear();
            hasRoadRoute = false;
            roadDistanceMeters = 0;
            saveRoadGeometry();
            render();
        });
    }

    private void addReviewCard(Delivery delivery) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(12, 8, 12, 8);
        card.setBackgroundColor(0xfffff4d6);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 6, 0, 2);
        reviewList.addView(card, params);
        TextView text = new TextView(this);
        text.setText("Aras durak: " + (delivery.stopNumber.isEmpty() ? "?" : delivery.stopNumber)
                + "\n" + delivery.reviewReason);
        text.setTextColor(0xff754b00);
        card.addView(text);
        Button edit = new Button(this);
        edit.setText("Ad, adres ve parça bilgilerini doğrula");
        card.addView(edit);
        edit.setOnClickListener(view -> editDelivery(delivery));
    }

    private void updateScanCount() {
        if (scanCount == null) return;
        int count = getSharedPreferences("local", MODE_PRIVATE).getInt("scan_valid_stops", 0);
        scanCount.setText("Bu taramada doğrulanan durak: " + count);
    }

    private void navigate(Delivery stop) {
        Uri uri;
        if (stop.hasLocation) {
            uri = Uri.parse("google.navigation:q=" + stop.latitude + "," + stop.longitude);
        } else {
            String query = stop.geocodingQuery();
            if (query.isEmpty()) {
                Toast.makeText(this, "Adres eksik; önce kaydı düzenleyin.", Toast.LENGTH_SHORT).show();
                return;
            }
            uri = Uri.parse("geo:0,0?q=" + Uri.encode(query));
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (android.content.ActivityNotFoundException exception) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q="
                    + (stop.hasLocation ? stop.latitude + "," + stop.longitude
                    : Uri.encode(stop.geocodingQuery())))));
        }
    }

    private void editDelivery(Delivery delivery) {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText customer = field("Müşteri adı soyadı", delivery.customer);
        EditText address = field("Adres", delivery.address);
        EditText stop = field("Aras Prod durak numarası", delivery.stopNumber);
        EditText floor = field("Kat", delivery.floor);
        EditText apartment = field("Daire", delivery.apartment);
        EditText block = field("Blok", delivery.block);
        EditText pieces = field("Parça sayısı", delivery.pieces == 0 ? "" : String.valueOf(delivery.pieces));
        fields.addView(customer); fields.addView(address); fields.addView(stop);
        fields.addView(floor); fields.addView(apartment); fields.addView(block); fields.addView(pieces);
        new AlertDialog.Builder(this).setTitle("Teslimat kaydını kontrol et")
                .setView(fields).setPositiveButton("Kaydet", (dialog, which) -> {
                    delivery.customer = customer.getText().toString().trim();
                    String previousAddress = delivery.address;
                    delivery.address = address.getText().toString().trim();
                    delivery.stopNumber = stop.getText().toString().trim();
                    delivery.floor = floor.getText().toString().trim();
                    delivery.apartment = apartment.getText().toString().trim();
                    delivery.block = block.getText().toString().trim();
                    try {
                        delivery.pieces = Integer.parseInt(pieces.getText().toString().trim());
                    } catch (NumberFormatException exception) {
                        delivery.pieces = 0;
                    }
                    delivery.needsReview = delivery.customer.isEmpty() || delivery.address.isEmpty()
                            || delivery.stopNumber.isEmpty() || delivery.pieces <= 0
                            || !Delivery.hasName(delivery.customer)
                            || !Delivery.hasStreetAddress(delivery.address);
                    if (!previousAddress.equals(delivery.address)) {
                        delivery.hasLocation = false;
                        delivery.locationVerified = false;
                    }
                    delivery.reviewReason = delivery.needsReview ? "Manuel doğrulama tamamlanmadı" : "";
                    routeGeometry.clear();
                    roadGeometry.clear();
                    hasRoadRoute = false;
                    roadDistanceMeters = 0;
                    saveRouteOrder(Collections.emptyList());
                    saveRoadGeometry();
                    DeliveryStore.save(this, deliveries);
                    render();
                }).setNegativeButton("İptal", null).show();
    }

    private EditText field(String hint, String value) {
        EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setHint(hint);
        edit.setText(value);
        return edit;
    }

    private void addManualDelivery() {
        Delivery delivery = new Delivery();
        delivery.needsReview = true;
        deliveries.add(delivery);
        editDelivery(delivery);
    }

    private void confirmClear() {
        new AlertDialog.Builder(this).setMessage("Tüm yerel teslimat ve rota kayıtları silinsin mi?")
                .setPositiveButton("Sil", (dialog, which) -> {
                    deliveries.clear();
                    routeGeometry.clear();
                    getSharedPreferences("local", MODE_PRIVATE).edit().clear().apply();
                    render();
                }).setNegativeButton("İptal", null).show();
    }

    private double straightDistance(List<Delivery> points) {
        double distance = 0;
        double lat = startLatitude, lon = startLongitude;
        for (Delivery point : points) {
            distance += RouteOptimizer.distanceMeters(lat, lon, point.latitude, point.longitude);
            lat = point.latitude;
            lon = point.longitude;
        }
        return distance / 1000;
    }

    private void updateMap(List<PhysicalStop> ordered) {
        if (map == null) return;
        JSONObject data = new JSONObject();
        JSONArray markers = new JSONArray();
        try {
            for (int i = 0; i < ordered.size(); i++) {
                PhysicalStop stop = ordered.get(i);
                if (!stop.anchor.hasLocation) continue;
                JSONObject marker = new JSONObject().put("number", i + 1)
                        .put("lat", stop.anchor.latitude).put("lon", stop.anchor.longitude);
                marker.put("verified", stop.anchor.locationVerified);
                markers.put(marker);
            }
            data.put("markers", markers).put("road", coordinatesJson(roadGeometry));
            JSONArray birdsEye = new JSONArray();
            if (hasStart) birdsEye.put(new JSONArray().put(startLatitude).put(startLongitude));
            for (PhysicalStop stop : ordered) {
                if (stop.anchor.isRouteEligible()) birdsEye.put(new JSONArray()
                        .put(stop.anchor.latitude).put(stop.anchor.longitude));
            }
            data.put("straight", birdsEye).put("roadEnabled", hasRoadRoute);
            if (hasStart) data.put("center", new JSONArray().put(startLatitude).put(startLongitude));
        } catch (JSONException exception) {
            status.setText("Harita verileri oluşturulamadı.");
            return;
        }
        map.evaluateJavascript("renderMap(" + data + ")", null);
    }

    private JSONArray coordinatesJson(List<double[]> coordinates) throws JSONException {
        JSONArray result = new JSONArray();
        for (double[] point : coordinates) result.put(new JSONArray().put(point[0]).put(point[1]));
        return result;
    }

    private void applyMapPick(double latitude, double longitude) {
        int selected = mapStopPicker.getSelectedItemPosition();
        List<PhysicalStop> active = activeStops();
        if (selected < 0 || selected >= active.size()) {
            Toast.makeText(this, "Önce düzeltilecek durağı seçin.", Toast.LENGTH_SHORT).show();
            return;
        }
        PhysicalStop stop = active.get(selected);
        for (Delivery delivery : stop.records) {
            delivery.latitude = latitude;
            delivery.longitude = longitude;
            delivery.hasLocation = true;
            delivery.locationVerified = true;
        }
        DeliveryStore.save(this, deliveries);
        routeGeometry.clear();
        roadGeometry.clear();
        hasRoadRoute = false;
        roadDistanceMeters = 0;
        saveRouteOrder(Collections.emptyList());
        saveRoadGeometry();
        render();
        Toast.makeText(this, "Seçilen durağın koordinatı cihazda güncellendi.", Toast.LENGTH_SHORT).show();
    }

    private String mapHtml() {
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'>"
                + "<script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script>"
                + "<style>html,body,#map{height:100%;margin:0}.legend{background:white;padding:7px;font:13px sans-serif}"
                + ".pin{background:#ffc928;border:2px solid #102b50;border-radius:20px;color:#102b50;"
                + "font-weight:bold;text-align:center;width:28px;height:28px;line-height:28px}</style></head>"
                + "<body><div id='map'></div><script>"
                + "var map=L.map('map').setView([39,35],6);"
                + "L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',"
                + "{maxZoom:19,attribution:'© OpenStreetMap contributors'}).addTo(map);"
                + "var road=L.polyline([],{color:'#1675e8',weight:5}).addTo(map);"
                + "var straight=L.polyline([],{color:'#65758b',weight:3,dashArray:'7 8'}).addTo(map);"
                + "var pins=L.layerGroup().addTo(map);"
                + "map.on('click',function(e){window.location.href='akilli://pick?lat='+e.latlng.lat+'&lon='+e.latlng.lng});"
                + "function renderMap(d){pins.clearLayers();road.setLatLngs(d.road||[]);straight.setLatLngs(d.straight||[]);"
                + "(d.markers||[]).forEach(function(m){var icon=L.divIcon({className:'',html:'<div class=\"pin\" style=\"opacity:'+(m.verified?'1':'.55')+'\">'+m.number+'</div>',"
                + "iconSize:[32,32],iconAnchor:[16,16]});L.marker([m.lat,m.lon],{icon:icon}).addTo(pins)});"
                + "if(d.center)map.setView(d.center,12);"
                + "else if((d.markers||[]).length)map.fitBounds(pins.getBounds().pad(0.15));}"
                + "</script></body></html>";
    }
}
