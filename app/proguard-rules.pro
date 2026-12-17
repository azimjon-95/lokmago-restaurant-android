-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn org.slf4j.**
-keep class uz.lokmago.restaurant.data.remote.dto.** { *; }
# Kuryer DTO'lari boshqa paketda (uz.lokmago.restaurant.courier). Javobi kodda o'qilmaydigan turlarni (CAcceptRes, CPickupRes)
# R8 o'chirib, Retrofit imzosini Continuation<Object> qilib qo'yardi -> «Qabul qilish»/«Taomni oldim»da IllegalArgumentException
# (Unable to create converter for class java.lang.Object). Barcha @Serializable turlar va API interfeyslari saqlanadi.
-keep @kotlinx.serialization.Serializable class uz.lokmago.restaurant.** { *; }
-keep,allowobfuscation interface uz.lokmago.restaurant.courier.CourierApi
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keepclassmembers class **$$serializer { *; }
-keep class io.socket.** { *; }

# Release: drop verbose/debug/info logging so nothing (tokens, order data) can reach logcat by accident.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
