package vn.jovi.assistant

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

import android.widget.LinearLayout
import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*


import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.*

private val titleWeight=FontWeight.SemiBold
private val corners=RoundedCornerShape(22.dp)
private val LocalVi=staticCompositionLocalOf { false }
@Composable internal fun l(vi:String,en:String)=if(LocalVi.current) vi else en
private val palette @Composable get()=MaterialTheme.colorScheme
private val sample=mutableFloatStateOf(0f)

object HomeUi {
    @JvmStatic fun meter(level:Float){sample.floatValue=level.coerceIn(0f,1f)}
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
    val primary=if(dark) listOf(0xff69e0c0,0xffc1b6ff,0xff91cbff) else listOf(0xff076751,0xff6042be,0xff175aa0)
    val tint=Color(primary[p.accent])
    val scheme=if(dark) darkColorScheme(primary=tint,onPrimary=Color(0xff0c1d23),
        surface=Color(0xff192632),background=Color(0xff0e1823),onSurface=Color(0xffedf5fc),
        onSurfaceVariant=Color(0xffbfccd8),surfaceVariant=Color(0xff233444),
        primaryContainer=tint.copy(alpha=.13f),onPrimaryContainer=tint)
    else lightColorScheme(primary=tint,onPrimary=Color.White,surface=Color.White,
        background=Color(0xfff3f7f6),onSurface=Color(0xff132c32),onSurfaceVariant=Color(0xff506369),
        surfaceVariant=Color(0xffe6eeed),primaryContainer=tint.copy(alpha=.10f),onPrimaryContainer=tint)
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

@Composable private fun Shell(a:MainActivity,m:HomeModel,s:HomeState,settings:LinearLayout){
    val p=s.profile
    val titles=listOf(l("Trang chủ","Home"),l("Hội thoại","Chat"),l("Tiện ích","Tools"),l("Cài đặt","Settings"))
    val icons=listOf(Icons.Default.Home, Icons.Default.Email, Icons.AutoMirrored.Filled.List, Icons.Default.Settings)
    val editing=!p.ready || s.page==4
    BackHandler(p.ready && s.page!=0) {
        if(s.page==4) m.page(3) else if(s.page==6) {a.stopTurn();a.go(2)} else a.go(0)
    }
    Scaffold(containerColor=palette.background,contentColor=palette.onSurface,
        bottomBar={
            if(!editing && s.page!=6) NavigationBar(containerColor=palette.surface,tonalElevation=0.dp) {
                titles.forEachIndexed { i,title ->
                    NavigationBarItem(selected=s.page==i,onClick={a.go(i)},
                        icon={Icon(icons[i],null)},label={ Text(title,fontSize=12.sp) },
                        colors=NavigationBarItemDefaults.colors(indicatorColor=palette.primaryContainer,selectedIconColor=palette.primary,selectedTextColor=palette.primary))
                }
            }
        }) { inset ->
        Box(Modifier.fillMaxSize().padding(inset).imePadding(),contentAlignment=Alignment.TopCenter) {
            Column(Modifier.widthIn(max=650.dp).fillMaxSize().padding(horizontal=19.dp)){
                if(s.error) Text(l("Không cập nhật được lịch sử trên máy.","Local history could not be updated."),color=palette.error)
                if(editing) ProfileScreen(a,m,p)
                else {
                    Row(Modifier.fillMaxWidth().padding(top=12.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
                        Avatar(p.avatar)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if(s.page==0) p.assistant else if(s.page==6) l("Lái xe","Driving") else titles[if(s.page==5)1 else s.page],maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,fontSize=22.sp,fontWeight=FontWeight.Bold)
                            Text(if(s.online) l("Tra cứu mạng bật","Online search on") else l("Tra cứu mạng tắt","Online search off"),
                                style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
                        }
                        if(s.page==1) TextButton(onClick={a.openAiChat()}) { Text(l("Chat AI","AI chat")) }
                        if(s.page==1) IconButton(onClick={a.stopTurn();m.page(5)}){Icon(Icons.Default.DateRange,l("Lịch sử","History"))}
                        if(s.page!=3 && s.page!=6) IconButton(onClick={a.go(3)}){Icon(Icons.Default.Settings,titles[3])}
                    }
                    when(s.page){
                        0 -> Dashboard(a,s)
                        1,5 -> Chat(a,m,s)
                        2 -> Tools(a)
                        6 -> Driving(a,s)
                        3 -> Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                            Text(l("Tùy chỉnh trợ lý, giọng nói và quyền truy cập.","Personalize your assistant, speech and permissions."),color=palette.onSurfaceVariant)
                            AndroidView(factory={ (settings.parent as? android.view.ViewGroup)?.removeView(settings);settings },modifier=Modifier.fillMaxWidth())
                            Text("Jovi AI  ·  "+BuildConfig.VERSION_NAME,color=palette.onSurfaceVariant,fontSize=13.sp)
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
    if(p.ready && s.page==5) History(a,m,s)
}

@Composable private fun Avatar(id:Int) {
    Surface(shape=CircleShape,color=palette.primaryContainer,modifier=Modifier.size(44.dp)){
        Box(contentAlignment=Alignment.Center){
            Icon(listOf(Icons.Default.Face,Icons.Default.Star,Icons.Default.Favorite,Icons.Default.AccountCircle)[id],null,tint=palette.primary)
        }
    }
}

@Composable private fun Orb(s:HomeState,action:()->Unit){
    val busy=s.mode!="idle"
    val tint=palette.primary
    val shade=if(tint.luminance()>.4f) tint else lerp(tint,Color.White,.35f)
    val label=if(busy) l("Dừng","Stop") else l("Chạm để nói","Tap to speak")
    val animation = if (!s.profile.reduceMotion) {
        val cycle = rememberInfiniteTransition(label = "orb")
        cycle.animateFloat(0f, 2f * PI.toFloat(),
            infiniteRepeatable(tween(if (busy) 1500 else 4600, easing = LinearEasing)), label = "wave")
    } else null
    Box(Modifier.size(164.dp).clip(CircleShape).clickable(onClickLabel=label,onClick=action)
        .semantics {contentDescription=label;role=Role.Button},contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()){
            // Read fast-changing state during drawing, without recomposing the controls.
            val phase = animation?.value ?: 0f
            val loudness = if (animation != null && s.mode == "listening") sample.floatValue else 0f
            val r=size.minDimension/2
            val breath=(.5f+.5f*sin(phase))
            drawCircle(shade.copy(alpha=.11f),r*(.89f+.07f*breath+.04f*loudness))
            drawCircle(shade.copy(alpha=.23f),r*(.79f+.035f*breath))
            drawCircle(Brush.radialGradient(listOf(lerp(shade,Color.White,.28f),shade,lerp(tint,Color(0xff102736),.55f)),
                center=Offset(r*.68f,r*.50f),radius=1.28f*r),radius=r*.704f)
            if(s.mode=="thinking"){
                drawArc(shade,phase*180f/PI.toFloat(),104f,false,Offset(r*.16f,r*.16f),
                    androidx.compose.ui.geometry.Size(1.68f*r,1.68f*r),style=androidx.compose.ui.graphics.drawscope.Stroke(r*.035f))
            }
            for(i in -4..4){
                val x=r+i*r*.102f
                val amp=.08f+(.28f-.055f*abs(i))*(.55f+.3f*cos(phase+i*1.55f)+.75f*loudness)
                drawLine(Color(0xfff7fffc),Offset(x,r-amp*r),Offset(x,r+amp*r),r*.044f,StrokeCap.Round)
            }
        }
    }
    Text(label,color=tint,fontWeight=titleWeight,fontSize=15.sp)
}

@Composable private fun Dashboard(a:MainActivity,s:HomeState) {
    val p=s.profile
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally){
        Spacer(Modifier.height(15.dp))
        Text(p.greeting(LocalVi.current),fontSize=27.sp,fontWeight=FontWeight.Bold,lineHeight=34.sp)
        Text(l("Hôm nay bạn cần gì?","What can I help with?"),color=palette.onSurfaceVariant,modifier=Modifier.padding(top=4.dp))
        Spacer(Modifier.height(12.dp))
        Orb(s) { if(s.mode!="idle")a.stopTurn() else a.startListeningWithPermission() }
        if(s.status.isNotEmpty() && s.mode!="speaking" && s.status!=s.turns.lastOrNull()?.answer) Status(s.status)
        Spacer(Modifier.height(18.dp))
        Surface(onClick={a.input(null,"")},shape=corners,modifier=Modifier.fillMaxWidth()){
            Row(Modifier.padding(horizontal=18.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Default.Edit,null,tint=palette.primary)
                Text(l("Nhập lệnh hoặc câu hỏi","Type a command or question"),Modifier.weight(1f).padding(horizontal=12.dp),color=palette.onSurfaceVariant)
                Icon(Icons.AutoMirrored.Filled.Send,null,tint=palette.primary)
            }
        }
        FilledTonalButton(onClick={a.openAiChat()},modifier=Modifier.fillMaxWidth().padding(top=10.dp)) {
            Text(l("Trò chuyện AI trên máy","On-device AI chat"))
        }
        Row(Modifier.fillMaxWidth().padding(top=12.dp),verticalAlignment=Alignment.CenterVertically){
            Text(l("Thao tác nhanh","Quick actions"),Modifier.weight(1f),fontWeight=titleWeight,fontSize=18.sp)
            TextButton(onClick={a.go(2)}){Text(l("Xem thêm","More"))}
        }
        val labels=listOf(l("Sổ tay","Planner"),l("Tài liệu","Documents"),l("Kịch bản","Routines"),l("Sức khỏe","Health"))
        val icons=listOf(Icons.Default.DateRange,Icons.Default.Search,Icons.Default.PlayArrow,Icons.Default.Favorite)
        for(i in listOf(0,2)) Row(Modifier.padding(bottom=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            for(j in i..i+1) Surface(onClick={a.openTool(if(j==3)4 else j)},modifier=Modifier.weight(1f),shape=corners){
                Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(icons[j],null,tint=palette.primary,modifier=Modifier.size(21.dp))
                    Text(labels[j],Modifier.padding(start=8.dp),fontWeight=titleWeight,fontSize=15.sp)
                }
            }
        }
        TextButton(onClick={a.startSystemVoice()}) {Text(l("Dùng mic Android","Use Android mic")+"  ·  "+s.language)}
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
    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=18.dp)){
        item {
            ToolRow(a,8,l("Tóm tắt trò chuyện","Conversation summary"),
                l("Nghe trực tiếp, chọn tin nhắn hoặc dán đoạn chat","Listen live, pick messages or paste a chat"))
        }
        itemsIndexed(tools){i,(name,hint)-> ToolRow(a,i,name,hint) }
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
        Orb(s){if(s.mode=="idle")a.startListeningWithPermission() else a.stopTurn()}
        if(s.status.isNotBlank()) Status(s.status)
        Button(onClick={a.submit("driving mode")},modifier=Modifier.fillMaxWidth().heightIn(min=64.dp)){
            Text(l("Thiết lập chuyến đi","Set up drive"),fontSize=19.sp)
        }
        OutlinedButton(onClick={a.stopTurn();a.go(2)},modifier=Modifier.fillMaxWidth().heightIn(min=64.dp)){
            Text(l("Thoát chế độ lái xe","Exit driving mode"),fontSize=19.sp)
        }
    }
}

@Composable private fun Chat(a:MainActivity,m:HomeModel,s:HomeState) {
    val scroll=rememberLazyListState()
    val busy=s.mode!="idle"
    val list=s.turns
    Column(Modifier.fillMaxSize()){
        if (busy) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            val hint=when(s.mode) {
                "speaking" -> l("Đang đọc","Speaking")
                "listening" -> l("Đang nghe","Listening")
                else -> l("Đang xử lý","Thinking")
            }
            Text(hint,color=palette.primary,modifier=Modifier.weight(1f))
            if(!s.profile.reduceMotion) {
                if(s.mode=="listening") LinearProgressIndicator(progress={sample.floatValue},modifier=Modifier.weight(1f))
                else LinearProgressIndicator(Modifier.weight(1f))
            }
        }
        val showStatus=s.status.isNotBlank() && s.status!=list.lastOrNull()?.answer
        LazyColumn(Modifier.weight(1f),state=scroll,verticalArrangement=Arrangement.spacedBy(12.dp),
            contentPadding=PaddingValues(vertical=12.dp)){
            if(list.isEmpty() && s.transcript.isBlank() && !showStatus){
                item { Text(s.profile.introduce(LocalVi.current),style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(vertical=20.dp)) }
                items(listOf(R.string.example_time,R.string.example_help,R.string.example_timer,R.string.example_draft,R.string.example_battery,R.string.example_music,R.string.example_weather,R.string.example_tomorrow,R.string.example_reminder,R.string.example_search)){id->
                    OutlinedButton(onClick={a.input(null,a.getString(id))}) {Text(a.getString(id))}
                }
            }
            items(list){turn->
                Column(Modifier.fillMaxWidth()){
                    if(turn.question.isNotBlank()){
                        Surface(Modifier.align(Alignment.End).padding(start=26.dp),shape=corners,color=palette.primaryContainer){
                            Text(turn.question,Modifier.padding(15.dp),color=palette.onSurface)
                        }
                    }
                    Text(turn.speaker,fontWeight=titleWeight,color=palette.primary,modifier=Modifier.padding(top=14.dp,bottom=5.dp))
                    Surface(shape=corners){
                        Column(Modifier.padding(horizontal=16.dp,vertical=8.dp)){
                            Text(turn.answer,lineHeight=23.sp,modifier=Modifier.padding(top=6.dp))
                            Row {
                                TextButton(onClick={a.readAloud(turn.answer)}){Text(l("Đọc lại","Read aloud"))}
                                if(turn.question.isNotBlank())TextButton(onClick={a.input(null,turn.question)}){Text(l("Sửa lệnh","Edit"))}
                            }
                        }
                    }
                }
            }
            if(list.isNotEmpty() && !busy && s.transcript.isBlank()) item {
                val current=list.last().question
                val suggestions=remember(current,list.size,LocalVi.current) {
                    if(current.isEmpty()) emptyList() else when {
                        MusicMemory.parse(current)?.mode()==MusicMemory.Mode.SAVE ||
                            MusicMemory.parse(current)?.mode()==MusicMemory.Mode.READ ->
                                if(MusicMemory.read(a)!=null) listOf("Bật nhạc yêu thích" to "Play my favorite music","Quên nhạc yêu thích" to "Forget my favorite music") else emptyList()
                        DeviceInput.isBattery(current) -> listOf("Còn âm lượng?" to "What about volume?", "Pin còn bao nhiêu?" to "Battery level")
                        QuestionRoute.classify(current)==QuestionRoute.TIME -> listOf("Còn ngày?" to "What about the date?")
                        else -> emptyList()
                    }
                }
                if(suggestions.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    suggestions.forEach { (v,e) ->
                        val command=l(v,e)
                        AssistChip(onClick={m.draft=command},label={Text(command)})
                    }
                }
            }
            if(s.transcript.isNotBlank()) item { Text(s.transcript,fontWeight=titleWeight) }
            if(showStatus) item { Status(s.status) }
        }
        LaunchedEffect(list.lastOrNull(),s.transcript,s.status){
            if(list.isNotEmpty() || s.transcript.isNotBlank() || showStatus) {
                scroll.scrollToItem((list.size - 1 + (if(s.transcript.isEmpty()) 0 else 1) + (if(showStatus) 1 else 0)).coerceAtLeast(0))
            }
        }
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
                    if (MusicMemory.parse(input)!=null || Recall.query(input)!=null ||
                        !IntentSuggestion.allowed(input) || QuestionRoute.classify(input)!=QuestionRoute.NONE ||
                        DeviceCommands.handles(input) || NaturalPhrases.rewrite(input)!=input) null
                    else LocalSuggestion.match(input,vi)
                }
                if(input==draft && !proposal.equals(input,true)) value=proposal
            }
        }
        guess?.let { proposal ->
            TextButton(onClick={if (draft==typed) draft=proposal},modifier=Modifier.fillMaxWidth()){
                Text(a.getString(R.string.local_guess,proposal))
            }
        }
        val tooLong = draft.trim().length > CommandSession.MAX_REQUEST
        fun send(){
            if(!tooLong && draft.isNotBlank() && a.submit(draft)) draft=""
        }
        if (tooLong) Text(l("Tối đa 500 ký tự. Hãy rút gọn yêu cầu.",
            "Use at most 500 characters."), color=palette.error)
        if(busy) FilledTonalButton(onClick={a.stopTurn()},modifier=Modifier.fillMaxWidth()) { Text(l("Dừng","Stop")) }
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            OutlinedTextField(value=draft,onValueChange={draft=it},singleLine=true,isError=tooLong,
                modifier=Modifier.weight(1f),shape=corners,placeholder={ Text(l("Nhập yêu cầu","Ask anything")) },
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send,autoCorrectEnabled=false),
                keyboardActions=KeyboardActions(onSend={send()}),
                trailingIcon={IconButton(onClick={send()},enabled=!tooLong && draft.isNotBlank()){Icon(Icons.AutoMirrored.Filled.Send,l("Gửi","Send"))}})
            Spacer(Modifier.width(6.dp))
            FilledIconButton(onClick={a.startListeningWithPermission()},modifier=Modifier.size(50.dp)) {
                Icon(Icons.Default.PlayArrow,l("Nói","Speak"))
            }
        }
    }
}

