package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Full-phrase match so dictation, questions and negations never turn into device actions. */
record DeviceInput(Kind kind, int percent, String destination) {
    DeviceInput(Kind kind, int percent) { this(kind, percent, null); }
    enum Kind {
        BATTERY, TORCH_ON, TORCH_OFF, WIFI_SETTINGS, BLUETOOTH_SETTINGS,
        VOLUME_UP, VOLUME_DOWN, VOLUME_READ, VOLUME_SET, INVALID_VOLUME,
        PLAY, PAUSE, NEXT, PREVIOUS, BRIGHTNESS_SET, BRIGHTNESS_UP, BRIGHTNESS_DOWN,
        INVALID_BRIGHTNESS, DIRECTIONS, INVALID_DESTINATION
    }

    private static final Pattern BATTERY = Pattern.compile(
            "(?:(?:cho (?:toi|minh) biet |giup (?:toi|minh) )?(?:kiem tra |xem |doc )?"
                    + "(?:(?:muc |luong |phan tram |tinh trang )?"
                    + "pin(?: dien thoai| cua toi)?(?: con| hien tai| la)?(?: bao nhieu(?: phan tram)?| may phan tram)?"
                    + "|(?:(?:dien thoai|may)(?: cua (?:toi|minh))? )?con (?:bao nhieu(?: phan tram)?|may phan tram) pin))"
                    + "|(?:check (?:my )?|what(?: is|'s) (?:my |the )?)?battery(?: level| percentage| status)?"
                    + "|how much battery (?:is left|do i have)");
    private static final Pattern SETTINGS = Pattern.compile(
            "(?:(?:mo|vao|bat|tat) (?:cai dat )?|cai dat |(?:open |turn (?:on|off) )?)"
                    + "(wi[ ‑-]?fi|bluetooth)(?: settings)?");
    private static final Pattern SET_VOLUME = Pattern.compile(
            "(?:(?:(?:chinh|dat|de) )?am luong(?: da phuong tien)?(?: (?:ve|o muc|thanh|len|xuong))?"
                    + "|tang am luong(?: da phuong tien)? len|giam am luong(?: da phuong tien)? (?:xuong|con)"
                    + "|(?:set (?:the )?)?(?:media )?volume(?: to)?) "
                    + "([0-9]{1,3}|khong|muoi|(?:hai|ba|bon|nam|sau|bay|tam|chin) muoi|mot tram"
                    + "|zero|ten|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|one hundred)"
                    + "(?: ?%| phan tram| percent)?");

    private static final Pattern LIGHT = Pattern.compile(
            "(?:(?:(?:dat|chinh|de|tang|giam) )?do sang(?: man hinh)?(?: len| xuong| ve| con| thanh)?"
                    + "|(?:set )?(?:screen )?brightness(?: to)?) (.+)");

    private DeviceInput(Kind kind) {
        this(kind, -1);
    }

    static boolean isBattery(String text) {
        DeviceInput input = parse(text);
        return input != null && input.kind() == Kind.BATTERY;
    }

    static DeviceInput parse(String phrase) {
        String command = CommandParser.foldAccents(CommandParser.command(phrase))
                .replaceFirst("^(?:hay|vui long|lam on|please) ", "");
        if (BATTERY.matcher(command).matches()) return new DeviceInput(Kind.BATTERY);
        var settings = SETTINGS.matcher(command);
        if (settings.matches()) {
            return new DeviceInput(settings.group(1).equals("bluetooth")
                    ? Kind.BLUETOOTH_SETTINGS : Kind.WIFI_SETTINGS);
        }
        String place = MapRequest.destination(phrase);
        if (place != null) return place.isEmpty() ? new DeviceInput(Kind.INVALID_DESTINATION)
                : new DeviceInput(Kind.DIRECTIONS, -1, place);
        var light = LIGHT.matcher(command);
        boolean brightness = light.matches();
        var volume = SET_VOLUME.matcher(brightness ? "volume " + light.group(1) : command);
        if (volume.matches()) {
            int value = switch (volume.group(1)) {
                case "khong", "zero" -> 0;
                case "muoi", "ten" -> 10;
                case "hai muoi", "twenty" -> 20;
                case "ba muoi", "thirty" -> 30;
                case "bon muoi", "forty" -> 40;
                case "nam muoi", "fifty" -> 50;
                case "sau muoi", "sixty" -> 60;
                case "bay muoi", "seventy" -> 70;
                case "tam muoi", "eighty" -> 80;
                case "chin muoi", "ninety" -> 90;
                case "mot tram", "one hundred" -> 100;
                default -> Integer.parseInt(volume.group(1));
            };
            if (brightness) return value >= 5 && value <= 100
                    ? new DeviceInput(Kind.BRIGHTNESS_SET, value) : new DeviceInput(Kind.INVALID_BRIGHTNESS);
            return value <= 100 ? new DeviceInput(Kind.VOLUME_SET, value) : new DeviceInput(Kind.INVALID_VOLUME);
        }
        return switch (command) {
            case "phat tiep nhac", "tiep tuc phat nhac", "tiep tuc nghe nhac", "resume music", "resume media" -> new DeviceInput(Kind.PLAY);
            case "tam dung nhac", "tam dung phat nhac", "pause music", "pause media" -> new DeviceInput(Kind.PAUSE);
            case "bai tiep theo", "chuyen bai", "bai hat tiep theo", "next song", "next track" -> new DeviceInput(Kind.NEXT);
            case "bai truoc", "bai hat truoc", "previous track", "previous song" -> new DeviceInput(Kind.PREVIOUS);
            case "tang do sang", "tang do sang man hinh", "increase brightness", "brightness up" -> new DeviceInput(Kind.BRIGHTNESS_UP);
            case "giam do sang", "giam do sang man hinh", "decrease brightness", "brightness down" -> new DeviceInput(Kind.BRIGHTNESS_DOWN);
            case "bat den pin", "mo den pin", "bat den flash", "bat flash", "flashlight on",
                    "turn on the flashlight", "turn on flashlight", "turn the flashlight on",
                    "turn on the torch", "turn on torch", "torch on" -> new DeviceInput(Kind.TORCH_ON);
            case "tat den pin", "tat den flash", "tat flash", "flashlight off",
                    "turn off the flashlight", "turn off flashlight", "turn the flashlight off",
                    "turn off the torch", "turn off torch", "torch off" -> new DeviceInput(Kind.TORCH_OFF);
            case "tang am luong", "tang am luong len", "tang tieng", "tang am luong da phuong tien",
                    "volume up", "increase volume", "increase media volume", "turn up the volume",
                    "turn up volume", "turn the volume up" -> new DeviceInput(Kind.VOLUME_UP);
            case "giam am luong", "giam am luong xuong", "giam tieng", "giam am luong da phuong tien",
                    "volume down", "decrease volume", "decrease media volume", "turn down the volume",
                    "turn down volume", "turn the volume down" -> new DeviceInput(Kind.VOLUME_DOWN);
            case "am luong", "am luong hien tai", "kiem tra am luong", "am luong bao nhieu",
                    "am luong la bao nhieu", "am luong bao nhieu phan tram", "media volume",
                    "what is the volume", "check volume", "check media volume" -> new DeviceInput(Kind.VOLUME_READ);
            default -> null;
        };
    }
}
