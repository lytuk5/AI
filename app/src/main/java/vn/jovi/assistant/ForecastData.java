package vn.jovi.assistant;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

/** Checks on Open-Meteo data that depend on the requested place and a single time of receipt. */
final class ForecastData {
    private static String cityKey(String value) {
        String key = value.toLowerCase(Locale.ROOT).replace('ð', 'đ')
                .replaceFirst("^(?:thành phố|thanh pho|tp\\.?|tỉnh|quận|huyện|thị xã) ", "")
                .replaceFirst(" city$", "").replaceAll("[ .’'-]", "");
        return switch (key) {
            case "luânđôn" -> "london";
            case "bắckinh" -> "beijing";
            case "hồngkông" -> "hongkong";
            case "sàigòn", "hcm", "tphcm" -> "hồchíminh";
            default -> key;
        };
    }

    // The provider's English search for "Hà Nội" can point to a village instead of the capital.
    static String searchName(String city, boolean vi) {
        return switch (CommandParser.foldAccents(cityKey(city))) {
            case "hanoi" -> vi ? "Hà Nội" : "Hanoi";
            case "hochiminh" -> vi ? "Hồ Chí Minh" : "Ho Chi Minh City";
            case "maichau" -> "Mai Châu";
            default -> city;
        };
    }

    // Search can return fuzzy matches, including Mai Châu in China before the one in Vietnam.
    static int cityScore(String city, String label, boolean preferVietnam) {
        String query = cityKey(city);
        String result = cityKey(label);
        if (query.isEmpty() || !CommandParser.foldAccents(query).equals(CommandParser.foldAccents(result))) return 0;
        return 1 + (query.equals(result) ? 2 : 0) + (preferVietnam ? 1 : 0);
    }

    static ZoneId zone(Object value) {
        if (!(value instanceof String id) || id.length() > 80 || !id.contains("/")) return null;
        try {
            return ZoneId.of(id);
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    // The forecast grid point can be slightly offset from the geocoded location.
    static boolean sameGrid(double latitude, double longitude, Object gridLat, Object gridLon) {
        if (!(gridLat instanceof Number lat) || !(gridLon instanceof Number lon)
                || !(Math.abs(lat.doubleValue()) <= 90 && Math.abs(lon.doubleValue()) <= 180)) return false;
        double delta = Math.abs(longitude - lon.doubleValue());
        return Math.abs(latitude - lat.doubleValue()) <= 0.5 && Math.min(delta, 360 - delta) <= 0.5;
    }

    static boolean freshCurrent(String stamp, ZoneId zone, Instant now) {
        if (stamp == null || stamp.length() != 16 || stamp.charAt(10) != 'T') return false;
        try {
            LocalDateTime local = LocalDateTime.parse(stamp);
            if (!local.toLocalDate().equals(now.atZone(zone).toLocalDate())) return false;
            // Current conditions are reported in 15-minute intervals. Allow a missed
            // interval and modest clock skew. A skipped DST hour has no valid offset.
            for (var offset : zone.getRules().getValidOffsets(local)) {
                Instant observed = local.toInstant(offset);
                if (!observed.isBefore(now.minusSeconds(1800)) && !observed.isAfter(now.plusSeconds(300))) return true;
            }
        } catch (DateTimeException invalid) {
            return false;
        }
        return false;
    }
}
