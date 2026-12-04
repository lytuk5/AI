package vn.jovi.assistant;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.telecom.TelecomManager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class Communication {
    private static final Pattern CALL = Pattern.compile("^(?:gọi(?: cho)?|call) (.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern REPLY = Pattern.compile("^(?:trả lời(?: tin nhắn)?(?: là)?|reply(?: with)?) (.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EMPTY_REPLY = Pattern.compile("(?:trả lời(?: tin nhắn)?(?: là)?|reply(?: with)?)");
    private List<Contact> choices = Collections.emptyList();
    private Runnable confirmed;
    private boolean confirmSending;
    private record Contact(String name, String number) {}

    void clear() {
        choices = Collections.emptyList();
        confirmed = null;
    }

    static boolean confirms(boolean sending, String command) {
        return command.equals("xác nhận") || command.equals("confirm")
                || (sending ? command.equals("gửi đi") || command.equals("send it")
                : command.equals("gọi đi") || command.equals("call now"));
    }

    static boolean isEmptyReply(String command) {
        return EMPTY_REPLY.matcher(command).matches();
    }

    boolean run(Context context, String phrase, Consumer<String> ask, Consumer<String> feedback) {
        String command = CommandParser.command(phrase);
        if (confirmed != null || !choices.isEmpty()) {
            if (CommandParser.isCancel(command)) {
                clear();
                feedback.accept(context.getString(R.string.command_cancelled));
            } else if (confirmed != null) {
                Runnable action = confirmed;
                boolean matchesAction = confirms(confirmSending, command);
                clear();
                if (matchesAction && !context.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                    action.run();
                } else {
                    feedback.accept(context.getString(R.string.command_cancelled));
                }
            } else {
                int choice = choiceIndex(command);
                var contacts = choices;
                clear();
                if (choice < 0 || choice >= contacts.size()) feedback.accept("Không xác định được người bạn chọn. Đã hủy.");
                else confirmCall(context, contacts.get(choice), ask, feedback);
            }
            return true;
        }

        var original = CommandParser.stripWakeWord(phrase);
        var call = CALL.matcher(command);
        if (call.matches()) {
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED
                    || context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                feedback.accept("Hãy cấp quyền Danh bạ và Điện thoại trong Jovi trước.");
                return true;
            }
            choices = contacts(context, call.group(1));
            if (choices.isEmpty()) feedback.accept("Không tìm thấy số điện thoại cho tên này trong danh bạ.");
            else if (choices.size() == 1) {
                Contact contact = choices.get(0);
                clear();
                confirmCall(context, contact, ask, feedback);
            } else if (choices.size() <= 5) {
                var prompt = new StringBuilder("Bạn muốn chọn số nào?");
                for (int i = 0; i < choices.size(); i++) {
                    var contact = choices.get(i);
                    prompt.append(" ").append(i + 1).append(". ").append(contact.name())
                            .append(", số đuôi ").append(lastDigits(contact.number())).append(".");
                }
                ask.accept(prompt.toString());
            } else {
                clear();
                feedback.accept("Có quá nhiều kết quả. Hãy nói tên đầy đủ.");
            }
            return true;
        }

        if (isEmptyReply(command)) {
            feedback.accept("Hãy nói nội dung tin nhắn cần gửi.");
            return true;
        }
        var reply = REPLY.matcher(original);
        if (!reply.matches()) return false;
        String body = reply.group(1).trim();
        var target = MessageNotifications.replyTarget();
        if (target == null || body.isEmpty() || body.length() > 180) {
            feedback.accept("Hãy đọc một thông báo có nút trả lời trước, rồi nói nội dung ngắn cần gửi.");
            return true;
        }
        confirmSending = true;
        confirmed = () -> feedback.accept(MessageNotifications.reply(target, body)
                ? "Đã chuyển câu trả lời cho ứng dụng tin nhắn." : "Thông báo đã thay đổi hoặc không còn trả lời được.");
        ask.accept("Trả lời cuộc trò chuyện " + target.conversation() + ": " + body + ". Nói gửi đi hoặc hủy.");
        return true;
    }

    private void confirmCall(Context context, Contact target, Consumer<String> ask, Consumer<String> feedback) {
        confirmSending = false;
        confirmed = () -> {
            try {
                var telecom = context.getSystemService(TelecomManager.class);
                if (telecom == null) {
                    feedback.accept("Thiết bị không hỗ trợ gọi điện.");
                    return;
                }
                telecom.placeCall(Uri.fromParts("tel", target.number(), null), null);
                feedback.accept("Đã yêu cầu gọi " + target.name() + ".");
            } catch (SecurityException | IllegalArgumentException failure) {
                feedback.accept("Android không thực hiện được cuộc gọi.");
            }
        };
        ask.accept("Gọi " + target.name() + ", số đuôi " + lastDigits(target.number()) + "? Nói gọi đi hoặc hủy.");
    }

    private static String lastDigits(String number) {
        return number.substring(Math.max(0, number.length() - 4));
    }

    static int choiceIndex(String command) {
        return switch (command.replaceFirst("^(?:(?:chọn|choose) )?(?:(?:số|number) )?", "")) {
            case "1", "một", "one" -> 0;
            case "2", "hai", "two" -> 1;
            case "3", "ba", "three" -> 2;
            case "4", "bốn", "tư", "four" -> 3;
            case "5", "năm", "five" -> 4;
            default -> -1;
        };
    }

    private static List<Contact> contacts(Context context, String name) {
        var entries = new LinkedHashMap<String, Contact>();
        try (var cursor = context.getContentResolver().query(
                Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name)),
                new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, Phone.DISPLAY_NAME)) {
            while (cursor != null && cursor.moveToNext()) {
                String display = cursor.getString(0);
                String number = cursor.getString(1);
                if (display == null || number == null) continue;
                number = number.replaceAll("[ ()-]", "");
                if (number.matches("\\+?[0-9]{3,18}")) entries.putIfAbsent(number, new Contact(display, number));
                if (entries.size() > 5) break;
            }
        } catch (SecurityException failure) {
            return Collections.emptyList();
        }
        return new ArrayList<>(entries.values());
    }
}
