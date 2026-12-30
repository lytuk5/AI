package vn.jovi.assistant;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpeechBackgroundTest {
    private static final int RATE = VietnameseSpeech.RATE;

    private static short[] noise(int delay, int hz, int amplitude, int hiss) {
        short[] data = new short[4 * RATE];
        Random random = new Random(117);
        for (int i = delay; i < data.length; i++) {
            double hum = amplitude * Math.sin(2 * Math.PI * hz * i / RATE);
            data[i] = (short) (Math.round(hum) + random.nextInt(2 * hiss + 1) - hiss);
        }
        return data;
    }

    private static void speak(short[] data, int offset, int duration, int amplitude) {
        for (int i = 0; i < duration; i++)
            data[i + offset] += (short) Math.round(amplitude * Math.sin(.14 * i) * (1 + .2 * Math.sin(.006 * i)));
    }

    @Test public void quietFastSyllablesAfterStartupOrAnAbruptDropInBackgroundNoise() {
        for (int hiss : new int[]{0, 410, 900}) {
            short[] data = noise(0, 0, 0, 13);
            System.arraycopy(noise(0, 0, 0, hiss), 0, data, 0, 6490);
            // Two short syllables, a pause, then a very soft correction.
            speak(data, 10000, 2080, 76);
            speak(data, 12640, 1920, 82);
            speak(data, 25800, 1450, 68);
            var original = data.clone();
            var capture = new VietnameseSpeech();
            capture.append(data, 24000);
            assertTrue("hiss=" + hiss, capture.canDecode());
            assertFalse(capture.ended());
            int before = capture.revision();
            assertTrue(before >= 14400 && before <= 14720);
            capture.append(Arrays.copyOfRange(data, 24000, 27400), 3400);
            assertFalse(capture.canDecode());
            assertTrue(capture.revision() > before);
            capture.append(Arrays.copyOfRange(data, 27400, data.length), data.length - 27400);
            assertTrue(capture.ended());
            var expected = capture.waveform();
            float peak = 0;
            for (float x : expected) peak = Math.max(peak, Math.abs(x));
            assertTrue(peak > 0.03f && peak <= 1f);
            assertArrayEquals(original, data);
            capture.reset();
            for (int i = 0; i < data.length; i += 317) {
                var part = Arrays.copyOfRange(data, i, Math.min(data.length, i + 317));
                capture.append(part, part.length);
            }
            assertTrue(capture.ended());
            assertArrayEquals(expected, capture.waveform(), 0f);
        }
    }

    @Test public void lateZeroDitherOrBiasAloneCannotTurnOnWeakInput() {
        for (int level : new int[]{0, 3, 14}) {
            short[] data = noise(6400, 0, 0, Math.min(3, level));
            if (level == 14) Arrays.fill(data, 6400, data.length, (short) level);
            speak(data, 12000, 6000, 70);
            var capture = new VietnameseSpeech();
            capture.append(data, data.length);
            assertFalse(capture.hasSpeech());
        }
    }

    @Test public void repeatedImpulseClicksCannotAccumulateIntoAnUtterance() {
        for (int shift : new int[]{0, 18, 103, 159}) {
            short[] data = noise(0, 0, 0, 13);
            for (int start = 8000 + shift; start < 31000; start += 800)
                Arrays.fill(data, start, start + 5, (short) 6000);
            var capture = new VietnameseSpeech();
            capture.append(data, data.length);
            assertFalse(capture.hasSpeech());
            assertFalse(capture.canDecode());
            capture.reset();
            speak(data, 19400, 6800, 480);
            capture.append(data, data.length);
            assertTrue(capture.ended());
            assertTrue(capture.revision() >= 26000);
        }
    }

    @Test public void strongerHissAndHissWithMotorDoNotStartDecoding() {
        for (int hum : new int[]{0, 650}) {
            short[] data = noise(8000, 90, hum, hum == 0 ? 900 : 470);
            var capture = new VietnameseSpeech();
            for (int i = 0; i < data.length; i += 640) {
                var part = Arrays.copyOfRange(data, i, i + 640);
                capture.append(part, part.length);
                assertFalse("hum=" + hum + " sample=" + i, capture.canDecode());
            }
            assertFalse(capture.hasSpeech());
            capture.reset();
            speak(data, 18000, 8300, 1850);
            capture.append(data, data.length);
            assertTrue(capture.ended());
            assertTrue(capture.revision() >= 26000);
        }
    }

    @Test public void delayedMotorCannotStartACommandOrKeepTheMicOpen() {
        for (int delay : new int[]{303, 3200, 9737, 15999}) {
            for (int hz : new int[]{49, 60, 80, 90, 100, 111, 120}) {
                String scenario = "delay=" + delay + " Hz=" + hz;
                var speech = new VietnameseSpeech();
                var data = noise(delay, hz, 730, 30);
                speech.append(data, data.length);
                assertFalse(scenario, speech.hasSpeech());
                assertFalse(scenario, speech.canDecode());
                speech.reset();

                speak(data, 2111, 13600, 1800);
                var copy = data.clone();
                speech.append(data, data.length);
                assertTrue(scenario, speech.ended());
                assertArrayEquals(data, copy);
                assertTrue(scenario, speech.revision() >= 15600);
                var expected = speech.waveform();
                speech.reset();

                for (int i = 0; i < data.length; i += 433) {
                    var part = Arrays.copyOfRange(data, i, Math.min(i + 433, data.length));
                    speech.append(part, part.length);
                }
                assertTrue(scenario, speech.ended());
                assertArrayEquals(scenario, expected, speech.waveform(), 0f);
            }
        }
    }

    @Test public void delayedHissCannotStartACommandOrHideALateCorrection() {
        for (int hiss : new int[]{198, 230, 300, 410, 540}) {
            var speech = new VietnameseSpeech();
            var data = noise(6700, 0, 0, hiss);
            speech.append(data, data.length);
            assertFalse("hiss=" + hiss, speech.hasSpeech());
            speech.reset();

            speak(data, 3000, 7000, 1200);
            speak(data, 28000, 5000, 650);
            speech.append(data, 27000);
            assertTrue("hiss=" + hiss, speech.canDecode());
            int before = speech.revision();
            speech.append(Arrays.copyOfRange(data, 27000, 33000), 6000);
            assertTrue(speech.revision() > before);
            assertFalse(speech.ended());
            assertFalse(speech.canDecode());
            speech.append(Arrays.copyOfRange(data, 33000, data.length), data.length - 33000);
            assertTrue(speech.ended());
        }
    }

    @Test public void briefLeadingWordIsPreservedWhenNoiseStartsMidPhrase() {
        var speech = new VietnameseSpeech();
        short[] data = noise(7200, 90, 730, 30);
        speak(data, 3200, 1450, 950);
        speak(data, 16400, 8200, 1350);
        speech.append(data, 16000);
        assertFalse(speech.hasSpeech());
        assertFalse(speech.canDecode());
        speech.append(Arrays.copyOfRange(data, 16000, data.length), data.length - 16000);
        assertTrue(speech.ended());
        assertEquals(data[3250] / 32768f, speech.waveform()[7 * 160 + 50], 0f);
        assertEquals(data[3250], speech.checkAudio()[3250]);
    }

    @Test public void shortTurnSurvivesWhenFanStartsWithoutAnInterveningPause() {
        for (int duration : new int[]{3200, 3360, 3840, 4640, 5600}) {
            var speech = new VietnameseSpeech();
            int onset = 3200 + duration;
            var data = noise(onset, 90, 730, 30);
            speak(data, 3200, duration, 1400);
            speech.append(data, onset);
            assertTrue(speech.hasSpeech());
            speech.append(Arrays.copyOfRange(data, onset, data.length), data.length - onset);
            assertTrue("duration=" + duration, speech.ended());
            assertTrue(speech.revision() >= onset);
            assertEquals(data[3250] / 32768f, speech.waveform()[7 * 160 + 50], 0f);
        }
    }

    @Test public void quietSpeechReturnsWhenTheFanStops() {
        var speech = new VietnameseSpeech();
        var data = noise(4000, 0, 0, 500);
        Arrays.fill(data, 18340, data.length, (short) 0);
        speak(data, 25000, 5500, 230);
        speech.append(data, data.length);
        assertTrue(speech.ended());
        assertTrue(speech.revision() >= 30300);
    }

    @Test public void aSteadyVowelAndAChangingPitchAreStillSpeech() {
        var speech = new VietnameseSpeech();
        for (int hz : new int[]{180, 205, 311}) {
            var words = noise(6500, hz, 800, 20);
            Arrays.fill(words, 15600, words.length, (short) 0);
            speech.append(words, words.length);
            assertTrue(speech.ended());
            assertEquals(15680, speech.revision());
            speech.reset();
        }
        var words = new short[4 * RATE];
        double phase = 0;
        for (int i = 4000; i < 13000; i++) {
            phase += 2 * Math.PI * (80 + (i - 4000) / 180.) / RATE;
            words[i] = (short) Math.round(600 * Math.sin(phase) + 480 * Math.sin(2 * phase));
        }
        speech.append(words, words.length);
        assertTrue(speech.ended());
        assertTrue(speech.revision() >= 12900);
    }

    @Test public void optionalVadCanOnlyExtendAndInvalidateAnExistingTurn() {
        var speech = new VietnameseSpeech(1400);
        var data = new short[3 * RATE];
        speech.append(data, 3200);
        speech.extendVoice(3072);
        assertEquals(0, speech.revision());
        assertFalse(speech.hasSpeech());
        speak(data, 0, 4800, 850);
        speech.append(data, 4800);
        speech.append(new short[21000], 21000);
        assertTrue(speech.canDecode());
        int before = speech.revision();
        speech.extendVoice(-1);
        speech.extendVoice(29001);
        speech.extendVoice(before - 1);
        assertEquals(before, speech.revision());
        short[] soft = new short[1400];
        speak(soft, 0, soft.length, 50);
        speech.append(soft, soft.length);
        assertTrue(speech.ended());
        speech.extendVoice(30208);
        assertEquals(30208, speech.revision());
        assertFalse(speech.canDecode());
        assertFalse(speech.ended());
        speech.append(new short[22207], 22207);
        assertFalse(speech.ended());
        speech.append(new short[1], 1);
        assertTrue(speech.ended());
        speech.append(new short[18 * RATE], 18 * RATE);
        speech.extendVoice(32000);
        assertEquals(30208, speech.revision());
        assertFalse(speech.ended());
        speech.reset();
        speech.extendVoice(512);
        assertEquals(0, speech.revision());
    }

    @Test public void extraLeadIsOnlyForQuietCommandsAfterModerateStartupHiss() {
        for (int hiss : new int[]{0, 410, 900}) {
            short[] data = noise(0, 0, 0, 13);
            System.arraycopy(noise(0, 0, 0, hiss), 0, data, 0, 6490);
            speak(data, 10000, 2080, 76);
            speak(data, 12640, 1920, 82);
            var capture = new VietnameseSpeech();
            capture.append(data, data.length);
            assertTrue(capture.ended());
            var before = capture.checkAudio();
            var draft = capture.waveform();
            int revision = capture.revision();
            var command = capture.commandWaveform();
            int extra = hiss == 410 ? 7 * VietnameseSpeech.FRAME : 0;
            assertEquals(draft.length + extra, command.length);
            assertArrayEquals(draft, Arrays.copyOfRange(command, extra, command.length), 0f);
            assertArrayEquals(before, capture.checkAudio());
            assertEquals(revision, capture.revision());
            assertArrayEquals(draft, capture.waveform(), 0f);
            capture.reset();
            assertFalse(capture.hasSpeech());
        }
    }
}
