package uz.lokmago.restaurant

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * NOSOZLIK YOZUVI. Ilova yiqilsa (yoki kutilmagan xato ushlansa) — sababi (stack trace) faylga yoziladi; keyingi ochilishda kuryer ilovasi
 * uni serverga yuboradi (`POST courier-app/crash` → pm2 logida `COURIER-CRASH`) va Profil sahifasida ko'rsatadi (nusxa olish mumkin).
 * Shunda «ilova yopilib qoldi» degan xabar taxminsiz, aniq qatori bilan tuzatiladi. Sir yozilmaydi: faqat xato turi, matni va kod qatorlari.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    private const val MAX = 16_000

    /** Application.onCreate'da bir marta: tizimning o'z ishlovchisi saqlanadi (yiqilish oynasi avvalgidek chiqadi). */
    @Volatile private var appCtx: Context? = null

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        appCtx = app
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { write(app, e, fatal = true, where = "thread=${t.name}") }
            prev?.uncaughtException(t, e)
        }
    }

    /** Ushlangan, lekin kutilmagan xato (ilova yiqilmadi) — sababini bilish uchun yoziladi. */
    fun note(e: Throwable, where: String) { val app = appCtx ?: return; runCatching { write(app, e, fatal = false, where = where) } }

    /** Application kontekstisiz o'qish/o'chirish (restoran tomoni serverga yuboradi). */
    fun readStored(): String? = appCtx?.let { read(it) }
    fun clearStored() { appCtx?.let { clear(it) } }

    fun read(ctx: Context): String? = runCatching { File(ctx.applicationContext.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    fun clear(ctx: Context) { runCatching { File(ctx.applicationContext.filesDir, FILE).delete() } }

    fun format(e: Throwable, fatal: Boolean, where: String, version: String): String {
        val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
        val at = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return "${if (fatal) "YIQILDI" else "USHLANDI"} $at v$version $where\n$sw".take(MAX)
    }

    private fun write(app: Context, e: Throwable, fatal: Boolean, where: String) {
        val v = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"
        // Yiqilish yozuvini ushlangan xato bosib ketmasin: yiqilish muhimroq
        if (!fatal && read(app)?.startsWith("YIQILDI") == true) return
        File(app.filesDir, FILE).writeText(format(e, fatal, where, v))
    }
}
