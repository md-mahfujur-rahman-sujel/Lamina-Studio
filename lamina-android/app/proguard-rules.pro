-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

-keep class org.lamina.android.core.model.** { *; }
-keepclassmembers class org.lamina.android.core.model.** { *; }

-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class org.lamina.android.core.model.**$$serializer { *; }
-keepclassmembers class org.lamina.android.core.model.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
