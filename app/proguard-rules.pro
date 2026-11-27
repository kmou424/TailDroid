-keepclassmembers,allowobfuscation class moe.kmou424.taildroid.core.** {
    *** Companion;
}
-keep @kotlinx.serialization.Serializable class moe.kmou424.taildroid.ui.shell.** { *; }
-keepclassmembers,allowobfuscation class moe.kmou424.taildroid.ui.shell.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers,allowobfuscation class moe.kmou424.taildroid.core.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
