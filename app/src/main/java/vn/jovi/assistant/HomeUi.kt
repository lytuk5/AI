package vn.jovi.assistant

import android.widget.LinearLayout
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val titleWeight=FontWeight.SemiBold
private val corners=RoundedCornerShape(18.dp)
private val LocalVi=staticCompositionLocalOf { false }
@Composable internal fun l(vi:String,en:String)=if(LocalVi.current) vi else en
private val palette @Composable get()=MaterialTheme.colorScheme

object HomeUi {
    @JvmStatic fun meter(level:Float) = HomeMic.meter(level)
    @JvmStatic fun mount(a:MainActivity,m:HomeModel,settings:LinearLayout){
        a.enableEdgeToEdge()
        a.setContent {
            val state by m.state.collectAsStateWithLifecycle()
            val p=state.profile
            JoviTheme(a,p) { Shell(a,m,state,settings) }
        }
    }
}

@Composable internal fun JoviTheme(a:android.app.Activity,p:AssistantProfile,content:@Composable () -> Unit) {
    val dark=when(p.theme){1->false;2->true;else->isSystemInDarkTheme()}
    val vi=androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language=="vi"
    val primary=if(dark) listOf(0xff69e0c0,0xffc1b6ff,0xff91cbff) else listOf(0xff00685e,0xff6042be,0xff175aa0)
    val tint=Color(primary[p.accent])
    val scheme=if(dark) darkColorScheme(primary=tint,onPrimary=Color(0xff0c1d23),
        surface=Color(0xff192632),background=Color(0xff0e1823),onSurface=Color(0xffedf5fc),
        onSurfaceVariant=Color(0xffbfccd8),surfaceVariant=Color(0xff233444),
        primaryContainer=lerp(Color(0xff192632),tint,.13f),onPrimaryContainer=tint,
        outlineVariant=Color(0xff394955))
    else lightColorScheme(primary=tint,onPrimary=Color.White,surface=Color.White,
        background=Color(0xfff5f8f8),onSurface=Color(0xff132c32),onSurfaceVariant=Color(0xff506369),
        surfaceVariant=Color(0xffe6eeed),primaryContainer=lerp(Color.White,tint,.10f),onPrimaryContainer=tint,outlineVariant=Color(0xffd6e2df))
    SideEffect {
        androidx.core.view.WindowCompat.getInsetsController(a.window,a.window.decorView).apply {
            isAppearanceLightStatusBars=!dark
            isAppearanceLightNavigationBars=!dark
        }
    }
    MaterialTheme(colorScheme=scheme) {
        CompositionLocalProvider(LocalVi provides vi,content=content)
    }
}

@Composable private fun TabIcon(index: Int, description: String?) {
    when (index) {
        0 -> Icon(Icons.Default.Home, description)
        1 -> Icon(painterResource(R.drawable.widget_chat), description)
        2 -> Icon(painterResource(R.drawable.widget_tools), description)
        else -> Icon(Icons.Default.Settings, description)
    }
}

