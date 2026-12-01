-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

-keepclassmembers enum * { *; }

# Keep NativeSaturnCore and all JNI entrypoints
-keep class com.stormsaturn.emulator.core.NativeSaturnCore { *; }
-keepclassmembers class com.stormsaturn.emulator.core.NativeSaturnCore { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep domain models & DTOs serialized with Gson / kotlinx.serialization
-keep class com.stormsaturn.emulator.domain.model.** { *; }
-keep class com.stormsaturn.emulator.impl.dtos.** { *; }
-keep class com.stormsaturn.emulator.impl.FileSystemRomsRepository$* { *; }
-keep class com.stormsaturn.emulator.impl.SettingsBackupManager$* { *; }
-keep class com.stormsaturn.emulator.impl.compat.** { *; }
-keep class com.stormsaturn.emulator.sgw.** { *; }
-keepclassmembers class com.stormsaturn.emulator.sgw.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class me.magnum.rcheevosapi.dto.** { *; }
-keepclassmembers class me.magnum.rcheevosapi.dto.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep interface com.stormsaturn.emulator.github.GitHubApi { *; }
-keep class com.stormsaturn.emulator.github.dtos.** { *; }
-keepclassmembers class com.stormsaturn.emulator.github.dtos.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

-keep class com.stormsaturn.emulator.ui.emulator.rewind.model.** { *; }
-keep class com.stormsaturn.emulator.ui.settings.fragments.** { *; }
-keep class com.stormsaturn.emulator.ui.settings.preferences.** { *; }
-keepclassmembers class com.stormsaturn.emulator.ui.emulator.EmulatorActivity {
    kotlin.Lazy viewModel$delegate;
}
-keep class com.stormsaturn.emulator.common.UriFileHandler {
    public int open(java.lang.String, java.lang.String);
}

# Preserve Gson annotations and field names
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken

# ROM processors, boxart & Coil
-keep class com.stormsaturn.emulator.impl.RomIconProvider { *; }
-keep class com.stormsaturn.emulator.impl.BackgroundThumbnailProvider { *; }
-keep class com.stormsaturn.emulator.impl.image.** { *; }
-keep class com.stormsaturn.emulator.common.romprocessors.** { *; }
-keep class coil.** { *; }
-keep class * implements coil.fetch.Fetcher { *; }
-keep class * implements coil.fetch.Fetcher$Factory { *; }
-keepclassmembers class * implements coil.fetch.Fetcher$Factory { *; }

# Google ML Kit & GMS
-keep class com.google.mlkit.** { *; }
-keep interface com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.vision.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.android.gms.common.** { *; }
-keep class com.google.android.gms.dynamite.** { *; }
-dontwarn com.google.android.gms.**

# Archive extractors & Tink
-dontwarn org.slf4j.**
-dontwarn com.github.junrar.**
-keep class com.github.junrar.** { *; }
-dontwarn org.apache.commons.compress.**
-keep class org.apache.commons.compress.** { *; }
-dontwarn com.google.crypto.tink.**
-keep class com.google.crypto.tink.** { *; }
