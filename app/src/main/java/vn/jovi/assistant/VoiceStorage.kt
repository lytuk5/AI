package vn.jovi.assistant

import android.app.AlertDialog
import android.content.Intent
import androidx.core.content.edit
import android.widget.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object VoiceStorage {
    @JvmStatic fun show(a:MainActivity) {
        if (BuildConfig.MINI) {
            VoiceImportActivity.open(a, true)
            return
        }
        val vi=a.resources.configuration.locales[0].language=="vi"
        fun l(v:String,e:String)=if(vi)v else e
        val box=LinearLayout(a).apply { orientation=LinearLayout.VERTICAL; setPadding(48,24,48,24) }
        val info=TextView(a).apply { text=l("Hai gói đã đi kèm ứng dụng. Có thể xóa bản giải nén để thu hồi dung lượng. Khi cần, Jovi tự giải nén lại ngoại tuyến.","Both packs ship with the app. Remove extracted files to reclaim storage. They are restored offline as needed.") }
        box.addView(info)
        val busy=TextView(a)
        VoicePack.values().forEach { pack ->
            val dir=File(a.noBackupFilesDir,pack.cache)
            val button=Button(a)
            fun refresh(){
                val present=File(dir,"ready").exists()
                button.text=a.getString(R.string.pack_manage,pack.tag,if(present) l("Xóa bản giải nén","Remove extracted files") else l("Chuẩn bị","Prepare"))
            }
            refresh()
            button.setOnClickListener {
                val remove=File(dir,"ready").exists()
                if(VoiceInput.inUse()||WakeService.enabled()||WakeService.offlineInUse()){
                    busy.text=l("Hãy dừng mic và nghe nền trước.","Stop voice input and wake listening first.")
                    return@setOnClickListener
                }
                button.isEnabled=false
                busy.text=l("Đang xử lý…","Working…")
                a.lifecycleScope.launch {
                    val ok=withContext(Dispatchers.IO) {runCatching {
                        if(remove) SpeechModel.remove(a,pack)
                        else SpeechModel.directory(a,pack.cache,pack.asset,pack.folder){ !a.isDestroyed }
                    }.isSuccess}
                    busy.text=if(ok) l("Đã cập nhật.","Updated.") else l("Không thể cập nhật.","Could not update.")
                    button.isEnabled=true
                    refresh()
                }
            }
            box.addView(button)
        }
        box.addView(busy)
        val d=AlertDialog.Builder(a).setTitle(l("Giọng nói ngoại tuyến","Offline speech"))
            .setView(ScrollView(a).apply{addView(box)}).setPositiveButton(android.R.string.ok,null).create()
        box.addView(Button(a).apply {
            text=l("Tiết kiệm pin · Dừng nghe nền","Save battery · Stop wake listening")
            setOnClickListener {
                a.getSharedPreferences("wake_settings",0).edit { putBoolean("requested",false) }
                WakeService.setScreenOffEnabled(a,false)
                a.stopService(Intent(a,WakeService::class.java))
                TikTokService.dismissWakePanel()
                a.updateWakeOptions()
                d.dismiss()
            }
        })
        d.show()
    }
}