@Composable
private fun HomeTabs(a: MainActivity, titles: List<String>, selected: Int, layout: HomeNavigation) {
    val selectedColor = palette.primary
    val secondary = palette.onSurfaceVariant
    val indicator = palette.primaryContainer
    if (layout.rail) {
        NavigationRail(containerColor = palette.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                titles.forEachIndexed { i, title ->
                    NavigationRailItem(selected = selected == i, onClick = { a.go(i) },
                        icon = { TabIcon(i, if (layout.labels) null else title) },
                        label = if (!layout.labels) null else { { Text(title, textAlign = TextAlign.Center) } },
                        colors = NavigationRailItemDefaults.colors(indicatorColor = indicator,
                            selectedIconColor = selectedColor, selectedTextColor = selectedColor,
                            unselectedIconColor = secondary, unselectedTextColor = secondary))
                }
            }
        }
    } else {
        NavigationBar(containerColor = palette.surface, tonalElevation = 0.dp) {
            titles.forEachIndexed { i, title ->
                NavigationBarItem(selected = selected == i, onClick = { a.go(i) },
                    icon = { TabIcon(i, if (layout.labels) null else title) },
                    label = if (!layout.labels) null else { {
                        Text(title, textAlign = TextAlign.Center,
                            fontWeight = if (selected == i) titleWeight else FontWeight.Medium)
                    } },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = indicator,
                        selectedIconColor = selectedColor, selectedTextColor = selectedColor,
                        unselectedIconColor = secondary, unselectedTextColor = secondary))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Shell(a:MainActivity,m:HomeModel,s:HomeState,settings:LinearLayout){
    val p=s.profile
    val titles=listOf(l("Trang chủ","Home"),l("Hội thoại","Chat"),l("Tiện ích","Tools"),l("Cài đặt","Settings"))
    val typing = s.page == 1 && WindowInsets.isImeVisible
    val editing = !p.ready || s.page == 4
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val layout = HomeNavigation.forWindow(window.width / density.density, window.height / density.density, density.fontScale)
    val tabs = !editing && s.page != 6 && !typing
    BackHandler(p.ready && s.page!=0) {
        if(s.page==4) m.page(3) else if(s.page==6) {a.stopTurn();a.go(2)} else a.go(0)
    }
    Row(Modifier.fillMaxSize().background(palette.background)) {
        if (tabs && layout.rail) HomeTabs(a, titles, s.tab, layout)
        Scaffold(Modifier.weight(1f), containerColor = palette.background, contentColor = palette.onSurface,
            bottomBar = { if (tabs && !layout.rail) HomeTabs(a, titles, s.tab, layout) }
        ) { inset ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(inset).consumeWindowInsets(inset).imePadding(),
                contentAlignment = Alignment.TopCenter) {
                val narrow = maxWidth / density.fontScale < 320.dp
                val short = maxHeight < 320.dp
                val showHeader = !typing || maxHeight > 340.dp
                val limit = if (!editing && (s.page == 0 || s.page == 2)) 1040.dp else 680.dp
                Column(Modifier.widthIn(max = limit).fillMaxSize().padding(horizontal = if (narrow) 12.dp else 16.dp)) {
                    if (s.error) Text(l("Không cập nhật được lịch sử trên máy.", "Local history could not be updated."), color = palette.error)
                    if (editing) ProfileScreen(a,m,p)
                    else {
                        val settingsScroll = if (s.page == 3) rememberScrollState() else null
                        if (showHeader) {
                            val title = when (s.page) {
                                0 -> p.assistant
                                6 -> l("Lái xe","Driving")
                                else -> titles[s.tab]
                            }
                            PageHeader(a,m,s,title,titles[3],narrow,short) {
                                if (settingsScroll != null) SettingsJumpMenu(settings, settingsScroll, narrow)
                            }
                        }
                        when (s.page) {
                            0 -> Dashboard(a,s)
                            1,5 -> Chat(a,m,s)
                            2 -> Tools(a)
                            6 -> Driving(a,s)
                            3 -> SettingsPage(a, settings, requireNotNull(settingsScroll))
                        }
                    }
                }
            }
        }
    }
    if(p.ready && s.page==5) History(a,m,s)
}

@Composable private fun SettingsPage(a:MainActivity,settings:LinearLayout,scroll:ScrollState) {
    val colors = palette
    Column(Modifier.fillMaxWidth().verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        AndroidView(
            factory={
                (settings.parent as? android.view.ViewGroup)?.removeView(settings)
                settings
            },
            modifier=Modifier.fillMaxWidth(),
            update={
                a.themeSettings(colors.surface.toArgb(),colors.onSurface.toArgb(),
                    colors.onSurfaceVariant.toArgb(),colors.primary.toArgb(),colors.primaryContainer.toArgb())
            }
        )
        Text("Jovi AI  ·  "+BuildConfig.VERSION_NAME,modifier=Modifier.align(Alignment.CenterHorizontally),
            color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable private fun PageHeader(a:MainActivity,m:HomeModel,s:HomeState,title:String,settingsLabel:String,
                                   narrow:Boolean,short:Boolean, trailing: @Composable () -> Unit) {
    val chat = s.page == 1 || s.page == 5
    val online = if(s.online) l("Tra cứu mạng bật","Online search on") else l("Tra cứu mạng tắt","Online search off")
    Row(Modifier.fillMaxWidth().padding(vertical=if(short) 2.dp else 10.dp),verticalAlignment=Alignment.CenterVertically) {
        if (!chat && !narrow && !short) {
            Avatar(s.profile.avatar)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,
                modifier=Modifier.semantics { heading() },maxLines=if(short) 1 else 2,overflow=TextOverflow.Ellipsis)
            if (!short || chat) Row(verticalAlignment=Alignment.CenterVertically) {
                val dot = if(s.online) palette.primary else palette.onSurfaceVariant
                Box(Modifier.size(7.dp).background(dot,CircleShape))
                Text(online,Modifier.padding(start=6.dp),style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
            }
        }
        if (s.page==0) {
            IconButton(onClick={a.editAssistantName()}) {
                Icon(Icons.Default.Edit,l("Đổi tên trợ lý","Rename assistant"),tint=palette.primary)
            }
        }
        trailing()
        if(chat) ChatActions(a,m,narrow)
        if(s.page!=3 && s.page!=6 && (!narrow || chat)) {
            IconButton(onClick={a.go(3)}){Icon(Icons.Default.Settings,settingsLabel,tint=palette.onSurfaceVariant)}
        }
    }
}

@Composable private fun ChatActions(a:MainActivity,m:HomeModel,narrow:Boolean) {
    val label = l("Chat AI","AI chat")
    if (narrow) {
        IconButton(onClick={a.openAiChat()}) {
            Icon(painterResource(R.drawable.policy_bot),label,tint=palette.primary)
        }
    } else {
        TextButton(onClick={a.openAiChat()},contentPadding=PaddingValues(horizontal=8.dp)) {
            Text(label,fontWeight=titleWeight)
        }
    }
    IconButton(onClick={a.stopTurn();m.page(5)}) { Icon(Icons.Default.DateRange,l("Lịch sử","History")) }
}

@Composable private fun Avatar(id:Int) {
    Surface(shape=CircleShape,color=palette.primaryContainer,modifier=Modifier.size(44.dp)){
        Box(contentAlignment=Alignment.Center){
            Icon(listOf(Icons.Default.Face,Icons.Default.Star,Icons.Default.Favorite,Icons.Default.AccountCircle)[id],null,tint=palette.primary)
        }
    }
}

@Composable internal fun voiceState(mode:String) = when(mode) {
    "preparing" -> l("Đang chuẩn bị mic","Preparing microphone")
    "speaking" -> l("Đang đọc","Speaking")
    "recognizing" -> l("Đang nhận dạng","Recognizing speech")
    "listening" -> l("Đang nghe","Listening")
    else -> l("Đang xử lý","Thinking")
}

@Composable private fun WakeStatus(a:MainActivity,s:HomeState) {
    val warning = s.wakeStatus == R.string.wake_no_signal || s.wakeStatus == R.string.wake_needs_access ||
        s.wakeStatus == R.string.mini_pack_required || s.wakeStatus == R.string.wake_response_blocked ||
        s.wakeStatus == R.string.wake_service_retry || s.wakeStatus == R.string.wake_service_muted ||
        s.wakeStatus == R.string.wake_service_busy
    val caption = when(s.wakeStatus){
        R.string.mini_pack_required -> l("Thiếu gói giọng nói","Voice pack needed")
        R.string.wake_no_signal -> l("Mất tín hiệu","No input")
        R.string.wake_needs_access -> l("Thiếu quyền","Permissions needed")
        R.string.wake_service_preparing -> l("Đang chuẩn bị mic","Starting microphone")
        R.string.wake_service_muted -> l("Mic đang tắt","Microphone muted")
        R.string.wake_service_busy -> l("Mic đang bận","Microphone busy")
        R.string.wake_service_retry -> l("Đang kết nối lại mic","Reconnecting microphone")
        R.string.wake_response_blocked -> l("Thông báo phản hồi bị chặn","Wake notifications blocked")
        R.string.wake_service_command, R.string.wake_service_locked,
        R.string.wake_paused -> l("Nghe nền tạm dừng","Wake paused")
        R.string.wake_panel_ready -> l("Nghe nền bật","Wake on")
        R.string.wake_notification_ready -> l("Qua thông báo","Via notification")
        else -> l("Nghe nền tắt","Wake off")
    }
    val tint = if (warning) palette.onErrorContainer else palette.primary
    val action = l("Mở cài đặt đánh thức","Open wake settings")
    Surface(shape=corners,color=if(warning) palette.errorContainer else palette.surface,
        modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).clip(corners)
            .clickable(role=Role.Button,onClickLabel=action){a.go(3)}) {
        Row(Modifier.padding(horizontal=14.dp,vertical=8.dp),
            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            if (warning) Icon(Icons.Default.Warning,null,modifier=Modifier.size(20.dp),tint=tint)
            else Icon(painterResource(R.drawable.ic_ai_mic),null,modifier=Modifier.size(20.dp),tint=tint)
            Column(Modifier.weight(1f)) {
                Text(caption,style=MaterialTheme.typography.titleSmall,fontWeight=titleWeight,
                    color=if (warning) palette.onErrorContainer else palette.onSurface)
                Text("Mic · " + s.language,style=MaterialTheme.typography.bodySmall,
                    color=if (warning) palette.onErrorContainer else palette.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward,null,tint=tint,modifier=Modifier.size(18.dp))
        }
    }
}

@Composable private fun Dashboard(a:MainActivity,s:HomeState) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val compact = maxHeight < 620.dp || scale > 1.3f
        val split = maxWidth >= 600.dp && maxWidth / scale >= 580.dp
        val actionWidth = if (split) (maxWidth - 24.dp) / 2 else maxWidth
        val oneColumn = actionWidth / scale < (if (LocalVi.current) 265.dp else 304.dp)
        val diameter = when {
            maxHeight < 340.dp -> 112.dp
            compact -> 126.dp
            split -> 186.dp
            else -> 160.dp
        }
        val scroll = rememberScrollState()
        LaunchedEffect(s.busy) { if (s.busy) scroll.scrollTo(0) }
        val body = Modifier.verticalScroll(scroll).padding(vertical = if (compact) 4.dp else 12.dp)
        if (split) {
            Row(body.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VoiceControls(a, s, compact, diameter)
                    if (!s.busy) WakeStatus(a, s)
                }
                Box(Modifier.weight(1f)) { HomeActions(a, s, oneColumn, split = true) }
            }
        } else {
            Column(body.widthIn(max = 660.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VoiceControls(a, s, compact, diameter)
                HomeActions(a, s, oneColumn, split = false)
            }
        }
    }
}

@Composable private fun VoiceControls(a: MainActivity, s: HomeState, compact: Boolean, diameter: Dp) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val busy = s.busy
        val headingText = if (busy) voiceState(s.mode) else s.profile.greeting(LocalVi.current)
        Text(headingText,style=if(compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,
            modifier=Modifier.semantics { heading(); liveRegion=LiveRegionMode.Polite })
        val hint = when {
            s.mode=="preparing" -> l("Chờ tín hiệu rồi nói nhé.","Wait for the cue to speak.")
            s.mode=="speaking" || s.mode=="recognizing" -> ""
            s.mode=="listening" && s.status==a.getString(R.string.listening) ->
                l("Nói lệnh của bạn.","Say your command.")
            s.status.isNotBlank() && s.status!=s.turns.lastOrNull()?.answer -> s.status
            busy -> ""
            s.wakeStatus==R.string.wake_inactive -> l("Muốn gọi “${s.wakeName} ơi” khi dùng ứng dụng khác? Chạm Nghe nền tắt để thiết lập.","To say “Hey ${s.wakeName}” in other apps, tap Wake off to set it up.")
            s.wakeStatus==R.string.wake_needs_access -> l("Chạm bên dưới để kiểm tra quyền mic và thông báo.","Tap below to check mic and notification permissions.")
            else -> a.wakeLabel(s.wakeStatus,s.wakeName)
        }
        // Keep the stop control in place while the transcript wraps onto new lines.
        if (busy) VoicePad(a, s, diameter)
        if (hint.isNotBlank()) Text(hint,color=palette.onSurfaceVariant,textAlign=TextAlign.Center,
            style=MaterialTheme.typography.bodyLarge,
            maxLines=if(s.mode=="listening") 3 else Int.MAX_VALUE, overflow=TextOverflow.Ellipsis,
            modifier=Modifier.padding(top=4.dp,bottom=6.dp).semantics {
                // Do not interrupt dictation by reading every partial recognition aloud.
                if (!busy) liveRegion=LiveRegionMode.Polite
            })
        if (!busy) VoicePad(a, s, diameter)
    }
}

@Composable private fun VoicePad(a: MainActivity, s: HomeState, diameter: Dp) {
    Orb(s, diameter) { a.tapMic(s.mode, s.page) }
    if (s.mode == "speaking") {
        OutlinedButton(onClick = { a.stopTurn() }, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
            Text(l("Dừng đọc", "Stop speaking"))
        }
    }
}

@Composable private fun HomeActions(a: MainActivity, s: HomeState, oneColumn: Boolean, split: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick={a.input(null,"")},shape=corners,modifier=Modifier.fillMaxWidth(),
            border=BorderStroke(1.dp,palette.outlineVariant)) {
            Row(Modifier.padding(horizontal=16.dp,vertical=15.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.widget_type),null,tint=palette.primary)
                Text(l("Nhập lệnh hoặc câu hỏi","Type a command or question"),
                    Modifier.weight(1f).padding(horizontal=12.dp),color=palette.onSurfaceVariant)
                Icon(Icons.AutoMirrored.Filled.Send,null,tint=palette.primary,modifier=Modifier.size(20.dp))
            }
        }
        FilledTonalButton(onClick={a.openAiChat()},shape=corners,
            colors=ButtonDefaults.filledTonalButtonColors(containerColor=palette.primaryContainer,
                contentColor=palette.onPrimaryContainer),
            modifier=Modifier.fillMaxWidth().padding(top=10.dp).heightIn(min=52.dp)) {
            Icon(painterResource(R.drawable.policy_bot),null)
            Spacer(Modifier.width(10.dp))
            Text(l("Trò chuyện AI trên máy","On-device AI chat"),style=MaterialTheme.typography.titleMedium,
                fontWeight=titleWeight,textAlign=TextAlign.Center)
        }
        if (!split && !s.busy) {
            Spacer(Modifier.height(10.dp))
            WakeStatus(a,s)
        }
        Row(Modifier.fillMaxWidth().padding(top=6.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(l("Thao tác nhanh","Quick actions"),Modifier.weight(1f).semantics { heading() },
                fontWeight=titleWeight,style=MaterialTheme.typography.titleMedium)
            TextButton(onClick={a.go(2)}){Text(l("Xem thêm","More"))}
        }
        val labels = listOf(l("Sổ tay","Planner"),l("Tài liệu","Documents"),l("Kịch bản","Routines"),l("Sức khỏe","Health"))
        val icons = listOf(Icons.Default.DateRange,Icons.Default.Search,Icons.Default.PlayArrow,Icons.Default.Favorite)
        val toolIds = listOf(0,1,2,4)
        for (group in toolIds.indices.chunked(if(oneColumn) 1 else 2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom=10.dp),
                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                for (i in group) Surface(onClick={a.openTool(toolIds[i])},shape=corners,
                    modifier=Modifier.weight(1f).fillMaxHeight()) {
                    Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(icons[i],null,tint=palette.primary,
                            modifier=Modifier.background(palette.primaryContainer,CircleShape).padding(7.dp).size(20.dp))
                        Text(labels[i],Modifier.padding(start=10.dp),fontWeight=titleWeight,
                            style=MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        TextButton(onClick={a.startSystemVoice()},modifier=Modifier.heightIn(min=48.dp)) {
            Icon(painterResource(R.drawable.ic_ai_mic),null,Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(l("Dùng mic Android · Có thể dùng mạng","Use Android mic · May use network"),textAlign=TextAlign.Center)
        }
    }
}

@Composable private fun Status(message:String){
    Text(message,color=palette.primary,modifier=Modifier.padding(vertical=10.dp).semantics { liveRegion=LiveRegionMode.Polite })
}

@Composable private fun Tools(a:MainActivity){
    val tools=listOf(
        l("Sổ tay","Planner") to l("Ghi chú, công việc và lịch nhắc","Notes, tasks and recurring reminders"),
        l("Tài liệu và ảnh","Documents and images") to l("Đọc, dịch và ôn tập từ ảnh, PDF, Word, PowerPoint và văn bản","Read, translate and study images, PDFs, Word, PowerPoint and text files"),
        l("Kịch bản","Routines") to l("Tạo và chạy một chuỗi thao tác","Build and run a sequence of actions"),
        l("Giờ ngủ","Bedtime") to l("Chọn giờ thức dậy","Choose your wake-up time"),
        l("Sức khỏe","Health") to "Health Connect",
        l("Đọc văn bản","Read aloud") to l("Nghe tài liệu trên máy","Listen to a file on your phone"),
        l("Thông báo","Notifications") to l("Đọc tin nhắn đã cho phép","Read permitted messages"),
        l("Lái xe","Driving") to l("Nút nói lớn, chuẩn bị đường đi trước khi lái","Large voice button and route setup before departure")
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth / LocalDensity.current.fontScale >= 600.dp) 2 else 1
        LazyVerticalGrid(columns = GridCells.Fixed(columns), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
            item {
                ToolRow(a,8,l("Tóm tắt trò chuyện","Conversation summary"),
                    l("Nghe trực tiếp, chọn tin nhắn hoặc dán đoạn chat","Listen live, pick messages or paste a chat"))
            }
            gridItemsIndexed(tools) { i, (name, hint) -> ToolRow(a, i, name, hint) }
        }
    }
}

@Composable private fun ToolRow(a: MainActivity,i:Int,name:String,hint:String) {
    Surface(onClick={a.openTool(i)},shape=corners,modifier=Modifier.fillMaxWidth()){
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)){
                Text(name,fontSize=17.sp,fontWeight=titleWeight)
                Text(hint,color=palette.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward,null,tint=palette.primary)
        }
    }
}

