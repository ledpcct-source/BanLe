# ==============================================================================
# CẤU HÌNH CHỐNG DỊCH NGƯỢC & LÀM RỐI MÃ (OBFUSCATION) - KITSOFT POS PRO
# Đổi tên toàn bộ lớp/phương thức kiểm tra Bản quyền, HWID và TimeGuard,
# đồng thời bảo toàn các lớp tuần tự hóa JSON, SQLite JNI và Ktor.
# ==============================================================================

-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'ks.o'

# Giữ điểm vào Desktop & Android
-keep class com.kitsoft.quanlysan.MainKt { *; }
-keep class com.kitsoft.quanlysan.MainActivity { *; }
-keep class com.kitsoft.quanlysan.utils.KitStorageInitProvider { *; }

# Giữ nguyên cấu trúc các lớp @Serializable của Kotlinx Serialization (không đổi tên trường JSON)
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class kotlinx.serialization.json.** { *; }
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
    <fields>;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.kitsoft.quanlysan.**$$serializer { *; }

# Giữ JNI của AndroidX Bundled SQLite & ZXing & Ktor CIO / OkHttp
-keep class androidx.sqlite.** { *; }
-keep class org.sqlite.** { *; }
-keep class io.ktor.** { *; }
-keep class com.google.zxing.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-dontwarn sun.misc.Unsafe
-dontwarn java.lang.invoke.**
-dontwarn io.ktor.**
-dontwarn kotlinx.coroutines.debug.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.naming.**
