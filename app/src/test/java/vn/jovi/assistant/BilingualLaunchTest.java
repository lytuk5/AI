package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class BilingualLaunchTest {
    @Test public void speechPacks() {
        assertEquals(VoicePack.VI, VoicePack.forTag("vi_VN"));
        assertEquals(VoicePack.EN, VoicePack.forTag("en-GB"));
        assertEquals(VoicePack.EN, VoicePack.forTag("EN"));
        assertNull(VoicePack.forTag("fr"));
        assertNull(VoicePack.forTag(null));
        assertEquals(2, VoicePack.values().length);
    }

    @Test public void aliasesAndPhrases() {
        String[][] cases = {
            {"Mở diu túp","YouTube"}, {"Mở du túp","YouTube"}, {"Mở zlo","Zalo"},
            {"Mở gia lô","Zalo"}, {"Mở phây búc","Facebook"}, {"Mở Facebook","Facebook"},
            {"Mở Spotify","Spotify"}, {"mở spotfy","Spotify"}, {"Mở Google Maps","Google Maps"},
            {"Mở gú gồ máp","Google Maps"}, {"mở shope","Shopee"}, {"Mở Messenger","Messenger"},
            {"Mở mê sen giơ","Messenger"}, {"Open Instagram","Instagram"}, {"Open Instgram","Instagram"},
            {"Open Google Maps","Google Maps"}, {"Mở ứng dụng Telegram","Telegram"},
            {"Bạn mở Spotify giúp mình với","Spotify"}, {"Could you open Spotify please","Spotify"},
            {"Vào TikTok","TikTok"}, {"Mở tít tóc","TikTok"}, {"Mở phây cho tao","Facebook"},
            {"Vào shóp pi đi","Shopee"}, {"Bật sờ pót ti phai","Spotify"}, {"Cho mình vào ins","Instagram"},
            {"Mở chát gi pi ti","ChatGPT"}, {"Mở app bản đồ","Google Maps"},
            {"Could you open Telegram please?","Telegram"}, {"Jovi ơi, mở Zalo giùm tui","Zalo"}
        };
        for (var pair : cases) {
            String p = NaturalPhrases.rewrite(CommandSession.request(pair[0]));
            assertTrue(pair[0]+" => "+p,CommandSession.simpleLaunch(p));
            assertEquals(pair[0],pair[1],AppNames.alias(AppCommands.label(p)));
            assertFalse(AppNames.official(pair[1]).isEmpty());
        }
        assertEquals("Mở Zalo",LocalSuggestion.match("mở zlo",true));
        assertEquals("Open Facebook",LocalSuggestion.match("mở phây búc",false));
    }

    @Test public void unknownInstalledLabels() {
        assertEquals("open novanote", NaturalPhrases.rewrite("Could you open NovaNote for me?"));
        assertTrue(AppNames.close("NovaNtoe","NovaNote"));
        assertTrue(AppNames.close("NovNote","NovaNote"));
        assertTrue(AppNames.close("Xylo Pad","XyloPad"));
        assertTrue(AppNames.close("LitleDask","LittleDesk"));
        assertFalse(AppNames.close("LitterDask","LittleDesk"));
        assertFalse(AppNames.close("abc","abd"));
        assertFalse(AppNames.close("Spotify","Shopee"));
        assertFalse(AppNames.close("alpha22","alpha23"));
        assertFalse(AppNames.safe("MoMo"));
        assertFalse(AppNames.safe("MB Bank"));
        assertFalse(AppNames.safe("Spotify and call"));
    }

    @Test public void keepDictationAndNegativePhrases() {
        for (String s : new String[]{"Đừng mở Zalo","Nhắn Mai là mở zlo","Không mở Facebook",
                "Don't open Maps","Can you open Maps and call me","Bạn mở Zalo rồi gọi Mai",
                "Nhập mở Facebook","Could you not open Spotify","Bật đèn pin","Gửi tin nhắn cho Mai"}) {
            assertEquals(s,s,NaturalPhrases.rewrite(s));
            assertFalse(s, CommandSession.simpleLaunch(NaturalPhrases.rewrite(s)));
        }
        assertEquals(1,CommandSession.choiceIndex("số hai"));
        assertEquals(0,CommandSession.choiceIndex("first"));
        assertEquals(-1,CommandSession.choiceIndex("one and two"));
        assertEquals(-1,CommandSession.choiceIndex("đừng chọn 2"));
    }

    @Test public void informalRequests() {
        assertTrue(DeviceInput.isBattery(NaturalPhrases.rewrite("Pin còn nhiu?")));
        assertEquals(DeviceInput.Kind.VOLUME_DOWN,DeviceInput.parse(NaturalPhrases.rewrite("Giảm tiếng xuống xíu")).kind());
        assertEquals(DeviceInput.Kind.VOLUME_UP,DeviceInput.parse(NaturalPhrases.rewrite("Volume up a bit")).kind());
        assertEquals(DeviceInput.Kind.TORCH_ON,DeviceInput.parse(NaturalPhrases.rewrite("bat den pin")).kind());
    }
}
