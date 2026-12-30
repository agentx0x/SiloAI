# Keep Kotlin serialization classes and generated serializers intact
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.aihub.proxyapp.model.**$$serializer { *; }
-keepclassmembers class com.aihub.proxyapp.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.aihub.proxyapp.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aihub.proxyapp.security.**$$serializer { *; }
-keepclassmembers class com.aihub.proxyapp.security.** {
    *** Companion;
}
-keepclasseswithmembers class com.aihub.proxyapp.security.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep WebView JavaScript bridge methods
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Compile-only annotations referenced by Google Tink inside androidx.security:security-crypto
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
