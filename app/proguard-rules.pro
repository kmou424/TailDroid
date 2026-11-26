-keepclassmembers,allowobfuscation class moe.kmou424.taildroid.core.** {
    *** Companion;
}
-keepclassmembers,allowobfuscation class moe.kmou424.taildroid.core.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
