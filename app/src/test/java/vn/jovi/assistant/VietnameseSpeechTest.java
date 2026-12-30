package vn.jovi.assistant;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class VietnameseSpeechTest {
    @Test public void quietDoesNotCountUntilSpeechStarts() {
        VietnameseSpeech audio = new VietnameseSpeech();
        audio.append(new short[64000], 64000);
        assertFalse(audio.ended());
        short[] burst = new short[4000];
        Arrays.fill(burst, (short) 900);
        audio.append(burst, burst.length);
        audio.append(new short[14000], 14000);
        assertFalse(audio.ended());
        audio.append(burst, burst.length);
        int nearEnd = (int) SpeechCommandPolicy.PAUSE_MS * 16 - 1000;
        audio.append(new short[nearEnd], nearEnd);
        assertFalse(audio.ended());
        audio.append(new short[1600], 1600);
        assertTrue(audio.ended());
        audio.reset();
        assertFalse(audio.ended());
    }

    @Test public void shortNoiseAndClippedSpeechAreNotCommands() {
        var audio = new VietnameseSpeech();
        short[] burst = new short[1600];
        Arrays.fill(burst, Short.MIN_VALUE);
        audio.append(burst, burst.length);
        audio.append(new short[32000], 32000);
        assertFalse(audio.ended());
        audio.append(burst, burst.length);
        audio.append(new short[32000], 32000);
        assertTrue(audio.ended());
        audio.append(new short[288000], 288000);
        assertFalse(audio.ended());
    }

    @Test public void secondOpinionNeedsAudioAndAnEditableDestination() {
        var speech = new VietnameseSpeech();
        speech.append(new short[32000], 32000);
        assertFalse(speech.canSuggest(true, true));
        short[] burst = new short[6400];
        Arrays.fill(burst, (short) 620);
        speech.append(burst, burst.length);
        assertFalse(speech.canSuggest(true, true));
        speech.append(new short[32000], 32000);
        assertFalse(speech.canSuggest(false, true));
        assertFalse(speech.canSuggest(true, false));
        assertTrue(speech.canSuggest(true, true));
        speech.reset();
        assertFalse(speech.canSuggest(true, true));
    }

    @Test public void captureIsIndependentOfReadSizeAndResetsBetweenTurns() {
        short[] data = new short[16000 * 5];
        Arrays.fill(data, 3301, 15303, (short) 500);
        Arrays.fill(data, 28404, 37602, (short) 500);
        for (int n : new int[] {127, 320, 1600, 7777}) {
            var speech = new VietnameseSpeech();
            for (int offset = 0; offset < data.length; offset += n) {
                int end = Math.min(offset + n, data.length);
                speech.append(Arrays.copyOfRange(data, offset, end), end - offset);
                if (end < 37602 + 16000) assertFalse(speech.ended());
            }
            assertTrue(speech.hasSpeech());
            assertTrue(speech.ended());
            speech.reset();
            assertFalse(speech.hasSpeech());
            assertFalse(speech.ended());
        }
    }

    @Test public void onlyStandaloneDeviceControlsAreCorrected() {
        String on = SpeechCommandPolicy.normalizeDevicePhrase("bật đèn tin giúp mình với");
        String off = SpeechCommandPolicy.normalizeDevicePhrase("tắt đèn đi");
        String battery = SpeechCommandPolicy.normalizeDevicePhrase("điện thoại còn bao nhiêu phần trăm tin");
        assertEquals("bật đèn pin giúp mình với", on);
        assertEquals("tắt đèn pin đi", off);
        assertEquals("điện thoại còn bao nhiêu phần trăm pin", battery);
        assertEquals("bật đèn pin", NaturalPhrases.rewrite(on));
        assertEquals("tắt đèn pin", NaturalPhrases.rewrite(off));
        assertEquals("pin còn bao nhiêu", NaturalPhrases.rewrite(battery));
        for (String text : new String[]{"đừng bật đèn", "nhắn mẹ bật đèn", "bật đèn phòng khách",
                "mở đèn", "tin nhắn còn bao nhiêu", "bật đèn rồi tắt đèn", "bật đèn không", "bật đèn nhưng thôi"}) {
            assertEquals(text, SpeechCommandPolicy.normalizeDevicePhrase(text));
        }
    }

    @Test public void backgroundJustOverQuietThresholdDoesNotPreventEndpoint() {
        var turn = new VietnameseSpeech();
        short[] fan = new short[16000];
        var random = new java.util.Random(10);
        for (int i = 0; i < fan.length; i++) fan[i] = (short) (random.nextInt(575) - 287);
        turn.append(fan, fan.length);
        assertFalse(turn.hasSpeech());
        short[] words = new short[4800];
        Arrays.fill(words, (short) 900);
        turn.append(words, words.length);
        turn.append(fan, fan.length);
        assertTrue(turn.canDecode());
        int revision = turn.revision();
        // A quieter correction still invalidates the draft.
        Arrays.fill(words, (short) 320);
        turn.append(words, words.length);
        assertTrue(turn.revision() > revision);
        turn.append(fan, fan.length);
        assertFalse(turn.ended());
        turn.append(fan, fan.length);
        assertTrue(turn.ended());
        turn.reset();
        turn.append(new short[3200], 3200);
        Arrays.fill(words, (short) 140);
        turn.append(words, words.length);
        assertTrue(turn.hasSpeech());
    }

    @Test public void personalizedPausesKeepTheirBoundaryAcrossResetAndCorrections() {
        short[] words = new short[5200];
        Arrays.fill(words, (short) 850);
        short[] quiet = new short[48000];
        for (int setting : new int[]{1400, 1700, 1950, 2700, 0, 50, Integer.MAX_VALUE}) {
            var turn = new VietnameseSpeech(setting);
            int pause = switch (setting) {
                case 1400, 1950, 2700 -> setting * 16;
                default -> 1700 * 16;
            };
            for (int i = 0; i < 2; i++) {
                turn.append(words, 4800);
                turn.append(quiet, pause - 160);
                assertTrue(turn.canDecode());
                assertFalse(turn.ended());
                turn.append(words, 4800);
                assertFalse(turn.canDecode());
                turn.append(quiet, pause - 1);
                assertFalse(turn.ended());
                turn.append(quiet, 1);
                assertTrue(turn.ended());
                turn.reset();
            }
        }
    }

    @Test public void speechContinuationInvalidatesTentativeResultAndResetsPause() {
        var turn = new VietnameseSpeech();
        int pause = Math.toIntExact(VietnameseSpeech.RATE * SpeechCommandPolicy.PAUSE_MS / 1000);
        assertEquals(1700L, SpeechCommandPolicy.PAUSE_MS);
        short[] words = new short[4800];
        Arrays.fill(words, (short) 780);
        turn.append(words, words.length);
        turn.append(new short[pause - 160], pause - 160);
        assertTrue(turn.canDecode());
        int previous = turn.revision();
        assertFalse(turn.ended());
        turn.append(words, words.length);
        assertTrue(turn.revision() > previous);
        assertFalse(turn.canDecode());
        turn.append(new short[pause - 1], pause - 1);
        assertFalse(turn.ended());
        turn.append(new short[1], 1);
        assertTrue(turn.ended());
        turn.reset();
        assertFalse(turn.canDecode());
        assertEquals(0, turn.revision());
    }

    private static short[] noisyRoom(double hz, double amplitude, int wordStart, int wordEnd) {
        var data = new short[4 * VietnameseSpeech.RATE];
        var random = new java.util.Random(131);
        for (int i = 0; i < data.length; i++) {
            double speech = (i >= wordStart && i < wordEnd) ? 1000 * Math.sin(i * .31) : 0;
            data[i] = (short) Math.round(speech + random.nextInt(27) - 13
                    + amplitude * Math.sin(i * hz * 2 * Math.PI / VietnameseSpeech.RATE));
        }
        return data;
    }

    @Test public void humAloneIsNotSpeechAndFilteringDoesNotDependOnReadSize() {
        var turn = new VietnameseSpeech();
        for (int hz : new int[]{50, 60, 80, 90, 100}) {
            var background = noisyRoom(hz, 730, 0, 0);
            turn.append(background, background.length);
            assertFalse("hum " + hz, turn.hasSpeech());
            assertFalse(turn.canDecode());
            turn.reset();
            var words = noisyRoom(hz, 730, 12800, 29200);
            var original = words.clone();
            turn.append(words, words.length);
            assertTrue("utterance " + hz, turn.ended());
            assertArrayEquals(original, words);
            var expected = turn.waveform();
            turn.reset();
            for (int i = 0; i < words.length; i += 433) {
                var part = Arrays.copyOfRange(words, i, Math.min(i + 433, words.length));
                turn.append(part, part.length);
            }
            assertTrue(turn.ended());
            assertArrayEquals(expected, turn.waveform(), 0);
            turn.reset();
        }
    }

    @Test public void quietAudioCanBeDecodedAndRevisedWithoutClippingOrAlteringTheSource() {
        var turn = new VietnameseSpeech();
        var noise = noisyRoom(0, 0, 0, 0);
        turn.append(noise, 56 * 160); // align to the 10 ms frame for exact offsets
        assertFalse(turn.hasSpeech());
        short[] word = new short[4800];
        Arrays.fill(word, (short) 53);
        turn.append(word, word.length);
        turn.append(noise, 12000);
        assertTrue(turn.canDecode());
        assertFalse(turn.ended());
        int preview = turn.revision();
        short[] copy = turn.checkAudio();
        assertTrue(copy[4000] > 53);
        assertEquals(copy[4000] / 32768f, turn.waveform()[1200], 0f);
        assertEquals(53, word[0]);
        word[48] = Short.MIN_VALUE;
        turn.append(word, word.length);
        assertTrue(turn.revision() > preview);
        assertFalse(turn.canDecode());
        turn.append(noise, 28000);
        assertTrue(turn.ended());
        assertEquals(-1f, turn.waveform()[1120 + 4800 + 12000 + 48], 0f);
        turn.reset();
        turn.append(noise, noise.length);
        assertFalse(turn.hasSpeech());
    }
}