@Composable private fun Driving(a:MainActivity,s:HomeState) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)){
        Text(l("Chỉ chạm màn hình khi đã đỗ xe an toàn.","Only touch the screen when safely parked."),
            color=palette.onSurfaceVariant)
        VoicePad(a, s, 180.dp)
        if (s.status.isNotBlank()) {
            // Never auto-read partial speech into an open microphone.
            if (s.mode == "listening" || s.mode == "speaking") Text(s.status)
            else Status(s.status)
        }
        Button(onClick={a.submit("driving mode")},modifier=Modifier.fillMaxWidth().heightIn(min=64.dp)){
            Text(l("Thiết lập chuyến đi","Set up drive"),fontSize=19.sp)
        }
        OutlinedButton(onClick={a.stopTurn();a.go(2)},modifier=Modifier.fillMaxWidth().heightIn(min=64.dp)){
            Text(l("Thoát chế độ lái xe","Exit driving mode"),fontSize=19.sp)
        }
    }
}

private val examples = listOf(R.string.example_time,R.string.example_help,R.string.example_timer,
    R.string.example_draft,R.string.example_battery,R.string.example_music,R.string.example_weather,
    R.string.example_tomorrow,R.string.example_reminder,R.string.example_search)

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Exchange(a:MainActivity,turn:Turn) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(turn.question.isNotBlank()) {
            Surface(Modifier.align(Alignment.End).padding(start=26.dp),
                shape=RoundedCornerShape(18.dp,18.dp,4.dp,18.dp),color=palette.primaryContainer) {
                Text(turn.question,Modifier.padding(horizontal=16.dp,vertical=12.dp),color=palette.onSurface)
            }
        }
        Surface(shape=RoundedCornerShape(4.dp,18.dp,18.dp,18.dp),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal=16.dp).padding(top=14.dp,bottom=4.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.policy_bot),null,tint=palette.primary,modifier=Modifier.size(20.dp))
                    Text(turn.speaker,Modifier.padding(start=8.dp),style=MaterialTheme.typography.titleSmall,
                        fontWeight=titleWeight,color=palette.primary)
                }
                Text(turn.answer,style=MaterialTheme.typography.bodyLarge,modifier=Modifier.padding(vertical=8.dp))
                HorizontalDivider(color=palette.outlineVariant)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick={a.readAloud(turn.answer)}) {
                        Icon(Icons.Default.PlayArrow,null,Modifier.size(18.dp))
                        Text(l("Đọc lại","Read aloud"),Modifier.padding(start=4.dp))
                    }
                    if(turn.question.isNotBlank()) TextButton(onClick={a.input(null,turn.question)}) {
                        Icon(painterResource(R.drawable.widget_type),null,Modifier.size(18.dp))
                        Text(l("Sửa lệnh","Edit"),Modifier.padding(start=4.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Chat(a:MainActivity,m:HomeModel,s:HomeState) {
    val scroll=rememberLazyListState()
    val busy=s.busy
    val list=s.turns
    val showStatus=!busy && s.status.isNotBlank() && list.none { it.answer==s.status }
    val hasTranscript=s.transcript.isNotBlank()
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,verticalArrangement=Arrangement.spacedBy(10.dp),
            contentPadding=PaddingValues(vertical=10.dp)) {
            if(list.isEmpty() && !hasTranscript && !showStatus && !busy) {
                item {
                    Column(Modifier.padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(s.profile.introduce(LocalVi.current),style=MaterialTheme.typography.titleLarge,fontWeight=titleWeight)
                        Text(l("Chọn một câu mẫu để chỉnh sửa trước khi gửi.","Choose an example to edit before sending."),
                            style=MaterialTheme.typography.bodyMedium,color=palette.onSurfaceVariant)
                    }
                }
                items(examples) { id ->
                    val example = a.getString(id)
                    Surface(onClick={a.input(null,example)},shape=corners,modifier=Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal=16.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(example,Modifier.weight(1f).padding(end=12.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward,null,tint=palette.primary,modifier=Modifier.size(20.dp))
                        }
                    }
                }
            }
            items(list) { turn -> Exchange(a,turn) }
            if(list.isNotEmpty() && !busy && !hasTranscript && !showStatus) item {
                val current=list.last().question
                val suggestions=remember(current,list.size,LocalVi.current) {
                    val music=MusicMemory.parse(current)?.mode()
                    if(current.isEmpty()) emptyList() else when {
                        music==MusicMemory.Mode.SAVE || music==MusicMemory.Mode.READ ->
                            if(PersonalMemory.enabled(a) && MusicMemory.read(a)!=null) listOf("Bật nhạc yêu thích" to "Play my favorite music","Quên nhạc yêu thích" to "Forget my favorite music") else emptyList()
                        DeviceInput.isBattery(current) -> listOf("Còn âm lượng?" to "What about volume?", "Pin còn bao nhiêu?" to "Battery level")
                        QuestionRoute.classify(current)==QuestionRoute.TIME -> listOf("Còn ngày?" to "What about the date?")
                        else -> emptyList()
                    }
                }
                if(suggestions.isNotEmpty()) FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    suggestions.forEach { (v,e) ->
                        val command=l(v,e)
                        AssistChip(onClick={m.draft=command},label={Text(command)})
                    }
                }
            }
            if(hasTranscript) item { Text(s.transcript,fontWeight=titleWeight) }
            if(showStatus) item { Status(s.status) }
        }
        LaunchedEffect(list.lastOrNull(),s.transcript,s.status.takeIf { showStatus }){
            val last = list.lastIndex + (if(hasTranscript) 1 else 0) + (if(showStatus) 1 else 0)
            if(last >= 0) scroll.scrollToItem(last)
        }
        if (busy) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    val listening = s.mode == "listening"
                    val progress = when {
                        s.mode == "speaking" -> l("Đang đọc · Chạm mic để nói", "Speaking · Tap mic to interrupt")
                        s.status.isNotBlank() -> s.status
                        else -> voiceState(s.mode)
                    }
                    Text(progress, color = palette.primary, fontWeight = titleWeight,
                        maxLines = if (listening) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics {
                            // Avoid speaking each partial transcript back into a live microphone.
                            if (!listening) liveRegion = LiveRegionMode.Polite
                        })
                    if (voiceMotionAllowed(s.profile.reduceMotion)) {
                        when (s.mode) {
                            "listening" -> ChatMicTrace()
                            "speaking" -> PlaybackTrace()
                            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
                OutlinedButton(onClick={a.stopTurn()}) { Text(l("Dừng","Stop")) }
            }
        }
        ChatInput(a,m,s)
    }
}

