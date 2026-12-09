# Consumer ProGuard rules from Tink (protobuf.pro), Kotlin, and AndroidX
# are merged automatically during release shrinking/obfuscation.

# Preserve Tink shaded Protobuf Lite fields required for reflection-based schema access
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}

# Compile-time JSR-305 annotations referenced by Tink
-dontwarn javax.annotation.**

# Preserve generics / inner class signatures needed for Kotlin & coroutines metadata
-keepattributes Signature, InnerClasses, EnclosingMethod

# Keep rules for Accessibility Service and Tink crypto
-keep class com.ark.keyremapper.EssentialKeyService { *; }
-keep class com.ark.keyremapper.shizuku.** { *; }
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.api.client.http.**
-dontwarn org.joda.time.**