@Composable private fun History(a:MainActivity,m:HomeModel,s:HomeState) {
    var filter by remember {mutableStateOf("")}
    var confirm by remember {mutableStateOf(false)}
    val dismiss={m.page(1)}
    AlertDialog(onDismissRequest=dismiss,title={Text(l("Lịch sử","History"))},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(s.error) Text(l("Không thể cập nhật kho lưu trữ.","Unable to update local storage."),color=palette.error)
            Text(if(s.profile.keepHistory)l("Tối đa 30 mục hỏi đáp mạng trong 7 ngày. Chọn một câu để sửa và hỏi lại.","Up to 30 online answers over 7 days. Tap to edit a question.")
                else l("Chưa bật lưu lịch sử. Bạn có thể bật trong phần cá nhân hóa.","History is off. Turn it on in your profile."))
            if(s.profile.keepHistory) Text(l("Thử hỏi “Tìm trong lịch sử về Hà Nội”.","Try “Search my history for Hanoi”."),style=MaterialTheme.typography.bodySmall)
            if(s.saved.isNotEmpty()){
                OutlinedTextField(value=filter,onValueChange={filter=it},singleLine=true,label={Text(l("Tìm kiếm","Search"))})
                val matches = remember(s.saved, filter) {
                    s.saved.asReversed().filter { it.question.contains(filter,true) || it.answer.contains(filter,true) }
                }
                if (matches.isEmpty()) Text(l("Không có kết quả phù hợp.", "No matching results."))
                LazyColumn(Modifier.heightIn(max=300.dp)){
                    items(matches){item->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f).clickable {dismiss();a.input(null,item.question)}.padding(vertical=12.dp)){
                                Text(item.question,fontWeight=titleWeight)
                                Text(item.answer,maxLines=3,style=MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick={m.remove(item)}){Icon(Icons.Default.Delete,l("Xóa tra cứu","Delete lookup")+" "+(matches.indexOf(item)+1))}
                        }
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

@Composable private fun MusicPreference(a:MainActivity) {
    var selected by remember { mutableStateOf(MusicMemory.read(a)) }
    var open by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<MusicMemory.Genre?>(null) }
    var changing by remember { mutableStateOf(false) }
    val vi = LocalVi.current
    Surface(shape=corners,color=palette.surfaceVariant,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(l("Nhạc yêu thích","Favorite music"),fontWeight=titleWeight)
            Text(selected?.let {a.getString(R.string.pref_current,it.label(vi))}
                ?:l("Chưa lưu. Xác nhận ở đây sẽ lưu ngay trên máy để dùng lệnh “Bật nhạc yêu thích”.","Confirm a genre to save it here and use “Play my favorite music”."),
                style=MaterialTheme.typography.bodyMedium)
            Row {
                Box(Modifier.weight(1f)){
                    TextButton(onClick={open=true}) {Text(l("Chọn thể loại","Choose genre"))}
                    DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=300.dp)){
                        MusicMemory.Genre.values().forEach { genre ->
                            DropdownMenuItem(text={Text(genre.label(vi))},onClick={open=false;pending=genre;changing=true})
                        }
                    }
                }
                if(selected!=null) TextButton(onClick={pending=null;changing=true}){Text(l("Quên","Forget"))}
            }
        }
    }
    if(changing) AlertDialog(onDismissRequest={changing=false},title={Text(l("Nhạc yêu thích","Favorite music"))},
        text={Text(pending?.let {a.getString(R.string.pref_ask,it.label(vi))} ?: a.getString(R.string.pref_forget))},
        confirmButton={TextButton(onClick={MusicMemory.set(a,pending);selected=pending;changing=false}) {
            Text(l("Xác nhận","Confirm"))}},
        dismissButton={TextButton(onClick={changing=false}) {Text(l("Hủy","Cancel"))}})
}