@Composable private fun ChatInput(a:MainActivity,m:HomeModel,s:HomeState) {
    val busy = s.busy
    val focus = LocalFocusManager.current
    var draft by m::draft
    val vi=LocalVi.current
    // A suggestion only updates the editable draft. Nothing is submitted by tapping it.
    val typed = draft
    val guess by produceState<String?>(null,typed,vi,busy) {
        value=null
        if (!busy && typed.length in 6..100) {
            val input=typed
            kotlinx.coroutines.delay(320)
            val proposal=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                if (PersonalMemory.parse(input)!=null || NaturalPhrases.suggestion(input)!=null || Recall.query(input)!=null ||
                    !IntentSuggestion.allowed(input) || QuestionRoute.classify(input)!=QuestionRoute.NONE ||
                    DeviceCommands.handles(input) || NaturalPhrases.rewrite(input)!=input) null
                else LocalSuggestion.match(input,vi)
            }
            if(input==draft && !proposal.equals(input,true)) value=proposal
        }
    }
    guess?.let { proposal ->
        TextButton(onClick={if (draft==typed) draft=proposal},modifier=Modifier.fillMaxWidth()){
            Text(a.getString(R.string.local_guess,proposal),maxLines=2,overflow=TextOverflow.Ellipsis)
        }
    }
    val tooLong = draft.trim().length > CommandSession.MAX_REQUEST
    fun send(){
        if(!tooLong && draft.isNotBlank() && a.submit(draft)) {
            draft = ""
            focus.clearFocus()
        }
    }
    if (tooLong) Text(l("Tối đa 500 ký tự. Hãy rút gọn yêu cầu.",
        "Use at most 500 characters."), color=palette.error)
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        OutlinedTextField(value=draft,onValueChange={draft=it},singleLine=true,isError=tooLong,
            modifier=Modifier.weight(1f).sendOnEnter { send() },shape=corners,
            placeholder={ Text(l("Nhập yêu cầu","Ask anything"),maxLines=1,overflow=TextOverflow.Ellipsis) },
            colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=palette.surface,focusedContainerColor=palette.surface),
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send,autoCorrectEnabled=false),
            keyboardActions=KeyboardActions(onSend={send()}),
            trailingIcon={IconButton(onClick={send()},enabled=!tooLong && draft.isNotBlank()){Icon(Icons.AutoMirrored.Filled.Send,l("Gửi","Send"))}})
        Spacer(Modifier.width(6.dp))
        val speaking = s.mode == "speaking"
        val micLabel = if (speaking) l("Ngắt lời và nói", "Interrupt and speak") else l("Nói", "Speak")
        // Stop is already available in the progress row. Keep this slot stable
        // while recognizing so a second tap cannot unexpectedly re-open the mic.
        FilledIconButton(onClick = { focus.clearFocus(); a.tapMic(s.mode, s.page) }, enabled = !busy || speaking,
            modifier = Modifier.size(50.dp)) {
            Icon(painterResource(R.drawable.ic_ai_mic), micLabel)
        }
    }
}

