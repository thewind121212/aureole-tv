# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.wliafdew.aureole.tv.data.model.**$$serializer { *; }
-keepclassmembers class dev.wliafdew.aureole.tv.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.wliafdew.aureole.tv.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# OkHttp optional platform classes
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
