package vn.jovi.assistant;

/** Whole public locality names only, after stripping forecast wording. Never rewrite private addresses. */
final class SpokenLocation {
    private SpokenLocation() {}

    static String city(String key) {
        return switch (key) {
            case "tp.hcm", "tp hcm", "tp. hcm", "tphcm", "hcm", "hcmc", "sai gon", "saigon",
                    "ho chi minh city", "hochiminh", "hochiminh city", "hat xe em", "hat ce em" -> "Hồ Chí Minh";
            case "ha noi city", "hanoi", "hanoi city", "thu do ha noi", "hn" -> "Hà Nội";
            case "danang", "danang city", "da nang city" -> "Đà Nẵng";
            case "haiphong", "hai phong city" -> "Hải Phòng";
            case "cantho", "can tho city" -> "Cần Thơ";
            case "dalat", "dalat city", "da lat city" -> "Đà Lạt";
            case "nhatrang", "nha trang city" -> "Nha Trang";
            case "hoian", "hoi an city" -> "Hội An";
            case "vungtau", "vung tau city" -> "Vũng Tàu";
            case "phuquoc", "dao phu quoc", "phu quoc island" -> "Phú Quốc";
            case "buon ma thuot city", "buonmathuot", "ban me thuot" -> "Buôn Ma Thuột";
            case "halong", "ha long city" -> "Hạ Long";
            case "quynhon", "quy nhon city" -> "Quy Nhơn";
            default -> null;
        };
    }
}
