package top.niunaijun.blackboxa.view.setting

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Build
import top.niunaijun.blackbox.core.LaunchLog
import top.niunaijun.blackboxa.BuildConfig
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.databinding.ActivitySettingBinding
import top.niunaijun.blackboxa.util.inflate
import top.niunaijun.blackboxa.view.base.BaseActivity

class SettingActivity : BaseActivity() {

    private val viewBinding: ActivitySettingBinding by inflate()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(viewBinding.root)
        initToolbar(viewBinding.toolbarLayout.toolbar, R.string.setting, true)
        if (savedInstanceState == null) supportFragmentManager.beginTransaction()
                .replace(R.id.fragment, SettingFragment())
                .commit()
    }

    private fun report(): String {
        val text = StringBuilder("BlackBox ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE}) · ${packageName} · API ${Build.VERSION.SDK_INT}\n")
        text.append(LaunchLog.read())
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val manager = getSystemService(Context.ACTIVITY_SERVICE)
                val history = android.app.ActivityManager::class.java.getMethod(
                    "getHistoricalProcessExitReasons", String::class.java, Integer.TYPE, Integer.TYPE
                ).invoke(manager, packageName, 0, 12) as List<*>
                val clearedAt = getPreferences(Context.MODE_PRIVATE).getLong("launchClearedAt", 0L)
                var heading = false
                var traces = 0
                for (exit in history.filterNotNull()) {
                    fun field(name: String) = exit.javaClass.getMethod(name).invoke(exit)
                    val timestamp = field("getTimestamp") as Long
                    if (timestamp <= clearedAt) continue
                    if (!heading) {
                        text.append("\n最近进程退出记录（按 pid 和时间对照）\n")
                        heading = true
                    }
                    text.append("${java.util.Date(timestamp)} pid=${field("getPid")} ")
                    text.append("${field("getProcessName")} reason=${field("getReason")} status=${field("getStatus")}\n")
                    if (field("getReason") == 5 && Build.VERSION.SDK_INT >= 31 && traces < 3) {
                        traces++
                        try {
                            val stream = field("getTraceInputStream") as? java.io.InputStream
                            val summary = stream?.use { NativeTrace.read(it, field("getPid") as Int) }
                            text.append(summary ?: "系统未提供该进程的原生崩溃记录\n")
                        } catch (e: Exception) {
                            text.append("原生记录读取失败：${e.cause ?: e}\n")
                        }
                    }
                }
            } catch (e: Exception) {
                text.append("\n无法读取系统退出记录：${e.javaClass.simpleName}\n")
            }
        }
        return text.toString()
    }

    private var snapshot: String? = null

    private fun confirmClear() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("清空启动诊断日志？")
            .setMessage("将删除黑盒记录的启动日志，并隐藏此前的系统退出记录。已导出的文件不受影响。")
            .setNegativeButton("取消") { _, _ -> showLaunchLog() }
            .setPositiveButton("清空") { _, _ ->
                snapshot = null
                Thread {
                    try {
                        val clearedAt = LaunchLog.clear()
                        val saved = getPreferences(Context.MODE_PRIVATE).edit()
                            .putLong("launchClearedAt", clearedAt).commit()
                        notifyUser(if (saved) "已清空日志" else "启动日志已清空，但未能保存退出记录筛选时间")
                    } catch (e: Exception) { notifyUser("清空失败：${e.message}") }
                    runOnUiThread { if (!isFinishing && !isDestroyed) showLaunchLog() }
                }.start()
            }.show()
    }

    fun showLaunchLog() {
        Thread {
            try {
                val text = report()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    snapshot = text
                    val body = android.widget.TextView(this).apply {
                        setTextIsSelectable(true)
                        textSize = 13f
                        val pad = (16 * resources.displayMetrics.density).toInt()
                        setPadding(pad, pad, pad, pad)
                        setText(text)
                    }
                    val scroll = android.widget.ScrollView(this).apply { addView(body) }
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("启动诊断日志")
                        .setView(scroll)
                        .setNegativeButton("清空日志") { _, _ -> confirmClear() }
                        .setNeutralButton("复制全部") { _, _ ->
                            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("BlackBox", text))
                            notifyUser("日志已复制")
                        }
                        .setPositiveButton("另存为") { _, _ ->
                            try {
                                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TITLE, "BlackBox-launch.txt")
                                }, 247)
                            } catch (e: Exception) { notifyUser("无法打开保存窗口，请使用复制全部") }
                        }.show()
                    scroll.post { scroll.fullScroll(android.view.View.FOCUS_DOWN) }
                }
            } catch (e: Exception) { notifyUser("读取日志失败：${e.message}") }
        }.start()
    }

    private fun notifyUser(message: String) {
        runOnUiThread { android.widget.Toast.makeText(applicationContext, message, android.widget.Toast.LENGTH_LONG).show() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 247 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Thread {
            try {
                val text = snapshot ?: report()
                val stream = contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("无法写入文件")
                stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                notifyUser("启动日志已保存")
            } catch (e: Exception) { notifyUser("保存失败：${e.message}") }
        }.start()
    }

    companion object{
        fun start(context: Context){
            val intent = Intent(context,SettingActivity::class.java)
            intent.action = Intent.ACTION_OPEN_DOCUMENT
            context.startActivity(intent)
        }
    }

}