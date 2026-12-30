package vn.jovi.assistant;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Telephony;
import android.telecom.TelecomManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class Communication {
    private static final Pattern CALL = Pattern.compile("^(?:gọi(?: cho)?|goi(?: cho)?|call) (.+)$", Pattern.CASE_INSENSITIVE);
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern REPLY = Pattern.compile(
            "^(?:trả lời(?: lại)?(?: tin nhắn)?|tra loi(?: lai)?(?: tin nhan)?|reply)(?= |:|,|$)", FLAGS);
    private static final Pattern EMPTY_REPLY = Pattern.compile(
            "(?:tra loi(?: lai)?(?: tin nhan)?(?: la)?|reply(?: with)?)");
    private static final Pattern BODY_MARKER = Pattern.compile("^(?:là|la|with)(?:[ :,]+|$)", FLAGS);
    private static final Pattern TARGET_HINT = Pattern.compile(
            "^(?:(?:cho|den|cua|to|for|tren|qua|via|gui cho|nhan cho|lai cho|voi|tin nhan cho|tin nhan cua)"
                    + "(?:[ ,:]|$)|.{1,80} (?:la|with|saying)(?:[ ,:]|$))");
    private static final Pattern REDIRECT = Pattern.compile(
            "^(?:gui cho|nhan cho|gui den|doi nguoi nhan|sua nguoi nhan|cho .{1,80} la|send to|reply to)(?:[ :,]|$)");
    private static final Pattern ANSWER_CALL = Pattern.compile("^tra loi (?:cuoc goi|dien thoai)(?: |$)");
    private record Contact(String name, String number) {
        @Override public String toString() { return "Contact[redacted]"; }
    }

    // A reply belongs to just one prompt. Consume the previous step before installing a new one.
    static final class Turn {
        private Consumer<String> next;
        private long deadline;

        void start(long now, Consumer<String> action) {
            deadline = now + 45_000;
            next = action;
        }

        boolean active() { return next != null; }

        void clear() { next = null; }

        boolean answer(long now, String phrase) {
            Consumer<String> action = next;
            clear();
            if (action == null || now < deadline - 45_000 || now >= deadline
                    || CommandParser.isCancel(CommandParser.command(phrase))) return false;
            action.accept(phrase);
            return true;
        }
    }

    private final Turn pending = new Turn();

    private final CommandLookup lookup = new CommandLookup();

    void clear() {
        lookup.cancel();
        pending.clear();
    }

    boolean lookingUp() { return lookup.active(); }

    boolean hasPending() { return pending.active(); }

    static boolean handles(String phrase) {
        String command = CommandParser.command(phrase);
        return !ANSWER_CALL.matcher(CommandParser.foldAccents(command)).find()
                && (!ClockInput.wakeUpRequest(phrase) && CALL.matcher(command).matches() || REPLY.matcher(command).find()
                    || isEmptyReply(command) || MessageDraft.parse(phrase) != null);
    }

    private void prompt(Consumer<String> ask, String text, Consumer<String> next) {
        pending.start(SystemClock.elapsedRealtime(), next);
        ask.accept(text);
    }

    // Check punctuation before command() removes it. A question is not approval.
    static String approval(String raw) {
        return CommandSession.Confirmation.questionForm(raw) ? "" : CommandParser.command(raw);
    }

    static boolean confirmsAnswer(boolean sending, String raw) {
        return confirms(sending, approval(raw));
    }

    static boolean confirms(boolean sending, String command) {
        if (CommandSession.Confirmation.questionForm(command)) return false;
        // Folding all accents turns “gởi đi” (send it) into “gọi đi” (call now).
        // An unaccented verb is ambiguous. Require the call verb or the English phrase.
        return switch (command) {
            case "gửi đi", "gui di", "gui đi", "gửi di", "send it" -> sending;
            case "gọi đi", "gọi di", "call now" -> !sending;
            default -> false;
        };
    }

    static boolean confirmsSms(String command) {
        if (CommandSession.Confirmation.questionForm(command)) return false;
        return confirms(true, command) || command.equals("gửi sms") || command.equals("gui sms")
                || command.equals("send sms");
    }

    static boolean isEmptyReply(String command) {
        return EMPTY_REPLY.matcher(CommandParser.foldAccents(command)).matches();
    }

    boolean run(Context context, String phrase, Consumer<String> ask, Consumer<String> feedback) {
        if (!pending.active() && !handles(phrase)) return false;
        var lock = context.getSystemService(KeyguardManager.class);
        if (lock == null || lock.isKeyguardLocked() || lock.isDeviceLocked() || !WakeService.canHearCommand(context)) {
            clear();
            feedback.accept(context.getString(R.string.wake_unlock));
            return true;
        }
        if (pending.active()) {
            if (!pending.answer(SystemClock.elapsedRealtime(), phrase)) {
                feedback.accept(context.getString(R.string.command_cancelled));
            }
            return true;
        }
        String command = CommandParser.command(phrase);
        var call = CALL.matcher(command);
        var draft = MessageDraft.parse(phrase);
        if (draft != null) {
            MessageNotifications.clearReplyTarget();
            beginDraft(context, draft, ask, feedback);
            return true;
        }
        if (call.matches()) {
            if (MessageDraft.hasAppHint(call.group(1))) {
                feedback.accept(context.getString(R.string.call_app_unsupported));
                return true;
            }
            String recipient = call.group(1).replaceFirst("^(?:số(?: điện thoại)?|so(?: dien thoai)?|number) ", "");
            String number = MessageDraft.phone(recipient);
            if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
                    || (number == null && context.checkSelfPermission(Manifest.permission.READ_CONTACTS)
                            != PackageManager.PERMISSION_GRANTED)) {
                feedback.accept(context.getString(R.string.contact_call_permission));
                return true;
            }
            if (number != null) {
                confirmCall(context, new Contact("", number), ask, feedback);
            } else if (MessageDraft.validName(recipient)) {
                lookupContact(context, recipient, ask, feedback,
                        contact -> confirmCall(context, contact, ask, feedback));
            } else feedback.accept(context.getString(R.string.contact_invalid));
            return true;
        }
        String body = replyBody(phrase);
        if (body == null) {
            rejectReplyTarget(context, feedback);
            return true;
        }
        var target = MessageNotifications.replyTarget();
        if (target == null) {
            feedback.accept(context.getString(R.string.contact_reply_missing));
            return true;
        }
        if (body.isEmpty()) {
            prompt(ask, context.getString(R.string.contact_reply_empty),
                    answer -> replyFollowUp(context, target, null, answer, ask, feedback));
        } else {
            confirmReply(context, target, body, ask, feedback);
        }
        return true;
    }

    // Android RemoteInput is tied to the notification. A spoken name cannot retarget it.
    // An explicit body marker keeps literal text such as “trả lời là cho Bình mượn sách”.
    static String replyBody(String phrase) {
        String raw = CommandParser.stripWakeWord(phrase);
        if (isEmptyReply(CommandParser.command(raw))) return "";
        String value = REPLY.matcher(raw).replaceFirst("").replaceFirst("^[ ,:]+", "");
        var marker = BODY_MARKER.matcher(value);
        if (marker.find()) return value.substring(marker.end()).trim();
        String folded = CommandParser.foldAccents(CommandParser.command(value));
        if (TARGET_HINT.matcher(folded).find() || REDIRECT.matcher(folded).find()
                || MessageDraft.namesChatApp(value) || MessageDraft.edit(value) != null) return null;
        return value;
    }

    private static void rejectReplyTarget(Context context, Consumer<String> feedback) {
        MessageNotifications.clearReplyTarget();
        feedback.accept(context.getString(R.string.reply_reselect));
    }

    private void replyFollowUp(Context context, MessageNotifications.ReplyTarget target, String reviewed,
                               String answer, Consumer<String> ask, Consumer<String> feedback) {
        var edit = MessageDraft.edit(answer);
        if (edit != null && edit.recipient()) {
            rejectReplyTarget(context, feedback);
            return;
        }
        String body = edit == null ? replyBody(answer) : edit.value();
        if (body == null || (edit == null && MessageDraft.parse(answer) != null)) {
            rejectReplyTarget(context, feedback);
        } else if (edit != null) {
            confirmReply(context, target, body, ask, feedback);
        } else if (confirmsAnswer(true, answer) && reviewed != null) {
            feedback.accept(context.getString(MessageNotifications.reply(target, reviewed)
                    ? R.string.contact_reply_done : R.string.contact_reply_failed));
        } else if (reviewed == null && !reservedAnswer(answer)) {
            confirmReply(context, target, body, ask, feedback);
        } else {
            feedback.accept(context.getString(R.string.command_cancelled));
        }
    }

    private void confirmReply(Context context, MessageNotifications.ReplyTarget target, String body,
                              Consumer<String> ask, Consumer<String> feedback) {
        if (!MessageDraft.validBody(body)) {
            feedback.accept(context.getString(R.string.draft_invalid_body));
            return;
        }
        if (MessageNotifications.replyTarget() != target) {
            feedback.accept(context.getString(R.string.contact_reply_failed));
            return;
        }
        prompt(ask, context.getString(R.string.contact_reply_confirm, target.app(), target.conversation(), body),
                answer -> replyFollowUp(context, target, body, answer, ask, feedback));
    }

    private static boolean reservedAnswer(String answer) {
        String command = CommandParser.command(answer);
        return MessageDraft.confirmsSend(command) || MessageDraft.confirmsDraft(command)
                || confirms(false, command) || command.equals("confirm")
                || CommandParser.foldAccents(command).equals("xac nhan");
    }

    private void beginDraft(Context context, MessageDraft draft, Consumer<String> ask, Consumer<String> feedback) {
        if (draft.ambiguousChannel()) {
            feedback.accept(context.getString(R.string.draft_channel_unclear));
            return;
        }
        if (draft.channel() != MessageDraft.Channel.SMS) {
            if (!draft.recipient().isEmpty() && !MessageDraft.validName(draft.recipient())
                    && MessageDraft.phone(draft.recipient()) == null) {
                feedback.accept(context.getString(R.string.draft_channel_unclear));
                return;
            }
            dictate(context, draft, null, ask, feedback);
            return;
        }
        if (draft.recipient().isEmpty()) {
            prompt(ask, context.getString(R.string.draft_recipient), answer -> {
                var edit = MessageDraft.edit(answer);
                if (edit != null) {
                    beginDraft(context, edit.applyTo(draft), ask, feedback);
                } else if (reservedAnswer(answer)) {
                    feedback.accept(context.getString(R.string.command_cancelled));
                } else {
                    String to = MessageDraft.recipientName(CommandParser.command(answer));
                    beginDraft(context, new MessageDraft(draft.channel(), to, draft.body()), ask, feedback);
                }
            });
        } else {
            resolveRecipient(context, draft.recipient(), draft, ask, feedback);
        }
    }

    private void resolveRecipient(Context context, String recipient, MessageDraft draft,
                                  Consumer<String> ask, Consumer<String> feedback) {
        String number = MessageDraft.phone(recipient);
        if (number != null) {
            dictate(context, draft, new Contact("", number), ask, feedback);
        } else if (!MessageDraft.validName(recipient)) {
            feedback.accept(context.getString(R.string.draft_invalid_recipient));
        } else if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            feedback.accept(context.getString(R.string.draft_permission));
        } else {
            lookupContact(context, recipient, ask, feedback,
                    contact -> dictate(context, draft, contact, ask, feedback));
        }
    }

    static boolean contactAllowed(boolean fromContacts, boolean permission) {
        return !fromContacts || permission;
    }

    private static boolean contactAllowed(Context context, Contact contact) {
        return contactAllowed(contact != null && !contact.name().isEmpty(),
                context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED);
    }

    private void dictate(Context context, MessageDraft draft, Contact contact,
                         Consumer<String> ask, Consumer<String> feedback) {
        if (!contactAllowed(context, contact)) {
            feedback.accept(context.getString(R.string.draft_permission));
            return;
        }
        var channel = draft.channel();
        String app = channel == MessageDraft.Channel.SMS ? Telephony.Sms.getDefaultSmsPackage(context) : channel.packageName;
        if (app == null || app.isEmpty()) {
            feedback.accept(context.getString(R.string.no_sms));
            return;
        }
        if (!AppPolicy.canInteract(context, app)) {
            feedback.accept(context.getString(R.string.draft_unavailable, channel.label));
            return;
        }
        if (draft.ambiguousChannel()) {
            feedback.accept(context.getString(R.string.draft_channel_unclear));
            return;
        }
        String body = draft.body();
        if (body.isEmpty()) {
            String promptText = contact == null ? context.getString(R.string.draft_body)
                    : context.getString(R.string.draft_body_for, describe(contact));
            prompt(ask, promptText, answer -> {
                if (revise(context, draft, contact, answer, ask, feedback)) return;
                if (reservedAnswer(answer) || handles(answer)
                        || REDIRECT.matcher(CommandParser.foldAccents(CommandParser.command(answer))).find()) {
                    feedback.accept(context.getString(R.string.command_cancelled));
                    return;
                }
                dictate(context, new MessageDraft(channel, draft.recipient(), answer.trim()), contact, ask, feedback);
            });
            return;
        }
        if (!MessageDraft.validBody(body)) {
            feedback.accept(context.getString(R.string.draft_invalid_body));
            return;
        }
        MessageSms.Plan plan = contact == null ? null : MessageSms.plan(context, body);
        String question;
        if (contact == null) {
            question = draft.recipient().isEmpty()
                    ? context.getString(R.string.draft_share_confirm, channel.label, body)
                    : context.getString(R.string.draft_named_share, channel.label, draft.recipient(), body);
        } else {
            String target = describe(contact);
            question = plan == null ? context.getString(R.string.draft_sms_confirm, target, body)
                    : context.getString(R.string.sms_send_confirm, target, body, plan.parts());
        }
        prompt(ask, question, answer -> {
            if (!contactAllowed(context, contact)) {
                feedback.accept(context.getString(R.string.draft_permission));
                return;
            }
            if (revise(context, draft, contact, answer, ask, feedback)) return;
            String response = approval(answer);
            if (MessageDraft.confirmsDraft(response)) {
                openDraft(context, channel, app, contact, body, feedback);
            } else if (plan != null && contact != null && confirmsSms(response)) {
                feedback.accept(context.getString(MessageSms.send(context, app, plan, contact.number(), body)
                        ? R.string.sms_submitted : R.string.sms_failed));
            } else {
                feedback.accept(context.getString(R.string.command_cancelled));
            }
        });
    }

    // Turn.answer has already consumed the previous approval. Resolve a new recipient from
    // scratch, but keep the chosen contact for a body-only edit and recalculate SMS parts.
    private boolean revise(Context context, MessageDraft draft, Contact contact, String answer,
                           Consumer<String> ask, Consumer<String> feedback) {
        var edit = MessageDraft.edit(answer);
        if (edit == null) return false;
        MessageDraft revised = edit.applyTo(draft);
        if (edit.recipient()) beginDraft(context, revised, ask, feedback);
        else dictate(context, revised, contact, ask, feedback);
        return true;
    }

    private static void openDraft(Context context, MessageDraft.Channel channel, String app,
                                  Contact contact, String body, Consumer<String> feedback) {
        // Pin both intents to the approved app. Never fall back to an arbitrary share target.
        if (!AppPolicy.canInteract(context, app) || (channel == MessageDraft.Channel.SMS
                && !app.equals(Telephony.Sms.getDefaultSmsPackage(context)))) {
            feedback.accept(context.getString(R.string.draft_unavailable, channel.label));
            return;
        }
        Intent intent = channel == MessageDraft.Channel.SMS
                ? new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + contact.number())).putExtra("sms_body", body)
                : new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body);
        try {
            if (!WakeService.canHearCommand(context) || !contactAllowed(context, contact)) {
                feedback.accept(context.getString(R.string.command_cancelled));
                return;
            }
            context.startActivity(intent.setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            feedback.accept(context.getString(R.string.draft_opened, channel.label));
        } catch (ActivityNotFoundException | SecurityException failure) {
            feedback.accept(context.getString(R.string.draft_unavailable, channel.label));
        }
    }

    private void lookupContact(Context context, String name, Consumer<String> ask, Consumer<String> feedback,
                               Consumer<Contact> selected) {
        lookup.start(context, signal -> contacts(context, name, signal), choices -> {
            if (!WakeService.canHearCommand(context)) {
                feedback.accept(context.getString(R.string.wake_unlock));
                return;
            }
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                feedback.accept(context.getString(R.string.draft_permission));
                return;
            }
            choose(context, choices, ask, feedback, selected);
        }, feedback);
    }

    private void choose(Context context, List<Contact> choices, Consumer<String> ask, Consumer<String> feedback,
                        Consumer<Contact> selected) {
        if (choices.isEmpty()) {
            feedback.accept(context.getString(R.string.contact_missing));
        } else if (choices.size() == 1) {
            selected.accept(choices.get(0));
        } else if (choices.size() <= 5) {
            var question = new StringBuilder(context.getString(R.string.contact_choice));
            for (int i = 0; i < choices.size(); i++) {
                var contact = choices.get(i);
                question.append(" ").append(i + 1).append(". ").append(context.getString(
                        R.string.contact_label, contact.name(), lastDigits(contact.number()))).append(".");
            }
            prompt(ask, question.toString(), answer -> {
                int choice = choiceIndex(CommandParser.command(answer));
                if (choice < 0 || choice >= choices.size()) feedback.accept(context.getString(R.string.contact_invalid));
                else selected.accept(choices.get(choice));
            });
        } else {
            feedback.accept(context.getString(R.string.contact_too_many));
        }
    }

    private void confirmCall(Context context, Contact target, Consumer<String> ask, Consumer<String> feedback) {
        var telecom = context.getSystemService(TelecomManager.class);
        String dialer;
        try {
            dialer = telecom == null ? null : telecom.getDefaultDialerPackage();
            if (!AppPolicy.canLaunch(context, dialer) || !contactAllowed(context, target)) {
                feedback.accept(context.getString(R.string.contact_call_failed));
                return;
            }
        } catch (RuntimeException unavailable) {
            feedback.accept(context.getString(R.string.contact_call_failed));
            return;
        }
        String label = describe(target);
        prompt(ask, context.getString(R.string.contact_call_confirm, label), answer -> {
            if (!confirmsAnswer(false, answer)) {
                feedback.accept(context.getString(R.string.command_cancelled));
                return;
            }
            try {
                if (!sameDialer(dialer, telecom.getDefaultDialerPackage())) {
                    feedback.accept(context.getString(R.string.safety_dialer_changed));
                    return;
                }
                if (context.checkSelfPermission(Manifest.permission.CALL_PHONE)
                        != PackageManager.PERMISSION_GRANTED || !AppPolicy.canLaunch(context, dialer)
                        || !contactAllowed(context, target) || !WakeService.canHearCommand(context)) {
                    feedback.accept(context.getString(R.string.contact_call_failed));
                    return;
                }
                telecom.placeCall(Uri.fromParts("tel", target.number(), null), null);
                feedback.accept(context.getString(R.string.contact_call_done,
                        target.name().isEmpty() ? label : target.name()));
            } catch (RuntimeException failure) {
                feedback.accept(context.getString(R.string.contact_call_failed));
            }
        });
    }

    static boolean sameDialer(String reviewed, String current) {
        return reviewed != null && !reviewed.isEmpty() && reviewed.equals(current);
    }

    private static String describe(Contact target) {
        return target.name().isEmpty() ? spokenDigits(target.number())
                : target.name() + ", " + spokenDigits(target.number());
    }

    private static String spokenDigits(String number) {
        return number.replaceAll("(?<=\\d)(?=\\d)", " ");
    }

    private static String lastDigits(String number) {
        return spokenDigits(number.substring(Math.max(0, number.length() - 4)));
    }

    static int choiceIndex(String command) {
        return switch (CommandParser.foldAccents(command).replaceFirst("^(?:(?:chon|choose) )?(?:(?:so|number) )?", "")) {
            case "1", "mot", "one" -> 0;
            case "2", "hai", "two" -> 1;
            case "3", "ba", "three" -> 2;
            case "4", "bon", "tu", "four" -> 3;
            case "5", "nam", "five" -> 4;
            default -> -1;
        };
    }

    private static List<Contact> contacts(Context context, String name, android.os.CancellationSignal signal) {
        var entries = new LinkedHashMap<String, Contact>();
        try (var cursor = context.getContentResolver().query(
                Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name)),
                new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, Phone.DISPLAY_NAME, signal)) {
            while (cursor != null && !signal.isCanceled() && cursor.moveToNext()) {
                String display = cursor.getString(0);
                String number = cursor.getString(1);
                if (!MessageDraft.validBody(display) || number == null) continue;
                number = CallInput.numeric(number);
                if (!number.isEmpty()) {
                    entries.putIfAbsent(number, new Contact(display, number));
                }
                if (entries.size() > 5) break;
            }
        }
        return new ArrayList<>(entries.values());
    }
}
