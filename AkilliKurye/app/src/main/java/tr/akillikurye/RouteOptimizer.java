package tr.akillikurye;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RouteOptimizer {
    private RouteOptimizer() { }

    static List<Delivery> nearestNeighborThenTwoOpt(double startLat, double startLon, List<Delivery> input) {
        List<Delivery> remaining = new ArrayList<>(input);
        List<Delivery> route = new ArrayList<>();
        double lat = startLat;
        double lon = startLon;
        while (!remaining.isEmpty()) {
            int nearest = 0;
            double shortest = Double.MAX_VALUE;
            for (int i = 0; i < remaining.size(); i++) {
                Delivery candidate = remaining.get(i);
                double distance = distanceMeters(lat, lon, candidate.latitude, candidate.longitude);
                if (distance < shortest) {
                    nearest = i;
                    shortest = distance;
                }
            }
            Delivery next = remaining.remove(nearest);
            route.add(next);
            lat = next.latitude;
            lon = next.longitude;
        }
        improveWithTwoOpt(startLat, startLon, route);
        return route;
    }

    private static void improveWithTwoOpt(double startLat, double startLon, List<Delivery> route) {
        if (route.size() < 4) return;
        boolean improved = true;
        int passes = 0;
        while (improved && passes++ < 25) {
            improved = false;
            for (int i = 0; i < route.size() - 1; i++) {
                for (int k = i + 1; k < route.size(); k++) {
                    double before = edgeDistance(startLat, startLon, route, i, k, false);
                    double after = edgeDistance(startLat, startLon, route, i, k, true);
                    if (after + 0.5 < before) {
                        Collections.reverse(route.subList(i, k + 1));
                        improved = true;
                    }
                }
            }
        }
    }

    private static double edgeDistance(double startLat, double startLon, List<Delivery> route,
                                       int i, int k, boolean reversed) {
        Delivery left = i == 0 ? null : route.get(i - 1);
        Delivery first = route.get(i);
        Delivery last = route.get(k);
        Delivery right = k + 1 == route.size() ? null : route.get(k + 1);
        double aLat = left == null ? startLat : left.latitude;
        double aLon = left == null ? startLon : left.longitude;
        double firstLat = reversed ? last.latitude : first.latitude;
        double firstLon = reversed ? last.longitude : first.longitude;
        double lastLat = reversed ? first.latitude : last.latitude;
        double lastLon = reversed ? first.longitude : last.longitude;
        double before = distanceMeters(aLat, aLon, first.latitude, first.longitude);
        double after = distanceMeters(aLat, aLon, firstLat, firstLon);
        if (right != null) {
            before += distanceMeters(last.latitude, last.longitude, right.latitude, right.longitude);
            after += distanceMeters(lastLat, lastLon, right.latitude, right.longitude);
        }
        return reversed ? after : before;
    }

    static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double earthRadius = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