@Composable private fun ProfileScreen(a:MainActivity,m:HomeModel,initial:AssistantProfile){
    var draft by m::profileDraft
    var confirm by remember {mutableStateOf(false)}
    val invalidName=remember(draft.assistant) { AssistantProfile.clean(draft.assistant).isBlank() }
    val invalidOwner=remember(draft.owner) { draft.owner.isNotBlank() && AssistantProfile.clean(draft.owner).isBlank() }
    val first=!initial.ready
    fun save(profile:AssistantProfile){
        if (!initial.assistant.equals(AssistantProfile.clean(profile.assistant), ignoreCase = true)) {
            a.getSharedPreferences("wake_settings", 0).edit { remove(WakeAlias.KEY) }
        }
        m.save(profile)
        m.page(if(first)0 else 3)
        a.handleShortcut()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(verticalAlignment=Alignment.CenterVertically) {
            Avatar(draft.avatar)
            Text("Jovi AI",fontWeight=titleWeight,fontSize=18.sp,modifier=Modifier.padding(start=12.dp).weight(1f))
            TextButton(onClick={if(first)save(initial) else m.page(3)}){Text(if(first)l("Bỏ qua","Skip") else l("Hủy","Cancel"))}
        }
        Text(if(first)l("Bạn muốn gọi mình là gì?","What should you call me?") else l("Cá nhân hóa","Make it yours"),fontSize=27.sp,lineHeight=34.sp,fontWeight=FontWeight.Bold)
        Text(l("Tên hiển thị được lưu trên máy. Bạn có thể thử tên đánh thức riêng trong Cài đặt.","Your display name stays on this device. Test a custom wake name in Settings."),color=palette.onSurfaceVariant)
        OutlinedTextField(draft.assistant,{draft=draft.copy(assistant=it.take(32))},Modifier.fillMaxWidth(),singleLine=true,isError=invalidName,label={Text(l("Tên trợ lý","Assistant name"))})
        val supported=WakeAlias.supports(draft.assistant)
        if(!invalidName) Text(when {
            draft.assistant.trim().equals("Jovi",true) -> l("Câu gọi mặc định là “Jovi Jovi”.","The default wake phrase is “Jovi Jovi”.")
            supported -> l("Có thể bật “Hey "+draft.assistant.trim()+"” trong Cài đặt.","Enable “Hey "+draft.assistant.trim()+"” in Settings.")
            else -> l("Tên này chỉ dùng để hiển thị. Để gọi bằng giọng nói, dùng “Jovi Jovi”.","This name is for display only. Use “Jovi Jovi” to wake the assistant.")
        },style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
        if (!first) MusicPreference(a)
        var menu by remember {mutableStateOf(false)}
        Box {
            TextButton(onClick={menu=true}){Text(l("Chọn tên hỗ trợ đánh thức","Choose a supported wake name"))}
            DropdownMenu(expanded=menu,onDismissRequest={menu=false},modifier=Modifier.heightIn(max=260.dp)) {
                WakeAlias.options().forEach { name ->
                    DropdownMenuItem(text={Text(name)},onClick={draft=draft.copy(assistant=name);menu=false})
                }
            }
        }
        OutlinedTextField(draft.owner,{draft=draft.copy(owner=it.take(32))},Modifier.fillMaxWidth(),singleLine=true,isError=invalidOwner,label={Text(l("Tên bạn (tùy chọn)","Your name (optional)"))})
        if(invalidName||invalidOwner)Text(l("Nhập tên có chữ cái, tối đa 32 ký tự và tránh số riêng tư.","Enter a name with letters, up to 32 characters. Avoid private numbers."),color=palette.error)
        else Surface(color=palette.primaryContainer,shape=corners,modifier=Modifier.fillMaxWidth()){
            Text(draft.introduce(LocalVi.current),Modifier.padding(16.dp),color=palette.onSurface)
        }
        if(first) Button(onClick={save(draft)},enabled=!invalidName&&!invalidOwner,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(l("Bắt đầu","Get started"))}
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