@Composable private fun History(a:MainActivity,m:HomeModel,s:HomeState) {
    var filter by remember {mutableStateOf("")}
    var confirm by remember {mutableStateOf(false)}
    val dismiss={m.page(1)}
    val matches = remember(s.saved, filter) {
        s.saved.asReversed().filter { it.question.contains(filter,true) || it.answer.contains(filter,true) }
    }
    AlertDialog(onDismissRequest=dismiss,title={Text(l("Lịch sử","History"))},text={
        LazyColumn(Modifier.heightIn(max=420.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                if(s.error) Text(l("Không thể cập nhật kho lưu trữ.","Unable to update local storage."),color=palette.error)
                Text(if(s.profile.keepHistory)l("Tối đa 30 mục hỏi đáp mạng trong 7 ngày. Chọn một câu để sửa và hỏi lại.","Up to 30 online answers over 7 days. Tap to edit a question.")
                    else l("Chưa bật lưu lịch sử. Bạn có thể bật trong phần cá nhân hóa.","History is off. Turn it on in your profile."))
                if(s.profile.keepHistory) Text(l("Thử hỏi “Tìm trong lịch sử về Hà Nội”.","Try “Search my history for Hanoi”."),style=MaterialTheme.typography.bodySmall)
            }
            if(s.saved.isNotEmpty()) {
                item {
                    OutlinedTextField(value=filter,onValueChange={filter=it},singleLine=true,label={Text(l("Tìm kiếm","Search"))})
                    if(matches.isEmpty()) Text(l("Không có kết quả phù hợp.", "No matching results."))
                }
                itemsIndexed(matches) { index,item ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(role=Role.Button) {dismiss();a.input(null,item.question)}.padding(vertical=12.dp)) {
                            Text(item.question,fontWeight=titleWeight)
                            Text(item.answer,maxLines=3,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick={m.remove(item)}){Icon(Icons.Default.Delete,l("Xóa tra cứu","Delete lookup")+" "+(index+1))}
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=dismiss){Text(l("Đóng","Close"))}},
    dismissButton={TextButton(onClick={confirm=true}){Text(l("Xóa tất cả","Clear all"))}})
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text(l("Xóa cả hội thoại, bản nháp và lịch sử?","Clear chat, draft and history?"))},
        confirmButton={TextButton(onClick={a.stopTurn();m.clearHistory();confirm=false;dismiss()}){Text(l("Xóa","Delete"))}},
        dismissButton={TextButton(onClick={confirm=false}){Text(l("Hủy","Cancel"))}})
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Choices(label:String,values:List<String>,selected:Int,onSelect:(Int)->Unit){
    Text(label,fontWeight=titleWeight,modifier=Modifier.padding(top=6.dp))
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        values.forEachIndexed { i,text -> FilterChip(selected=selected==i,onClick={onSelect(i)},label={Text(text)}) }
    }
}

