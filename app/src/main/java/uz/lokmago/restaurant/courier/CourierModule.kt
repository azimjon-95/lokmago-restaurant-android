package uz.lokmago.restaurant.courier

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import uz.lokmago.restaurant.BuildConfig
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.remote.Endpoints
import uz.lokmago.restaurant.data.repo.AppError

@Qualifier @Retention(AnnotationRetention.RUNTIME) annotation class CourierHttp

/** Kuryer tokeni FAQAT kuryer API'siga ketadi (alohida klient): restoran so'rovlariga aralashmaydi. 401 → kuryer sessiyasi tugaydi (login ekraniga). */
class CourierAuthInterceptor(private val session: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = session.courierToken
        val original = chain.request()
        val req = if (token != null && original.header("Authorization") == null) original.newBuilder().header("Authorization", "Bearer $token").build() else original
        val res = chain.proceed(req)
        if (token != null && (res.code == 401 || res.code == 403)) {
            val (code, text) = uz.lokmago.restaurant.data.remote.SessionRules.parseError(runCatching { res.peekBody(4096).string() }.getOrNull())
            val reason = uz.lokmago.restaurant.data.remote.SessionRules.endReason(res.code, code, text, hadToken = true, isLoginCall = req.url.encodedPath.endsWith("courier-app/login"))
            if (reason != null && uz.lokmago.restaurant.data.remote.SessionVerifier.check(uz.lokmago.restaurant.data.remote.SessionVerifier.COURIER_PATH, token) ==
                uz.lokmago.restaurant.data.remote.SessionRules.Verdict.INVALID) session.expireCourier(ifToken = token, reason = reason)   // faqat aynan shu token joriy bo'lsa
        }
        return res
    }
}

@Module
@InstallIn(SingletonComponent::class)
object CourierModule {
    @Provides @Singleton @CourierHttp
    fun courierHttp(session: SessionStore): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(CourierAuthInterceptor(session))
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
            redactHeader("Authorization")
        })
        // zaif tarmoq (2G/EDGE): javobni uzoqroq kutamiz; ping — o'lib qolgan HTTP/2 ulanishni tez aniqlaydi (aks holda har so'rov unda osilib qolardi)
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).build()

    @Provides @Singleton
    fun courierApi(@CourierHttp client: OkHttpClient, json: Json): CourierApi = Retrofit.Builder()
        .baseUrl(Endpoints.apiBase).client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(CourierApi::class.java)
}

/** Kuryer so'rovlarida serverning O'Z xabari ko'rsatiladi («Avval olingan buyurtmani topshiring», «boshqa kuryer oldi» ...). */
suspend fun <T> courierCall(block: suspend () -> T): T = try {
    block()
} catch (e: HttpException) {
    val text = runCatching { org.json.JSONObject(e.response()?.errorBody()?.string().orEmpty()).optString("error").ifEmpty { null } }.getOrNull()
    throw when (e.code()) {
        401 -> AppError.Unauthorized()
        429 -> AppError.Busy()
        in 400..499 -> AppError.Message(text ?: "Xatolik (${e.code()})")
        else -> AppError.Server(e.code())
    }
} catch (e: IOException) {
    throw AppError.Offline()
} catch (e: kotlinx.serialization.SerializationException) {
    uz.lokmago.restaurant.CrashLog.note(e, "courierCall: javobni o'qib bo'lmadi")
    throw AppError.Server(502)
} catch (e: AppError) {
    throw e
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    /*
     * KUTILMAGAN xato (Retrofit/konverter/boshqa): avval chaqiruvchi faqat AppError'ni ushlardi — bunday xato ILOVANI YIQITARDI
     * («Qabul qilish» bosilsa ilova yopilib qolardi). Endi oddiy xato bo'lib ekranda yoziladi, sababi CrashLog'ga tushadi.
     */
    uz.lokmago.restaurant.CrashLog.note(e, "courierCall")
    throw AppError.Message("Kutilmagan xato (${e.javaClass.simpleName}). Qayta urinib ko'ring")
}