@Composable private fun ProfileScreen(a:MainActivity,m:HomeModel,initial:AssistantProfile){
    var draft by m::profileDraft
    var confirm by remember {mutableStateOf(false)}
    val invalidName=remember(draft.assistant) { AssistantProfile.clean(draft.assistant).isBlank() }
    val invalidOwner=remember(draft.owner) { draft.owner.isNotBlank() && AssistantProfile.clean(draft.owner).isBlank() }
    val first=!initial.ready
    val cleanName=AssistantProfile.clean(draft.assistant)
    val supported=WakeAlias.supports(cleanName)
    // An alias is a vocabulary choice. Only an explicit mic switch can change consent.
    var useName by rememberSaveable { mutableStateOf(WakeAlias.selected(a).isNotEmpty()) }
    var wakeChange by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val background = wakeChange ?: WakeService.requested(a)
    fun save(profile:AssistantProfile, skip:Boolean=false){
        m.save(profile)
        if (!skip) WakeAlias.setEnabled(a, useName && supported)
        m.page(if(first)0 else 3)
        a.updateWakeOptions()
        if (!skip) wakeChange?.let { a.changeBackgroundWake(it) }
        a.handleShortcut()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(verticalAlignment=Alignment.CenterVertically) {
            Avatar(draft.avatar)
            Text("Jovi AI",fontWeight=titleWeight,fontSize=18.sp,modifier=Modifier.padding(start=12.dp).weight(1f))
            TextButton(onClick={if(first)save(initial, skip=true) else m.page(3)}){Text(if(first)l("Bỏ qua","Skip") else l("Hủy","Cancel"))}
        }
        Text(if(first)l("Bạn muốn gọi mình là gì?","What should you call me?") else l("Cá nhân hóa","Make it yours"),fontSize=27.sp,lineHeight=34.sp,fontWeight=FontWeight.Bold)
        Text(l("Tên được lưu trên máy. Bạn có thể đổi lại bằng nút bút chì ở Trang chủ.","Saved on your device. Use the pencil on Home to rename me later."),color=palette.onSurfaceVariant)
        OutlinedTextField(draft.assistant,{
            val next = it.take(32)
            val nextName = AssistantProfile.clean(next)
            if (!nextName.equals(cleanName, true)) {
                // Typing a new supported name and choosing it from the list behave alike.
                // Restoring the saved name keeps its previous choice, including opt-out.
                useName = if (initial.assistant.equals(nextName, true)) WakeAlias.selected(a).isNotEmpty()
                          else WakeAlias.supports(nextName)
            }
            draft=draft.copy(assistant=next)
        },Modifier.fillMaxWidth(),singleLine=true,isError=invalidName,label={Text(l("Tên trợ lý","Assistant name"))})
        if (supported) {
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(
                value=useName,role=Role.Switch,onValueChange={useName=it}
            ),verticalAlignment=Alignment.CenterVertically) {
                Text(l("Dùng câu gọi “$cleanName ơi”","Use “Hey $cleanName”"),Modifier.weight(1f))
                Switch(useName,onCheckedChange=null)
            }
        }
        if(!invalidName) Text(when {
            cleanName.equals("Jovi",true) -> l("Có thể gọi “Jovi ơi”, “Hey Jovi” hoặc “Jovi Jovi”.","Say “Hey Jovi”, “Jovi ơi” or “Jovi Jovi”.")
            supported && useName -> l("Khi bật nghe nền, bạn có thể gọi “$cleanName ơi” hoặc “Jovi ơi”.","With background listening on, say “Hey $cleanName” or “Hey Jovi”.")
            supported -> l("Bật tùy chọn trên để dùng tên này khi nghe nền.","Turn on the option above to use this wake name.")
            else -> l("Tên này dùng để hiển thị. Bạn vẫn gọi được “Jovi ơi” hoặc chọn một tên hỗ trợ bên dưới.","This is a display name. Say “Hey Jovi” or choose a supported name below.")
        },style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
        if (!invalidName && (supported || cleanName.equals("Jovi", true))) {
            OutlinedButton(onClick={a.stopTurn(); WakeAlias.preview(a, cleanName)},
                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Text(a.getString(R.string.alias_preview_title, cleanName))
            }
        }
        var menu by remember {mutableStateOf(false)}
        Box {
            TextButton(onClick={menu=true}){Text(l("Chọn tên hỗ trợ đánh thức","Choose a supported wake name"))}
            DropdownMenu(expanded=menu,onDismissRequest={menu=false},modifier=Modifier.heightIn(max=260.dp)) {
                WakeAlias.options().forEach { name ->
                    DropdownMenuItem(text={Text(name)},onClick={
                        draft=draft.copy(assistant=name)
                        useName=true
                        menu=false
                    })
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(
            value=background,role=Role.Switch,onValueChange={wakeChange=it}
        ),verticalAlignment=Alignment.CenterVertically){
            Text(l("Nghe nền khi dùng ứng dụng khác","Listen while using other apps"),Modifier.weight(1f))
            Switch(background,onCheckedChange=null)
        }
        Text(if (background) l(
            "Jovi cần micro và thông báo. Khi máy đã mở khóa, hãy gọi rồi chạm thông báo để nói lệnh. Bật Trợ năng trong Cài đặt Jovi nếu muốn dùng khung nổi.",
            "Allow the microphone and notifications. When unlocked, say the wake phrase and tap the notification. For a floating panel, set up Accessibility in Jovi settings."
        ) else l("Micro sẽ không tự bật khi lưu tên. Để gọi sau khi rời Jovi, hãy bật nghe nền.",
            "To wake Jovi by voice after leaving the app, turn on background listening."),
            style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
        OutlinedTextField(draft.owner,{draft=draft.copy(owner=it.take(32))},Modifier.fillMaxWidth(),singleLine=true,isError=invalidOwner,label={Text(l("Tên bạn (tùy chọn)","Your name (optional)"))})
        if(invalidName||invalidOwner)Text(l("Nhập tên có chữ cái, tối đa 32 ký tự và tránh số riêng tư.","Enter a name with letters, up to 32 characters. Avoid private numbers."),color=palette.error)
        else Surface(color=palette.primaryContainer,shape=corners,modifier=Modifier.fillMaxWidth()){
            Text(draft.introduce(LocalVi.current),Modifier.padding(16.dp),color=palette.onSurface)
        }
        if(first) Button(onClick={save(draft)},enabled=!invalidName&&!invalidOwner,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(l("Bắt đầu","Get started"))}
        if (!first) {
            Button(onClick={if(initial.keepHistory && !draft.keepHistory)confirm=true else save(draft)},
                enabled=!invalidName&&!invalidOwner,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){
                Text(l("Lưu tên trợ lý","Save assistant name"))
            }
            PersonalMemoryCard(a)
        }
        if(LocalVi.current) Choices("Xưng hô",listOf("Mình – Bạn","Tớ – Cậu","Em – Anh chị","Tôi – Bạn"),draft.style){draft=draft.copy(style=it)}
        Choices(l("Giao diện","Appearance"),listOf(l("Hệ thống","System"),l("Sáng","Light"),l("Tối","Dark")),draft.theme){draft=draft.copy(theme=it)}
        Choices(l("Màu chủ đạo","Accent"),listOf(l("Ngọc bích","Jade"),l("Tím","Violet"),l("Xanh biển","Ocean")),draft.accent){draft=draft.copy(accent=it)}
        Text(l("Ảnh đại diện","Avatar"),fontWeight=titleWeight)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            repeat(4){i->
                val description = listOf(l("Khuôn mặt","Face"),l("Ngôi sao","Star"),l("Trái tim","Heart"),l("Chân dung","Portrait"))[i]
                Box(Modifier.border(2.dp,if(i==draft.avatar)palette.primary else Color.Transparent,CircleShape)
                    .clip(CircleShape).clickable {draft=draft.copy(avatar=i)}.padding(5.dp).semantics {
                        contentDescription=description;selected=draft.avatar==i
                    }) { Avatar(i) }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(
            value=draft.reduceMotion,role=Role.Switch,onValueChange={draft=draft.copy(reduceMotion=it)}
        ),verticalAlignment=Alignment.CenterVertically){
            Text(l("Giảm chuyển động","Reduce motion"),Modifier.weight(1f))
            Switch(draft.reduceMotion,onCheckedChange=null)
        }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(
            value=draft.keepHistory,role=Role.Switch,onValueChange={draft=draft.copy(keepHistory=it)}
        ),verticalAlignment=Alignment.CenterVertically){
            Text(l("Lưu hỏi đáp mạng trên máy","Keep online Q&A on this device"),Modifier.weight(1f))
            Switch(draft.keepHistory,onCheckedChange=null)
        }
        Text(l("Tối đa 30 câu hỏi đáp trong 7 ngày. Tắt để xóa lịch sử đã lưu.","Keep up to 30 questions and answers for 7 days. Turn off to erase saved history."),color=palette.onSurfaceVariant)
        Button(onClick={if(initial.keepHistory && !draft.keepHistory)confirm=true else save(draft)},enabled=!invalidName&&!invalidOwner,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){
            Text(l("Lưu thay đổi","Save changes"))
        }
        TextButton(onClick={draft=draft.copy(assistant="Jovi",avatar=0)}){Text(l("Khôi phục tên Jovi","Restore name to Jovi"))}
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(l("Xóa lịch sử đã lưu?","Erase saved history?"))},confirmButton={TextButton(onClick={save(draft)}){Text(l("Xóa và lưu","Erase and save"))}},
        dismissButton={TextButton(onClick={confirm=false}){Text(l("Hủy","Cancel"))}})
}
